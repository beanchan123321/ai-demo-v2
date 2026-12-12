//! `admin-log` 审计与操作日志域模块
//!
//! 合并原 Java `api/admin-log` 微服务，使用进程内有界 `tokio::sync::mpsc` 通道替代 6 个 RocketMQ 消费者：
//! - 支持访问审计日志（`access_audit_log`）、操作日志（`user_operation_log`）与异常日志（`operation_exception_log`）异步批量写入；
//! - 写库连续失败 3 次自动降级落入死信表（`log_dead_letter`），并提供重放接口；
//! - 停机时优雅排空通道缓冲；配套 Redis 分布式锁执行日志留存定时清理。

pub use admin_infra::next_snowflake_id;
use admin_infra::{
    extract_verified_caller, verify_internal_token, IdSo, InternalAuthConfig, PageResult,
    RedisHelper, VerifiedCaller,
};
use axum::body::Body;
use axum::extract::{Path, Query, State};
use axum::http::{header, HeaderMap, StatusCode};
use axum::response::Response;
use axum::routing::{delete, get, post};
use axum::{Json, Router};
use chrono::{DateTime, Duration as ChronoDuration, NaiveDateTime, Utc};
use gateway_kernel::{ApiResponse, GatewayError};
use rust_xlsxwriter::Workbook;
use serde::{Deserialize, Serialize};
use sqlx::{MySql, MySqlPool, QueryBuilder, Row};
use std::sync::Arc;
use std::time::Duration;
use tokio::sync::{mpsc, oneshot};
use tokio::task::JoinHandle;
use tracing::{debug, error, info, warn};
use uuid::Uuid;

const DEFAULT_CHANNEL_CAPACITY: usize = 20_000;
const BATCH_SIZE: usize = 200;
const FLUSH_INTERVAL_MS: u64 = 500;
const MAX_WRITE_RETRIES: usize = 3;



#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct LogDomainConfig {
    #[serde(default = "default_channel_cap")]
    pub channel_capacity: usize,
    #[serde(default = "default_batch_size")]
    pub batch_size: usize,
    #[serde(default = "default_flush_interval_ms")]
    pub flush_interval_ms: u64,
    #[serde(default = "default_retention_days")]
    pub retention_days: i64,
}

fn default_channel_cap() -> usize {
    DEFAULT_CHANNEL_CAPACITY
}
fn default_batch_size() -> usize {
    BATCH_SIZE
}
fn default_flush_interval_ms() -> u64 {
    FLUSH_INTERVAL_MS
}
fn default_retention_days() -> i64 {
    90
}

impl Default for LogDomainConfig {
    fn default() -> Self {
        Self {
            channel_capacity: default_channel_cap(),
            batch_size: default_batch_size(),
            flush_interval_ms: default_flush_interval_ms(),
            retention_days: default_retention_days(),
        }
    }
}

/// Access audit log record aligned with `ai-gateway` & MySQL `access_audit_log`.
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AccessAuditRecord {
    pub message_id: String,
    pub user_id: Option<String>,
    pub username: Option<String>,
    pub access_uri: String,
    pub http_method: String,
    pub required_perm: Option<String>,
    pub ip: String,
    pub user_agent: Option<String>,
    pub status_code: u16,
    pub execution_time: u64,
    pub success: bool,
    pub log_type: String,
    pub service_name: Option<String>,
    pub request_id: String,
    pub query_string: Option<String>,
    pub error_message: Option<String>,
    #[serde(default = "Utc::now")]
    pub create_time: DateTime<Utc>,
}

/// User operation log record aligned with MySQL `user_operation_log` (including V2 audit columns).
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UserOperationRecord {
    pub message_id: String,
    pub module: String,
    pub operation: String,
    #[serde(default)]
    pub description: Option<String>,
    #[serde(default)]
    pub http_method: Option<String>,
    #[serde(default)]
    pub request_uri: Option<String>,
    #[serde(default)]
    pub request_params: Option<String>,
    #[serde(default)]
    pub execution_time: u64,
    #[serde(default = "default_true_bool")]
    pub status: bool,
    #[serde(default)]
    pub error_msg: Option<String>,
    #[serde(default)]
    pub operator_id: Option<i64>,
    #[serde(default)]
    pub operator_name: Option<String>,
    #[serde(default)]
    pub ip: Option<String>,
    #[serde(default)]
    pub request_id: Option<String>,
    #[serde(default)]
    pub is_audit: bool,
    #[serde(default = "default_risk_level")]
    pub risk_level: String,
    #[serde(default)]
    pub resource_type: Option<String>,
    #[serde(default)]
    pub resource_id: Option<String>,
    #[serde(default)]
    pub before_value: Option<String>,
    #[serde(default)]
    pub after_value: Option<String>,
    #[serde(default)]
    pub trace_id: Option<String>,
    #[serde(default = "Utc::now")]
    pub create_time: DateTime<Utc>,
}

fn default_true_bool() -> bool {
    true
}
fn default_risk_level() -> String {
    "LOW".to_string()
}

/// Operation exception log record aligned with MySQL `operation_exception_log`.
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct OperationExceptionRecord {
    pub message_id: String,
    #[serde(default)]
    pub module: Option<String>,
    #[serde(default)]
    pub operation: Option<String>,
    #[serde(default)]
    pub description: Option<String>,
    #[serde(default)]
    pub http_method: Option<String>,
    #[serde(default)]
    pub request_uri: Option<String>,
    #[serde(default)]
    pub request_params: Option<String>,
    pub exception_type: String,
    #[serde(default)]
    pub exception_message: Option<String>,
    #[serde(default)]
    pub stack_trace: Option<String>,
    #[serde(default)]
    pub operator_id: Option<i64>,
    #[serde(default)]
    pub operator_name: Option<String>,
    #[serde(default)]
    pub ip: Option<String>,
    #[serde(default)]
    pub request_id: Option<String>,
    #[serde(default = "Utc::now")]
    pub create_time: DateTime<Utc>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(tag = "kind", content = "payload", rename_all = "camelCase")]
pub enum LogEvent {
    Access(AccessAuditRecord),
    Operation(UserOperationRecord),
    Exception(OperationExceptionRecord),
}

/// Non-blocking in-process log sender backed by a bounded `tokio::sync::mpsc` channel.
#[derive(Clone)]
pub struct LogSender {
    tx: mpsc::Sender<LogEvent>,
}

impl LogSender {
    pub fn try_send(&self, event: LogEvent) -> bool {
        match self.tx.try_send(event) {
            Ok(()) => true,
            Err(mpsc::error::TrySendError::Full(_)) => {
                warn!("admin-log async channel full, dropping log event");
                false
            }
            Err(mpsc::error::TrySendError::Closed(_)) => {
                warn!("admin-log async channel closed");
                false
            }
        }
    }

    pub fn try_send_access(&self, record: AccessAuditRecord) -> bool {
        self.try_send(LogEvent::Access(record))
    }

    pub fn try_send_operation(&self, record: UserOperationRecord) -> bool {
        self.try_send(LogEvent::Operation(record))
    }

    pub fn try_send_exception(&self, record: OperationExceptionRecord) -> bool {
        self.try_send(LogEvent::Exception(record))
    }
}

pub struct LogPipelineHandle {
    pub sender: LogSender,
    shutdown_tx: Option<oneshot::Sender<()>>,
    writer_handle: Option<JoinHandle<()>>,
    retention_handle: Option<JoinHandle<()>>,
}

impl LogPipelineHandle {
    pub async fn shutdown(mut self) {
        if let Some(tx) = self.shutdown_tx.take() {
            let _ = tx.send(());
        }
        if let Some(h) = self.writer_handle.take() {
            let _ = h.await;
        }
        if let Some(h) = self.retention_handle.take() {
            h.abort();
        }
    }
}

pub fn start_log_pipeline(
    cfg: LogDomainConfig,
    db: MySqlPool,
    redis: RedisHelper,
) -> LogPipelineHandle {
    let (tx, mut rx) = mpsc::channel::<LogEvent>(cfg.channel_capacity.max(1024));
    let (shutdown_tx, mut shutdown_rx) = oneshot::channel::<()>();

    let batch_limit = cfg.batch_size.max(1);
    let flush_dur = Duration::from_millis(cfg.flush_interval_ms.max(50));
    let writer_db = db.clone();
    let writer_redis = redis.clone();

    let writer_handle = tokio::spawn(async move {
        let mut access_buf: Vec<AccessAuditRecord> = Vec::with_capacity(batch_limit);
        let mut op_buf: Vec<UserOperationRecord> = Vec::with_capacity(batch_limit);
        let mut exc_buf: Vec<OperationExceptionRecord> = Vec::with_capacity(batch_limit);
        let mut ticker = tokio::time::interval(flush_dur);

        loop {
            tokio::select! {
                maybe_ev = rx.recv() => {
                    match maybe_ev {
                        Some(LogEvent::Access(r)) => {
                            access_buf.push(r);
                            if access_buf.len() >= batch_limit {
                                flush_access_with_dlq(&writer_db, &writer_redis, &mut access_buf).await;
                            }
                        }
                        Some(LogEvent::Operation(r)) => {
                            op_buf.push(r);
                            if op_buf.len() >= batch_limit {
                                flush_operation_with_dlq(&writer_db, &writer_redis, &mut op_buf).await;
                            }
                        }
                        Some(LogEvent::Exception(r)) => {
                            exc_buf.push(r);
                            if exc_buf.len() >= batch_limit {
                                flush_exception_with_dlq(&writer_db, &writer_redis, &mut exc_buf).await;
                            }
                        }
                        None => {
                            drain_all(&writer_db, &writer_redis, &mut access_buf, &mut op_buf, &mut exc_buf).await;
                            break;
                        }
                    }
                }
                _ = ticker.tick() => {
                    drain_all(&writer_db, &writer_redis, &mut access_buf, &mut op_buf, &mut exc_buf).await;
                }
                _ = &mut shutdown_rx => {
                    rx.close();
                    while let Some(ev) = rx.recv().await {
                        match ev {
                            LogEvent::Access(r) => access_buf.push(r),
                            LogEvent::Operation(r) => op_buf.push(r),
                            LogEvent::Exception(r) => exc_buf.push(r),
                        }
                        if access_buf.len() >= batch_limit {
                            flush_access_with_dlq(&writer_db, &writer_redis, &mut access_buf).await;
                        }
                        if op_buf.len() >= batch_limit {
                            flush_operation_with_dlq(&writer_db, &writer_redis, &mut op_buf).await;
                        }
                        if exc_buf.len() >= batch_limit {
                            flush_exception_with_dlq(&writer_db, &writer_redis, &mut exc_buf).await;
                        }
                    }
                    drain_all(&writer_db, &writer_redis, &mut access_buf, &mut op_buf, &mut exc_buf).await;
                    info!("admin-log batch writer drained and exited cleanly");
                    break;
                }
            }
        }
    });

    let retention_db = db;
    let retention_days = cfg.retention_days.max(1);
    let retention_handle = tokio::spawn(async move {
        let mut ticker = tokio::time::interval(Duration::from_secs(3600));
        loop {
            ticker.tick().await;
            if let Ok(true) = redis
                .try_lock("lock:admin-log:retention", "admin-core", 3500)
                .await
            {
                let cutoff = (Utc::now() - ChronoDuration::days(retention_days)).naive_utc();
                let _ = sqlx::query("DELETE FROM access_audit_log WHERE create_time < ?")
                    .bind(cutoff)
                    .execute(&retention_db)
                    .await;
                let _ = sqlx::query("DELETE FROM user_operation_log WHERE create_time < ?")
                    .bind(cutoff)
                    .execute(&retention_db)
                    .await;
                let _ = sqlx::query("DELETE FROM operation_exception_log WHERE create_time < ?")
                    .bind(cutoff)
                    .execute(&retention_db)
                    .await;
                debug!(%cutoff, "log retention cleanup finished");
            }
        }
    });

    LogPipelineHandle {
        sender: LogSender { tx },
        shutdown_tx: Some(shutdown_tx),
        writer_handle: Some(writer_handle),
        retention_handle: Some(retention_handle),
    }
}

async fn drain_all(
    db: &MySqlPool,
    redis: &RedisHelper,
    access_buf: &mut Vec<AccessAuditRecord>,
    op_buf: &mut Vec<UserOperationRecord>,
    exc_buf: &mut Vec<OperationExceptionRecord>,
) {
    if !access_buf.is_empty() {
        flush_access_with_dlq(db, redis, access_buf).await;
    }
    if !op_buf.is_empty() {
        flush_operation_with_dlq(db, redis, op_buf).await;
    }
    if !exc_buf.is_empty() {
        flush_exception_with_dlq(db, redis, exc_buf).await;
    }
}

async fn flush_access_with_dlq(
    db: &MySqlPool,
    redis: &RedisHelper,
    buf: &mut Vec<AccessAuditRecord>,
) {
    let items = std::mem::take(buf);
    for attempt in 0..MAX_WRITE_RETRIES {
        if insert_access_batch(db, &items).await.is_ok() {
            return;
        }
        tokio::time::sleep(Duration::from_millis(100 * (attempt as u64 + 1))).await;
    }
    error!(count = items.len(), "access log batch failed, writing to log_dead_letter");
    for item in items {
        let body = serde_json::to_string(&item).unwrap_or_default();
        insert_dead_letter(db, redis, "access-audit-log", "admin-log-access", &body, "batch insert failed").await;
    }
}

async fn flush_operation_with_dlq(
    db: &MySqlPool,
    redis: &RedisHelper,
    buf: &mut Vec<UserOperationRecord>,
) {
    let items = std::mem::take(buf);
    for attempt in 0..MAX_WRITE_RETRIES {
        if insert_operation_batch(db, &items).await.is_ok() {
            return;
        }
        tokio::time::sleep(Duration::from_millis(100 * (attempt as u64 + 1))).await;
    }
    error!(count = items.len(), "operation log batch failed, writing to log_dead_letter");
    for item in items {
        let body = serde_json::to_string(&item).unwrap_or_default();
        insert_dead_letter(db, redis, "user-operation-log", "admin-log-operation", &body, "batch insert failed").await;
    }
}

async fn flush_exception_with_dlq(
    db: &MySqlPool,
    redis: &RedisHelper,
    buf: &mut Vec<OperationExceptionRecord>,
) {
    let items = std::mem::take(buf);
    for attempt in 0..MAX_WRITE_RETRIES {
        if insert_exception_batch(db, &items).await.is_ok() {
            return;
        }
        tokio::time::sleep(Duration::from_millis(100 * (attempt as u64 + 1))).await;
    }
    error!(count = items.len(), "exception log batch failed, writing to log_dead_letter");
    for item in items {
        let body = serde_json::to_string(&item).unwrap_or_default();
        insert_dead_letter(db, redis, "operation-exception-log", "admin-log-exception", &body, "batch insert failed").await;
    }
}

async fn insert_access_batch(db: &MySqlPool, items: &[AccessAuditRecord]) -> Result<(), sqlx::Error> {
    if items.is_empty() {
        return Ok(());
    }
    let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
        "INSERT IGNORE INTO access_audit_log \
         (id, message_id, user_id, username, access_uri, http_method, required_perm, ip, \
          user_agent, status_code, execution_time, success, log_type, service_name, request_id, \
          query_string, error_message, create_time) ",
    );
    qb.push_values(items, |mut b, item| {
        let uid = item.user_id.as_deref().and_then(|s| s.parse::<i64>().ok());
        b.push_bind(next_snowflake_id())
            .push_bind(&item.message_id)
            .push_bind(uid)
            .push_bind(item.username.as_deref())
            .push_bind(&item.access_uri)
            .push_bind(&item.http_method)
            .push_bind(item.required_perm.as_deref())
            .push_bind(&item.ip)
            .push_bind(item.user_agent.as_deref())
            .push_bind(i32::from(item.status_code))
            .push_bind(item.execution_time as i64)
            .push_bind(if item.success { 1i8 } else { 0i8 })
            .push_bind(&item.log_type)
            .push_bind(item.service_name.as_deref())
            .push_bind(&item.request_id)
            .push_bind(item.query_string.as_deref())
            .push_bind(item.error_message.as_deref())
            .push_bind(item.create_time.naive_utc());
    });
    qb.build().execute(db).await?;
    Ok(())
}

async fn insert_operation_batch(db: &MySqlPool, items: &[UserOperationRecord]) -> Result<(), sqlx::Error> {
    if items.is_empty() {
        return Ok(());
    }
    let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
        "INSERT IGNORE INTO user_operation_log \
         (id, message_id, module, operation, description, http_method, request_uri, request_params, \
          execution_time, status, error_msg, operator_id, operator_name, ip, request_id, \
          is_audit, risk_level, resource_type, resource_id, before_value, after_value, trace_id, create_time) ",
    );
    qb.push_values(items, |mut b, item| {
        b.push_bind(next_snowflake_id())
            .push_bind(&item.message_id)
            .push_bind(&item.module)
            .push_bind(&item.operation)
            .push_bind(item.description.as_deref())
            .push_bind(item.http_method.as_deref())
            .push_bind(item.request_uri.as_deref())
            .push_bind(item.request_params.as_deref())
            .push_bind(item.execution_time as i64)
            .push_bind(if item.status { 1i8 } else { 0i8 })
            .push_bind(item.error_msg.as_deref())
            .push_bind(item.operator_id)
            .push_bind(item.operator_name.as_deref())
            .push_bind(item.ip.as_deref())
            .push_bind(item.request_id.as_deref())
            .push_bind(if item.is_audit { 1i8 } else { 0i8 })
            .push_bind(&item.risk_level)
            .push_bind(item.resource_type.as_deref())
            .push_bind(item.resource_id.as_deref())
            .push_bind(item.before_value.as_deref())
            .push_bind(item.after_value.as_deref())
            .push_bind(item.trace_id.as_deref())
            .push_bind(item.create_time.naive_utc());
    });
    qb.build().execute(db).await?;
    Ok(())
}

async fn insert_exception_batch(
    db: &MySqlPool,
    items: &[OperationExceptionRecord],
) -> Result<(), sqlx::Error> {
    if items.is_empty() {
        return Ok(());
    }
    let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
        "INSERT IGNORE INTO operation_exception_log \
         (id, message_id, module, operation, description, http_method, request_uri, request_params, \
          exception_type, exception_message, stack_trace, operator_id, operator_name, ip, request_id, create_time) ",
    );
    qb.push_values(items, |mut b, item| {
        b.push_bind(next_snowflake_id())
            .push_bind(&item.message_id)
            .push_bind(item.module.as_deref())
            .push_bind(item.operation.as_deref())
            .push_bind(item.description.as_deref())
            .push_bind(item.http_method.as_deref())
            .push_bind(item.request_uri.as_deref())
            .push_bind(item.request_params.as_deref())
            .push_bind(&item.exception_type)
            .push_bind(item.exception_message.as_deref())
            .push_bind(item.stack_trace.as_deref())
            .push_bind(item.operator_id)
            .push_bind(item.operator_name.as_deref())
            .push_bind(item.ip.as_deref())
            .push_bind(item.request_id.as_deref())
            .push_bind(item.create_time.naive_utc());
    });
    qb.build().execute(db).await?;
    Ok(())
}

fn truncate_utf8_bytes(s: &str, max_bytes: usize) -> &str {
    if s.len() <= max_bytes {
        return s;
    }
    let mut end = max_bytes;
    while end > 0 && !s.is_char_boundary(end) {
        end -= 1;
    }
    &s[..end]
}

fn fnv1a_128_hex(parts: &[&str]) -> String {
    let mut hash: u128 = 0x6c62272e07bb0142_62b821756295c58d;
    for part in parts {
        for &b in part.as_bytes() {
            hash ^= u128::from(b);
            hash = hash.wrapping_mul(0x0000000001000000_000000000000013b);
        }
        hash ^= 0xff;
    }
    format!("{:032x}", hash)
}

async fn insert_dead_letter(
    db: &MySqlPool,
    redis: &RedisHelper,
    topic: &str,
    consumer_group: &str,
    message_body: &str,
    fail_reason: &str,
) {
    let body_truncated = truncate_utf8_bytes(message_body, 60_000);
    let dedup_hash = fnv1a_128_hex(&[topic, consumer_group, body_truncated]);
    let dedup_key = format!("dlq:dedup:{}", dedup_hash);
    if let Ok(false) = redis.try_lock(&dedup_key, "1", 300).await {
        debug!(topic, consumer_group, "duplicate dead letter suppressed by Redis SETNX");
        return;
    }

    let _ = sqlx::query(
        "INSERT INTO log_dead_letter (id, topic, consumer_group, message_body, fail_reason, create_time) \
         VALUES (?, ?, ?, ?, ?, NOW())",
    )
    .bind(next_snowflake_id())
    .bind(topic)
    .bind(consumer_group)
    .bind(body_truncated)
    .bind(fail_reason)
    .execute(db)
    .await;
}

#[derive(Clone)]
pub struct LogHttpState {
    pub db: MySqlPool,
    pub sender: LogSender,
    pub internal_auth: InternalAuthConfig,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PageParams {
    #[serde(default = "default_page")]
    pub page_num: i64,
    #[serde(default = "default_page_size")]
    pub page_size: i64,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_str_non_empty")]
    pub username: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_str_non_empty")]
    pub operator_name: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_str_non_empty")]
    pub module: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_str_non_empty")]
    pub operation: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_str_non_empty")]
    pub log_type: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_str_non_empty")]
    pub keyword: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_str_non_empty")]
    pub access_uri: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_str_non_empty")]
    pub exception_type: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_str_non_empty")]
    pub start_time: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_str_non_empty")]
    pub end_time: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i8_flex")]
    pub status: Option<i8>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i8_flex")]
    pub is_audit: Option<i8>,
}

fn default_page() -> i64 {
    1
}
fn default_page_size() -> i64 {
    20
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct IngestRequest {
    pub events: Vec<LogEvent>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DeadLetterReplayRequest {
    pub id: Option<i64>,
    pub ids: Option<Vec<i64>>,
    pub topic: Option<String>,
    pub consumer_group: Option<String>,
    pub limit: Option<i64>,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DeadLetterReplayResult {
    pub total: usize,
    pub replayed: usize,
    pub failed: usize,
}

/// Builds Axum router aligned 1:1 with Java `LogController` & `DeadLetterController`.
pub fn log_router(state: Arc<LogHttpState>) -> Router {
    Router::new()
        .route("/api/log/access/page", get(query_access_page))
        .route("/api/log/access/detail", post(get_access_detail))
        .route("/api/log/operation/page", get(query_operation_page))
        .route("/api/log/operation/detail", post(get_operation_detail))
        .route("/api/log/operation/export", get(export_operation_logs))
        .route("/api/log/exception/page", get(query_exception_page))
        .route("/api/log/exception/detail", post(get_exception_detail))
        .route("/api/log/dead-letter/page", get(query_dead_letter_page))
        .route("/api/log/dead-letter/replay", post(replay_dead_letters))
        .route("/api/log/dead-letter/:id/replay", post(replay_dead_letter_by_id))
        .route("/api/log/dead-letter/:id", delete(delete_dead_letter))
        .route("/api/internal/log/ingest", post(ingest_internal_logs))
        .with_state(state)
}

async fn ingest_internal_logs(
    State(state): State<Arc<LogHttpState>>,
    headers: HeaderMap,
    Json(req): Json<IngestRequest>,
) -> Result<Json<ApiResponse<usize>>, GatewayError> {
    verify_internal_token(&headers, &state.internal_auth)?;
    let mut accepted = 0usize;
    for ev in req.events {
        if state.sender.try_send(ev) {
            accepted += 1;
        }
    }
    Ok(Json(ApiResponse::ok(accepted)))
}

fn map_access_row(r: &sqlx::mysql::MySqlRow) -> serde_json::Value {
    serde_json::json!({
        "id": r.try_get::<i64, _>("id").unwrap_or_default(),
        "messageId": r.try_get::<Option<String>, _>("message_id").ok().flatten(),
        "userId": r.try_get::<Option<i64>, _>("user_id").ok().flatten(),
        "username": r.try_get::<Option<String>, _>("username").ok().flatten(),
        "accessUri": r.try_get::<String, _>("access_uri").unwrap_or_default(),
        "httpMethod": r.try_get::<Option<String>, _>("http_method").ok().flatten(),
        "requiredPerm": r.try_get::<Option<String>, _>("required_perm").ok().flatten(),
        "ip": r.try_get::<Option<String>, _>("ip").ok().flatten(),
        "userAgent": r.try_get::<Option<String>, _>("user_agent").ok().flatten(),
        "statusCode": r.try_get::<Option<i32>, _>("status_code").ok().flatten(),
        "executionTime": r.try_get::<Option<i64>, _>("execution_time").ok().flatten(),
        "success": r.try_get::<Option<i8>, _>("success").ok().flatten().map(|v| v == 1),
        "logType": r.try_get::<Option<String>, _>("log_type").ok().flatten(),
        "serviceName": r.try_get::<Option<String>, _>("service_name").ok().flatten(),
        "requestId": r.try_get::<Option<String>, _>("request_id").ok().flatten(),
        "queryString": r.try_get::<Option<String>, _>("query_string").ok().flatten(),
        "errorMessage": r.try_get::<Option<String>, _>("error_message").ok().flatten(),
        "createTime": r.try_get::<NaiveDateTime, _>("create_time").ok().map(|dt| dt.format("%Y-%m-%d %H:%M:%S").to_string()),
    })
}

async fn query_access_page(
    State(state): State<Arc<LogHttpState>>,
    Query(q): Query<PageParams>,
) -> Result<Json<ApiResponse<PageResult<serde_json::Value>>>, GatewayError> {
    let bounds = gateway_kernel::PageBounds::from_i64(q.page_num, q.page_size, 200);
    let (page, size, offset) = (bounds.page, bounds.size, bounds.offset);
    let kw = gateway_kernel::sql_like_contains(q.username.as_deref());

    let total: i64 = sqlx::query_scalar(
        "SELECT COUNT(*) FROM access_audit_log \
         WHERE (? IS NULL OR username LIKE ? ESCAPE '\\\\') \
           AND (? IS NULL OR log_type = ?)",
    )
    .bind(kw.as_deref())
    .bind(kw.as_deref())
    .bind(q.log_type.as_deref())
    .bind(q.log_type.as_deref())
    .fetch_one(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("count query failed: {}", e)))?;

    let rows = sqlx::query(
        "SELECT id, message_id, user_id, username, access_uri, http_method, required_perm, ip, \
                user_agent, status_code, execution_time, success, log_type, service_name, request_id, \
                query_string, error_message, create_time \
         FROM access_audit_log \
         WHERE (? IS NULL OR username LIKE ? ESCAPE '\\\\') \
           AND (? IS NULL OR log_type = ?) \
         ORDER BY create_time DESC, id DESC LIMIT ? OFFSET ?",
    )
    .bind(kw.as_deref())
    .bind(kw.as_deref())
    .bind(q.log_type.as_deref())
    .bind(q.log_type.as_deref())
    .bind(size)
    .bind(offset)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query access log failed: {}", e)))?;

    let records = rows.iter().map(map_access_row).collect();
    Ok(Json(ApiResponse::ok(PageResult::of(records, total, page, size))))
}

async fn get_access_detail(
    State(state): State<Arc<LogHttpState>>,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let row = sqlx::query(
        "SELECT id, message_id, user_id, username, access_uri, http_method, required_perm, ip, \
                user_agent, status_code, execution_time, success, log_type, service_name, request_id, \
                query_string, error_message, create_time \
         FROM access_audit_log WHERE id = ? LIMIT 1",
    )
    .bind(so.id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("get access detail failed: {}", e)))?;

    let r = row.ok_or_else(|| GatewayError::NotFound("访问审计日志不存在".to_string()))?;
    Ok(Json(ApiResponse::ok(map_access_row(&r))))
}

fn map_operation_row(r: &sqlx::mysql::MySqlRow) -> serde_json::Value {
    serde_json::json!({
        "id": r.try_get::<i64, _>("id").unwrap_or_default().to_string(),
        "messageId": r.try_get::<Option<String>, _>("message_id").ok().flatten(),
        "module": r.try_get::<String, _>("module").unwrap_or_default(),
        "operation": r.try_get::<String, _>("operation").unwrap_or_default(),
        "description": r.try_get::<Option<String>, _>("description").ok().flatten(),
        "httpMethod": r.try_get::<Option<String>, _>("http_method").ok().flatten(),
        "requestUri": r.try_get::<Option<String>, _>("request_uri").ok().flatten(),
        "requestParams": r.try_get::<Option<String>, _>("request_params").ok().flatten(),
        "executionTime": r.try_get::<Option<i64>, _>("execution_time").ok().flatten(),
        "status": r.try_get::<Option<i8>, _>("status").ok().flatten(),
        "errorMsg": r.try_get::<Option<String>, _>("error_msg").ok().flatten(),
        "operatorId": r.try_get::<Option<i64>, _>("operator_id").ok().flatten().map(|v| v.to_string()),
        "operatorName": r.try_get::<Option<String>, _>("operator_name").ok().flatten(),
        "ip": r.try_get::<Option<String>, _>("ip").ok().flatten(),
        "requestId": r.try_get::<Option<String>, _>("request_id").ok().flatten(),
        "isAudit": r.try_get::<i8, _>("is_audit").unwrap_or(0),
        "riskLevel": r.try_get::<String, _>("risk_level").unwrap_or_else(|_| "LOW".to_string()),
        "resourceType": r.try_get::<Option<String>, _>("resource_type").ok().flatten(),
        "resourceId": r.try_get::<Option<String>, _>("resource_id").ok().flatten(),
        "beforeValue": r.try_get::<Option<String>, _>("before_value").ok().flatten(),
        "afterValue": r.try_get::<Option<String>, _>("after_value").ok().flatten(),
        "traceId": r.try_get::<Option<String>, _>("trace_id").ok().flatten(),
        "createTime": r.try_get::<NaiveDateTime, _>("create_time").ok().map(|dt| dt.format("%Y-%m-%d %H:%M:%S").to_string()),
    })
}

async fn query_operation_page(
    State(state): State<Arc<LogHttpState>>,
    Query(q): Query<PageParams>,
) -> Result<Json<ApiResponse<PageResult<serde_json::Value>>>, GatewayError> {
    let bounds = gateway_kernel::PageBounds::from_i64(q.page_num, q.page_size, 200);
    let (page, size, offset) = (bounds.page, bounds.size, bounds.offset);
    let op_name = gateway_kernel::sql_like_contains(
        q.operator_name.as_deref().or(q.username.as_deref()),
    );
    let kw = gateway_kernel::sql_like_contains(q.keyword.as_deref());

    let total: i64 = sqlx::query_scalar(
        "SELECT COUNT(*) FROM user_operation_log \
         WHERE (? IS NULL OR operator_name LIKE ? ESCAPE '\\\\') \
           AND (? IS NULL OR module = ?) \
           AND (? IS NULL OR status = ?) \
           AND (? IS NULL OR is_audit = ?) \
           AND (? IS NULL OR operation LIKE ? ESCAPE '\\\\' OR description LIKE ? ESCAPE '\\\\' OR request_uri LIKE ? ESCAPE '\\\\') \
           AND (? IS NULL OR create_time >= ?) \
           AND (? IS NULL OR create_time <= ?)",
    )
    .bind(op_name.as_deref())
    .bind(op_name.as_deref())
    .bind(q.module.as_deref())
    .bind(q.module.as_deref())
    .bind(q.status)
    .bind(q.status)
    .bind(q.is_audit)
    .bind(q.is_audit)
    .bind(kw.as_deref())
    .bind(kw.as_deref())
    .bind(kw.as_deref())
    .bind(kw.as_deref())
    .bind(q.start_time.as_deref())
    .bind(q.start_time.as_deref())
    .bind(q.end_time.as_deref())
    .bind(q.end_time.as_deref())
    .fetch_one(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("count query failed: {}", e)))?;

    let rows = sqlx::query(
        "SELECT id, message_id, module, operation, description, http_method, request_uri, request_params, \
                execution_time, status, error_msg, operator_id, operator_name, ip, request_id, \
                is_audit, risk_level, resource_type, resource_id, before_value, after_value, trace_id, create_time \
         FROM user_operation_log \
         WHERE (? IS NULL OR operator_name LIKE ? ESCAPE '\\\\') \
           AND (? IS NULL OR module = ?) \
           AND (? IS NULL OR status = ?) \
           AND (? IS NULL OR is_audit = ?) \
           AND (? IS NULL OR operation LIKE ? ESCAPE '\\\\' OR description LIKE ? ESCAPE '\\\\' OR request_uri LIKE ? ESCAPE '\\\\') \
           AND (? IS NULL OR create_time >= ?) \
           AND (? IS NULL OR create_time <= ?) \
         ORDER BY create_time DESC, id DESC LIMIT ? OFFSET ?",
    )
    .bind(op_name.as_deref())
    .bind(op_name.as_deref())
    .bind(q.module.as_deref())
    .bind(q.module.as_deref())
    .bind(q.status)
    .bind(q.status)
    .bind(q.is_audit)
    .bind(q.is_audit)
    .bind(kw.as_deref())
    .bind(kw.as_deref())
    .bind(kw.as_deref())
    .bind(kw.as_deref())
    .bind(q.start_time.as_deref())
    .bind(q.start_time.as_deref())
    .bind(q.end_time.as_deref())
    .bind(q.end_time.as_deref())
    .bind(size)
    .bind(offset)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query operation log failed: {}", e)))?;

    let records = rows.iter().map(map_operation_row).collect();
    Ok(Json(ApiResponse::ok(PageResult::of(records, total, page, size))))
}

async fn get_operation_detail(
    State(state): State<Arc<LogHttpState>>,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let row = sqlx::query(
        "SELECT id, message_id, module, operation, description, http_method, request_uri, request_params, \
                execution_time, status, error_msg, operator_id, operator_name, ip, request_id, \
                is_audit, risk_level, resource_type, resource_id, before_value, after_value, trace_id, create_time \
         FROM user_operation_log WHERE id = ? LIMIT 1",
    )
    .bind(so.id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("get operation detail failed: {}", e)))?;

    let r = row.ok_or_else(|| GatewayError::NotFound("操作日志不存在".to_string()))?;
    Ok(Json(ApiResponse::ok(map_operation_row(&r))))
}

async fn export_operation_logs(
    State(state): State<Arc<LogHttpState>>,
    Query(q): Query<PageParams>,
) -> Result<Response, GatewayError> {
    let op_name = gateway_kernel::sql_like_contains(
        q.operator_name.as_deref().or(q.username.as_deref()),
    );

    let rows = sqlx::query(
        "SELECT id, module, operation, description, http_method, request_uri, execution_time, \
                status, operator_name, ip, risk_level, create_time \
         FROM user_operation_log \
         WHERE (? IS NULL OR operator_name LIKE ? ESCAPE '\\\\') \
           AND (? IS NULL OR module = ?) \
         ORDER BY create_time DESC, id DESC LIMIT 10000",
    )
    .bind(op_name.as_deref())
    .bind(op_name.as_deref())
    .bind(q.module.as_deref())
    .bind(q.module.as_deref())
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("export operation log failed: {}", e)))?;

    let export_rows: Vec<[String; 12]> = rows
        .iter()
        .map(|r| {
            let st = r.try_get::<Option<i8>, _>("status").ok().flatten().unwrap_or(1);
            let ts = r
                .try_get::<NaiveDateTime, _>("create_time")
                .ok()
                .map(|dt| dt.format("%Y-%m-%d %H:%M:%S").to_string())
                .unwrap_or_default();
            [
                r.try_get::<i64, _>("id").unwrap_or_default().to_string(),
                r.try_get::<String, _>("module").unwrap_or_default(),
                r.try_get::<String, _>("operation").unwrap_or_default(),
                r.try_get::<Option<String>, _>("description").ok().flatten().unwrap_or_default(),
                r.try_get::<Option<String>, _>("http_method").ok().flatten().unwrap_or_default(),
                r.try_get::<Option<String>, _>("request_uri").ok().flatten().unwrap_or_default(),
                r.try_get::<Option<i64>, _>("execution_time").ok().flatten().unwrap_or(0).to_string(),
                if st == 1 { "成功".to_string() } else { "失败".to_string() },
                r.try_get::<Option<String>, _>("operator_name").ok().flatten().unwrap_or_default(),
                r.try_get::<Option<String>, _>("ip").ok().flatten().unwrap_or_default(),
                r.try_get::<String, _>("risk_level").unwrap_or_default(),
                ts,
            ]
        })
        .collect();

    // 在独立阻塞线程池生成 Excel，避免阻塞 Tokio 异步工作线程
    let bytes = tokio::task::spawn_blocking(move || -> Result<Vec<u8>, String> {
        let mut wb = Workbook::new();
        let ws = wb.add_worksheet();
        let headers = [
            "ID", "模块", "操作", "描述", "方法", "路径",
            "耗时(ms)", "状态", "操作人", "IP", "风险等级", "时间",
        ];
        for (col, h) in headers.iter().enumerate() {
            let _ = ws.write_string(0, col as u16, *h);
        }
        for (idx, cols) in export_rows.iter().enumerate() {
            let row_num = (idx + 1) as u32;
            for (c, val) in cols.iter().enumerate() {
                let safe_val = sanitize_excel_cell(val);
                let _ = ws.write_string(row_num, c as u16, &safe_val);
            }
        }
        wb.save_to_buffer().map_err(|e| e.to_string())
    })
    .await
    .map_err(|e| GatewayError::Internal(format!("excel task join failed: {}", e)))?
    .map_err(|e| GatewayError::Internal(format!("excel build failed: {}", e)))?;

    Response::builder()
        .status(StatusCode::OK)
        .header(
            header::CONTENT_TYPE,
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        )
        .header(
            header::CONTENT_DISPOSITION,
            "attachment; filename=\"operation-logs.xlsx\"",
        )
        .body(Body::from(bytes))
        .map_err(|e| GatewayError::Internal(format!("response build failed: {}", e)))
}

fn map_exception_row(r: &sqlx::mysql::MySqlRow) -> serde_json::Value {
    serde_json::json!({
        "id": r.try_get::<i64, _>("id").unwrap_or_default().to_string(),
        "messageId": r.try_get::<Option<String>, _>("message_id").ok().flatten(),
        "module": r.try_get::<Option<String>, _>("module").ok().flatten(),
        "operation": r.try_get::<Option<String>, _>("operation").ok().flatten(),
        "description": r.try_get::<Option<String>, _>("description").ok().flatten(),
        "httpMethod": r.try_get::<Option<String>, _>("http_method").ok().flatten(),
        "requestUri": r.try_get::<Option<String>, _>("request_uri").ok().flatten(),
        "requestParams": r.try_get::<Option<String>, _>("request_params").ok().flatten(),
        "exceptionType": r.try_get::<Option<String>, _>("exception_type").ok().flatten(),
        "exceptionMessage": r.try_get::<Option<String>, _>("exception_message").ok().flatten(),
        "stackTrace": r.try_get::<Option<String>, _>("stack_trace").ok().flatten(),
        "operatorId": r.try_get::<Option<i64>, _>("operator_id").ok().flatten().map(|v| v.to_string()),
        "operatorName": r.try_get::<Option<String>, _>("operator_name").ok().flatten(),
        "ip": r.try_get::<Option<String>, _>("ip").ok().flatten(),
        "requestId": r.try_get::<Option<String>, _>("request_id").ok().flatten(),
        "createTime": r.try_get::<NaiveDateTime, _>("create_time").ok().map(|dt| dt.format("%Y-%m-%d %H:%M:%S").to_string()),
    })
}

async fn query_exception_page(
    State(state): State<Arc<LogHttpState>>,
    Query(q): Query<PageParams>,
) -> Result<Json<ApiResponse<PageResult<serde_json::Value>>>, GatewayError> {
    let bounds = gateway_kernel::PageBounds::from_i64(q.page_num, q.page_size, 200);
    let (page, size, offset) = (bounds.page, bounds.size, bounds.offset);
    let op_name = gateway_kernel::sql_like_contains(
        q.operator_name.as_deref().or(q.username.as_deref()),
    );
    let kw = gateway_kernel::sql_like_contains(q.keyword.as_deref());
    let ex_type = gateway_kernel::sql_like_contains(q.exception_type.as_deref());

    let total: i64 = sqlx::query_scalar(
        "SELECT COUNT(*) FROM operation_exception_log \
         WHERE (? IS NULL OR operator_name LIKE ? ESCAPE '\\\\') \
           AND (? IS NULL OR module = ?) \
           AND (? IS NULL OR exception_type LIKE ? ESCAPE '\\\\') \
           AND (? IS NULL OR exception_type LIKE ? ESCAPE '\\\\' OR exception_message LIKE ? ESCAPE '\\\\' OR request_uri LIKE ? ESCAPE '\\\\') \
           AND (? IS NULL OR create_time >= ?) \
           AND (? IS NULL OR create_time <= ?)",
    )
    .bind(op_name.as_deref())
    .bind(op_name.as_deref())
    .bind(q.module.as_deref())
    .bind(q.module.as_deref())
    .bind(ex_type.as_deref())
    .bind(ex_type.as_deref())
    .bind(kw.as_deref())
    .bind(kw.as_deref())
    .bind(kw.as_deref())
    .bind(kw.as_deref())
    .bind(q.start_time.as_deref())
    .bind(q.start_time.as_deref())
    .bind(q.end_time.as_deref())
    .bind(q.end_time.as_deref())
    .fetch_one(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("count query failed: {}", e)))?;

    let rows = sqlx::query(
        "SELECT id, message_id, module, operation, description, http_method, request_uri, request_params, \
                exception_type, exception_message, stack_trace, operator_id, operator_name, ip, request_id, create_time \
         FROM operation_exception_log \
         WHERE (? IS NULL OR operator_name LIKE ? ESCAPE '\\\\') \
           AND (? IS NULL OR module = ?) \
           AND (? IS NULL OR exception_type LIKE ? ESCAPE '\\\\') \
           AND (? IS NULL OR exception_type LIKE ? ESCAPE '\\\\' OR exception_message LIKE ? ESCAPE '\\\\' OR request_uri LIKE ? ESCAPE '\\\\') \
           AND (? IS NULL OR create_time >= ?) \
           AND (? IS NULL OR create_time <= ?) \
         ORDER BY create_time DESC, id DESC LIMIT ? OFFSET ?",
    )
    .bind(op_name.as_deref())
    .bind(op_name.as_deref())
    .bind(q.module.as_deref())
    .bind(q.module.as_deref())
    .bind(ex_type.as_deref())
    .bind(ex_type.as_deref())
    .bind(kw.as_deref())
    .bind(kw.as_deref())
    .bind(kw.as_deref())
    .bind(kw.as_deref())
    .bind(q.start_time.as_deref())
    .bind(q.start_time.as_deref())
    .bind(q.end_time.as_deref())
    .bind(q.end_time.as_deref())
    .bind(size)
    .bind(offset)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query exception log failed: {}", e)))?;

    let records = rows.iter().map(map_exception_row).collect();
    Ok(Json(ApiResponse::ok(PageResult::of(records, total, page, size))))
}

async fn get_exception_detail(
    State(state): State<Arc<LogHttpState>>,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let row = sqlx::query(
        "SELECT id, message_id, module, operation, description, http_method, request_uri, request_params, \
                exception_type, exception_message, stack_trace, operator_id, operator_name, ip, request_id, create_time \
         FROM operation_exception_log WHERE id = ? LIMIT 1",
    )
    .bind(so.id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("get exception detail failed: {}", e)))?;

    let r = row.ok_or_else(|| GatewayError::NotFound("异常日志不存在".to_string()))?;
    Ok(Json(ApiResponse::ok(map_exception_row(&r))))
}

async fn query_dead_letter_page(
    State(state): State<Arc<LogHttpState>>,
    Query(q): Query<PageParams>,
) -> Result<Json<ApiResponse<PageResult<serde_json::Value>>>, GatewayError> {
    let page = q.page_num.max(1);
    let size = q.page_size.clamp(1, 200);
    let offset = (page - 1) * size;

    let total: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM log_dead_letter")
        .fetch_one(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("count dead letter failed: {}", e)))?;

    let rows = sqlx::query(
        "SELECT id, topic, consumer_group, message_body, fail_reason, create_time, replay_time, replay_result \
         FROM log_dead_letter ORDER BY create_time DESC, id DESC LIMIT ? OFFSET ?",
    )
    .bind(size)
    .bind(offset)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query dead letter failed: {}", e)))?;

    let records = rows
        .iter()
        .map(|r| {
            serde_json::json!({
                "id": r.try_get::<i64, _>("id").unwrap_or_default(),
                "topic": r.try_get::<String, _>("topic").unwrap_or_default(),
                "consumerGroup": r.try_get::<Option<String>, _>("consumer_group").ok().flatten(),
                "messageBody": r.try_get::<Option<String>, _>("message_body").ok().flatten(),
                "failReason": r.try_get::<Option<String>, _>("fail_reason").ok().flatten(),
                "createTime": r.try_get::<NaiveDateTime, _>("create_time").ok().map(|dt| dt.format("%Y-%m-%d %H:%M:%S").to_string()),
                "replayTime": r.try_get::<Option<NaiveDateTime>, _>("replay_time").ok().flatten().map(|dt| dt.format("%Y-%m-%d %H:%M:%S").to_string()),
                "replayResult": r.try_get::<Option<String>, _>("replay_result").ok().flatten(),
            })
        })
        .collect();

    Ok(Json(ApiResponse::ok(PageResult::of(records, total, page, size))))
}

const ALLOWED_DLQ_CONSUMER_GROUPS: [&str; 4] = [
    "gid-admin-gateway",
    "gid-admin-log",
    "gid-ontology",
    "gid-kb",
];

fn sanitize_excel_cell(val: &str) -> String {
    if val.starts_with(['=', '+', '-', '@', '\t', '\r']) {
        format!("'{}", val)
    } else {
        val.to_string()
    }
}

fn require_log_admin(caller: &VerifiedCaller) -> Result<(), GatewayError> {
    if caller.user_id == "1" {
        return Ok(());
    }
    let allowed = caller.roles.iter().any(|r| {
        let up = r.trim().to_ascii_uppercase();
        up == "ROLE_ADMIN"
            || up == "ADMIN"
            || up == "SUPER_ADMIN"
            || up == "ROLE_SUPER_ADMIN"
            || up.contains("LOG")
            || up.contains("AUDIT")
    });
    if !allowed {
        return Err(GatewayError::Forbidden("无权操作日志死信队列".to_string()));
    }
    Ok(())
}

fn validate_consumer_group(group: Option<&str>) -> Result<Option<&str>, GatewayError> {
    let Some(g) = group.map(str::trim).filter(|s| !s.is_empty()) else {
        return Ok(None);
    };
    if !ALLOWED_DLQ_CONSUMER_GROUPS.contains(&g) {
        return Err(GatewayError::BadRequest(format!(
            "非法的消费组: {}",
            g
        )));
    }
    Ok(Some(g))
}

async fn replay_dead_letters(
    State(state): State<Arc<LogHttpState>>,
    headers: HeaderMap,
    body: Option<Json<DeadLetterReplayRequest>>,
) -> Result<Json<ApiResponse<DeadLetterReplayResult>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    require_log_admin(&caller)?;

    let req = body.map(|b| b.0).unwrap_or(DeadLetterReplayRequest {
        id: None,
        ids: None,
        topic: None,
        consumer_group: None,
        limit: Some(50),
    });
    let valid_group = validate_consumer_group(req.consumer_group.as_deref())?;

    let mut target_ids: Vec<i64> = Vec::new();
    if let Some(id) = req.id {
        target_ids.push(id);
    }
    if let Some(ids) = req.ids {
        target_ids.extend(ids);
    }

    let rows = if !target_ids.is_empty() {
        let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
            "SELECT id, topic, message_body FROM log_dead_letter WHERE id IN (",
        );
        let mut sep = qb.separated(", ");
        for id in &target_ids {
            sep.push_bind(*id);
        }
        sep.push_unseparated(")");
        qb.build()
            .fetch_all(&state.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("fetch dead letters failed: {}", e)))?
    } else {
        let lim = req.limit.unwrap_or(50).clamp(1, 500);
        sqlx::query(
            "SELECT id, topic, message_body FROM log_dead_letter \
             WHERE replay_time IS NULL \
               AND (? IS NULL OR topic = ?) \
               AND (? IS NULL OR consumer_group = ?) \
             ORDER BY create_time ASC LIMIT ?",
        )
        .bind(req.topic.as_deref())
        .bind(req.topic.as_deref())
        .bind(valid_group)
        .bind(valid_group)
        .bind(lim)
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("fetch dead letters failed: {}", e)))?
    };

    let total = rows.len();
    let mut replayed = 0usize;
    let mut failed = 0usize;

    for r in rows {
        let id: i64 = r.try_get("id").unwrap_or_default();
        let topic: String = r.try_get("topic").unwrap_or_default();
        let payload: String = r.try_get::<Option<String>, _>("message_body").ok().flatten().unwrap_or_default();

        let ok = dispatch_dead_letter_payload(&state.sender, &topic, &payload);
        let result_str = if ok {
            replayed += 1;
            "REPLAYED"
        } else {
            failed += 1;
            "FAILED"
        };
        let _ = sqlx::query(
            "UPDATE log_dead_letter SET replay_time = NOW(), replay_result = ? WHERE id = ?",
        )
        .bind(result_str)
        .bind(id)
        .execute(&state.db)
        .await;
    }

    Ok(Json(ApiResponse::ok(DeadLetterReplayResult {
        total,
        replayed,
        failed,
    })))
}

async fn replay_dead_letter_by_id(
    State(state): State<Arc<LogHttpState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
) -> Result<Json<ApiResponse<bool>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    require_log_admin(&caller)?;
    let row = sqlx::query("SELECT topic, message_body FROM log_dead_letter WHERE id = ?")
        .bind(id)
        .fetch_optional(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("fetch dead letter failed: {}", e)))?;

    let Some(r) = row else {
        return Err(GatewayError::NotFound("死信记录不存在".to_string()));
    };
    let topic: String = r.try_get("topic").unwrap_or_default();
    let payload: String = r.try_get::<Option<String>, _>("message_body").ok().flatten().unwrap_or_default();
    let replayed = dispatch_dead_letter_payload(&state.sender, &topic, &payload);

    let _ = sqlx::query(
        "UPDATE log_dead_letter SET replay_time = NOW(), replay_result = ? WHERE id = ?",
    )
    .bind(if replayed { "REPLAYED" } else { "FAILED" })
    .bind(id)
    .execute(&state.db)
    .await;

    Ok(Json(ApiResponse::ok(replayed)))
}

fn dispatch_dead_letter_payload(sender: &LogSender, topic: &str, payload: &str) -> bool {
    match topic {
        "access-audit-log" => serde_json::from_str::<AccessAuditRecord>(payload)
            .ok()
            .map(|rec| sender.try_send_access(rec))
            .unwrap_or(false),
        "user-operation-log" => serde_json::from_str::<UserOperationRecord>(payload)
            .ok()
            .map(|rec| sender.try_send_operation(rec))
            .unwrap_or(false),
        "operation-exception-log" => serde_json::from_str::<OperationExceptionRecord>(payload)
            .ok()
            .map(|rec| sender.try_send_exception(rec))
            .unwrap_or(false),
        _ => false,
    }
}

async fn delete_dead_letter(
    State(state): State<Arc<LogHttpState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    require_log_admin(&caller)?;
    sqlx::query("DELETE FROM log_dead_letter WHERE id = ?")
        .bind(id)
        .execute(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete dead letter failed: {}", e)))?;
    Ok(Json(ApiResponse::ok(())))
}

pub fn new_message_id() -> String {
    Uuid::new_v4().to_string()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn new_message_id_is_unique_uuid() {
        let a = new_message_id();
        let b = new_message_id();
        assert_ne!(a, b);
        assert_eq!(a.len(), 36);
    }

    #[test]
    fn dispatch_dead_letter_routes_valid_payloads_to_channel() {
        let (tx, mut rx) = mpsc::channel::<LogEvent>(8);
        let sender = LogSender { tx };

        let op = UserOperationRecord {
            message_id: new_message_id(),
            module: "用户管理".to_string(),
            operation: "add".to_string(),
            description: Some("新增用户".to_string()),
            http_method: Some("POST".to_string()),
            request_uri: Some("/api/admin/user".to_string()),
            request_params: None,
            execution_time: 12,
            status: true,
            error_msg: None,
            operator_id: Some(1),
            operator_name: Some("admin".to_string()),
            ip: Some("127.0.0.1".to_string()),
            request_id: None,
            is_audit: true,
            risk_level: "MEDIUM".to_string(),
            resource_type: Some("SYS_USER".to_string()),
            resource_id: Some("100".to_string()),
            before_value: None,
            after_value: None,
            trace_id: None,
            create_time: Utc::now(),
        };
        let body = serde_json::to_string(&op).unwrap();
        assert!(dispatch_dead_letter_payload(&sender, "user-operation-log", &body));
        assert!(matches!(rx.try_recv(), Ok(LogEvent::Operation(_))));
        assert!(!dispatch_dead_letter_payload(&sender, "unknown-topic", &body));
    }

    #[test]
    fn excel_formula_injection_and_utf8_truncation() {
        assert_eq!(sanitize_excel_cell("=CMD()"), "'=CMD()");
        assert_eq!(sanitize_excel_cell("+1+1"), "'+1+1");
        assert_eq!(sanitize_excel_cell("-1"), "'-1");
        assert_eq!(sanitize_excel_cell("@SUM(A1)"), "'@SUM(A1)");
        assert_eq!(sanitize_excel_cell("\tfoo"), "'\tfoo");
        assert_eq!(sanitize_excel_cell("\rbar"), "'\rbar");
        assert_eq!(sanitize_excel_cell("normal"), "normal");

        let s = "你好世界abc";
        assert_eq!(truncate_utf8_bytes(s, 7), "你好");
        assert!(validate_consumer_group(Some("gid-admin-log")).is_ok());
        assert!(validate_consumer_group(Some("bad-group")).is_err());
    }
}
