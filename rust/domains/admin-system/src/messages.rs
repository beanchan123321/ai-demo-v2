//! 站内消息查询管理与进程内异步批量落库通道（替代 RocketMQ 消费者）。

use crate::SystemState;
use admin_infra::{extract_verified_caller, next_snowflake_id, IdSo, PageResult};
use axum::extract::{Query, State};
use axum::http::HeaderMap;
use axum::routing::{get, post};
use axum::{Json, Router};
use chrono::NaiveDateTime;
use gateway_kernel::{ApiResponse, GatewayError};
use serde::{Deserialize, Serialize};
use sqlx::{MySql, MySqlPool, QueryBuilder, Row};
use std::sync::Arc;
use std::time::Duration;
use tokio::sync::{mpsc, oneshot};
use tokio::task::JoinHandle;
use tracing::{info, warn};

/// Message payload for in-process batch writer (`SysMessageBatchWriter` equivalent).
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MessageRecord {
    pub user_id: i64,
    pub title: String,
    pub content: String,
    #[serde(default = "default_msg_type")]
    pub msg_type: String,
    #[serde(default = "default_level")]
    pub level: String,
    #[serde(default)]
    pub source: Option<String>,
    #[serde(default)]
    pub ref_type: Option<String>,
    #[serde(default)]
    pub ref_id: Option<i64>,
    #[serde(default)]
    pub event_id: Option<String>,
    #[serde(default)]
    pub dedup_key: Option<String>,
}

fn default_msg_type() -> String {
    "NOTICE".to_string()
}
fn default_level() -> String {
    "INFO".to_string()
}

#[derive(Clone)]
pub struct MessageSender {
    tx: mpsc::Sender<MessageRecord>,
}

impl MessageSender {
    pub fn try_send(&self, msg: MessageRecord) -> bool {
        match self.tx.try_send(msg) {
            Ok(()) => true,
            Err(e) => {
                warn!(error = %e, "sys_message async channel send failed");
                false
            }
        }
    }
}

pub struct MessagePipelineHandle {
    pub sender: MessageSender,
    shutdown_tx: Option<oneshot::Sender<()>>,
    worker: Option<JoinHandle<()>>,
}

impl MessagePipelineHandle {
    pub async fn shutdown(mut self) {
        if let Some(tx) = self.shutdown_tx.take() {
            let _ = tx.send(());
        }
        if let Some(h) = self.worker.take() {
            let _ = h.await;
        }
    }
}

pub fn start_message_pipeline(
    channel_cap: usize,
    batch_size: usize,
    db: MySqlPool,
) -> MessagePipelineHandle {
    let (tx, mut rx) = mpsc::channel::<MessageRecord>(channel_cap.max(256));
    let (shutdown_tx, mut shutdown_rx) = oneshot::channel::<()>();
    let limit = batch_size.max(1);

    let worker = tokio::spawn(async move {
        let mut buf: Vec<MessageRecord> = Vec::with_capacity(limit);
        let mut ticker = tokio::time::interval(Duration::from_millis(500));
        loop {
            tokio::select! {
                maybe = rx.recv() => {
                    match maybe {
                        Some(m) => {
                            buf.push(m);
                            if buf.len() >= limit {
                                flush_messages(&db, &mut buf).await;
                            }
                        }
                        None => {
                            if !buf.is_empty() {
                                flush_messages(&db, &mut buf).await;
                            }
                            break;
                        }
                    }
                }
                _ = ticker.tick() => {
                    if !buf.is_empty() {
                        flush_messages(&db, &mut buf).await;
                    }
                }
                _ = &mut shutdown_rx => {
                    rx.close();
                    while let Some(m) = rx.recv().await {
                        buf.push(m);
                        if buf.len() >= limit {
                            flush_messages(&db, &mut buf).await;
                        }
                    }
                    if !buf.is_empty() {
                        flush_messages(&db, &mut buf).await;
                    }
                    info!("sys_message batch writer drained and exited");
                    break;
                }
            }
        }
    });

    MessagePipelineHandle {
        sender: MessageSender { tx },
        shutdown_tx: Some(shutdown_tx),
        worker: Some(worker),
    }
}

async fn flush_messages(db: &MySqlPool, buf: &mut Vec<MessageRecord>) {
    let items = std::mem::take(buf);
    if items.is_empty() {
        return;
    }
    let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
        "INSERT IGNORE INTO sys_message \
         (id, user_id, title, content, msg_type, level, source, ref_type, ref_id, event_id, dedup_key, read_flag, create_time) ",
    );
    qb.push_values(&items, |mut b, item| {
        let id = next_snowflake_id();
        let dedup = item
            .dedup_key
            .clone()
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| format!("LEGACY:{}", id));
        b.push_bind(id)
            .push_bind(item.user_id)
            .push_bind(&item.title)
            .push_bind(&item.content)
            .push_bind(&item.msg_type)
            .push_bind(&item.level)
            .push_bind(item.source.as_deref())
            .push_bind(item.ref_type.as_deref())
            .push_bind(item.ref_id)
            .push_bind(item.event_id.as_deref())
            .push_bind(dedup)
            .push_bind(0i8)
            .push_unseparated("NOW()");
    });

    if let Err(e) = qb.build().execute(db).await {
        warn!(error = %e, count = items.len(), "sys_message batch insert failed");
    }
}

/// Aligned 1:1 with Java `SysMessageController` (`/api/admin/message/*`).
pub fn routes(state: Arc<SystemState>) -> Router {
    Router::new()
        .route("/api/admin/message/page", get(page_messages))
        .route("/api/admin/message/unread-count", get(unread_count))
        .route("/api/admin/message/read", post(mark_read))
        .route("/api/admin/message/read-all", post(mark_all_read))
        .route("/api/admin/message/delete", post(delete_messages))
        .route("/api/admin/message/clear", post(clear_messages))
        .with_state(state)
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct MessagePageQuery {
    #[serde(default = "default_page")]
    page_num: i64,
    #[serde(default = "default_size")]
    page_size: i64,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i8_flex")]
    read_flag: Option<i8>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_str_non_empty")]
    msg_type: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_str_non_empty")]
    ref_type: Option<String>,
    exclude_restart: Option<bool>,
    unexpired: Option<bool>,
}

fn default_page() -> i64 {
    1
}
fn default_size() -> i64 {
    10
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct MessageDeleteRequest {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    id: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_vec_i64_flex")]
    ids: Option<Vec<i64>>,
}

async fn page_messages(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Query(q): Query<MessagePageQuery>,
) -> Result<Json<ApiResponse<PageResult<serde_json::Value>>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let uid: i64 = caller
        .user_id
        .parse()
        .map_err(|_| GatewayError::Unauthorized("非法用户ID".to_string()))?;

    let bounds = gateway_kernel::PageBounds::from_i64(q.page_num, q.page_size, 100);
    let (page, size, offset) = (bounds.page, bounds.size, bounds.offset);
    let excl_restart = if q.exclude_restart.unwrap_or(false) { 1i8 } else { 0i8 };
    let only_unexpired = if q.unexpired.unwrap_or(false) { 1i8 } else { 0i8 };

    let total: i64 = sqlx::query_scalar(
        "SELECT COUNT(*) FROM sys_message \
         WHERE user_id = ? \
           AND (? IS NULL OR read_flag = ?) \
           AND (? IS NULL OR msg_type = ?) \
           AND (? IS NULL OR ref_type = ?) \
           AND (? = 0 OR COALESCE(ref_type, '') <> 'RESTART') \
           AND (? = 0 OR expire_time IS NULL OR expire_time > NOW())",
    )
    .bind(uid)
    .bind(q.read_flag)
    .bind(q.read_flag)
    .bind(q.msg_type.as_deref())
    .bind(q.msg_type.as_deref())
    .bind(q.ref_type.as_deref())
    .bind(q.ref_type.as_deref())
    .bind(excl_restart)
    .bind(only_unexpired)
    .fetch_one(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("count query failed: {}", e)))?;

    let rows = sqlx::query(
        "SELECT id, user_id, title, content, msg_type, level, source, ref_type, ref_id, event_id, \
                read_flag, read_time, expire_time, create_time \
         FROM sys_message \
         WHERE user_id = ? \
           AND (? IS NULL OR read_flag = ?) \
           AND (? IS NULL OR msg_type = ?) \
           AND (? IS NULL OR ref_type = ?) \
           AND (? = 0 OR COALESCE(ref_type, '') <> 'RESTART') \
           AND (? = 0 OR expire_time IS NULL OR expire_time > NOW()) \
         ORDER BY create_time DESC, id DESC LIMIT ? OFFSET ?",
    )
    .bind(uid)
    .bind(q.read_flag)
    .bind(q.read_flag)
    .bind(q.msg_type.as_deref())
    .bind(q.msg_type.as_deref())
    .bind(q.ref_type.as_deref())
    .bind(q.ref_type.as_deref())
    .bind(excl_restart)
    .bind(only_unexpired)
    .bind(size)
    .bind(offset)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query sys_message failed: {}", e)))?;

    let records = rows
        .iter()
        .map(|r| {
            serde_json::json!({
                "id": r.try_get::<i64, _>("id").unwrap_or_default(),
                "userId": r.try_get::<i64, _>("user_id").unwrap_or_default(),
                "title": r.try_get::<String, _>("title").unwrap_or_default(),
                "content": r.try_get::<Option<String>, _>("content").ok().flatten(),
                "msgType": r.try_get::<String, _>("msg_type").unwrap_or_default(),
                "level": r.try_get::<Option<String>, _>("level").ok().flatten(),
                "source": r.try_get::<Option<String>, _>("source").ok().flatten(),
                "refType": r.try_get::<Option<String>, _>("ref_type").ok().flatten(),
                "refId": r.try_get::<Option<i64>, _>("ref_id").ok().flatten(),
                "eventId": r.try_get::<Option<String>, _>("event_id").ok().flatten(),
                "readFlag": r.try_get::<i8, _>("read_flag").unwrap_or(0),
                "readTime": r.try_get::<Option<NaiveDateTime>, _>("read_time").ok().flatten().map(|dt| dt.format("%Y-%m-%d %H:%M:%S").to_string()),
                "expireTime": r.try_get::<Option<NaiveDateTime>, _>("expire_time").ok().flatten().map(|dt| dt.format("%Y-%m-%d %H:%M:%S").to_string()),
                "createTime": r.try_get::<NaiveDateTime, _>("create_time").ok().map(|dt| dt.format("%Y-%m-%d %H:%M:%S").to_string()),
            })
        })
        .collect();

    Ok(Json(ApiResponse::ok(PageResult::of(records, total, page, size))))
}

async fn unread_count(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<i64>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let uid: i64 = caller
        .user_id
        .parse()
        .map_err(|_| GatewayError::Unauthorized("非法用户ID".to_string()))?;

    let count: i64 = sqlx::query_scalar(
        "SELECT COUNT(*) FROM sys_message WHERE user_id = ? AND read_flag = 0",
    )
    .bind(uid)
    .fetch_one(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("count query failed: {}", e)))?;

    Ok(Json(ApiResponse::ok(count)))
}

async fn mark_read(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let uid: i64 = caller
        .user_id
        .parse()
        .map_err(|_| GatewayError::Unauthorized("非法用户ID".to_string()))?;

    sqlx::query(
        "UPDATE sys_message SET read_flag = 1, read_time = NOW() WHERE id = ? AND user_id = ?",
    )
    .bind(so.id)
    .bind(uid)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("mark_read failed: {}", e)))?;

    state.record_operation(&caller, "系统消息", "mark_read", "标记已读", "POST", "/api/admin/message/read", Some("SYS_MESSAGE"), Some(so.id.to_string()), "LOW");
    Ok(Json(ApiResponse::ok(())))
}

async fn mark_all_read(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let uid: i64 = caller
        .user_id
        .parse()
        .map_err(|_| GatewayError::Unauthorized("非法用户ID".to_string()))?;

    sqlx::query(
        "UPDATE sys_message SET read_flag = 1, read_time = NOW() WHERE user_id = ? AND read_flag = 0",
    )
    .bind(uid)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("mark_all_read failed: {}", e)))?;

    state.record_operation(&caller, "系统消息", "mark_all_read", "全部已读", "POST", "/api/admin/message/read-all", Some("SYS_MESSAGE"), None, "LOW");
    Ok(Json(ApiResponse::ok(())))
}

async fn delete_messages(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<MessageDeleteRequest>,
) -> Result<Json<ApiResponse<u64>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let uid: i64 = caller
        .user_id
        .parse()
        .map_err(|_| GatewayError::Unauthorized("非法用户ID".to_string()))?;

    let mut target_ids = req.ids.unwrap_or_default();
    if let Some(id) = req.id {
        target_ids.push(id);
    }
    if target_ids.is_empty() {
        return Ok(Json(ApiResponse::ok(0)));
    }

    let mut qb: QueryBuilder<MySql> = QueryBuilder::new("DELETE FROM sys_message WHERE user_id = ");
    qb.push_bind(uid);
    qb.push(" AND id IN (");
    let mut sep = qb.separated(", ");
    for id in &target_ids {
        sep.push_bind(*id);
    }
    sep.push_unseparated(")");

    let res = qb
        .build()
        .execute(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete_messages failed: {}", e)))?;

    state.record_operation(&caller, "系统消息", "delete", "删除系统消息", "POST", "/api/admin/message/delete", Some("SYS_MESSAGE"), None, "LOW");
    Ok(Json(ApiResponse::ok(res.rows_affected())))
}

async fn clear_messages(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<u64>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let uid: i64 = caller
        .user_id
        .parse()
        .map_err(|_| GatewayError::Unauthorized("非法用户ID".to_string()))?;

    let res = sqlx::query("DELETE FROM sys_message WHERE user_id = ?")
        .bind(uid)
        .execute(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("clear_messages failed: {}", e)))?;

    state.record_operation(&caller, "系统消息", "clear", "清空系统消息", "POST", "/api/admin/message/clear", Some("SYS_MESSAGE"), None, "MEDIUM");
    Ok(Json(ApiResponse::ok(res.rows_affected())))
}
