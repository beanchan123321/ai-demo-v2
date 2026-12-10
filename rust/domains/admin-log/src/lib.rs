use admin_infra::{verify_internal_token, InternalAuthConfig, RedisHelper};
use axum::extract::{Path, Query, State};
use axum::http::HeaderMap;
use axum::routing::{delete, get, post};
use axum::{Json, Router};
use chrono::{DateTime, Duration as ChronoDuration, Utc};
use gateway_kernel::{ApiResponse, GatewayError};
use serde::{Deserialize, Serialize};
use sqlx::{PgPool, Row};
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

/// Access audit log record aligned with `ai-gateway` `GatewayAuditEvent` & `sys_access_audit_log`.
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

/// User operation log record (`sys_user_operation_log`).
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UserOperationRecord {
    pub message_id: String,
    pub user_id: Option<String>,
    pub username: Option<String>,
    pub module: String,
    pub operation: String,
    pub method: Option<String>,
    pub request_uri: Option<String>,
    pub request_params: Option<String>,
    pub ip: Option<String>,
    pub execution_time: u64,
    pub success: bool,
    pub error_message: Option<String>,
    #[serde(default = "Utc::now")]
    pub create_time: DateTime<Utc>,
}

/// Operation exception log record (`sys_operation_exception_log`).
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct OperationExceptionRecord {
    pub message_id: String,
    pub user_id: Option<String>,
    pub username: Option<String>,
    pub service_name: Option<String>,
    pub request_uri: Option<String>,
    pub http_method: Option<String>,
    pub exception_type: String,
    pub exception_message: Option<String>,
    pub stack_trace: Option<String>,
    pub ip: Option<String>,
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
    pg: PgPool,
    redis: RedisHelper,
) -> LogPipelineHandle {
    let (tx, mut rx) = mpsc::channel::<LogEvent>(cfg.channel_capacity.max(1024));
    let (shutdown_tx, mut shutdown_rx) = oneshot::channel::<()>();

    let batch_limit = cfg.batch_size.max(1);
    let flush_dur = Duration::from_millis(cfg.flush_interval_ms.max(50));
    let writer_pg = pg.clone();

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
                                flush_access_with_dlq(&writer_pg, &mut access_buf).await;
                            }
                        }
                        Some(LogEvent::Operation(r)) => {
                            op_buf.push(r);
                            if op_buf.len() >= batch_limit {
                                flush_operation_with_dlq(&writer_pg, &mut op_buf).await;
                            }
                        }
                        Some(LogEvent::Exception(r)) => {
                            exc_buf.push(r);
                            if exc_buf.len() >= batch_limit {
                                flush_exception_with_dlq(&writer_pg, &mut exc_buf).await;
                            }
                        }
                        None => {
                            drain_all(&writer_pg, &mut access_buf, &mut op_buf, &mut exc_buf).await;
                            break;
                        }
                    }
                }
                _ = ticker.tick() => {
                    drain_all(&writer_pg, &mut access_buf, &mut op_buf, &mut exc_buf).await;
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
                            flush_access_with_dlq(&writer_pg, &mut access_buf).await;
                        }
                        if op_buf.len() >= batch_limit {
                            flush_operation_with_dlq(&writer_pg, &mut op_buf).await;
                        }
                        if exc_buf.len() >= batch_limit {
                            flush_exception_with_dlq(&writer_pg, &mut exc_buf).await;
                        }
                    }
                    drain_all(&writer_pg, &mut access_buf, &mut op_buf, &mut exc_buf).await;
                    info!("admin-log batch writer drained and exited cleanly");
                    break;
                }
            }
        }
    });

    let retention_pg = pg;
    let retention_days = cfg.retention_days.max(1);
    let retention_handle = tokio::spawn(async move {
        let mut ticker = tokio::time::interval(Duration::from_secs(3600));
        loop {
            ticker.tick().await;
            if let Ok(true) = redis
                .try_lock("lock:admin-log:retention", "admin-core", 3500)
                .await
            {
                let cutoff = Utc::now() - ChronoDuration::days(retention_days);
                let _ = sqlx::query("DELETE FROM sys_access_audit_log WHERE create_time < $1")
                    .bind(cutoff)
                    .execute(&retention_pg)
                    .await;
                let _ = sqlx::query("DELETE FROM sys_user_operation_log WHERE create_time < $1")
                    .bind(cutoff)
                    .execute(&retention_pg)
                    .await;
                let _ = sqlx::query("DELETE FROM sys_operation_exception_log WHERE create_time < $1")
                    .bind(cutoff)
                    .execute(&retention_pg)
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
    pg: &PgPool,
    access_buf: &mut Vec<AccessAuditRecord>,
    op_buf: &mut Vec<UserOperationRecord>,
    exc_buf: &mut Vec<OperationExceptionRecord>,
) {
    if !access_buf.is_empty() {
        flush_access_with_dlq(pg, access_buf).await;
    }
    if !op_buf.is_empty() {
        flush_operation_with_dlq(pg, op_buf).await;
    }
    if !exc_buf.is_empty() {
        flush_exception_with_dlq(pg, exc_buf).await;
    }
}

async fn flush_access_with_dlq(pg: &PgPool, buf: &mut Vec<AccessAuditRecord>) {
    let items = std::mem::take(buf);
    for attempt in 0..MAX_WRITE_RETRIES {
        if insert_access_batch(pg, &items).await.is_ok() {
            return;
        }
        tokio::time::sleep(Duration::from_millis(100 * (attempt as u64 + 1))).await;
    }
    error!(count = items.len(), "batch insert sys_access_audit_log failed, routing to dead letter");
    for item in items {
        if let Ok(payload) = serde_json::to_string(&item) {
            let _ = insert_dead_letter(pg, "access-audit-log", &item.message_id, &payload, "batch insert failed").await;
        }
    }
}

async fn flush_operation_with_dlq(pg: &PgPool, buf: &mut Vec<UserOperationRecord>) {
    let items = std::mem::take(buf);
    for attempt in 0..MAX_WRITE_RETRIES {
        if insert_operation_batch(pg, &items).await.is_ok() {
            return;
        }
        tokio::time::sleep(Duration::from_millis(100 * (attempt as u64 + 1))).await;
    }
    error!(count = items.len(), "batch insert sys_user_operation_log failed, routing to dead letter");
    for item in items {
        if let Ok(payload) = serde_json::to_string(&item) {
            let _ = insert_dead_letter(pg, "user-operation-log", &item.message_id, &payload, "batch insert failed").await;
        }
    }
}

async fn flush_exception_with_dlq(pg: &PgPool, buf: &mut Vec<OperationExceptionRecord>) {
    let items = std::mem::take(buf);
    for attempt in 0..MAX_WRITE_RETRIES {
        if insert_exception_batch(pg, &items).await.is_ok() {
            return;
        }
        tokio::time::sleep(Duration::from_millis(100 * (attempt as u64 + 1))).await;
    }
    error!(count = items.len(), "batch insert sys_operation_exception_log failed, routing to dead letter");
    for item in items {
        if let Ok(payload) = serde_json::to_string(&item) {
            let _ = insert_dead_letter(pg, "operation-exception-log", &item.message_id, &payload, "batch insert failed").await;
        }
    }
}

async fn insert_access_batch(pg: &PgPool, items: &[AccessAuditRecord]) -> Result<(), sqlx::Error> {
    let mut msg_ids = Vec::with_capacity(items.len());
    let mut user_ids = Vec::with_capacity(items.len());
    let mut usernames = Vec::with_capacity(items.len());
    let mut uris = Vec::with_capacity(items.len());
    let mut methods = Vec::with_capacity(items.len());
    let mut perms = Vec::with_capacity(items.len());
    let mut ips = Vec::with_capacity(items.len());
    let mut uas = Vec::with_capacity(items.len());
    let mut statuses = Vec::with_capacity(items.len());
    let mut exec_times = Vec::with_capacity(items.len());
    let mut successes = Vec::with_capacity(items.len());
    let mut log_types = Vec::with_capacity(items.len());
    let mut svc_names = Vec::with_capacity(items.len());
    let mut req_ids = Vec::with_capacity(items.len());
    let mut queries = Vec::with_capacity(items.len());
    let mut errors = Vec::with_capacity(items.len());
    let mut times = Vec::with_capacity(items.len());

    for it in items {
        msg_ids.push(it.message_id.clone());
        user_ids.push(it.user_id.clone());
        usernames.push(it.username.clone());
        uris.push(it.access_uri.clone());
        methods.push(it.http_method.clone());
        perms.push(it.required_perm.clone());
        ips.push(it.ip.clone());
        uas.push(it.user_agent.clone());
        statuses.push(it.status_code as i32);
        exec_times.push(it.execution_time as i64);
        successes.push(if it.success { 1i16 } else { 0i16 });
        log_types.push(it.log_type.clone());
        svc_names.push(it.service_name.clone());
        req_ids.push(it.request_id.clone());
        queries.push(it.query_string.clone());
        errors.push(it.error_message.clone());
        times.push(it.create_time);
    }

    sqlx::query(
        "INSERT INTO sys_access_audit_log \
         (message_id, user_id, username, access_uri, http_method, required_perm, ip, user_agent, \
          status_code, execution_time, success, log_type, service_name, request_id, query_string, \
          error_message, create_time) \
         SELECT * FROM UNNEST(\
           $1::text[], $2::text[], $3::text[], $4::text[], $5::text[], $6::text[], $7::text[], $8::text[], \
           $9::int4[], $10::int8[], $11::int2[], $12::text[], $13::text[], $14::text[], $15::text[], \
           $16::text[], $17::timestamptz[]\
         ) ON CONFLICT (message_id) DO NOTHING",
    )
    .bind(&msg_ids)
    .bind(&user_ids)
    .bind(&usernames)
    .bind(&uris)
    .bind(&methods)
    .bind(&perms)
    .bind(&ips)
    .bind(&uas)
    .bind(&statuses)
    .bind(&exec_times)
    .bind(&successes)
    .bind(&log_types)
    .bind(&svc_names)
    .bind(&req_ids)
    .bind(&queries)
    .bind(&errors)
    .bind(&times)
    .execute(pg)
    .await?;
    Ok(())
}

async fn insert_operation_batch(pg: &PgPool, items: &[UserOperationRecord]) -> Result<(), sqlx::Error> {
    let mut msg_ids = Vec::with_capacity(items.len());
    let mut user_ids = Vec::with_capacity(items.len());
    let mut usernames = Vec::with_capacity(items.len());
    let mut modules = Vec::with_capacity(items.len());
    let mut operations = Vec::with_capacity(items.len());
    let mut methods = Vec::with_capacity(items.len());
    let mut uris = Vec::with_capacity(items.len());
    let mut params = Vec::with_capacity(items.len());
    let mut ips = Vec::with_capacity(items.len());
    let mut exec_times = Vec::with_capacity(items.len());
    let mut successes = Vec::with_capacity(items.len());
    let mut errors = Vec::with_capacity(items.len());
    let mut times = Vec::with_capacity(items.len());

    for it in items {
        msg_ids.push(it.message_id.clone());
        user_ids.push(it.user_id.clone());
        usernames.push(it.username.clone());
        modules.push(it.module.clone());
        operations.push(it.operation.clone());
        methods.push(it.method.clone());
        uris.push(it.request_uri.clone());
        params.push(it.request_params.clone());
        ips.push(it.ip.clone());
        exec_times.push(it.execution_time as i64);
        successes.push(if it.success { 1i16 } else { 0i16 });
        errors.push(it.error_message.clone());
        times.push(it.create_time);
    }

    sqlx::query(
        "INSERT INTO sys_user_operation_log \
         (message_id, user_id, username, module, operation, method, request_uri, request_params, \
          ip, execution_time, success, error_message, create_time) \
         SELECT * FROM UNNEST(\
           $1::text[], $2::text[], $3::text[], $4::text[], $5::text[], $6::text[], $7::text[], $8::text[], \
           $9::text[], $10::int8[], $11::int2[], $12::text[], $13::timestamptz[]\
         ) ON CONFLICT (message_id) DO NOTHING",
    )
    .bind(&msg_ids)
    .bind(&user_ids)
    .bind(&usernames)
    .bind(&modules)
    .bind(&operations)
    .bind(&methods)
    .bind(&uris)
    .bind(&params)
    .bind(&ips)
    .bind(&exec_times)
    .bind(&successes)
    .bind(&errors)
    .bind(&times)
    .execute(pg)
    .await?;
    Ok(())
}

async fn insert_exception_batch(
    pg: &PgPool,
    items: &[OperationExceptionRecord],
) -> Result<(), sqlx::Error> {
    let mut msg_ids = Vec::with_capacity(items.len());
    let mut user_ids = Vec::with_capacity(items.len());
    let mut usernames = Vec::with_capacity(items.len());
    let mut svc_names = Vec::with_capacity(items.len());
    let mut uris = Vec::with_capacity(items.len());
    let mut methods = Vec::with_capacity(items.len());
    let mut exc_types = Vec::with_capacity(items.len());
    let mut exc_msgs = Vec::with_capacity(items.len());
    let mut stacks = Vec::with_capacity(items.len());
    let mut ips = Vec::with_capacity(items.len());
    let mut req_ids = Vec::with_capacity(items.len());
    let mut times = Vec::with_capacity(items.len());

    for it in items {
        msg_ids.push(it.message_id.clone());
        user_ids.push(it.user_id.clone());
        usernames.push(it.username.clone());
        svc_names.push(it.service_name.clone());
        uris.push(it.request_uri.clone());
        methods.push(it.http_method.clone());
        exc_types.push(it.exception_type.clone());
        exc_msgs.push(it.exception_message.clone());
        stacks.push(it.stack_trace.clone());
        ips.push(it.ip.clone());
        req_ids.push(it.request_id.clone());
        times.push(it.create_time);
    }

    sqlx::query(
        "INSERT INTO sys_operation_exception_log \
         (message_id, user_id, username, service_name, request_uri, http_method, exception_type, \
          exception_message, stack_trace, ip, request_id, create_time) \
         SELECT * FROM UNNEST(\
           $1::text[], $2::text[], $3::text[], $4::text[], $5::text[], $6::text[], $7::text[], $8::text[], \
           $9::text[], $10::text[], $11::text[], $12::timestamptz[]\
         ) ON CONFLICT (message_id) DO NOTHING",
    )
    .bind(&msg_ids)
    .bind(&user_ids)
    .bind(&usernames)
    .bind(&svc_names)
    .bind(&uris)
    .bind(&methods)
    .bind(&exc_types)
    .bind(&exc_msgs)
    .bind(&stacks)
    .bind(&ips)
    .bind(&req_ids)
    .bind(&times)
    .execute(pg)
    .await?;
    Ok(())
}

async fn insert_dead_letter(
    pg: &PgPool,
    topic: &str,
    message_id: &str,
    payload: &str,
    error_reason: &str,
) -> Result<(), sqlx::Error> {
    sqlx::query(
        "INSERT INTO sys_log_dead_letter (topic, message_id, payload, error_reason, retry_count, status, create_time) \
         VALUES ($1, $2, $3, $4, 0, 0, $5)",
    )
    .bind(topic)
    .bind(message_id)
    .bind(payload)
    .bind(error_reason)
    .bind(Utc::now())
    .execute(pg)
    .await?;
    Ok(())
}

#[derive(Clone)]
pub struct LogHttpState {
    pub pg: PgPool,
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
    pub username: Option<String>,
    pub log_type: Option<String>,
}

fn default_page() -> i64 {
    1
}
fn default_page_size() -> i64 {
    20
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct PageResult<T: Serialize> {
    pub records: Vec<T>,
    pub total: i64,
    pub page_num: i64,
    pub page_size: i64,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct IngestRequest {
    pub events: Vec<LogEvent>,
}

pub fn log_router(state: Arc<LogHttpState>) -> Router {
    Router::new()
        .route("/api/log/access/page", get(query_access_page))
        .route("/api/log/operation/page", get(query_operation_page))
        .route("/api/log/exception/page", get(query_exception_page))
        .route("/api/log/dead-letter/page", get(query_dead_letter_page))
        .route("/api/log/dead-letter/:id/replay", post(replay_dead_letter))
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

async fn query_access_page(
    State(state): State<Arc<LogHttpState>>,
    Query(q): Query<PageParams>,
) -> Result<Json<ApiResponse<PageResult<serde_json::Value>>>, GatewayError> {
    let page = q.page_num.max(1);
    let size = q.page_size.clamp(1, 200);
    let offset = (page - 1) * size;

    let total: i64 = sqlx::query_scalar(
        "SELECT COUNT(*) FROM sys_access_audit_log \
         WHERE ($1::text IS NULL OR username ILIKE '%' || $1 || '%') \
           AND ($2::text IS NULL OR log_type = $2)",
    )
    .bind(q.username.as_deref())
    .bind(q.log_type.as_deref())
    .fetch_one(&state.pg)
    .await
    .unwrap_or(0);

    let rows = sqlx::query(
        "SELECT id, message_id, user_id, username, access_uri, http_method, required_perm, ip, \
                status_code, execution_time, success, log_type, service_name, request_id, \
                query_string, error_message, create_time \
         FROM sys_access_audit_log \
         WHERE ($1::text IS NULL OR username ILIKE '%' || $1 || '%') \
           AND ($2::text IS NULL OR log_type = $2) \
         ORDER BY create_time DESC LIMIT $3 OFFSET $4",
    )
    .bind(q.username.as_deref())
    .bind(q.log_type.as_deref())
    .bind(size)
    .bind(offset)
    .fetch_all(&state.pg)
    .await
    .map_err(|e| GatewayError::Internal(format!("query access log failed: {}", e)))?;

    let records = rows
        .iter()
        .map(|r| {
            serde_json::json!({
                "id": r.try_get::<i64, _>("id").unwrap_or_default(),
                "messageId": r.try_get::<String, _>("message_id").unwrap_or_default(),
                "userId": r.try_get::<Option<String>, _>("user_id").ok().flatten(),
                "username": r.try_get::<Option<String>, _>("username").ok().flatten(),
                "accessUri": r.try_get::<String, _>("access_uri").unwrap_or_default(),
                "httpMethod": r.try_get::<String, _>("http_method").unwrap_or_default(),
                "requiredPerm": r.try_get::<Option<String>, _>("required_perm").ok().flatten(),
                "ip": r.try_get::<String, _>("ip").unwrap_or_default(),
                "statusCode": r.try_get::<i32, _>("status_code").unwrap_or_default(),
                "executionTime": r.try_get::<i64, _>("execution_time").unwrap_or_default(),
                "success": r.try_get::<i16, _>("success").unwrap_or(0) == 1,
                "logType": r.try_get::<String, _>("log_type").unwrap_or_default(),
                "serviceName": r.try_get::<Option<String>, _>("service_name").ok().flatten(),
                "requestId": r.try_get::<String, _>("request_id").unwrap_or_default(),
                "queryString": r.try_get::<Option<String>, _>("query_string").ok().flatten(),
                "errorMessage": r.try_get::<Option<String>, _>("error_message").ok().flatten(),
                "createTime": r.try_get::<DateTime<Utc>, _>("create_time").ok(),
            })
        })
        .collect();

    Ok(Json(ApiResponse::ok(PageResult {
        records,
        total,
        page_num: page,
        page_size: size,
    })))
}

async fn query_operation_page(
    State(state): State<Arc<LogHttpState>>,
    Query(q): Query<PageParams>,
) -> Result<Json<ApiResponse<PageResult<serde_json::Value>>>, GatewayError> {
    let page = q.page_num.max(1);
    let size = q.page_size.clamp(1, 200);
    let offset = (page - 1) * size;

    let total: i64 = sqlx::query_scalar(
        "SELECT COUNT(*) FROM sys_user_operation_log \
         WHERE ($1::text IS NULL OR username ILIKE '%' || $1 || '%')",
    )
    .bind(q.username.as_deref())
    .fetch_one(&state.pg)
    .await
    .unwrap_or(0);

    let rows = sqlx::query(
        "SELECT id, message_id, user_id, username, module, operation, method, request_uri, \
                ip, execution_time, success, error_message, create_time \
         FROM sys_user_operation_log \
         WHERE ($1::text IS NULL OR username ILIKE '%' || $1 || '%') \
         ORDER BY create_time DESC LIMIT $2 OFFSET $3",
    )
    .bind(q.username.as_deref())
    .bind(size)
    .bind(offset)
    .fetch_all(&state.pg)
    .await
    .map_err(|e| GatewayError::Internal(format!("query operation log failed: {}", e)))?;

    let records = rows
        .iter()
        .map(|r| {
            serde_json::json!({
                "id": r.try_get::<i64, _>("id").unwrap_or_default(),
                "messageId": r.try_get::<String, _>("message_id").unwrap_or_default(),
                "userId": r.try_get::<Option<String>, _>("user_id").ok().flatten(),
                "username": r.try_get::<Option<String>, _>("username").ok().flatten(),
                "module": r.try_get::<String, _>("module").unwrap_or_default(),
                "operation": r.try_get::<String, _>("operation").unwrap_or_default(),
                "method": r.try_get::<Option<String>, _>("method").ok().flatten(),
                "requestUri": r.try_get::<Option<String>, _>("request_uri").ok().flatten(),
                "ip": r.try_get::<Option<String>, _>("ip").ok().flatten(),
                "executionTime": r.try_get::<i64, _>("execution_time").unwrap_or_default(),
                "success": r.try_get::<i16, _>("success").unwrap_or(0) == 1,
                "errorMessage": r.try_get::<Option<String>, _>("error_message").ok().flatten(),
                "createTime": r.try_get::<DateTime<Utc>, _>("create_time").ok(),
            })
        })
        .collect();

    Ok(Json(ApiResponse::ok(PageResult {
        records,
        total,
        page_num: page,
        page_size: size,
    })))
}

async fn query_exception_page(
    State(state): State<Arc<LogHttpState>>,
    Query(q): Query<PageParams>,
) -> Result<Json<ApiResponse<PageResult<serde_json::Value>>>, GatewayError> {
    let page = q.page_num.max(1);
    let size = q.page_size.clamp(1, 200);
    let offset = (page - 1) * size;

    let total: i64 = sqlx::query_scalar(
        "SELECT COUNT(*) FROM sys_operation_exception_log \
         WHERE ($1::text IS NULL OR username ILIKE '%' || $1 || '%')",
    )
    .bind(q.username.as_deref())
    .fetch_one(&state.pg)
    .await
    .unwrap_or(0);

    let rows = sqlx::query(
        "SELECT id, message_id, user_id, username, service_name, request_uri, http_method, \
                exception_type, exception_message, ip, request_id, create_time \
         FROM sys_operation_exception_log \
         WHERE ($1::text IS NULL OR username ILIKE '%' || $1 || '%') \
         ORDER BY create_time DESC LIMIT $2 OFFSET $3",
    )
    .bind(q.username.as_deref())
    .bind(size)
    .bind(offset)
    .fetch_all(&state.pg)
    .await
    .map_err(|e| GatewayError::Internal(format!("query exception log failed: {}", e)))?;

    let records = rows
        .iter()
        .map(|r| {
            serde_json::json!({
                "id": r.try_get::<i64, _>("id").unwrap_or_default(),
                "messageId": r.try_get::<String, _>("message_id").unwrap_or_default(),
                "userId": r.try_get::<Option<String>, _>("user_id").ok().flatten(),
                "username": r.try_get::<Option<String>, _>("username").ok().flatten(),
                "serviceName": r.try_get::<Option<String>, _>("service_name").ok().flatten(),
                "requestUri": r.try_get::<Option<String>, _>("request_uri").ok().flatten(),
                "httpMethod": r.try_get::<Option<String>, _>("http_method").ok().flatten(),
                "exceptionType": r.try_get::<String, _>("exception_type").unwrap_or_default(),
                "exceptionMessage": r.try_get::<Option<String>, _>("exception_message").ok().flatten(),
                "ip": r.try_get::<Option<String>, _>("ip").ok().flatten(),
                "requestId": r.try_get::<Option<String>, _>("request_id").ok().flatten(),
                "createTime": r.try_get::<DateTime<Utc>, _>("create_time").ok(),
            })
        })
        .collect();

    Ok(Json(ApiResponse::ok(PageResult {
        records,
        total,
        page_num: page,
        page_size: size,
    })))
}

async fn query_dead_letter_page(
    State(state): State<Arc<LogHttpState>>,
    Query(q): Query<PageParams>,
) -> Result<Json<ApiResponse<PageResult<serde_json::Value>>>, GatewayError> {
    let page = q.page_num.max(1);
    let size = q.page_size.clamp(1, 200);
    let offset = (page - 1) * size;

    let total: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM sys_log_dead_letter")
        .fetch_one(&state.pg)
        .await
        .unwrap_or(0);

    let rows = sqlx::query(
        "SELECT id, topic, message_id, payload, error_reason, retry_count, status, create_time \
         FROM sys_log_dead_letter ORDER BY create_time DESC LIMIT $1 OFFSET $2",
    )
    .bind(size)
    .bind(offset)
    .fetch_all(&state.pg)
    .await
    .map_err(|e| GatewayError::Internal(format!("query dead letter failed: {}", e)))?;

    let records = rows
        .iter()
        .map(|r| {
            serde_json::json!({
                "id": r.try_get::<i64, _>("id").unwrap_or_default(),
                "topic": r.try_get::<String, _>("topic").unwrap_or_default(),
                "messageId": r.try_get::<String, _>("message_id").unwrap_or_default(),
                "payload": r.try_get::<String, _>("payload").unwrap_or_default(),
                "errorReason": r.try_get::<Option<String>, _>("error_reason").ok().flatten(),
                "retryCount": r.try_get::<i32, _>("retry_count").unwrap_or(0),
                "status": r.try_get::<i16, _>("status").unwrap_or(0),
                "createTime": r.try_get::<DateTime<Utc>, _>("create_time").ok(),
            })
        })
        .collect();

    Ok(Json(ApiResponse::ok(PageResult {
        records,
        total,
        page_num: page,
        page_size: size,
    })))
}

async fn replay_dead_letter(
    State(state): State<Arc<LogHttpState>>,
    Path(id): Path<i64>,
) -> Result<Json<ApiResponse<bool>>, GatewayError> {
    let row = sqlx::query("SELECT topic, payload FROM sys_log_dead_letter WHERE id = $1")
        .bind(id)
        .fetch_optional(&state.pg)
        .await
        .map_err(|e| GatewayError::Internal(format!("fetch dead letter failed: {}", e)))?;

    let Some(r) = row else {
        return Err(GatewayError::NotFound("死信记录不存在".to_string()));
    };
    let topic: String = r.try_get("topic").unwrap_or_default();
    let payload: String = r.try_get("payload").unwrap_or_default();

    let replayed = match topic.as_str() {
        "access-audit-log" => serde_json::from_str::<AccessAuditRecord>(&payload)
            .ok()
            .map(|rec| state.sender.try_send_access(rec))
            .unwrap_or(false),
        "user-operation-log" => serde_json::from_str::<UserOperationRecord>(&payload)
            .ok()
            .map(|rec| state.sender.try_send_operation(rec))
            .unwrap_or(false),
        "operation-exception-log" => serde_json::from_str::<OperationExceptionRecord>(&payload)
            .ok()
            .map(|rec| state.sender.try_send_exception(rec))
            .unwrap_or(false),
        _ => false,
    };

    if replayed {
        let _ = sqlx::query(
            "UPDATE sys_log_dead_letter SET status = 1, retry_count = retry_count + 1 WHERE id = $1",
        )
        .bind(id)
        .execute(&state.pg)
        .await;
    }

    Ok(Json(ApiResponse::ok(replayed)))
}

async fn delete_dead_letter(
    State(state): State<Arc<LogHttpState>>,
    Path(id): Path<i64>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    sqlx::query("DELETE FROM sys_log_dead_letter WHERE id = $1")
        .bind(id)
        .execute(&state.pg)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete dead letter failed: {}", e)))?;
    Ok(Json(ApiResponse::ok(())))
}

pub fn new_message_id() -> String {
    Uuid::new_v4().to_string()
}
