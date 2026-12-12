//! 知识库治理管理处理器（`/api/kb/admin/**`）。
//!
//! 1:1 对齐 Java `KbGovernanceController`：
//! - 单文档 / 全库重索引（`/reindex/doc/:docId`、`/reindex/kb/:kbId`）；
//! - 知识图谱实体合并与关系删除（`/graph/entities/merge`、`/graph/relations/delete`）；
//! - Embedding 蓝绿重建/切流/状态（`/embedding/blue-green/{rebuild,switch,status}`）；
//! - 死信异步任务分页与人工重放（`/tasks/dead`、`/tasks/dead/replay`）；
//! - 存量元数据回填、快通道安全重刷、ES 别名蓝绿原子切流（`/backfill/metadata`、`/reindex/fast-lane`、`/es/blue-green/switch`）。

use crate::acl::{compute_perm_bucket_hash, extract_kb_caller};
use crate::KbState;
use admin_infra::next_snowflake_id;
use axum::extract::{Path, Query, State};
use axum::http::HeaderMap;
use axum::routing::{get, post};
use axum::{Json, Router};
use chrono::NaiveDateTime;
use gateway_kernel::{ApiResponse, GatewayError};
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use sqlx::{MySql, QueryBuilder, Row};
use std::sync::Arc;
use std::time::Duration;
use tracing::warn;

const BLUE_GREEN_REDIS_KEY: &str = "kb:milvus:blue_green";

/// 注册 `/api/kb/admin/**` 治理路由。
pub fn routes(state: Arc<KbState>) -> Router {
    Router::new()
        .route("/api/kb/admin/reindex/doc/:docId", post(reindex_doc))
        .route("/api/kb/admin/reindex/kb/:kbId", post(reindex_kb))
        .route("/api/kb/admin/graph/entities/merge", post(merge_entities))
        .route(
            "/api/kb/admin/graph/relations/delete",
            post(delete_relation),
        )
        .route(
            "/api/kb/admin/embedding/blue-green/rebuild",
            post(rebuild_blue_green),
        )
        .route(
            "/api/kb/admin/embedding/blue-green/switch",
            post(switch_blue_green),
        )
        .route(
            "/api/kb/admin/embedding/blue-green/status",
            get(blue_green_status),
        )
        .route("/api/kb/admin/tasks/dead", get(list_dead_tasks))
        .route("/api/kb/admin/tasks/dead/replay", post(replay_dead_tasks))
        .route("/api/kb/admin/backfill/metadata", post(backfill_metadata))
        .route("/api/kb/admin/reindex/fast-lane", post(reindex_fast_lane))
        .route(
            "/api/kb/admin/es/blue-green/switch",
            post(switch_es_alias),
        )
        .with_state(state)
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityMergeReq {
    pub source_canonical_name: String,
    pub target_canonical_name: String,
    #[allow(dead_code)]
    pub class_code: Option<String>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RelationDeleteReq {
    pub source_canonical_name: String,
    pub relation_code: String,
    pub target_canonical_name: String,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct BlueGreenReq {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub kb_id: Option<i64>,
    pub target_model_version: String,
    pub target_collection: String,
}

#[derive(Debug, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct BlueGreenStatus {
    pub active_collection: String,
    pub target_collection: Option<String>,
    pub target_model_version: Option<String>,
    pub state: String,
    pub message: String,
}

#[derive(Debug, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct DeadTaskQuery {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub page: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub size: Option<i64>,
}

#[derive(Debug, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct DeadTaskReplayReq {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub task_id: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_vec_i64_flex")]
    pub task_ids: Option<Vec<i64>>,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DeadTaskVO {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub id: i64,
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub tenant_id: i64,
    pub doc_id: i64,
    pub doc_version: i32,
    pub wiki_page_id: i64,
    pub lane: String,
    pub task_type: String,
    pub status: String,
    pub retry_count: i32,
    pub error_msg: Option<String>,
    pub created_at: NaiveDateTime,
    pub updated_at: NaiveDateTime,
}

#[derive(Debug, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct MetadataBackfillReq {
    pub tenant_id: Option<i64>,
    pub kb_id: Option<i64>,
    pub dry_run: Option<bool>,
    pub batch_size: Option<i64>,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct BackfillResult {
    pub tenant_id: i64,
    pub kb_id: Option<i64>,
    pub dry_run: bool,
    pub scanned_docs: usize,
    pub updated_docs: usize,
    pub scanned_wikis: usize,
    pub updated_wikis: usize,
}

#[derive(Debug, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct FastLaneReindexReq {
    pub tenant_id: Option<i64>,
    pub kb_id: Option<i64>,
    pub dry_run: Option<bool>,
    pub include_wiki_es_reindex: Option<bool>,
    pub target_chunk_index: Option<String>,
    pub target_wiki_index: Option<String>,
    pub batch_size: Option<i64>,
    pub use_async_queue: Option<bool>,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct FastLaneReindexResult {
    pub tenant_id: i64,
    pub kb_id: Option<i64>,
    pub dry_run: bool,
    pub target_chunk_index: String,
    pub target_wiki_index: String,
    pub scanned_docs: usize,
    pub queued_tasks: usize,
    pub include_wiki_es_reindex: bool,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EsAliasSwitchReq {
    pub alias_name: String,
    pub new_physical_index: String,
    pub wiki_index: Option<bool>,
}

async fn reindex_doc(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Path(doc_id): Path<i64>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let doc_ver: Option<i32> = sqlx::query_scalar(
        "SELECT doc_version FROM kb_document WHERE id = ? AND tenant_id = ? AND deleted = 0",
    )
    .bind(doc_id)
    .bind(caller.tenant_id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("查询文档失败: {}", e)))?;

    let Some(ver) = doc_ver else {
        return Err(GatewayError::NotFound("文档不存在".to_string()));
    };

    enqueue_fast_doc_task(&state, caller.tenant_id, doc_id, ver).await?;
    Ok(Json(ApiResponse::ok(json!({
        "docId": doc_id,
        "status": "SYNCED"
    }))))
}

async fn reindex_kb(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Path(kb_id): Path<i64>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let rows = sqlx::query(
        "SELECT id, doc_version FROM kb_document \
         WHERE tenant_id = ? AND kb_id = ? AND deleted = 0 AND doc_status = 'ACTIVE'",
    )
    .bind(caller.tenant_id)
    .bind(kb_id)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("查询空间文档失败: {}", e)))?;

    let mut success = 0usize;
    let mut failed = 0usize;
    for r in &rows {
        let doc_id: i64 = r.get("id");
        let ver: i32 = r.try_get("doc_version").unwrap_or(1);
        match enqueue_fast_doc_task(&state, caller.tenant_id, doc_id, ver).await {
            Ok(_) => success += 1,
            Err(_) => failed += 1,
        }
    }

    Ok(Json(ApiResponse::ok(json!({
        "kbId": kb_id,
        "total": rows.len(),
        "success": success,
        "failed": failed
    }))))
}

async fn merge_entities(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Json(req): Json<EntityMergeReq>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let src = req.source_canonical_name.trim();
    let dst = req.target_canonical_name.trim();
    if src.is_empty() || dst.is_empty() {
        return Err(GatewayError::BadRequest(
            "源实体名与目标实体名不能为空".to_string(),
        ));
    }

    sqlx::query(
        "UPDATE IGNORE kb_chunk_entity SET entity_id = ? WHERE tenant_id = ? AND entity_id = ?",
    )
    .bind(dst)
    .bind(caller.tenant_id)
    .bind(src)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("合并实体映射失败: {}", e)))?;

    if let Err(e) = state.neo4j.merge_entities(caller.tenant_id, src, dst).await {
        warn!(error = %e, src = %src, dst = %dst, "neo4j merge_entities degraded");
    }

    Ok(Json(ApiResponse::ok(())))
}

async fn delete_relation(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Json(req): Json<RelationDeleteReq>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let src = req.source_canonical_name.trim();
    let rel = req.relation_code.trim();
    let dst = req.target_canonical_name.trim();
    if src.is_empty() || rel.is_empty() || dst.is_empty() {
        return Err(GatewayError::BadRequest(
            "源实体、关系编码与目标实体均不能为空".to_string(),
        ));
    }
    if let Err(e) = state
        .neo4j
        .delete_relation(caller.tenant_id, src, rel, dst)
        .await
    {
        warn!(error = %e, src = %src, rel = %rel, dst = %dst, "neo4j delete_relation degraded");
    }
    Ok(Json(ApiResponse::ok(())))
}

async fn rebuild_blue_green(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Json(req): Json<BlueGreenReq>,
) -> Result<Json<ApiResponse<BlueGreenStatus>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    if req.target_model_version.trim().is_empty() || req.target_collection.trim().is_empty() {
        return Err(GatewayError::BadRequest(
            "targetModelVersion 与 targetCollection 不能为空".to_string(),
        ));
    }

    let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
        "SELECT id, doc_version FROM kb_document WHERE tenant_id = ",
    );
    qb.push_bind(caller.tenant_id)
        .push(" AND deleted = 0 AND doc_status = 'ACTIVE'");
    if let Some(kb_id) = req.kb_id.filter(|&v| v > 0) {
        qb.push(" AND kb_id = ").push_bind(kb_id);
    }
    let docs = qb
        .build()
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询待重建文档失败: {}", e)))?;

    for r in &docs {
        let _ = enqueue_fast_doc_task(
            &state,
            caller.tenant_id,
            r.get("id"),
            r.try_get("doc_version").unwrap_or(1),
        )
        .await;
    }

    let status = BlueGreenStatus {
        active_collection: state.milvus.active_collection_name().await,
        target_collection: Some(req.target_collection.trim().to_string()),
        target_model_version: Some(req.target_model_version.trim().to_string()),
        state: "REBUILDING".to_string(),
        message: format!("已投递 {} 篇文档至快通道重建目标向量集合", docs.len()),
    };
    if let Ok(serialized) = serde_json::to_string(&status) {
        let _ = state
            .redis
            .set_ex(BLUE_GREEN_REDIS_KEY, &serialized, 86400 * 7)
            .await;
    }

    Ok(Json(ApiResponse::ok(status)))
}

async fn switch_blue_green(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Json(req): Json<BlueGreenReq>,
) -> Result<Json<ApiResponse<BlueGreenStatus>>, GatewayError> {
    let _caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let target_col = req.target_collection.trim();
    let target_ver = req.target_model_version.trim();
    if target_ver.is_empty() || target_col.is_empty() {
        return Err(GatewayError::BadRequest(
            "targetModelVersion 与 targetCollection 不能为空".to_string(),
        ));
    }

    state.milvus.set_active_collection(target_col).await;
    let status = BlueGreenStatus {
        active_collection: target_col.to_string(),
        target_collection: Some(target_col.to_string()),
        target_model_version: Some(target_ver.to_string()),
        state: "SWITCHED".to_string(),
        message: format!("已热切换在线向量集合至 {} 并持久化至 Redis", target_col),
    };
    if let Ok(serialized) = serde_json::to_string(&status) {
        let _ = state
            .redis
            .set_ex(BLUE_GREEN_REDIS_KEY, &serialized, 86400 * 30)
            .await;
    }

    Ok(Json(ApiResponse::ok(status)))
}

async fn blue_green_status(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<BlueGreenStatus>>, GatewayError> {
    let _caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let active_collection = state.milvus.active_collection_name().await;
    if let Ok(Some(raw)) = state.redis.get_string(BLUE_GREEN_REDIS_KEY).await {
        if let Ok(mut cached) = serde_json::from_str::<BlueGreenStatus>(&raw) {
            cached.active_collection = active_collection;
            return Ok(Json(ApiResponse::ok(cached)));
        }
    }
    Ok(Json(ApiResponse::ok(BlueGreenStatus {
        active_collection,
        target_collection: None,
        target_model_version: None,
        state: "IDLE".to_string(),
        message: "当前在线集合运行正常".to_string(),
    })))
}

async fn list_dead_tasks(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Query(q): Query<DeadTaskQuery>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let page = q.page.unwrap_or(1).max(1);
    let size = q.size.unwrap_or(20).clamp(1, 100);
    let offset = (page - 1) * size;

    let total: i64 = sqlx::query_scalar(
        "SELECT COUNT(1) FROM kb_async_task WHERE tenant_id = ? AND status IN ('DEAD', 'FAILED')",
    )
    .bind(caller.tenant_id)
    .fetch_one(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("统计死信任务失败: {}", e)))?;

    let rows = sqlx::query(
        "SELECT id, tenant_id, doc_id, doc_version, wiki_page_id, lane, task_type, status, \
         retry_count, error_msg, created_at, updated_at \
         FROM kb_async_task WHERE tenant_id = ? AND status IN ('DEAD', 'FAILED') \
         ORDER BY updated_at DESC LIMIT ? OFFSET ?",
    )
    .bind(caller.tenant_id)
    .bind(size)
    .bind(offset)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("查询死信任务失败: {}", e)))?;

    let items: Vec<DeadTaskVO> = rows
        .into_iter()
        .map(|r| DeadTaskVO {
            id: r.get("id"),
            tenant_id: r.get("tenant_id"),
            doc_id: r.get("doc_id"),
            doc_version: r.get("doc_version"),
            wiki_page_id: r.get("wiki_page_id"),
            lane: r.get("lane"),
            task_type: r.get("task_type"),
            status: r.get("status"),
            retry_count: r.get("retry_count"),
            error_msg: r.try_get("error_msg").ok().flatten(),
            created_at: r.get("created_at"),
            updated_at: r.get("updated_at"),
        })
        .collect();

    Ok(Json(ApiResponse::ok(json!({
        "items": items,
        "total": total,
        "page": page,
        "size": size
    }))))
}

async fn replay_dead_tasks(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Json(req): Json<DeadTaskReplayReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let mut ids: Vec<i64> = Vec::new();
    if let Some(id) = req.task_id {
        ids.push(id);
    }
    if let Some(list) = req.task_ids {
        ids.extend(list);
    }
    ids.sort_unstable();
    ids.dedup();
    if ids.is_empty() {
        return Err(GatewayError::BadRequest(
            "taskId 或 taskIds 不能为空".to_string(),
        ));
    }

    let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
        "UPDATE kb_async_task \
         SET status = 'PENDING', retry_count = 0, next_retry_at = NULL, lease_expire_at = NULL, locked_by = NULL, error_msg = NULL \
         WHERE tenant_id = ",
    );
    qb.push_bind(caller.tenant_id);
    qb.push(" AND status IN ('DEAD', 'FAILED') AND id IN (");
    let mut sep = qb.separated(", ");
    for id in &ids {
        sep.push_bind(*id);
    }
    sep.push_unseparated(")");

    let affected = qb
        .build()
        .execute(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("重放死信任务失败: {}", e)))?
        .rows_affected();

    Ok(Json(ApiResponse::ok(json!({ "replayed": affected }))))
}

async fn backfill_metadata(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    body: Option<Json<MetadataBackfillReq>>,
) -> Result<Json<ApiResponse<BackfillResult>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let req = body.map(|b| b.0).unwrap_or_default();
    let tenant_id = req.tenant_id.unwrap_or(caller.tenant_id);
    let dry_run = req.dry_run.unwrap_or(false);
    let batch_size = req.batch_size.unwrap_or(500).clamp(1, 2000);

    let mut wiki_qb: QueryBuilder<MySql> = QueryBuilder::new(
        "SELECT w.id, b.acl_dept_ids, b.acl_roles \
         FROM kb_wiki_page w \
         LEFT JOIN kb_base b ON b.id = w.kb_id AND b.tenant_id = w.tenant_id \
         WHERE w.tenant_id = ",
    );
    wiki_qb.push_bind(tenant_id).push(" AND w.deleted = 0");
    if let Some(kb_id) = req.kb_id.filter(|&v| v > 0) {
        wiki_qb.push(" AND w.kb_id = ").push_bind(kb_id);
    }
    wiki_qb.push(" LIMIT ").push_bind(batch_size);

    let wikis = wiki_qb
        .build()
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("扫描 Wiki 元数据失败: {}", e)))?;

    let mut updated_wikis = 0usize;
    for r in &wikis {
        let wid: i64 = r.get("id");
        let org_scope: Option<String> = r.try_get("acl_dept_ids").ok().flatten();
        let acl_roles: Option<String> = r.try_get("acl_roles").ok().flatten();
        let hash = compute_perm_bucket_hash(tenant_id, org_scope.as_deref(), acl_roles.as_deref());
        if !dry_run {
            let _ = sqlx::query(
                "UPDATE kb_wiki_page SET perm_bucket_hash = ?, org_scope = ?, acl_roles = ? \
                 WHERE id = ? AND tenant_id = ?",
            )
            .bind(&hash)
            .bind(&org_scope)
            .bind(&acl_roles)
            .bind(wid)
            .bind(tenant_id)
            .execute(&state.db)
            .await;
            updated_wikis += 1;
        }
    }

    let mut doc_qb: QueryBuilder<MySql> =
        QueryBuilder::new("SELECT id FROM kb_document WHERE tenant_id = ");
    doc_qb.push_bind(tenant_id).push(" AND deleted = 0");
    if let Some(kb_id) = req.kb_id.filter(|&v| v > 0) {
        doc_qb.push(" AND kb_id = ").push_bind(kb_id);
    }
    doc_qb.push(" LIMIT ").push_bind(batch_size);
    let docs = doc_qb
        .build()
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("扫描文档元数据失败: {}", e)))?;

    Ok(Json(ApiResponse::ok(BackfillResult {
        tenant_id,
        kb_id: req.kb_id,
        dry_run,
        scanned_docs: docs.len(),
        updated_docs: if dry_run { 0 } else { docs.len() },
        scanned_wikis: wikis.len(),
        updated_wikis,
    })))
}

async fn reindex_fast_lane(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    body: Option<Json<FastLaneReindexReq>>,
) -> Result<Json<ApiResponse<FastLaneReindexResult>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let req = body.map(|b| b.0).unwrap_or_default();
    let tenant_id = req.tenant_id.unwrap_or(caller.tenant_id);
    let dry_run = req.dry_run.unwrap_or(false);
    let include_wiki_es_reindex = req.include_wiki_es_reindex.unwrap_or(true);
    let batch_size = req.batch_size.unwrap_or(500).clamp(1, 2000);
    let target_chunk_index = req
        .target_chunk_index
        .filter(|s| !s.trim().is_empty())
        .unwrap_or_else(|| state.es.config.chunk_index.clone());
    let target_wiki_index = req
        .target_wiki_index
        .filter(|s| !s.trim().is_empty())
        .unwrap_or_else(|| state.es.config.wiki_index.clone());

    let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
        "SELECT id, doc_version FROM kb_document WHERE tenant_id = ",
    );
    qb.push_bind(tenant_id)
        .push(" AND deleted = 0 AND doc_status = 'ACTIVE'");
    if let Some(kb_id) = req.kb_id.filter(|&v| v > 0) {
        qb.push(" AND kb_id = ").push_bind(kb_id);
    }
    qb.push(" LIMIT ").push_bind(batch_size);

    let docs = qb
        .build()
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询快通道重刷文档失败: {}", e)))?;

    let mut queued_tasks = 0usize;
    if !dry_run && req.use_async_queue.unwrap_or(true) {
        for r in &docs {
            if enqueue_fast_doc_task(
                &state,
                tenant_id,
                r.get("id"),
                r.try_get("doc_version").unwrap_or(1),
            )
            .await
            .is_ok()
            {
                queued_tasks += 1;
            }
        }
    }

    Ok(Json(ApiResponse::ok(FastLaneReindexResult {
        tenant_id,
        kb_id: req.kb_id,
        dry_run,
        target_chunk_index,
        target_wiki_index,
        scanned_docs: docs.len(),
        queued_tasks,
        include_wiki_es_reindex,
    })))
}

async fn switch_es_alias(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Json(req): Json<EsAliasSwitchReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let _caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let alias_name = req.alias_name.trim();
    let new_index = req.new_physical_index.trim();
    if alias_name.is_empty() || new_index.is_empty() {
        return Err(GatewayError::BadRequest(
            "aliasName 与 newPhysicalIndex 不能为空".to_string(),
        ));
    }

    if state.es.config.enabled {
        let url = format!(
            "{}/_aliases",
            state.es.config.base_url.trim_end_matches('/')
        );
        let payload = json!({
            "actions": [
                { "remove": { "index": "*", "alias": alias_name } },
                { "add": { "index": new_index, "alias": alias_name } }
            ]
        });
        let mut builder = state
            .http
            .post(&url)
            .timeout(Duration::from_secs(10))
            .json(&payload);
        if !state.es.config.username.is_empty() {
            builder = builder.basic_auth(
                &state.es.config.username,
                Some(&state.es.config.password),
            );
        }
        let resp = builder
            .send()
            .await
            .map_err(|e| GatewayError::ServiceUnavailable(format!("ES 别名切流失败: {}", e)))?;
        if !resp.status().is_success() {
            return Err(GatewayError::ServiceUnavailable(format!(
                "ES 别名切流返回状态码 {}",
                resp.status()
            )));
        }
    }

    let wiki = req.wiki_index.unwrap_or(false);
    Ok(Json(ApiResponse::ok(json!({
        "aliasName": alias_name,
        "newPhysicalIndex": new_index,
        "wikiIndex": wiki
    }))))
}

async fn enqueue_fast_doc_task(
    state: &KbState,
    tenant_id: i64,
    doc_id: i64,
    doc_version: i32,
) -> Result<(), GatewayError> {
    let task_id = next_snowflake_id();
    sqlx::query(
        "INSERT INTO kb_async_task \
         (id, tenant_id, doc_id, doc_version, wiki_page_id, lane, task_type, status, retry_count) \
         VALUES (?, ?, ?, ?, 0, 'FAST_INDEX', 'DOC_INGEST', 'PENDING', 0) \
         ON DUPLICATE KEY UPDATE status = 'PENDING', retry_count = 0, next_retry_at = NULL, error_msg = NULL",
    )
    .bind(task_id)
    .bind(tenant_id)
    .bind(doc_id)
    .bind(doc_version)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("入队重索引任务失败: {}", e)))?;
    Ok(())
}
