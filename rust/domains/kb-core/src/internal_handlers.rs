//! 知识库内部服务接口（`/internal/kb/**`）。
//!
//! 1:1 对齐 Java 三个内部控制器：
//! - `POST /internal/kb/asset-exists`（`InternalKbController`：知识资产有效性校验）；
//! - `POST /internal/kb/entity-recall` 与 `POST /internal/kb/chunk-entities/upsert`（`InternalKbEntityController`：实体主键三路并集召回与 chunk 实体映射写入）；
//! - `POST /internal/kb/semantic-index/{upsert,delete,search}`（`InternalKbSemanticController`：严格隔离于 `bizScene=SEMANTIC_LAYER` 的 `sem_meta_vec` + `sem_meta_idx` 混合索引）。

use crate::acl::{extract_kb_caller, KbCaller};
use crate::clients::{SemanticDocRecord, SemanticHitRecord};
use crate::retrieval::{compute_rrf_score, extract_search_tokens};
use crate::KbState;
use admin_infra::next_snowflake_id;
use axum::extract::State;
use axum::http::HeaderMap;
use axum::routing::post;
use axum::{Json, Router};
use gateway_kernel::{ApiResponse, GatewayError, HEADER_INTERNAL_TOKEN};
use serde::{Deserialize, Serialize};
use sqlx::{MySql, QueryBuilder, Row};
use std::collections::{HashMap, HashSet};
use std::sync::Arc;
use tracing::warn;

const BIZ_SCENE_SEMANTIC_LAYER: &str = "SEMANTIC_LAYER";
const ID_KIND_PRIMARY_KEY: &str = "PRIMARY_KEY";
const MAX_UPSERT_ROWS: usize = 2000;

/// 注册 `/internal/kb/**` 内部接口路由。
pub fn routes(state: Arc<KbState>) -> Router {
    Router::new()
        .route("/internal/kb/asset-exists", post(check_asset_exists))
        .route("/internal/kb/entity-recall", post(entity_recall))
        .route(
            "/internal/kb/chunk-entities/upsert",
            post(upsert_chunk_entities),
        )
        .route("/internal/kb/semantic-index/upsert", post(semantic_upsert))
        .route("/internal/kb/semantic-index/delete", post(semantic_delete))
        .route("/internal/kb/semantic-index/search", post(semantic_search))
        .with_state(state)
}

fn verify_internal_caller(state: &KbState, headers: &HeaderMap) -> Result<KbCaller, GatewayError> {
    if !state.internal_auth.internal_token.is_empty() {
        let token = headers
            .get(HEADER_INTERNAL_TOKEN)
            .and_then(|v| v.to_str().ok())
            .unwrap_or("");
        if token != state.internal_auth.internal_token {
            return Err(GatewayError::Unauthorized(
                "缺少或无效的内部服务令牌".to_string(),
            ));
        }
    }
    extract_kb_caller(headers, &state.internal_auth, state.config.default_tenant_id)
}

fn ensure_semantic_scene(biz_scene: &str) -> Result<(), GatewayError> {
    if !biz_scene.trim().eq_ignore_ascii_case(BIZ_SCENE_SEMANTIC_LAYER) {
        return Err(GatewayError::BadRequest(
            "bizScene 必须为 SEMANTIC_LAYER".to_string(),
        ));
    }
    Ok(())
}

// ======================= 1. /internal/kb/asset-exists =======================

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AssetExistsReq {
    pub target_type: String,
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub target_id: i64,
}

async fn check_asset_exists(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Json(req): Json<AssetExistsReq>,
) -> Result<Json<ApiResponse<bool>>, GatewayError> {
    let caller = verify_internal_caller(&state, &headers)?;
    if req.target_id <= 0 {
        return Ok(Json(ApiResponse::ok(false)));
    }
    let normalized = req.target_type.trim().to_uppercase();
    let count: i64 = match normalized.as_str() {
        "KB_SPACE" => {
            sqlx::query_scalar(
                "SELECT COUNT(1) FROM kb_base WHERE tenant_id = ? AND id = ? AND deleted = 0",
            )
            .bind(caller.tenant_id)
            .bind(req.target_id)
            .fetch_one(&state.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("校验知识空间失败: {}", e)))?
        }
        "KB_DOCUMENT" => {
            sqlx::query_scalar(
                "SELECT COUNT(1) FROM kb_document WHERE tenant_id = ? AND id = ? AND deleted = 0 AND doc_status = 'ACTIVE'",
            )
            .bind(caller.tenant_id)
            .bind(req.target_id)
            .fetch_one(&state.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("校验知识文档失败: {}", e)))?
        }
        "KB_WIKI" => {
            sqlx::query_scalar(
                "SELECT COUNT(1) FROM kb_wiki_page WHERE tenant_id = ? AND id = ? AND deleted = 0 AND approval_status = 'APPROVED'",
            )
            .bind(caller.tenant_id)
            .bind(req.target_id)
            .fetch_one(&state.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("校验 Wiki 词条失败: {}", e)))?
        }
        _ => 0,
    };

    Ok(Json(ApiResponse::ok(count > 0)))
}

// ======================= 2. /internal/kb/entity-recall & upsert =======================

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityRecallReq {
    pub kb_id: Option<i64>,
    pub query: String,
    pub entity_type: String,
    pub top_k: Option<usize>,
    #[allow(dead_code)]
    pub biz_entity: Option<String>,
    pub id_kind_hint: Option<String>,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityCitation {
    pub kind: String,
    pub id: i64,
    pub chunk_ids: Vec<i64>,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityRecallResult {
    pub entity_type: String,
    pub id_kind: String,
    pub entity_ids: Vec<String>,
    pub total_before_truncate: usize,
    pub truncated: bool,
    pub top_k: usize,
    pub wiki_count: usize,
    pub bm25_count: usize,
    pub vector_count: usize,
    pub citations: Vec<EntityCitation>,
}

async fn entity_recall(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Json(req): Json<EntityRecallReq>,
) -> Result<Json<ApiResponse<EntityRecallResult>>, GatewayError> {
    let caller = verify_internal_caller(&state, &headers)?;
    let query = req.query.trim().to_string();
    let entity_type = req.entity_type.trim().to_string();
    if query.is_empty() || entity_type.is_empty() {
        return Err(GatewayError::BadRequest(
            "query 与 entityType 不能为空".to_string(),
        ));
    }
    let top_k = req.top_k.unwrap_or(50).clamp(1, 1000);
    let mut id_kind = req
        .id_kind_hint
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .unwrap_or(ID_KIND_PRIMARY_KEY)
        .to_string();

    // 可召回的租户知识空间范围
    let kb_ids: Vec<i64> = if let Some(kb_id) = req.kb_id {
        vec![kb_id]
    } else {
        sqlx::query_scalar("SELECT id FROM kb_base WHERE tenant_id = ? AND deleted = 0")
            .bind(caller.tenant_id)
            .fetch_all(&state.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("查询租户空间失败: {}", e)))?
    };

    let mut ordered_entities: Vec<String> = Vec::new();
    let mut seen_entities: HashSet<String> = HashSet::new();
    let mut citations: Vec<EntityCitation> = Vec::new();

    // 路径 1：LLM Wiki 词条 entity_type 命中
    let tokens = extract_search_tokens(&query);
    let mut wiki_qb: QueryBuilder<MySql> = QueryBuilder::new(
        "SELECT id, entity_ids FROM kb_wiki_page \
         WHERE tenant_id = ",
    );
    wiki_qb.push_bind(caller.tenant_id);
    wiki_qb
        .push(" AND deleted = 0 AND approval_status = 'APPROVED' AND entity_type = ")
        .push_bind(&entity_type);
    if let Some(kb_id) = req.kb_id {
        wiki_qb.push(" AND kb_id = ").push_bind(kb_id);
    }
    if !tokens.is_empty() {
        wiki_qb.push(" AND (");
        for (idx, tok) in tokens.iter().enumerate() {
            if idx > 0 {
                wiki_qb.push(" OR ");
            }
            let like = format!("%{}%", gateway_kernel::sql_like_escape(tok));
            wiki_qb
                .push("title LIKE ")
                .push_bind(like.clone())
                .push(" ESCAPE '\\\\' OR summary LIKE ")
                .push_bind(like)
                .push(" ESCAPE '\\\\'");
        }
        wiki_qb.push(")");
    }
    wiki_qb.push(" LIMIT 50");

    let wiki_rows = wiki_qb
        .build()
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("Wiki 实体召回失败: {}", e)))?;

    let mut wiki_count = 0usize;
    for r in wiki_rows {
        let wiki_id: i64 = r.get("id");
        let raw_ids: Option<String> = r.try_get("entity_ids").ok().flatten();
        let extracted = extract_json_string_array(raw_ids.as_deref());
        if !extracted.is_empty() {
            citations.push(EntityCitation {
                kind: "WIKI".to_string(),
                id: wiki_id,
                chunk_ids: Vec::new(),
            });
        }
        for eid in extracted {
            if seen_entities.insert(eid.clone()) {
                ordered_entities.push(eid);
                wiki_count += 1;
            }
        }
    }

    // 路径 2 & 3：ES BM25 + Milvus 向量并发召回 chunk -> 关联 kb_chunk_entity
    let recall_limit = (top_k * 2).clamp(20, 200);
    let timeout_ms = state.config.retrieval.tier_timeout_ms;

    let es_fut = async {
        if !state.es.config.enabled || kb_ids.is_empty() {
            return Vec::new();
        }
        state
            .es
            .search_chunks(caller.tenant_id, &kb_ids, &query, recall_limit, timeout_ms)
            .await
            .unwrap_or_default()
    };

    let vec_fut = async {
        if !state.milvus.config.enabled || kb_ids.is_empty() {
            return Vec::new();
        }
        let Ok(mut vecs) = state.ai_gateway.embed(std::slice::from_ref(&query)).await else {
            return Vec::new();
        };
        let Some(vec) = vecs.pop() else {
            return Vec::new();
        };
        state
            .milvus
            .search_chunks(caller.tenant_id, &kb_ids, &vec, recall_limit, timeout_ms)
            .await
            .unwrap_or_default()
    };

    let (bm25_hits, vector_hits) = tokio::join!(es_fut, vec_fut);
    let bm25_chunk_ids: Vec<i64> = bm25_hits.iter().map(|h| h.chunk_id).collect();
    let vec_chunk_ids: Vec<i64> = vector_hits.iter().map(|h| h.chunk_id).collect();

    let mut all_chunk_ids: Vec<i64> = Vec::with_capacity(bm25_chunk_ids.len() + vec_chunk_ids.len());
    all_chunk_ids.extend_from_slice(&bm25_chunk_ids);
    all_chunk_ids.extend_from_slice(&vec_chunk_ids);
    all_chunk_ids.sort_unstable();
    all_chunk_ids.dedup();

    let bm25_set: HashSet<i64> = bm25_chunk_ids.iter().copied().collect();
    let vec_set: HashSet<i64> = vec_chunk_ids.iter().copied().collect();

    let mut bm25_count = 0usize;
    let mut vector_count = 0usize;
    let mut doc_chunk_citations: HashMap<i64, Vec<i64>> = HashMap::new();

    if !all_chunk_ids.is_empty() {
        let mut ce_qb: QueryBuilder<MySql> = QueryBuilder::new(
            "SELECT doc_id, chunk_id, entity_id, id_kind FROM kb_chunk_entity \
             WHERE tenant_id = ",
        );
        ce_qb.push_bind(caller.tenant_id);
        ce_qb.push(" AND entity_type = ").push_bind(&entity_type);
        ce_qb.push(" AND chunk_id IN (");
        let mut sep = ce_qb.separated(", ");
        for cid in &all_chunk_ids {
            sep.push_bind(*cid);
        }
        sep.push_unseparated(")");

        let rows = ce_qb
            .build()
            .fetch_all(&state.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("查询 chunk 实体映射失败: {}", e)))?;

        for r in rows {
            let doc_id: i64 = r.get("doc_id");
            let chunk_id: i64 = r.get("chunk_id");
            let eid: String = r.get("entity_id");
            let row_kind: String = r.get("id_kind");
            if !row_kind.is_empty() {
                id_kind = row_kind;
            }
            doc_chunk_citations.entry(doc_id).or_default().push(chunk_id);
            if seen_entities.insert(eid.clone()) {
                ordered_entities.push(eid);
                if bm25_set.contains(&chunk_id) {
                    bm25_count += 1;
                }
                if vec_set.contains(&chunk_id) {
                    vector_count += 1;
                }
            }
        }
    }

    for (doc_id, mut cids) in doc_chunk_citations {
        cids.sort_unstable();
        cids.dedup();
        citations.push(EntityCitation {
            kind: "DOCUMENT".to_string(),
            id: doc_id,
            chunk_ids: cids,
        });
    }

    let total_before_truncate = ordered_entities.len();
    let truncated = total_before_truncate > top_k;
    ordered_entities.truncate(top_k);

    Ok(Json(ApiResponse::ok(EntityRecallResult {
        entity_type,
        id_kind,
        entity_ids: ordered_entities,
        total_before_truncate,
        truncated,
        top_k,
        wiki_count,
        bm25_count,
        vector_count,
        citations,
    })))
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UpsertChunkEntitiesReq {
    pub rows: Vec<UpsertChunkEntityRow>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UpsertChunkEntityRow {
    pub kb_id: i64,
    pub doc_id: i64,
    pub chunk_id: i64,
    pub entity_type: String,
    pub entity_id: String,
    pub id_kind: Option<String>,
}

async fn upsert_chunk_entities(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Json(req): Json<UpsertChunkEntitiesReq>,
) -> Result<Json<ApiResponse<usize>>, GatewayError> {
    let caller = verify_internal_caller(&state, &headers)?;
    if req.rows.is_empty() {
        return Err(GatewayError::BadRequest("rows 不能为空".to_string()));
    }
    if req.rows.len() > MAX_UPSERT_ROWS {
        return Err(GatewayError::BadRequest(format!(
            "单次最多写入 {} 行",
            MAX_UPSERT_ROWS
        )));
    }

    let mut written = 0usize;
    for chunk in req.rows.chunks(200) {
        let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
            "INSERT INTO kb_chunk_entity \
             (id, tenant_id, kb_id, doc_id, chunk_id, entity_type, entity_id, id_kind) ",
        );
        qb.push_values(chunk, |mut b, r| {
            let kind = r
                .id_kind
                .as_deref()
                .map(str::trim)
                .filter(|s| !s.is_empty())
                .unwrap_or(ID_KIND_PRIMARY_KEY);
            b.push_bind(next_snowflake_id())
                .push_bind(caller.tenant_id)
                .push_bind(r.kb_id)
                .push_bind(r.doc_id)
                .push_bind(r.chunk_id)
                .push_bind(r.entity_type.trim())
                .push_bind(r.entity_id.trim())
                .push_bind(kind);
        });
        qb.push(" ON DUPLICATE KEY UPDATE id_kind = VALUES(id_kind)");

        qb.build()
            .execute(&state.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("写入 chunk 实体映射失败: {}", e)))?;
        written += chunk.len();
    }

    Ok(Json(ApiResponse::ok(written)))
}

// ======================= 3. /internal/kb/semantic-index/* =======================

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SemanticUpsertReq {
    pub biz_scene: String,
    pub docs: Vec<SemanticDocRecord>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SemanticDeleteReq {
    pub biz_scene: String,
    pub doc_ids: Vec<String>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SemanticSearchReq {
    pub biz_scene: String,
    pub query: String,
    #[serde(default)]
    pub doc_types: Option<Vec<String>>,
    pub top_k: Option<usize>,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct SemanticSearchResp {
    pub biz_scene: String,
    pub collection_name: String,
    pub index_name: String,
    pub hits: Vec<SemanticHitRecord>,
    pub degraded: bool,
}

async fn semantic_upsert(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Json(req): Json<SemanticUpsertReq>,
) -> Result<Json<ApiResponse<usize>>, GatewayError> {
    let caller = verify_internal_caller(&state, &headers)?;
    ensure_semantic_scene(&req.biz_scene)?;
    if req.docs.is_empty() {
        return Ok(Json(ApiResponse::ok(0)));
    }

    let texts: Vec<String> = req
        .docs
        .iter()
        .map(|d| {
            format!(
                "{} {} {} {}",
                d.name,
                d.code,
                d.synonyms.as_deref().unwrap_or(&[]).join(" "),
                d.text.as_deref().unwrap_or("")
            )
        })
        .collect();

    let es_fut = state.es.upsert_semantic(caller.tenant_id, &req.docs);
    let milvus_fut = async {
        if !state.milvus.config.enabled {
            return Ok(0);
        }
        let vectors = state.ai_gateway.embed(&texts).await?;
        state
            .milvus
            .upsert_semantic(caller.tenant_id, &req.docs, &vectors)
            .await
    };

    let (es_res, milvus_res) = tokio::join!(es_fut, milvus_fut);
    if let Err(ref e) = es_res {
        warn!(error = %e, "semantic ES upsert degraded");
    }
    if let Err(ref e) = milvus_res {
        warn!(error = %e, "semantic Milvus upsert degraded");
    }

    let written = es_res.unwrap_or(0).max(milvus_res.unwrap_or(0));
    Ok(Json(ApiResponse::ok(written)))
}

async fn semantic_delete(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Json(req): Json<SemanticDeleteReq>,
) -> Result<Json<ApiResponse<usize>>, GatewayError> {
    let _caller = verify_internal_caller(&state, &headers)?;
    ensure_semantic_scene(&req.biz_scene)?;
    if req.doc_ids.is_empty() {
        return Ok(Json(ApiResponse::ok(0)));
    }

    let (es_res, milvus_res) = tokio::join!(
        state.es.delete_semantic(&req.doc_ids),
        state.milvus.delete_semantic(&req.doc_ids)
    );
    if let Err(ref e) = es_res {
        warn!(error = %e, "semantic ES delete degraded");
    }
    if let Err(ref e) = milvus_res {
        warn!(error = %e, "semantic Milvus delete degraded");
    }

    let deleted = es_res.unwrap_or(0).max(milvus_res.unwrap_or(0));
    Ok(Json(ApiResponse::ok(deleted)))
}

async fn semantic_search(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Json(req): Json<SemanticSearchReq>,
) -> Result<Json<ApiResponse<SemanticSearchResp>>, GatewayError> {
    let caller = verify_internal_caller(&state, &headers)?;
    ensure_semantic_scene(&req.biz_scene)?;
    let query = req.query.trim().to_string();
    if query.is_empty() {
        return Err(GatewayError::BadRequest("query 不能为空".to_string()));
    }
    let doc_types = req.doc_types.unwrap_or_default();
    let top_k = req.top_k.unwrap_or(10).clamp(1, 50);

    let es_fut = state
        .es
        .search_semantic(caller.tenant_id, &query, &doc_types, top_k * 2);
    let milvus_fut = async {
        if !state.milvus.config.enabled {
            return Ok(Vec::new());
        }
        let mut vecs = state.ai_gateway.embed(std::slice::from_ref(&query)).await?;
        let Some(vec) = vecs.pop() else {
            return Ok(Vec::new());
        };
        state
            .milvus
            .search_semantic(caller.tenant_id, &vec, &doc_types, top_k * 2)
            .await
    };

    let (es_res, milvus_res) = tokio::join!(es_fut, milvus_fut);
    let mut degraded = false;
    let es_hits = match es_res {
        Ok(h) => h,
        Err(e) => {
            warn!(error = %e, "semantic ES search degraded");
            degraded = true;
            Vec::new()
        }
    };
    let milvus_hits = match milvus_res {
        Ok(h) => h,
        Err(e) => {
            warn!(error = %e, "semantic Milvus search degraded");
            degraded = true;
            Vec::new()
        }
    };

    let mut fused = fuse_semantic_hits_rrf(&milvus_hits, &es_hits, 60.0);
    fused.truncate(top_k);

    Ok(Json(ApiResponse::ok(SemanticSearchResp {
        biz_scene: BIZ_SCENE_SEMANTIC_LAYER.to_string(),
        collection_name: state.milvus.config.semantic_collection.clone(),
        index_name: state.es.config.semantic_index.clone(),
        hits: fused,
        degraded,
    })))
}

/// 语义层双路命中 RRF 融合。
pub fn fuse_semantic_hits_rrf(
    milvus_hits: &[SemanticHitRecord],
    es_hits: &[SemanticHitRecord],
    rrf_k: f64,
) -> Vec<SemanticHitRecord> {
    let mut map: HashMap<String, SemanticHitRecord> = HashMap::new();

    for (idx, h) in milvus_hits.iter().enumerate() {
        let contrib = compute_rrf_score(0.55, idx + 1, rrf_k);
        let entry = map
            .entry(h.doc_id.clone())
            .or_insert_with(|| SemanticHitRecord {
                doc_id: h.doc_id.clone(),
                doc_type: h.doc_type.clone(),
                code: h.code.clone(),
                model_id: h.model_id,
                name: h.name.clone(),
                score: 0.0,
                source: "MILVUS".to_string(),
            });
        entry.score += contrib;
    }

    for (idx, h) in es_hits.iter().enumerate() {
        let contrib = compute_rrf_score(0.45, idx + 1, rrf_k);
        let entry = map
            .entry(h.doc_id.clone())
            .or_insert_with(|| SemanticHitRecord {
                doc_id: h.doc_id.clone(),
                doc_type: h.doc_type.clone(),
                code: h.code.clone(),
                model_id: h.model_id,
                name: h.name.clone(),
                score: 0.0,
                source: "ES".to_string(),
            });
        if entry.source == "MILVUS" {
            entry.source = "HYBRID".to_string();
        }
        entry.score += contrib;
    }

    let mut out: Vec<SemanticHitRecord> = map.into_values().collect();
    out.sort_by(|a, b| {
        b.score
            .partial_cmp(&a.score)
            .unwrap_or(std::cmp::Ordering::Equal)
    });
    out
}

/// 解析 JSON 字符串数组（兼容逗号分隔降级格式）。
pub fn extract_json_string_array(raw: Option<&str>) -> Vec<String> {
    let Some(s) = raw.map(str::trim).filter(|s| !s.is_empty()) else {
        return Vec::new();
    };
    if let Ok(arr) = serde_json::from_str::<Vec<String>>(s) {
        return arr
            .into_iter()
            .map(|v| v.trim().to_string())
            .filter(|v| !v.is_empty())
            .collect();
    }
    s.split(',')
        .map(|v| v.trim().to_string())
        .filter(|v| !v.is_empty())
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn semantic_rrf_merges_duplicate_doc_ids() {
        let m = vec![SemanticHitRecord {
            doc_id: "m:1".to_string(),
            doc_type: "METRIC".to_string(),
            code: "gmv".to_string(),
            model_id: Some(1),
            name: "GMV".to_string(),
            score: 0.92,
            source: "MILVUS".to_string(),
        }];
        let e = vec![SemanticHitRecord {
            doc_id: "m:1".to_string(),
            doc_type: "METRIC".to_string(),
            code: "gmv".to_string(),
            model_id: Some(1),
            name: "GMV".to_string(),
            score: 8.5,
            source: "ES".to_string(),
        }];
        let fused = fuse_semantic_hits_rrf(&m, &e, 60.0);
        assert_eq!(fused.len(), 1);
        assert_eq!(fused[0].source, "HYBRID");
        assert!(fused[0].score > 0.015);
    }

    #[test]
    fn extract_json_string_array_handles_json_and_csv() {
        assert_eq!(
            extract_json_string_array(Some(r#"["E1", "E2"]"#)),
            vec!["E1".to_string(), "E2".to_string()]
        );
        assert_eq!(
            extract_json_string_array(Some("E3, E4")),
            vec!["E3".to_string(), "E4".to_string()]
        );
    }
}
