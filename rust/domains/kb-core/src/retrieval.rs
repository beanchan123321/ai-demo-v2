//! RAG 混合检索管线与命中调试接口（`/api/kb/retrieval/debug`）。
//!
//! 1:1 对齐 Java `KbRetrievalDebugService` 与多路融合链路：
//! 1. 空间级 ACL + 文档级双层 ACL（`kb_base_acl_dept` / `kb_document_acl_dept`）前置校验；
//! 2. Milvus 向量检索 + Elasticsearch BM25 并发召回（`tokio::join!`），离线时自动降级 MySQL 关键词检索；
//! 3. RRF（Reciprocal Rank Fusion）多路融合与可选 Cross-Encoder Rerank 精排及拒答阈值过滤。

use crate::acl::{
    extract_kb_caller, fetch_user_dept_scope, is_base_visible, is_doc_visible, parse_csv_i64,
    KbCaller,
};
use crate::clients::EngineHit;
use crate::retrieval_advanced::{expand_query_with_synonyms, merge_overlapping_hits, mmr_rerank};
use crate::KbState;
use axum::extract::State;
use axum::http::HeaderMap;
use axum::routing::post;
use axum::{Json, Router};
use gateway_kernel::{ApiResponse, GatewayError};
use serde::{Deserialize, Serialize};
use sqlx::{MySql, QueryBuilder, Row};
use std::collections::{HashMap, HashSet};
use std::sync::Arc;
use std::time::Instant;
use tracing::warn;

/// 注册 `/api/kb/retrieval/**` 路由。
pub fn routes(state: Arc<KbState>) -> Router {
    Router::new()
        .route("/api/kb/retrieval/debug", post(debug_retrieval))
        .with_state(state)
}

/// 检索调试请求体（对齐 Java `KbRetrievalDebugService.DebugReq`）。
#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DebugReq {
    pub kb_id: Option<i64>,
    pub query: String,
    pub top_k: Option<usize>,
    pub vector_weight: Option<f64>,
    pub bm25_weight: Option<f64>,
    pub rerank_enabled: Option<bool>,
    pub rerank_threshold: Option<f64>,
}

/// 单条命中调试视图（对齐 Java `DebugHitVO`）。
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DebugHitVO {
    pub chunk_id: i64,
    pub doc_id: i64,
    pub kb_id: i64,
    pub doc_title: String,
    pub content: String,
    pub window_content: String,
    pub vector_score: Option<f64>,
    pub bm25_score: Option<f64>,
    pub rrf_score: f64,
    pub rerank_score: Option<f64>,
    pub final_score: f64,
    pub source: String,
}

/// 检索调试响应体（对齐 Java `DebugRespVO`）。
#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DebugRespVO {
    pub kb_id: Option<i64>,
    pub kb_name: String,
    pub mode: String,
    pub effective_top_k: usize,
    pub rerank_applied: bool,
    pub rerank_threshold: f64,
    pub latency_ms: i64,
    pub graph_paths: Vec<String>,
    pub hits: Vec<DebugHitVO>,
}

/// 内部检索参数（供 Debug 与 Chat 共用）。
#[derive(Debug, Clone)]
pub struct RetrieveParams {
    pub kb_id: Option<i64>,
    pub category_ids: Vec<i64>,
    pub query: String,
    pub top_k: Option<usize>,
    pub vector_weight: Option<f64>,
    pub bm25_weight: Option<f64>,
    pub rerank_enabled: Option<bool>,
    pub rerank_threshold: Option<f64>,
}

/// 内部检索结果（附带空间模型逻辑名与过滤前的最高分数，用于知识缺口与 Trace 记录）。
#[derive(Debug, Clone)]
pub struct RetrieveOutcome {
    pub kb_id: Option<i64>,
    pub kb_name: String,
    pub visible_kb_ids: Vec<i64>,
    pub model_logic_code: Option<String>,
    pub mode: String,
    pub effective_top_k: usize,
    pub rerank_applied: bool,
    pub rerank_threshold: f64,
    pub top_raw_score: f64,
    pub latency_ms: i64,
    pub vector_hit_count: usize,
    pub bm25_hit_count: usize,
    pub hits: Vec<DebugHitVO>,
}

#[derive(Debug, Clone)]
struct VisibleBaseMeta {
    id: i64,
    name: String,
    rag_top_k: Option<i32>,
    rag_vector_weight: Option<f64>,
    rag_bm25_weight: Option<f64>,
    rag_rerank_enabled: Option<bool>,
    rag_rerank_threshold: Option<f64>,
    rag_model_logic_code: Option<String>,
}

#[derive(Debug, Clone)]
struct ChunkMeta {
    chunk_id: i64,
    doc_id: i64,
    kb_id: i64,
    doc_title: String,
    category_id: Option<i64>,
    dept_id: Option<i64>,
    share_type: String,
    created_by: Option<i64>,
    content: String,
    window_content: String,
}

/// `POST /api/kb/retrieval/debug`：执行多路召回、RRF 融合与 Rerank 调试。
async fn debug_retrieval(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Json(req): Json<DebugReq>,
) -> Result<Json<ApiResponse<DebugRespVO>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let query = req.query.trim().to_string();
    if query.is_empty() {
        return Err(GatewayError::BadRequest("query 不能为空".to_string()));
    }

    let graph_tokens: Vec<String> = query
        .split(|c: char| {
            c.is_whitespace()
                || matches!(
                    c,
                    ',' | '，' | '。' | '?' | '？' | '!' | '！' | ';' | '；' | '/' | ':' | '：'
                )
        })
        .map(str::trim)
        .filter(|s| s.chars().count() >= 2)
        .take(8)
        .map(str::to_string)
        .collect();

    let (outcome_res, graph_paths) = tokio::join!(
        hybrid_retrieve(
            &state,
            &caller,
            &headers,
            RetrieveParams {
                kb_id: req.kb_id,
                category_ids: Vec::new(),
                query,
                top_k: req.top_k,
                vector_weight: req.vector_weight,
                bm25_weight: req.bm25_weight,
                rerank_enabled: req.rerank_enabled,
                rerank_threshold: req.rerank_threshold,
            },
        ),
        state
            .neo4j
            .query_graph_paths(caller.tenant_id, &graph_tokens, 8),
    );
    let outcome = outcome_res?;

    Ok(Json(ApiResponse::ok(DebugRespVO {
        kb_id: outcome.kb_id,
        kb_name: outcome.kb_name,
        mode: outcome.mode,
        effective_top_k: outcome.effective_top_k,
        rerank_applied: outcome.rerank_applied,
        rerank_threshold: outcome.rerank_threshold,
        latency_ms: outcome.latency_ms,
        graph_paths,
        hits: outcome.hits,
    })))
}

/// 核心混合检索管线：空间/文档双层 ACL -> 并发向量+BM25（或 MySQL 降级）-> RRF -> Rerank。
pub async fn hybrid_retrieve(
    state: &KbState,
    caller: &KbCaller,
    headers: &HeaderMap,
    params: RetrieveParams,
) -> Result<RetrieveOutcome, GatewayError> {
    let started = Instant::now();
    let visible_dept_ids = fetch_user_dept_scope(
        &state.http,
        &state.config.admin_core_url,
        headers,
        &state.internal_auth,
        caller.user_id,
    )
    .await;

    let visible_bases =
        load_visible_bases(state, caller, &visible_dept_ids, params.kb_id).await?;

    if visible_bases.is_empty() {
        return Ok(RetrieveOutcome {
            kb_id: params.kb_id,
            kb_name: if params.kb_id.is_some() {
                "无权限或不存在的知识库".to_string()
            } else {
                "全部可见空间".to_string()
            },
            visible_kb_ids: Vec::new(),
            model_logic_code: None,
            mode: "EMPTY".to_string(),
            effective_top_k: params
                .top_k
                .unwrap_or(state.config.retrieval.final_top_k)
                .clamp(1, 50),
            rerank_applied: false,
            rerank_threshold: params.rerank_threshold.unwrap_or(0.35),
            top_raw_score: 0.0,
            latency_ms: started.elapsed().as_millis() as i64,
            vector_hit_count: 0,
            bm25_hit_count: 0,
            hits: Vec::new(),
        });
    }

    let primary_base = if params.kb_id.is_some() {
        visible_bases.first()
    } else {
        None
    };

    let kb_name = primary_base
        .map(|b| b.name.clone())
        .unwrap_or_else(|| "全部可见空间".to_string());
    let model_logic_code = primary_base.and_then(|b| b.rag_model_logic_code.clone());
    let effective_top_k = params
        .top_k
        .or_else(|| primary_base.and_then(|b| b.rag_top_k.map(|v| v.max(1) as usize)))
        .unwrap_or(state.config.retrieval.final_top_k)
        .clamp(1, 50);
    let vector_weight = params
        .vector_weight
        .or_else(|| primary_base.and_then(|b| b.rag_vector_weight))
        .unwrap_or(0.55)
        .clamp(0.0, 2.0);
    let bm25_weight = params
        .bm25_weight
        .or_else(|| primary_base.and_then(|b| b.rag_bm25_weight))
        .unwrap_or(0.45)
        .clamp(0.0, 2.0);
    let rerank_enabled = params
        .rerank_enabled
        .or_else(|| primary_base.and_then(|b| b.rag_rerank_enabled))
        .unwrap_or(true);
    let rerank_threshold = params
        .rerank_threshold
        .or_else(|| primary_base.and_then(|b| b.rag_rerank_threshold))
        .unwrap_or(0.35)
        .clamp(0.0, 1.0);

    let kb_ids: Vec<i64> = visible_bases.iter().map(|b| b.id).collect();
    let recall_k = (effective_top_k * 3)
        .max(state.config.retrieval.vector_top_k)
        .clamp(10, 60);
    let tier_timeout_ms = state.config.retrieval.tier_timeout_ms;

    let expanded_query = expand_query_with_synonyms(state, caller.tenant_id, params.kb_id, &params.query).await;

    // 1. 并发执行向量路与 BM25 路召回
    let query_vec_future = async {
        if vector_weight <= 0.0 || !state.milvus.config.enabled {
            return Vec::new();
        }
        match state.ai_gateway.embed(std::slice::from_ref(&params.query)).await {
            Ok(mut vecs) => {
                let Some(vec) = vecs.pop() else {
                    return Vec::new();
                };
                match state
                    .milvus
                    .search_chunks(caller.tenant_id, &kb_ids, &vec, recall_k, tier_timeout_ms)
                    .await
                {
                    Ok(hits) => hits,
                    Err(e) => {
                        warn!(error = %e, "milvus recall failed, continuing with degraded mode");
                        Vec::new()
                    }
                }
            }
            Err(e) => {
                warn!(error = %e, "embedding failed during recall, skipping vector branch");
                Vec::new()
            }
        }
    };

    let bm25_future = async {
        if bm25_weight <= 0.0 || !state.es.config.enabled {
            return Vec::new();
        }
        match state
            .es
            .search_chunks(
                caller.tenant_id,
                &kb_ids,
                &expanded_query,
                recall_k,
                tier_timeout_ms,
            )
            .await
        {
            Ok(hits) => hits,
            Err(e) => {
                warn!(error = %e, "es recall failed, continuing with degraded mode");
                Vec::new()
            }
        }
    };

    let (vector_hits, bm25_hits) = tokio::join!(query_vec_future, bm25_future);
    let vector_hit_count = vector_hits.len();
    let bm25_hit_count = bm25_hits.len();

    let (mode, fused_candidates) = if vector_hits.is_empty() && bm25_hits.is_empty() {
        let mysql_hits =
            fallback_mysql_search(state, caller.tenant_id, &kb_ids, &params.query, recall_k)
                .await?;
        if mysql_hits.is_empty() {
            ("EMPTY".to_string(), Vec::new())
        } else {
            (
                "MYSQL_FALLBACK".to_string(),
                fuse_rrf(
                    &[],
                    &mysql_hits,
                    0.0,
                    1.0,
                    state.config.retrieval.rrf_k,
                    "MYSQL_FALLBACK",
                ),
            )
        }
    } else {
        let mode_str = match (vector_hits.is_empty(), bm25_hits.is_empty()) {
            (false, false) => "HYBRID",
            (false, true) => "VECTOR_ONLY",
            (true, false) => "BM25_ONLY",
            (true, true) => "EMPTY",
        };
        (
            mode_str.to_string(),
            fuse_rrf(
                &vector_hits,
                &bm25_hits,
                vector_weight,
                bm25_weight,
                state.config.retrieval.rrf_k,
                mode_str,
            ),
        )
    };

    if fused_candidates.is_empty() {
        return Ok(RetrieveOutcome {
            kb_id: params.kb_id,
            kb_name,
            visible_kb_ids: kb_ids,
            model_logic_code,
            mode,
            effective_top_k,
            rerank_applied: false,
            rerank_threshold,
            top_raw_score: 0.0,
            latency_ms: started.elapsed().as_millis() as i64,
            vector_hit_count,
            bm25_hit_count,
            hits: Vec::new(),
        });
    }

    // 2. 回查 MySQL 元数据并执行文档级双层 ACL 与分类前置过滤
    let chunk_ids: Vec<i64> = fused_candidates.iter().map(|c| c.chunk_id).collect();
    let meta_map = load_chunk_metadata(state, caller.tenant_id, &chunk_ids).await?;
    let doc_ids: Vec<i64> = meta_map.values().map(|m| m.doc_id).collect();
    let doc_acl_map = load_doc_acl_depts(state, caller.tenant_id, &doc_ids).await?;
    let category_filter: HashSet<i64> = params.category_ids.iter().copied().collect();

    let mut filtered_hits: Vec<DebugHitVO> = Vec::new();
    for cand in fused_candidates {
        let Some(meta) = meta_map.get(&cand.chunk_id) else {
            continue;
        };
        if !category_filter.is_empty() {
            let Some(cid) = meta.category_id else {
                continue;
            };
            if !category_filter.contains(&cid) {
                continue;
            }
        }
        let acl_depts = doc_acl_map
            .get(&meta.doc_id)
            .map(Vec::as_slice)
            .unwrap_or(&[]);
        if !is_doc_visible(
            caller,
            &visible_dept_ids,
            meta.dept_id,
            &meta.share_type,
            acl_depts,
            meta.created_by,
        ) {
            continue;
        }
        filtered_hits.push(DebugHitVO {
            chunk_id: meta.chunk_id,
            doc_id: meta.doc_id,
            kb_id: meta.kb_id,
            doc_title: meta.doc_title.clone(),
            content: meta.content.clone(),
            window_content: if meta.window_content.is_empty() {
                meta.content.clone()
            } else {
                meta.window_content.clone()
            },
            vector_score: cand.vector_score,
            bm25_score: cand.bm25_score,
            rrf_score: cand.rrf_score,
            rerank_score: None,
            final_score: cand.rrf_score,
            source: cand.source,
        });
    }

    // 截取精排候选窗口
    let rerank_pool_limit = (effective_top_k * 3).clamp(10, 30);
    filtered_hits.truncate(rerank_pool_limit);

    // 3. 可选 Cross-Encoder Rerank 精排与阈值过滤
    let mut rerank_applied = false;
    let mut top_raw_score = filtered_hits
        .first()
        .map(|h| h.final_score)
        .unwrap_or(0.0);

    if rerank_enabled && !filtered_hits.is_empty() {
        let docs: Vec<String> = filtered_hits.iter().map(|h| h.content.clone()).collect();
        match state
            .ai_gateway
            .rerank(
                &params.query,
                &docs,
                state.config.retrieval.rerank_timeout_ms,
            )
            .await
        {
            Ok(scores) if !scores.is_empty() => {
                rerank_applied = true;
                for (idx, score) in scores {
                    if let Some(hit) = filtered_hits.get_mut(idx) {
                        hit.rerank_score = Some(score);
                        hit.final_score = score;
                    }
                }
                filtered_hits.sort_by(|a, b| {
                    b.final_score
                        .partial_cmp(&a.final_score)
                        .unwrap_or(std::cmp::Ordering::Equal)
                });
                top_raw_score = filtered_hits
                    .first()
                    .map(|h| h.final_score)
                    .unwrap_or(0.0);
                filtered_hits.retain(|h| h.final_score >= rerank_threshold);
            }
            Ok(_) => {}
            Err(e) => {
                warn!(error = %e, "rerank call failed, falling back to RRF ranking");
            }
        }
    }

    let merged_hits = merge_overlapping_hits(filtered_hits);
    let filtered_hits = mmr_rerank(merged_hits, 0.75, effective_top_k);

    Ok(RetrieveOutcome {
        kb_id: params.kb_id,
        kb_name,
        visible_kb_ids: kb_ids,
        model_logic_code,
        mode,
        effective_top_k,
        rerank_applied,
        rerank_threshold,
        top_raw_score,
        latency_ms: started.elapsed().as_millis() as i64,
        vector_hit_count,
        bm25_hit_count,
        hits: filtered_hits,
    })
}

#[derive(Debug, Clone)]
struct FusedCandidate {
    chunk_id: i64,
    vector_score: Option<f64>,
    bm25_score: Option<f64>,
    rrf_score: f64,
    source: String,
}

/// RRF（Reciprocal Rank Fusion）单路分数计算。
pub fn compute_rrf_score(weight: f64, rank_1_based: usize, k: f64) -> f64 {
    if weight <= 0.0 {
        return 0.0;
    }
    weight / (k.max(1.0) + rank_1_based as f64)
}

fn fuse_rrf(
    vector_hits: &[EngineHit],
    bm25_hits: &[EngineHit],
    vector_weight: f64,
    bm25_weight: f64,
    rrf_k: f64,
    fallback_source: &str,
) -> Vec<FusedCandidate> {
    let mut map: HashMap<i64, FusedCandidate> = HashMap::new();

    for (idx, h) in vector_hits.iter().enumerate() {
        let contrib = compute_rrf_score(vector_weight, idx + 1, rrf_k);
        let entry = map.entry(h.chunk_id).or_insert_with(|| FusedCandidate {
            chunk_id: h.chunk_id,
            vector_score: None,
            bm25_score: None,
            rrf_score: 0.0,
            source: "VECTOR".to_string(),
        });
        entry.vector_score = Some(h.score);
        entry.rrf_score += contrib;
    }

    for (idx, h) in bm25_hits.iter().enumerate() {
        let contrib = compute_rrf_score(bm25_weight, idx + 1, rrf_k);
        let entry = map.entry(h.chunk_id).or_insert_with(|| FusedCandidate {
            chunk_id: h.chunk_id,
            vector_score: None,
            bm25_score: None,
            rrf_score: 0.0,
            source: fallback_source.to_string(),
        });
        entry.bm25_score = Some(h.score);
        entry.rrf_score += contrib;
        if entry.vector_score.is_some() {
            entry.source = "HYBRID".to_string();
        } else {
            entry.source = h.source.clone();
        }
    }

    let mut out: Vec<FusedCandidate> = map.into_values().collect();
    out.sort_by(|a, b| {
        b.rrf_score
            .partial_cmp(&a.rrf_score)
            .unwrap_or(std::cmp::Ordering::Equal)
    });
    out
}

/// 从问句中提取用于 MySQL 降级 `LIKE` 召回的关键词片段（最多 5 个）。
pub fn extract_search_tokens(query: &str) -> Vec<String> {
    let trimmed = query.trim();
    if trimmed.is_empty() {
        return Vec::new();
    }
    let mut tokens: Vec<String> = trimmed
        .split(|c: char| {
            c.is_whitespace()
                || matches!(
                    c,
                    '，' | '。' | '？' | '！' | '、' | ',' | '.' | '?' | '!' | ';' | '；' | ':' | '：'
                )
        })
        .map(str::trim)
        .filter(|s| s.chars().count() >= 2)
        .map(ToString::to_string)
        .collect();
    tokens.sort_by_key(|s| std::cmp::Reverse(s.chars().count()));
    tokens.dedup();
    tokens.truncate(5);
    if tokens.is_empty() {
        tokens.push(trimmed.to_string());
    }
    tokens
}

async fn load_visible_bases(
    state: &KbState,
    caller: &KbCaller,
    visible_dept_ids: &HashSet<i64>,
    kb_id: Option<i64>,
) -> Result<Vec<VisibleBaseMeta>, GatewayError> {
    let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
        "SELECT id, name, acl_roles, acl_dept_ids, acl_user_ids, rag_top_k, \
         CAST(rag_vector_weight AS DOUBLE) AS rag_vector_weight, \
         CAST(rag_bm25_weight AS DOUBLE) AS rag_bm25_weight, \
         rag_rerank_enabled, \
         CAST(rag_rerank_threshold AS DOUBLE) AS rag_rerank_threshold, \
         rag_model_logic_code \
         FROM kb_base WHERE tenant_id = ",
    );
    qb.push_bind(caller.tenant_id);
    qb.push(" AND deleted = 0");
    if let Some(id) = kb_id {
        qb.push(" AND id = ").push_bind(id);
    }
    qb.push(" ORDER BY id DESC");

    let rows = qb
        .build()
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询知识库空间失败: {}", e)))?;

    if rows.is_empty() {
        return Ok(Vec::new());
    }

    let base_ids: Vec<i64> = rows.iter().map(|r| r.get::<i64, _>("id")).collect();
    let acl_dept_map = load_base_acl_depts(state, caller.tenant_id, &base_ids).await?;

    let mut out = Vec::new();
    for r in rows {
        let id: i64 = r.get("id");
        let acl_roles: Option<String> = r.try_get("acl_roles").ok().flatten();
        let legacy_dept_ids = parse_csv_i64(r.try_get::<Option<String>, _>("acl_dept_ids").ok().flatten().as_deref());
        let acl_user_ids = parse_csv_i64(r.try_get::<Option<String>, _>("acl_user_ids").ok().flatten().as_deref());
        let dept_ids = acl_dept_map
            .get(&id)
            .filter(|v| !v.is_empty())
            .cloned()
            .unwrap_or(legacy_dept_ids);

        if is_base_visible(
            caller,
            visible_dept_ids,
            acl_roles.as_deref(),
            &dept_ids,
            &acl_user_ids,
        ) {
            out.push(VisibleBaseMeta {
                id,
                name: r.get("name"),
                rag_top_k: r.try_get("rag_top_k").ok().flatten(),
                rag_vector_weight: r.try_get("rag_vector_weight").ok().flatten(),
                rag_bm25_weight: r.try_get("rag_bm25_weight").ok().flatten(),
                rag_rerank_enabled: r
                    .try_get::<Option<i8>, _>("rag_rerank_enabled")
                    .ok()
                    .flatten()
                    .map(|v| v != 0),
                rag_rerank_threshold: r.try_get("rag_rerank_threshold").ok().flatten(),
                rag_model_logic_code: r.try_get("rag_model_logic_code").ok().flatten(),
            });
        }
    }
    Ok(out)
}

async fn load_base_acl_depts(
    state: &KbState,
    tenant_id: i64,
    base_ids: &[i64],
) -> Result<HashMap<i64, Vec<i64>>, GatewayError> {
    if base_ids.is_empty() {
        return Ok(HashMap::new());
    }
    let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
        "SELECT kb_id, dept_id FROM kb_base_acl_dept WHERE tenant_id = ",
    );
    qb.push_bind(tenant_id);
    qb.push(" AND kb_id IN (");
    let mut sep = qb.separated(", ");
    for id in base_ids {
        sep.push_bind(*id);
    }
    sep.push_unseparated(")");

    let rows = qb
        .build()
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询空间部门ACL失败: {}", e)))?;

    let mut map: HashMap<i64, Vec<i64>> = HashMap::new();
    for r in rows {
        map.entry(r.get("kb_id")).or_default().push(r.get("dept_id"));
    }
    Ok(map)
}

async fn load_doc_acl_depts(
    state: &KbState,
    tenant_id: i64,
    doc_ids: &[i64],
) -> Result<HashMap<i64, Vec<i64>>, GatewayError> {
    if doc_ids.is_empty() {
        return Ok(HashMap::new());
    }
    let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
        "SELECT doc_id, dept_id FROM kb_document_acl_dept WHERE tenant_id = ",
    );
    qb.push_bind(tenant_id);
    qb.push(" AND doc_id IN (");
    let mut sep = qb.separated(", ");
    for id in doc_ids {
        sep.push_bind(*id);
    }
    sep.push_unseparated(")");

    let rows = qb
        .build()
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询文档部门ACL失败: {}", e)))?;

    let mut map: HashMap<i64, Vec<i64>> = HashMap::new();
    for r in rows {
        map.entry(r.get("doc_id")).or_default().push(r.get("dept_id"));
    }
    Ok(map)
}

async fn load_chunk_metadata(
    state: &KbState,
    tenant_id: i64,
    chunk_ids: &[i64],
) -> Result<HashMap<i64, ChunkMeta>, GatewayError> {
    if chunk_ids.is_empty() {
        return Ok(HashMap::new());
    }
    let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
        "SELECT c.id AS chunk_id, c.doc_id, c.kb_id, c.content, c.window_content, \
         d.title AS doc_title, d.category_id, d.dept_id, d.share_type, d.created_by \
         FROM kb_chunk c \
         INNER JOIN kb_document d ON d.id = c.doc_id AND d.tenant_id = c.tenant_id \
         WHERE c.tenant_id = ",
    );
    qb.push_bind(tenant_id);
    qb.push(" AND c.deleted = 0 AND d.deleted = 0 AND d.doc_status = 'ACTIVE' AND c.id IN (");
    let mut sep = qb.separated(", ");
    for id in chunk_ids {
        sep.push_bind(*id);
    }
    sep.push_unseparated(")");

    let rows = qb
        .build()
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("回查分块元数据失败: {}", e)))?;

    let mut map = HashMap::with_capacity(rows.len());
    for r in rows {
        let chunk_id: i64 = r.get("chunk_id");
        map.insert(
            chunk_id,
            ChunkMeta {
                chunk_id,
                doc_id: r.get("doc_id"),
                kb_id: r.get("kb_id"),
                doc_title: r.get("doc_title"),
                category_id: r.try_get("category_id").ok().flatten(),
                dept_id: r.try_get("dept_id").ok().flatten(),
                share_type: r
                    .try_get::<Option<String>, _>("share_type")
                    .ok()
                    .flatten()
                    .unwrap_or_else(|| "SELF_DEPT".to_string()),
                created_by: r.try_get("created_by").ok().flatten(),
                content: r.get("content"),
                window_content: r
                    .try_get::<Option<String>, _>("window_content")
                    .ok()
                    .flatten()
                    .unwrap_or_default(),
            },
        );
    }
    Ok(map)
}

async fn fallback_mysql_search(
    state: &KbState,
    tenant_id: i64,
    kb_ids: &[i64],
    query: &str,
    limit: usize,
) -> Result<Vec<EngineHit>, GatewayError> {
    let tokens = extract_search_tokens(query);
    if tokens.is_empty() || kb_ids.is_empty() {
        return Ok(Vec::new());
    }

    let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
        "SELECT c.id AS chunk_id, c.doc_id, c.kb_id, c.content \
         FROM kb_chunk c \
         INNER JOIN kb_document d ON d.id = c.doc_id AND d.tenant_id = c.tenant_id \
         WHERE c.tenant_id = ",
    );
    qb.push_bind(tenant_id);
    qb.push(" AND c.deleted = 0 AND d.deleted = 0 AND d.doc_status = 'ACTIVE' AND c.kb_id IN (");
    let mut sep = qb.separated(", ");
    for id in kb_ids {
        sep.push_bind(*id);
    }
    sep.push_unseparated(") AND (");
    for (idx, tok) in tokens.iter().enumerate() {
        if idx > 0 {
            qb.push(" OR ");
        }
        let like = format!("%{}%", gateway_kernel::sql_like_escape(tok));
        qb.push("c.content LIKE ")
            .push_bind(like.clone())
            .push(" ESCAPE '\\' OR d.title LIKE ")
            .push_bind(like)
            .push(" ESCAPE '\\'");
    }
    qb.push(") ORDER BY c.id DESC LIMIT ");
    qb.push_bind(limit.clamp(1, 60) as i64);

    let rows = qb
        .build()
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("MySQL 降级检索失败: {}", e)))?;

    let mut out = Vec::with_capacity(rows.len());
    for (idx, r) in rows.into_iter().enumerate() {
        let content: String = r.get("content");
        let matched = tokens.iter().filter(|t| content.contains(t.as_str())).count();
        let score = (matched as f64 + 1.0) / (idx as f64 + 2.0);
        out.push(EngineHit {
            chunk_id: r.get("chunk_id"),
            doc_id: r.get("doc_id"),
            kb_id: r.get("kb_id"),
            content,
            score,
            source: "MYSQL_FALLBACK".to_string(),
        });
    }
    out.sort_by(|a, b| {
        b.score
            .partial_cmp(&a.score)
            .unwrap_or(std::cmp::Ordering::Equal)
    });
    Ok(out)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn rrf_fusion_prefers_dual_branch_hits() {
        let vec_hits = vec![
            EngineHit {
                chunk_id: 1,
                doc_id: 10,
                kb_id: 100,
                content: "a".to_string(),
                score: 0.9,
                source: "VECTOR".to_string(),
            },
            EngineHit {
                chunk_id: 2,
                doc_id: 10,
                kb_id: 100,
                content: "b".to_string(),
                score: 0.85,
                source: "VECTOR".to_string(),
            },
        ];
        let bm25_hits = vec![EngineHit {
            chunk_id: 2,
            doc_id: 10,
            kb_id: 100,
            content: "b".to_string(),
            score: 12.0,
            source: "BM25".to_string(),
        }];

        let fused = fuse_rrf(&vec_hits, &bm25_hits, 0.55, 0.45, 60.0, "HYBRID");
        assert_eq!(fused.len(), 2);
        assert_eq!(fused[0].chunk_id, 2);
        assert_eq!(fused[0].source, "HYBRID");
    }

    #[test]
    fn extract_search_tokens_splits_chinese_and_punctuation() {
        let tokens = extract_search_tokens("报销流程是什么？差旅标准怎么算！");
        assert_eq!(tokens.len(), 2);
        assert!(tokens.iter().any(|t| t.contains("报销流程")));
    }
}
