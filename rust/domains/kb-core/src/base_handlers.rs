//! 知识库空间（`/api/kb/bases`）与文档分类树（`/api/kb/categories`）处理器。
//!
//! 1:1 对齐 Java `KbBaseController` 与 `KbCategoryController`，并完整兼容 `kb_base_acl_dept` 中间表（V12）
//! 与空间级 RAG 策略参数（V9 / V13）。

use crate::acl::{
    extract_kb_caller, fetch_user_dept_scope, format_csv_i64, is_base_visible, parse_csv_i64,
    KbCaller,
};
use crate::KbState;
use admin_infra::{next_snowflake_id, PageResult};
use axum::extract::{Path, Query, State};
use axum::http::HeaderMap;
use axum::routing::{get, post};
use axum::{Json, Router};
use chrono::NaiveDateTime;
use gateway_kernel::{ApiResponse, GatewayError};
use serde::{Deserialize, Serialize};
use sqlx::{MySql, QueryBuilder, Row};
use std::collections::HashMap;
use std::sync::Arc;

/// 注册 `/api/kb/bases/**` 与 `/api/kb/categories/**` 路由。
pub fn routes(state: Arc<KbState>) -> Router {
    Router::new()
        .route("/api/kb/bases", post(create_base).get(page_bases_get))
        .route("/api/kb/bases/list", post(page_bases_post))
        .route(
            "/api/kb/bases/visible-tree",
            get(visible_tree).post(visible_tree),
        )
        .route(
            "/api/kb/bases/:id",
            get(get_base).put(update_base).delete(delete_base),
        )
        .route("/api/kb/bases/:id/detail", get(get_base).post(get_base))
        .route("/api/kb/bases/:id/update", post(update_base).put(update_base))
        .route(
            "/api/kb/bases/:id/delete",
            post(delete_base).delete(delete_base),
        )
        .route("/api/kb/categories", post(create_category))
        .route(
            "/api/kb/categories/tree",
            get(category_tree_get).post(category_tree_post),
        )
        .route(
            "/api/kb/categories/:id",
            axum::routing::put(update_category).delete(delete_category),
        )
        .route(
            "/api/kb/categories/:id/update",
            post(update_category).put(update_category),
        )
        .route(
            "/api/kb/categories/:id/delete",
            post(delete_category).delete(delete_category),
        )
        .with_state(state)
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct KbBaseReq {
    pub name: String,
    pub description: Option<String>,
    pub acl_roles: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_vec_i64_flex")]
    pub acl_dept_ids: Option<Vec<i64>>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_vec_i64_flex")]
    pub acl_user_ids: Option<Vec<i64>>,
    pub security_level: Option<String>,
    pub auto_publish_wiki: Option<bool>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub rag_chunk_size: Option<i32>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub rag_chunk_overlap: Option<i32>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub rag_top_k: Option<i32>,
    pub rag_vector_weight: Option<f64>,
    pub rag_bm25_weight: Option<f64>,
    pub rag_rerank_enabled: Option<bool>,
    pub rag_rerank_threshold: Option<f64>,
    pub rag_model_logic_code: Option<String>,
}

#[derive(Debug, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct KbBaseQuery {
    #[serde(default = "default_page")]
    pub page_num: i64,
    #[serde(default = "default_size")]
    pub page_size: i64,
    pub keyword: Option<String>,
}

fn default_page() -> i64 {
    1
}
fn default_size() -> i64 {
    20
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CategoryReq {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub kb_id: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub parent_id: Option<i64>,
    pub name: String,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub sort_order: Option<i32>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CategoryTreeQuery {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub kb_id: i64,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct CategoryNode {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub id: i64,
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub kb_id: i64,
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub parent_id: i64,
    pub name: String,
    pub sort_order: i32,
    pub children: Vec<CategoryNode>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct VisibleSpaceTreeNode {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub id: i64,
    pub name: String,
    pub description: Option<String>,
    pub categories: Vec<CategoryNode>,
    pub acl_dept_id_list: Vec<i64>,
}

const SELECT_BASE_COLUMNS: &str = "id, tenant_id, name, description, acl_roles, acl_dept_ids, acl_user_ids, \
     security_level, auto_publish_wiki, rag_chunk_size, rag_chunk_overlap, rag_top_k, \
     CAST(rag_vector_weight AS DOUBLE) AS rag_vector_weight, \
     CAST(rag_bm25_weight AS DOUBLE) AS rag_bm25_weight, \
     rag_rerank_enabled, \
     CAST(rag_rerank_threshold AS DOUBLE) AS rag_rerank_threshold, \
     rag_model_logic_code, created_by, updated_by, created_at, updated_at";

pub(crate) fn map_base_row(
    r: &sqlx::mysql::MySqlRow,
    join_depts: Option<&[i64]>,
) -> serde_json::Value {
    let csv_depts = parse_csv_i64(
        r.try_get::<Option<String>, _>("acl_dept_ids")
            .ok()
            .flatten()
            .as_deref(),
    );
    let effective_depts = match join_depts {
        Some(list) if !list.is_empty() => list.to_vec(),
        _ => csv_depts,
    };
    let user_ids = parse_csv_i64(
        r.try_get::<Option<String>, _>("acl_user_ids")
            .ok()
            .flatten()
            .as_deref(),
    );

    serde_json::json!({
        "id": r.try_get::<i64, _>("id").unwrap_or_default().to_string(),
        "tenantId": r.try_get::<i64, _>("tenant_id").unwrap_or(1),
        "name": r.try_get::<String, _>("name").unwrap_or_default(),
        "description": r.try_get::<Option<String>, _>("description").ok().flatten(),
        "aclRoles": r.try_get::<Option<String>, _>("acl_roles").ok().flatten(),
        "aclDeptIds": r.try_get::<Option<String>, _>("acl_dept_ids").ok().flatten(),
        "aclDeptIdList": effective_depts,
        "aclUserIds": r.try_get::<Option<String>, _>("acl_user_ids").ok().flatten(),
        "aclUserIdList": user_ids,
        "securityLevel": r.try_get::<String, _>("security_level").unwrap_or_else(|_| "NORMAL".to_string()),
        "autoPublishWiki": r.try_get::<i8, _>("auto_publish_wiki").unwrap_or(0) == 1,
        "ragChunkSize": r.try_get::<i32, _>("rag_chunk_size").unwrap_or(300),
        "ragChunkOverlap": r.try_get::<i32, _>("rag_chunk_overlap").unwrap_or(40),
        "ragTopK": r.try_get::<i32, _>("rag_top_k").unwrap_or(5),
        "ragVectorWeight": r.try_get::<f64, _>("rag_vector_weight").unwrap_or(0.60),
        "ragBm25Weight": r.try_get::<f64, _>("rag_bm25_weight").unwrap_or(0.40),
        "ragRerankEnabled": r.try_get::<i8, _>("rag_rerank_enabled").unwrap_or(1) == 1,
        "ragRerankThreshold": r.try_get::<f64, _>("rag_rerank_threshold").unwrap_or(0.35),
        "ragModelLogicCode": r.try_get::<Option<String>, _>("rag_model_logic_code").ok().flatten(),
        "createdBy": r.try_get::<Option<i64>, _>("created_by").ok().flatten(),
        "updatedBy": r.try_get::<Option<i64>, _>("updated_by").ok().flatten(),
        "createdAt": r.try_get::<NaiveDateTime, _>("created_at").ok().map(|dt| dt.format("%Y-%m-%d %H:%M:%S").to_string()),
        "updatedAt": r.try_get::<NaiveDateTime, _>("updated_at").ok().map(|dt| dt.format("%Y-%m-%d %H:%M:%S").to_string()),
    })
}

async fn load_base_acl_dept_map(
    state: &KbState,
    tenant_id: i64,
    kb_ids: &[i64],
) -> HashMap<i64, Vec<i64>> {
    let mut map: HashMap<i64, Vec<i64>> = HashMap::new();
    if kb_ids.is_empty() {
        return map;
    }
    let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
        "SELECT kb_id, dept_id FROM kb_base_acl_dept WHERE tenant_id = ",
    );
    qb.push_bind(tenant_id);
    qb.push(" AND kb_id IN (");
    let mut sep = qb.separated(", ");
    for id in kb_ids {
        sep.push_bind(*id);
    }
    sep.push_unseparated(")");
    if let Ok(rows) = qb.build().fetch_all(&state.db).await {
        for r in rows {
            if let (Ok(kid), Ok(did)) = (r.try_get::<i64, _>("kb_id"), r.try_get::<i64, _>("dept_id")) {
                map.entry(kid).or_default().push(did);
            }
        }
    }
    map
}

async fn sync_base_acl_depts(
    tx: &mut sqlx::Transaction<'_, MySql>,
    tenant_id: i64,
    kb_id: i64,
    dept_ids: &[i64],
) -> Result<(), GatewayError> {
    sqlx::query("DELETE FROM kb_base_acl_dept WHERE tenant_id = ? AND kb_id = ?")
        .bind(tenant_id)
        .bind(kb_id)
        .execute(&mut **tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("clear kb_base_acl_dept failed: {}", e)))?;

    let mut clean: Vec<i64> = dept_ids.iter().copied().filter(|&v| v > 0).collect();
    clean.sort_unstable();
    clean.dedup();
    for did in clean {
        sqlx::query(
            "INSERT IGNORE INTO kb_base_acl_dept (id, tenant_id, kb_id, dept_id, created_at) \
             VALUES (?, ?, ?, ?, NOW())",
        )
        .bind(next_snowflake_id())
        .bind(tenant_id)
        .bind(kb_id)
        .bind(did)
        .execute(&mut **tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("insert kb_base_acl_dept failed: {}", e)))?;
    }
    Ok(())
}

async fn create_base(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Json(req): Json<KbBaseReq>,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let name = req.name.trim();
    if name.is_empty() || name.chars().count() > 128 {
        return Err(GatewayError::BadRequest("知识库名称不能为空且不能超过128字符".to_string()));
    }

    let id = next_snowflake_id();
    let dept_ids = req.acl_dept_ids.clone().unwrap_or_default();
    let user_ids = req.acl_user_ids.clone().unwrap_or_default();
    let dept_csv = format_csv_i64(&dept_ids);
    let user_csv = format_csv_i64(&user_ids);
    let sec_level = req
        .security_level
        .as_deref()
        .map(str::trim)
        .filter(|s| matches!(*s, "NORMAL" | "HIGH" | "STRICT"))
        .unwrap_or("NORMAL");
    let chunk_size = req.rag_chunk_size.unwrap_or(300).clamp(100, 2000);
    let chunk_overlap = req.rag_chunk_overlap.unwrap_or(40).clamp(0, 500);
    let top_k = req.rag_top_k.unwrap_or(5).clamp(1, 20);
    let vec_w = req.rag_vector_weight.unwrap_or(0.60).clamp(0.0, 1.0);
    let bm_w = req.rag_bm25_weight.unwrap_or(0.40).clamp(0.0, 1.0);
    let rerank_enabled = if req.rag_rerank_enabled.unwrap_or(true) { 1i8 } else { 0i8 };
    let rerank_threshold = req.rag_rerank_threshold.unwrap_or(0.35).clamp(0.0, 1.0);
    let auto_pub = if req.auto_publish_wiki.unwrap_or(false) { 1i8 } else { 0i8 };
    let model_code = req
        .rag_model_logic_code
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .unwrap_or("chat-fast");

    let mut tx = state
        .db
        .begin()
        .await
        .map_err(|e| GatewayError::Internal(format!("begin tx failed: {}", e)))?;

    sqlx::query(
        "INSERT INTO kb_base \
         (id, tenant_id, name, description, acl_roles, acl_dept_ids, acl_user_ids, security_level, \
          auto_publish_wiki, rag_chunk_size, rag_chunk_overlap, rag_top_k, rag_vector_weight, \
          rag_bm25_weight, rag_rerank_enabled, rag_rerank_threshold, rag_model_logic_code, \
          deleted, created_by, updated_by, created_at, updated_at) \
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, ?, NOW(3), NOW(3))",
    )
    .bind(id)
    .bind(caller.tenant_id)
    .bind(name)
    .bind(req.description.as_deref())
    .bind(req.acl_roles.as_deref())
    .bind(dept_csv.as_deref())
    .bind(user_csv.as_deref())
    .bind(sec_level)
    .bind(auto_pub)
    .bind(chunk_size)
    .bind(chunk_overlap)
    .bind(top_k)
    .bind(vec_w)
    .bind(bm_w)
    .bind(rerank_enabled)
    .bind(rerank_threshold)
    .bind(model_code)
    .bind(caller.user_id)
    .bind(caller.user_id)
    .execute(&mut *tx)
    .await
    .map_err(|e| GatewayError::BadRequest(format!("创建知识库失败(可能重名): {}", e)))?;

    sync_base_acl_depts(&mut tx, caller.tenant_id, id, &dept_ids).await?;
    tx.commit()
        .await
        .map_err(|e| GatewayError::Internal(format!("commit tx failed: {}", e)))?;

    get_base_by_id(&state, caller.tenant_id, id).await
}

/// 校验知识库空间存在且对当前调用方可见（返回空间 `acl_roles`）。
pub(crate) async fn ensure_base_visible(
    state: &KbState,
    headers: &HeaderMap,
    caller: &KbCaller,
    kb_id: i64,
) -> Result<Option<String>, GatewayError> {
    let row = sqlx::query(
        "SELECT acl_roles, acl_dept_ids, acl_user_ids \
         FROM kb_base WHERE id = ? AND tenant_id = ? AND deleted = 0 LIMIT 1",
    )
    .bind(kb_id)
    .bind(caller.tenant_id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query kb_base failed: {}", e)))?
    .ok_or_else(|| GatewayError::NotFound("知识库空间不存在".to_string()))?;

    let acl_roles: Option<String> = row.try_get("acl_roles").ok().flatten();
    if caller.is_super_admin {
        return Ok(acl_roles);
    }

    let visible_depts = fetch_user_dept_scope(
        &state.http,
        &state.config.admin_core_url,
        headers,
        &state.internal_auth,
        caller.user_id,
    )
    .await;
    let dept_map = load_base_acl_dept_map(state, caller.tenant_id, &[kb_id]).await;
    let acl_depts = dept_map.get(&kb_id).cloned().unwrap_or_else(|| {
        parse_csv_i64(
            row.try_get::<Option<String>, _>("acl_dept_ids")
                .ok()
                .flatten()
                .as_deref(),
        )
    });
    let acl_users = parse_csv_i64(
        row.try_get::<Option<String>, _>("acl_user_ids")
            .ok()
            .flatten()
            .as_deref(),
    );

    if !is_base_visible(caller, &visible_depts, acl_roles.as_deref(), &acl_depts, &acl_users) {
        return Err(GatewayError::Forbidden("无权操作该知识库空间".to_string()));
    }
    Ok(acl_roles)
}

async fn update_base(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
    Json(req): Json<KbBaseReq>,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let name = req.name.trim();
    if name.is_empty() || name.chars().count() > 128 {
        return Err(GatewayError::BadRequest("知识库名称不能为空且不能超过128字符".to_string()));
    }
    ensure_base_visible(&state, &headers, &caller, id).await?;

    let dept_csv = req.acl_dept_ids.as_deref().and_then(format_csv_i64);
    let user_csv = req.acl_user_ids.as_deref().and_then(format_csv_i64);
    let auto_pub = req.auto_publish_wiki.map(|b| if b { 1i8 } else { 0i8 });
    let rerank_enabled = req.rag_rerank_enabled.map(|b| if b { 1i8 } else { 0i8 });

    let mut tx = state
        .db
        .begin()
        .await
        .map_err(|e| GatewayError::Internal(format!("begin tx failed: {}", e)))?;

    let res = sqlx::query(
        "UPDATE kb_base SET \
         name = ?, \
         description = COALESCE(?, description), \
         acl_roles = COALESCE(?, acl_roles), \
         acl_dept_ids = COALESCE(?, acl_dept_ids), \
         acl_user_ids = COALESCE(?, acl_user_ids), \
         security_level = COALESCE(?, security_level), \
         auto_publish_wiki = COALESCE(?, auto_publish_wiki), \
         rag_chunk_size = COALESCE(?, rag_chunk_size), \
         rag_chunk_overlap = COALESCE(?, rag_chunk_overlap), \
         rag_top_k = COALESCE(?, rag_top_k), \
         rag_vector_weight = COALESCE(?, rag_vector_weight), \
         rag_bm25_weight = COALESCE(?, rag_bm25_weight), \
         rag_rerank_enabled = COALESCE(?, rag_rerank_enabled), \
         rag_rerank_threshold = COALESCE(?, rag_rerank_threshold), \
         rag_model_logic_code = COALESCE(?, rag_model_logic_code), \
         updated_by = ?, updated_at = NOW(3) \
         WHERE id = ? AND tenant_id = ? AND deleted = 0",
    )
    .bind(name)
    .bind(req.description.as_deref())
    .bind(req.acl_roles.as_deref())
    .bind(dept_csv.as_deref())
    .bind(user_csv.as_deref())
    .bind(req.security_level.as_deref())
    .bind(auto_pub)
    .bind(req.rag_chunk_size.map(|v| v.clamp(100, 2000)))
    .bind(req.rag_chunk_overlap.map(|v| v.clamp(0, 500)))
    .bind(req.rag_top_k.map(|v| v.clamp(1, 20)))
    .bind(req.rag_vector_weight.map(|v| v.clamp(0.0, 1.0)))
    .bind(req.rag_bm25_weight.map(|v| v.clamp(0.0, 1.0)))
    .bind(rerank_enabled)
    .bind(req.rag_rerank_threshold.map(|v| v.clamp(0.0, 1.0)))
    .bind(req.rag_model_logic_code.as_deref())
    .bind(caller.user_id)
    .bind(id)
    .bind(caller.tenant_id)
    .execute(&mut *tx)
    .await
    .map_err(|e| GatewayError::Internal(format!("update kb_base failed: {}", e)))?;

    if res.rows_affected() == 0 {
        return Err(GatewayError::NotFound("知识库空间不存在".to_string()));
    }

    if let Some(ref d_ids) = req.acl_dept_ids {
        sync_base_acl_depts(&mut tx, caller.tenant_id, id, d_ids).await?;
    }
    tx.commit()
        .await
        .map_err(|e| GatewayError::Internal(format!("commit tx failed: {}", e)))?;

    get_base_by_id(&state, caller.tenant_id, id).await
}

async fn delete_base(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    ensure_base_visible(&state, &headers, &caller, id).await?;

    let cat_cnt: i64 = sqlx::query_scalar(
        "SELECT COUNT(*) FROM kb_category WHERE tenant_id = ? AND kb_id = ? AND deleted = 0",
    )
    .bind(caller.tenant_id)
    .bind(id)
    .fetch_one(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query kb_category count failed: {}", e)))?;
    if cat_cnt > 0 {
        return Err(GatewayError::BadRequest("该知识库下存在分类，无法删除".to_string()));
    }

    let doc_cnt: i64 = sqlx::query_scalar(
        "SELECT COUNT(*) FROM kb_document WHERE tenant_id = ? AND kb_id = ? AND deleted = 0",
    )
    .bind(caller.tenant_id)
    .bind(id)
    .fetch_one(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query kb_document count failed: {}", e)))?;
    if doc_cnt > 0 {
        return Err(GatewayError::BadRequest("该知识库下存在文档，无法删除".to_string()));
    }

    let mut tx = state
        .db
        .begin()
        .await
        .map_err(|e| GatewayError::Internal(format!("begin tx failed: {}", e)))?;

    let res = sqlx::query(
        "UPDATE kb_base SET deleted = id, updated_by = ?, updated_at = NOW(3) \
         WHERE id = ? AND tenant_id = ? AND deleted = 0",
    )
    .bind(caller.user_id)
    .bind(id)
    .bind(caller.tenant_id)
    .execute(&mut *tx)
    .await
    .map_err(|e| GatewayError::Internal(format!("delete kb_base failed: {}", e)))?;

    if res.rows_affected() == 0 {
        return Err(GatewayError::NotFound("知识库空间不存在".to_string()));
    }

    sqlx::query("DELETE FROM kb_base_acl_dept WHERE tenant_id = ? AND kb_id = ?")
        .bind(caller.tenant_id)
        .bind(id)
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("clear kb_base_acl_dept failed: {}", e)))?;

    tx.commit()
        .await
        .map_err(|e| GatewayError::Internal(format!("commit tx failed: {}", e)))?;

    Ok(Json(ApiResponse::ok(())))
}

async fn get_base(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let visible_depts = fetch_user_dept_scope(
        &state.http,
        &state.config.admin_core_url,
        &headers,
        &state.internal_auth,
        caller.user_id,
    )
    .await;

    let sql = format!(
        "SELECT {} FROM kb_base WHERE id = ? AND tenant_id = ? AND deleted = 0 LIMIT 1",
        SELECT_BASE_COLUMNS
    );
    let row = sqlx::query(&sql)
        .bind(id)
        .bind(caller.tenant_id)
        .fetch_optional(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("query kb_base failed: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound("知识库空间不存在".to_string()))?;

    let dept_map = load_base_acl_dept_map(&state, caller.tenant_id, &[id]).await;
    let acl_depts = dept_map.get(&id).cloned().unwrap_or_else(|| {
        parse_csv_i64(
            row.try_get::<Option<String>, _>("acl_dept_ids")
                .ok()
                .flatten()
                .as_deref(),
        )
    });
    let acl_users = parse_csv_i64(
        row.try_get::<Option<String>, _>("acl_user_ids")
            .ok()
            .flatten()
            .as_deref(),
    );
    let acl_roles = row.try_get::<Option<String>, _>("acl_roles").ok().flatten();

    if !is_base_visible(&caller, &visible_depts, acl_roles.as_deref(), &acl_depts, &acl_users) {
        return Err(GatewayError::Forbidden("无权访问该知识库空间".to_string()));
    }

    Ok(Json(ApiResponse::ok(map_base_row(&row, Some(&acl_depts)))))
}

async fn get_base_by_id(
    state: &KbState,
    tenant_id: i64,
    id: i64,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let sql = format!(
        "SELECT {} FROM kb_base WHERE id = ? AND tenant_id = ? AND deleted = 0 LIMIT 1",
        SELECT_BASE_COLUMNS
    );
    let row = sqlx::query(&sql)
        .bind(id)
        .bind(tenant_id)
        .fetch_optional(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("query kb_base failed: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound("知识库空间不存在".to_string()))?;
    let dept_map = load_base_acl_dept_map(state, tenant_id, &[id]).await;
    Ok(Json(ApiResponse::ok(map_base_row(
        &row,
        dept_map.get(&id).map(Vec::as_slice),
    ))))
}

async fn page_bases_get(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Query(q): Query<KbBaseQuery>,
) -> Result<Json<ApiResponse<PageResult<serde_json::Value>>>, GatewayError> {
    page_bases_impl(&state, &headers, q).await
}

async fn page_bases_post(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    body: Option<Json<KbBaseQuery>>,
) -> Result<Json<ApiResponse<PageResult<serde_json::Value>>>, GatewayError> {
    page_bases_impl(&state, &headers, body.map(|b| b.0).unwrap_or_default()).await
}

async fn page_bases_impl(
    state: &KbState,
    headers: &HeaderMap,
    q: KbBaseQuery,
) -> Result<Json<ApiResponse<PageResult<serde_json::Value>>>, GatewayError> {
    let caller = extract_kb_caller(headers, &state.internal_auth, state.config.default_tenant_id)?;
    let visible_depts = fetch_user_dept_scope(
        &state.http,
        &state.config.admin_core_url,
        headers,
        &state.internal_auth,
        caller.user_id,
    )
    .await;

    let kw = gateway_kernel::sql_like_contains(q.keyword.as_deref());

    let sql = format!(
        "SELECT {} FROM kb_base \
         WHERE tenant_id = ? AND deleted = 0 \
           AND (? IS NULL OR name LIKE ? ESCAPE '\\\\' OR description LIKE ? ESCAPE '\\\\') \
         ORDER BY created_at DESC, id DESC",
        SELECT_BASE_COLUMNS
    );
    let rows = sqlx::query(&sql)
        .bind(caller.tenant_id)
        .bind(kw.as_deref())
        .bind(kw.as_deref())
        .bind(kw.as_deref())
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("list kb_base failed: {}", e)))?;

    let all_ids: Vec<i64> = rows
        .iter()
        .filter_map(|r| r.try_get::<i64, _>("id").ok())
        .collect();
    let dept_map = load_base_acl_dept_map(state, caller.tenant_id, &all_ids).await;

    let mut visible = Vec::new();
    for r in &rows {
        let bid: i64 = r.try_get("id").unwrap_or_default();
        let acl_depts = dept_map.get(&bid).cloned().unwrap_or_else(|| {
            parse_csv_i64(
                r.try_get::<Option<String>, _>("acl_dept_ids")
                    .ok()
                    .flatten()
                    .as_deref(),
            )
        });
        let acl_users = parse_csv_i64(
            r.try_get::<Option<String>, _>("acl_user_ids")
                .ok()
                .flatten()
                .as_deref(),
        );
        let acl_roles = r.try_get::<Option<String>, _>("acl_roles").ok().flatten();

        if is_base_visible(&caller, &visible_depts, acl_roles.as_deref(), &acl_depts, &acl_users) {
            visible.push(map_base_row(r, Some(&acl_depts)));
        }
    }

    let total = visible.len() as i64;
    let bounds = gateway_kernel::PageBounds::from_i64(q.page_num, q.page_size, 200);
    let (page, size, start) = (bounds.page, bounds.size, bounds.offset as usize);
    let records = visible.into_iter().skip(start).take(size as usize).collect();

    Ok(Json(ApiResponse::ok(PageResult::of(records, total, page, size))))
}

async fn visible_tree(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<Vec<VisibleSpaceTreeNode>>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let visible_depts = fetch_user_dept_scope(
        &state.http,
        &state.config.admin_core_url,
        &headers,
        &state.internal_auth,
        caller.user_id,
    )
    .await;

    let bases = sqlx::query(
        "SELECT id, name, description, acl_roles, acl_dept_ids, acl_user_ids \
         FROM kb_base WHERE tenant_id = ? AND deleted = 0 ORDER BY created_at DESC, id DESC",
    )
    .bind(caller.tenant_id)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query kb_base failed: {}", e)))?;

    let all_ids: Vec<i64> = bases
        .iter()
        .filter_map(|r| r.try_get::<i64, _>("id").ok())
        .collect();
    let dept_map = load_base_acl_dept_map(&state, caller.tenant_id, &all_ids).await;

    let mut nodes = Vec::new();
    for b in bases {
        let bid: i64 = b.try_get("id").unwrap_or_default();
        let acl_depts = dept_map.get(&bid).cloned().unwrap_or_else(|| {
            parse_csv_i64(
                b.try_get::<Option<String>, _>("acl_dept_ids")
                    .ok()
                    .flatten()
                    .as_deref(),
            )
        });
        let acl_users = parse_csv_i64(
            b.try_get::<Option<String>, _>("acl_user_ids")
                .ok()
                .flatten()
                .as_deref(),
        );
        let acl_roles = b.try_get::<Option<String>, _>("acl_roles").ok().flatten();
        if !is_base_visible(&caller, &visible_depts, acl_roles.as_deref(), &acl_depts, &acl_users) {
            continue;
        }
        let cats = load_category_tree(&state, caller.tenant_id, bid).await?;
        nodes.push(VisibleSpaceTreeNode {
            id: bid,
            name: b.try_get("name").unwrap_or_default(),
            description: b.try_get("description").ok().flatten(),
            categories: cats,
            acl_dept_id_list: acl_depts,
        });
    }

    Ok(Json(ApiResponse::ok(nodes)))
}

async fn category_tree_get(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Query(q): Query<CategoryTreeQuery>,
) -> Result<Json<ApiResponse<Vec<CategoryNode>>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let tree = load_category_tree(&state, caller.tenant_id, q.kb_id).await?;
    Ok(Json(ApiResponse::ok(tree)))
}

async fn category_tree_post(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Json(q): Json<CategoryTreeQuery>,
) -> Result<Json<ApiResponse<Vec<CategoryNode>>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let tree = load_category_tree(&state, caller.tenant_id, q.kb_id).await?;
    Ok(Json(ApiResponse::ok(tree)))
}

async fn load_category_tree(
    state: &KbState,
    tenant_id: i64,
    kb_id: i64,
) -> Result<Vec<CategoryNode>, GatewayError> {
    let rows = sqlx::query(
        "SELECT id, kb_id, parent_id, name, sort_order FROM kb_category \
         WHERE tenant_id = ? AND kb_id = ? AND deleted = 0 ORDER BY sort_order ASC, id ASC",
    )
    .bind(tenant_id)
    .bind(kb_id)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query kb_category failed: {}", e)))?;

    let flat: Vec<CategoryNode> = rows
        .iter()
        .map(|r| CategoryNode {
            id: r.try_get("id").unwrap_or_default(),
            kb_id: r.try_get("kb_id").unwrap_or(kb_id),
            parent_id: r.try_get("parent_id").unwrap_or(0),
            name: r.try_get("name").unwrap_or_default(),
            sort_order: r.try_get("sort_order").unwrap_or(0),
            children: Vec::new(),
        })
        .collect();

    Ok(build_category_forest(flat))
}

pub fn build_category_forest(flat: Vec<CategoryNode>) -> Vec<CategoryNode> {
    let mut by_parent: HashMap<i64, Vec<CategoryNode>> = HashMap::new();
    for node in flat {
        by_parent.entry(node.parent_id).or_default().push(node);
    }
    attach_children(0, &mut by_parent)
}

fn attach_children(
    parent_id: i64,
    by_parent: &mut HashMap<i64, Vec<CategoryNode>>,
) -> Vec<CategoryNode> {
    let Some(mut list) = by_parent.remove(&parent_id) else {
        return Vec::new();
    };
    for node in &mut list {
        node.children = attach_children(node.id, by_parent);
    }
    list
}

async fn create_category(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Json(req): Json<CategoryReq>,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let kb_id = req
        .kb_id
        .filter(|&v| v > 0)
        .ok_or_else(|| GatewayError::BadRequest("kbId 不能为空".to_string()))?;
    let name = req.name.trim();
    if name.is_empty() || name.chars().count() > 128 {
        return Err(GatewayError::BadRequest("分类名称不能为空且不超过128字符".to_string()));
    }
    ensure_base_visible(&state, &headers, &caller, kb_id).await?;
    let parent_id = req.parent_id.unwrap_or(0).max(0);
    let ancestors = if parent_id == 0 {
        "0".to_string()
    } else {
        let p_anc: Option<String> = sqlx::query_scalar(
            "SELECT ancestors FROM kb_category WHERE id = ? AND tenant_id = ? AND kb_id = ? AND deleted = 0 LIMIT 1",
        )
        .bind(parent_id)
        .bind(caller.tenant_id)
        .bind(kb_id)
        .fetch_optional(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("query parent category failed: {}", e)))?;
        let Some(anc) = p_anc else {
            return Err(GatewayError::NotFound("父分类不存在".to_string()));
        };
        format!("{},{}", anc, parent_id)
    };

    let id = next_snowflake_id();
    let sort_order = req.sort_order.unwrap_or(0);
    sqlx::query(
        "INSERT INTO kb_category \
         (id, tenant_id, kb_id, parent_id, ancestors, name, sort_order, deleted, created_by, updated_by, created_at, updated_at) \
         VALUES (?, ?, ?, ?, ?, ?, ?, 0, ?, ?, NOW(3), NOW(3))",
    )
    .bind(id)
    .bind(caller.tenant_id)
    .bind(kb_id)
    .bind(parent_id)
    .bind(&ancestors)
    .bind(name)
    .bind(sort_order)
    .bind(caller.user_id)
    .bind(caller.user_id)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::BadRequest(format!("创建分类失败(可能同级重名): {}", e)))?;

    Ok(Json(ApiResponse::ok(serde_json::json!({
        "id": id,
        "tenantId": caller.tenant_id,
        "kbId": kb_id,
        "parentId": parent_id,
        "ancestors": ancestors,
        "name": name,
        "sortOrder": sort_order
    }))))
}

async fn update_category(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
    Json(req): Json<CategoryReq>,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let name = req.name.trim();
    if name.is_empty() || name.chars().count() > 128 {
        return Err(GatewayError::BadRequest("分类名称不能为空且不超过128字符".to_string()));
    }

    let existing = sqlx::query(
        "SELECT kb_id, parent_id, ancestors FROM kb_category WHERE id = ? AND tenant_id = ? AND deleted = 0 LIMIT 1",
    )
    .bind(id)
    .bind(caller.tenant_id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query kb_category failed: {}", e)))?
    .ok_or_else(|| GatewayError::NotFound("分类不存在".to_string()))?;

    let kb_id: i64 = existing.get("kb_id");
    let old_parent_id: i64 = existing.get("parent_id");
    let old_ancestors: String = existing.get("ancestors");
    ensure_base_visible(&state, &headers, &caller, kb_id).await?;

    let mut new_parent_id = old_parent_id;
    let mut new_ancestors = old_ancestors.clone();
    let mut reparented = false;

    if let Some(req_parent) = req.parent_id {
        let candidate_parent = req_parent.max(0);
        if candidate_parent == id {
            return Err(GatewayError::BadRequest("不能将分类设为自身的父分类".to_string()));
        }
        if candidate_parent != old_parent_id {
            new_parent_id = candidate_parent;
            new_ancestors = if candidate_parent == 0 {
                "0".to_string()
            } else {
                let p_anc: Option<String> = sqlx::query_scalar(
                    "SELECT ancestors FROM kb_category WHERE id = ? AND tenant_id = ? AND kb_id = ? AND deleted = 0 LIMIT 1",
                )
                .bind(candidate_parent)
                .bind(caller.tenant_id)
                .bind(kb_id)
                .fetch_optional(&state.db)
                .await
                .map_err(|e| GatewayError::Internal(format!("query parent category failed: {}", e)))?;
                let Some(anc) = p_anc else {
                    return Err(GatewayError::NotFound("父分类不存在".to_string()));
                };
                let id_str = id.to_string();
                if anc.split(',').any(|seg| seg == id_str) {
                    return Err(GatewayError::BadRequest("不能将分类移动到其子分类下".to_string()));
                }
                format!("{},{}", anc, candidate_parent)
            };
            reparented = true;
        }
    }

    let mut tx = state
        .db
        .begin()
        .await
        .map_err(|e| GatewayError::Internal(format!("begin tx failed: {}", e)))?;

    let res = sqlx::query(
        "UPDATE kb_category SET name = ?, parent_id = ?, ancestors = ?, sort_order = COALESCE(?, sort_order), \
         updated_by = ?, updated_at = NOW(3) \
         WHERE id = ? AND tenant_id = ? AND deleted = 0",
    )
    .bind(name)
    .bind(new_parent_id)
    .bind(&new_ancestors)
    .bind(req.sort_order)
    .bind(caller.user_id)
    .bind(id)
    .bind(caller.tenant_id)
    .execute(&mut *tx)
    .await
    .map_err(|e| GatewayError::Internal(format!("update kb_category failed: {}", e)))?;

    if res.rows_affected() == 0 {
        return Err(GatewayError::NotFound("分类不存在".to_string()));
    }

    if reparented {
        let old_prefix = format!("{},{}", old_ancestors, id);
        let new_prefix = format!("{},{}", new_ancestors, id);
        let like_pattern = format!("{},%", old_prefix);
        let descendants = sqlx::query(
            "SELECT id, ancestors FROM kb_category \
             WHERE tenant_id = ? AND kb_id = ? AND deleted = 0 AND (ancestors = ? OR ancestors LIKE ?)",
        )
        .bind(caller.tenant_id)
        .bind(kb_id)
        .bind(&old_prefix)
        .bind(&like_pattern)
        .fetch_all(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("query descendant categories failed: {}", e)))?;

        for row in descendants {
            let child_id: i64 = row.get("id");
            let child_anc: String = row.get("ancestors");
            let updated_anc = if child_anc == old_prefix {
                new_prefix.clone()
            } else if let Some(rest) = child_anc.strip_prefix(&old_prefix) {
                format!("{}{}", new_prefix, rest)
            } else {
                continue;
            };
            sqlx::query("UPDATE kb_category SET ancestors = ?, updated_at = NOW(3) WHERE id = ? AND tenant_id = ?")
                .bind(&updated_anc)
                .bind(child_id)
                .bind(caller.tenant_id)
                .execute(&mut *tx)
                .await
                .map_err(|e| GatewayError::Internal(format!("update descendant ancestors failed: {}", e)))?;
        }
    }

    tx.commit()
        .await
        .map_err(|e| GatewayError::Internal(format!("commit tx failed: {}", e)))?;

    Ok(Json(ApiResponse::ok(serde_json::json!({
        "id": id,
        "parentId": new_parent_id,
        "ancestors": new_ancestors,
        "name": name,
        "sortOrder": req.sort_order
    }))))
}

async fn delete_category(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let kb_id: i64 = sqlx::query_scalar(
        "SELECT kb_id FROM kb_category WHERE id = ? AND tenant_id = ? AND deleted = 0 LIMIT 1",
    )
    .bind(id)
    .bind(caller.tenant_id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query kb_category failed: {}", e)))?
    .ok_or_else(|| GatewayError::NotFound("分类不存在".to_string()))?;

    ensure_base_visible(&state, &headers, &caller, kb_id).await?;

    let child_cnt: i64 = sqlx::query_scalar(
        "SELECT COUNT(*) FROM kb_category WHERE tenant_id = ? AND parent_id = ? AND deleted = 0",
    )
    .bind(caller.tenant_id)
    .bind(id)
    .fetch_one(&state.db)
    .await
    .unwrap_or(0);
    if child_cnt > 0 {
        return Err(GatewayError::BadRequest("存在子分类，无法删除".to_string()));
    }

    let doc_cnt: i64 = sqlx::query_scalar(
        "SELECT COUNT(*) FROM kb_document WHERE tenant_id = ? AND category_id = ? AND deleted = 0",
    )
    .bind(caller.tenant_id)
    .bind(id)
    .fetch_one(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query category doc count failed: {}", e)))?;
    if doc_cnt > 0 {
        return Err(GatewayError::BadRequest("该分类下存在文档，无法删除".to_string()));
    }

    let res = sqlx::query(
        "UPDATE kb_category SET deleted = id, updated_by = ?, updated_at = NOW(3) \
         WHERE id = ? AND tenant_id = ? AND deleted = 0",
    )
    .bind(caller.user_id)
    .bind(id)
    .bind(caller.tenant_id)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("delete kb_category failed: {}", e)))?;

    if res.rows_affected() == 0 {
        return Err(GatewayError::NotFound("分类不存在".to_string()));
    }
    Ok(Json(ApiResponse::ok(())))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn category_forest_builds_hierarchy() {
        let flat = vec![
            CategoryNode { id: 1, kb_id: 10, parent_id: 0, name: "Root".into(), sort_order: 1, children: vec![] },
            CategoryNode { id: 2, kb_id: 10, parent_id: 1, name: "Child".into(), sort_order: 1, children: vec![] },
            CategoryNode { id: 3, kb_id: 10, parent_id: 2, name: "GrandChild".into(), sort_order: 1, children: vec![] },
        ];
        let tree = build_category_forest(flat);
        assert_eq!(tree.len(), 1);
        assert_eq!(tree[0].children.len(), 1);
        assert_eq!(tree[0].children[0].children[0].id, 3);
    }
}
