use crate::SystemState;
use admin_infra::extract_verified_caller;
use axum::extract::{Path, Query, State};
use axum::http::HeaderMap;
use axum::routing::{delete, get, post, put};
use axum::{Json, Router};
use chrono::{DateTime, Utc};
use gateway_kernel::{ApiResponse, GatewayError};
use serde::{Deserialize, Serialize};
use sqlx::{PgPool, Row};
use std::sync::Arc;
use std::time::Duration;
use tokio::sync::{mpsc, oneshot};
use tokio::task::JoinHandle;
use tracing::{error, info, warn};

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SysMessageRecord {
    pub receiver_id: i64,
    pub sender_id: Option<i64>,
    pub title: String,
    pub content: String,
    pub msg_type: String,
    pub create_time: DateTime<Utc>,
}

/// Non-blocking in-process sender replacing `SysMessageEventConsumer` + `SysMessageBatchWriter`.
#[derive(Clone)]
pub struct MessageSender {
    tx: mpsc::Sender<SysMessageRecord>,
}

impl MessageSender {
    pub fn try_send(&self, msg: SysMessageRecord) -> bool {
        match self.tx.try_send(msg) {
            Ok(()) => true,
            Err(mpsc::error::TrySendError::Full(_)) => {
                warn!("sys_message async channel full, dropping message");
                false
            }
            Err(mpsc::error::TrySendError::Closed(_)) => false,
        }
    }
}

pub struct MessagePipelineHandle {
    pub sender: MessageSender,
    shutdown_tx: Option<oneshot::Sender<()>>,
    writer_handle: Option<JoinHandle<()>>,
}

impl MessagePipelineHandle {
    pub async fn shutdown(mut self) {
        if let Some(tx) = self.shutdown_tx.take() {
            let _ = tx.send(());
        }
        if let Some(h) = self.writer_handle.take() {
            let _ = h.await;
        }
    }
}

pub fn start_message_pipeline(
    pg: PgPool,
    channel_capacity: usize,
    batch_size: usize,
) -> MessagePipelineHandle {
    let (tx, mut rx) = mpsc::channel::<SysMessageRecord>(channel_capacity.max(1024));
    let (shutdown_tx, mut shutdown_rx) = oneshot::channel::<()>();
    let limit = batch_size.max(1);

    let writer_handle = tokio::spawn(async move {
        let mut buf: Vec<SysMessageRecord> = Vec::with_capacity(limit);
        let mut ticker = tokio::time::interval(Duration::from_millis(500));

        loop {
            tokio::select! {
                maybe_msg = rx.recv() => {
                    match maybe_msg {
                        Some(msg) => {
                            buf.push(msg);
                            if buf.len() >= limit {
                                flush_messages(&pg, &mut buf).await;
                            }
                        }
                        None => {
                            if !buf.is_empty() {
                                flush_messages(&pg, &mut buf).await;
                            }
                            break;
                        }
                    }
                }
                _ = ticker.tick() => {
                    if !buf.is_empty() {
                        flush_messages(&pg, &mut buf).await;
                    }
                }
                _ = &mut shutdown_rx => {
                    rx.close();
                    while let Some(msg) = rx.recv().await {
                        buf.push(msg);
                        if buf.len() >= limit {
                            flush_messages(&pg, &mut buf).await;
                        }
                    }
                    if !buf.is_empty() {
                        flush_messages(&pg, &mut buf).await;
                    }
                    info!("sys_message batch writer drained cleanly");
                    break;
                }
            }
        }
    });

    MessagePipelineHandle {
        sender: MessageSender { tx },
        shutdown_tx: Some(shutdown_tx),
        writer_handle: Some(writer_handle),
    }
}

async fn flush_messages(pg: &PgPool, buf: &mut Vec<SysMessageRecord>) {
    let items = std::mem::take(buf);
    let mut receivers = Vec::with_capacity(items.len());
    let mut senders = Vec::with_capacity(items.len());
    let mut titles = Vec::with_capacity(items.len());
    let mut contents = Vec::with_capacity(items.len());
    let mut types = Vec::with_capacity(items.len());
    let mut times = Vec::with_capacity(items.len());

    for it in items {
        receivers.push(it.receiver_id);
        senders.push(it.sender_id);
        titles.push(it.title);
        contents.push(it.content);
        types.push(it.msg_type);
        times.push(it.create_time);
    }

    if let Err(e) = sqlx::query(
        "INSERT INTO sys_message (receiver_id, sender_id, title, content, msg_type, is_read, deleted, create_time) \
         SELECT r, s, t, c, m, 0, 0, ct FROM UNNEST(\
           $1::int8[], $2::int8[], $3::text[], $4::text[], $5::text[], $6::timestamptz[]\
         ) AS x(r, s, t, c, m, ct)",
    )
    .bind(&receivers)
    .bind(&senders)
    .bind(&titles)
    .bind(&contents)
    .bind(&types)
    .bind(&times)
    .execute(pg)
    .await
    {
        error!(error = %e, count = receivers.len(), "batch insert sys_message failed");
    }
}

pub fn routes(state: Arc<SystemState>) -> Router {
    Router::new()
        .route("/api/admin/message/page", get(page_messages))
        .route("/api/admin/message/unread-count", get(unread_count))
        .route("/api/admin/message/:id/read", put(mark_read))
        .route("/api/admin/message/read-all", put(mark_all_read))
        .route("/api/admin/message/send", post(send_messages))
        .route("/api/admin/message/:id", delete(delete_message))
        .with_state(state)
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MsgPageQuery {
    #[serde(default = "default_page")]
    pub page_num: i64,
    #[serde(default = "default_size")]
    pub page_size: i64,
    pub is_read: Option<i16>,
}

fn default_page() -> i64 {
    1
}
fn default_size() -> i64 {
    20
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SendMessageReq {
    pub receiver_ids: Vec<i64>,
    pub title: String,
    pub content: String,
    #[serde(default = "default_msg_type")]
    pub msg_type: String,
}

fn default_msg_type() -> String {
    "SYSTEM".to_string()
}

async fn page_messages(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Query(q): Query<MsgPageQuery>,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let uid: i64 = caller
        .user_id
        .parse()
        .map_err(|_| GatewayError::Unauthorized("非法用户ID".to_string()))?;
    let page = q.page_num.max(1);
    let size = q.page_size.clamp(1, 200);
    let offset = (page - 1) * size;

    let total: i64 = sqlx::query_scalar(
        "SELECT COUNT(*) FROM sys_message WHERE receiver_id = $1 AND deleted = 0 \
         AND ($2::int2 IS NULL OR is_read = $2)",
    )
    .bind(uid)
    .bind(q.is_read)
    .fetch_one(&state.pg)
    .await
    .unwrap_or(0);

    let rows = sqlx::query(
        "SELECT id, sender_id, title, content, msg_type, is_read, create_time \
         FROM sys_message WHERE receiver_id = $1 AND deleted = 0 \
         AND ($2::int2 IS NULL OR is_read = $2) \
         ORDER BY create_time DESC LIMIT $3 OFFSET $4",
    )
    .bind(uid)
    .bind(q.is_read)
    .bind(size)
    .bind(offset)
    .fetch_all(&state.pg)
    .await
    .map_err(|e| GatewayError::Internal(format!("page messages failed: {}", e)))?;

    let records: Vec<serde_json::Value> = rows
        .iter()
        .map(|r| {
            serde_json::json!({
                "id": r.try_get::<i64, _>("id").unwrap_or_default(),
                "senderId": r.try_get::<Option<i64>, _>("sender_id").ok().flatten(),
                "title": r.try_get::<String, _>("title").unwrap_or_default(),
                "content": r.try_get::<String, _>("content").unwrap_or_default(),
                "msgType": r.try_get::<String, _>("msg_type").unwrap_or_default(),
                "isRead": r.try_get::<i16, _>("is_read").unwrap_or(0) == 1,
                "createTime": r.try_get::<DateTime<Utc>, _>("create_time").ok(),
            })
        })
        .collect();

    Ok(Json(ApiResponse::ok(serde_json::json!({
        "records": records,
        "total": total,
        "pageNum": page,
        "pageSize": size,
    }))))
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
        "SELECT COUNT(*) FROM sys_message WHERE receiver_id = $1 AND is_read = 0 AND deleted = 0",
    )
    .bind(uid)
    .fetch_one(&state.pg)
    .await
    .unwrap_or(0);
    Ok(Json(ApiResponse::ok(count)))
}

async fn mark_read(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let uid: i64 = caller
        .user_id
        .parse()
        .map_err(|_| GatewayError::Unauthorized("非法用户ID".to_string()))?;
    sqlx::query("UPDATE sys_message SET is_read = 1 WHERE id = $1 AND receiver_id = $2")
        .bind(id)
        .bind(uid)
        .execute(&state.pg)
        .await
        .map_err(|e| GatewayError::Internal(format!("mark read failed: {}", e)))?;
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
    sqlx::query("UPDATE sys_message SET is_read = 1 WHERE receiver_id = $1 AND is_read = 0")
        .bind(uid)
        .execute(&state.pg)
        .await
        .map_err(|e| GatewayError::Internal(format!("mark all read failed: {}", e)))?;
    Ok(Json(ApiResponse::ok(())))
}

async fn send_messages(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<SendMessageReq>,
) -> Result<Json<ApiResponse<usize>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let sender_id = caller.user_id.parse::<i64>().ok();
    let now = Utc::now();
    let mut queued = 0usize;
    for receiver_id in req.receiver_ids {
        let ok = state.message_sender.try_send(SysMessageRecord {
            receiver_id,
            sender_id,
            title: req.title.clone(),
            content: req.content.clone(),
            msg_type: req.msg_type.clone(),
            create_time: now,
        });
        if ok {
            queued += 1;
        }
    }
    Ok(Json(ApiResponse::ok(queued)))
}

async fn delete_message(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let uid: i64 = caller
        .user_id
        .parse()
        .map_err(|_| GatewayError::Unauthorized("非法用户ID".to_string()))?;
    sqlx::query("UPDATE sys_message SET deleted = 1 WHERE id = $1 AND receiver_id = $2")
        .bind(id)
        .bind(uid)
        .execute(&state.pg)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete message failed: {}", e)))?;
    Ok(Json(ApiResponse::ok(())))
}
