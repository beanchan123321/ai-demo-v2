//! LLM Wiki 词条管理处理器（`/api/kb/wiki/**`）。
//!
//! 1:1 对齐 Java `KbWikiController` 与 `KbWikiService`：
//! - 分页查询（兼容 GET `/pages` 与 POST `/pages/list`，支持 `tab` 过滤冲突/锁定/待审批）；
//! - 词条详情与溯源文档（`/pages/:id`、`/pages/:id/detail`）；
//! - 乐观锁人工修订（`PUT/POST /pages/:id`、`/pages/:id/update`）；
//! - 重新合成入队、提交审批、采纳冲突草稿、保留原版、切换 `HUMAN_LOCKED` 锁定态。

use crate::acl::extract_kb_caller;
use crate::KbState;
use admin_infra::{next_snowflake_id, PageResult};
use axum::extract::{Path, Query, State};
use axum::http::HeaderMap;
use axum::routing::{get, post};
use axum::{Json, Router};
use chrono::NaiveDateTime;
use gateway_kernel::{ApiResponse, GatewayError};
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use sqlx::{MySql, QueryBuilder, Row};
use std::collections::HashMap;
use std::sync::Arc;

/// 注册 `/api/kb/wiki/**` 路由。
pub fn routes(state: Arc<KbState>) -> Router {
    Router::new()
        .route("/api/kb/wiki/pages", get(page_get))
        .route("/api/kb/wiki/pages/list", post(page_post))
        .route(
            "/api/kb/wiki/pages/:id",
            get(detail).post(detail).put(update),
        )
        .route("/api/kb/wiki/pages/:id/detail", get(detail).post(detail))
        .route("/api/kb/wiki/pages/:id/update", post(update).put(update))
        .route("/api/kb/wiki/pages/:id/resynthesize", post(resynthesize))
        .route(
            "/api/kb/wiki/pages/:id/submit-approval",
            post(submit_approval),
        )
        .route("/api/kb/wiki/pages/:id/accept-draft", post(accept_draft))
        .route("/api/kb/wiki/pages/:id/keep-current", post(keep_current))
        .route("/api/kb/wiki/pages/:id/toggle-lock", post(toggle_lock))
        .with_state(state)
}

#[derive(Debug, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct WikiPageQueryReq {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub kb_id: Option<i64>,
    pub approval_status: Option<String>,
    pub tab: Option<String>,
    pub keyword: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub page_num: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub page_size: Option<i64>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct WikiPageUpdateReq {
    pub title: String,
    #[serde(default)]
    pub aliases: Option<Vec<String>>,
    pub summary: String,
    pub last_change_log: Option<String>,
    #[serde(deserialize_with = "gateway_kernel::de_i32_flex")]
    pub version: i32,
}

#[derive(Debug, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct WikiSubmitApprovalReq {
    pub comment: Option<String>,
}

#[derive(Debug, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct ToggleLockReq {
    #[serde(default)]
    pub locked: bool,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct KbWikiPageVO {
    pub id: i64,
    pub kb_id: i64,
    pub kb_name: String,
    pub category_id: Option<i64>,
    pub title: String,
    pub aliases: Vec<String>,
    pub approval_status: String,
    pub governance_status: String,
    pub source_mode: String,
    pub has_draft: bool,
    pub version: i32,
    pub need_review: bool,
    pub source_doc_count: usize,
    pub last_change_log: Option<String>,
    pub updated_at: NaiveDateTime,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct SourceDocItem {
    pub id: i64,
    pub kb_id: i64,
    pub title: String,
    pub file_type: String,
    pub approval_status: String,
    pub sync_status: String,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct KbWikiDetailVO {
    pub id: i64,
    pub kb_id: i64,
    pub kb_name: String,
    pub category_id: Option<i64>,
    pub title: String,
    pub aliases: Vec<String>,
    pub summary: String,
    pub approval_status: String,
    pub governance_status: String,
    pub source_mode: String,
    pub draft_title: Option<String>,
    pub draft_summary: Option<String>,
    pub conflict_detail: Option<String>,
    pub version: i32,
    pub need_review: bool,
    pub last_change_log: Option<String>,
    pub source_docs: Vec<SourceDocItem>,
    pub created_at: NaiveDateTime,
    pub updated_at: NaiveDateTime,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct WikiApprovalRecordVO {
    pub id: i64,
    pub tenant_id: i64,
    pub biz_type: String,
    pub biz_id: i64,
    pub action: String,
    pub from_status: String,
    pub to_status: String,
    pub operator_id: i64,
    pub operator_name: String,
    pub comment: Option<String>,
}

async fn page_get(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Query(req): Query<WikiPageQueryReq>,
) -> Result<Json<ApiResponse<PageResult<KbWikiPageVO>>>, GatewayError> {
    page_impl(&state, &headers, req).await
}

async fn page_post(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    body: Option<Json<WikiPageQueryReq>>,
) -> Result<Json<ApiResponse<PageResult<KbWikiPageVO>>>, GatewayError> {
    page_impl(&state, &headers, body.map(|b| b.0).unwrap_or_default()).await
}

async fn page_impl(
    state: &KbState,
    headers: &HeaderMap,
    req: WikiPageQueryReq,
) -> Result<Json<ApiResponse<PageResult<KbWikiPageVO>>>, GatewayError> {
    let caller = extract_kb_caller(headers, &state.internal_auth, state.config.default_tenant_id)?;
    let bounds = gateway_kernel::PageBounds::new(req.page_num, req.page_size, 10, 100);
    let (page_num, page_size, offset) = (bounds.page, bounds.size, bounds.offset);

    let mut count_qb: QueryBuilder<MySql> = QueryBuilder::new(
        "SELECT COUNT(1) FROM kb_wiki_page w WHERE w.tenant_id = ",
    );
    apply_wiki_filters(&mut count_qb, caller.tenant_id, &req);

    let total: i64 = count_qb
        .build_query_scalar()
        .fetch_one(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("统计 Wiki 词条失败: {}", e)))?;

    if total == 0 {
        return Ok(Json(ApiResponse::ok(PageResult::of(Vec::new(), 0, page_num, page_size))));
    }

    let mut list_qb: QueryBuilder<MySql> = QueryBuilder::new(
        "SELECT w.id, w.kb_id, COALESCE(b.name, '') AS kb_name, w.category_id, w.title, w.aliases, \
         w.source_doc_ids, w.approval_status, w.governance_status, w.source_mode, \
         w.draft_title, w.draft_summary, w.version, w.need_review, w.last_change_log, w.updated_at \
         FROM kb_wiki_page w \
         LEFT JOIN kb_base b ON b.id = w.kb_id AND b.tenant_id = w.tenant_id \
         WHERE w.tenant_id = ",
    );
    apply_wiki_filters(&mut list_qb, caller.tenant_id, &req);
    list_qb
        .push(" ORDER BY w.updated_at DESC, w.id DESC LIMIT ")
        .push_bind(page_size)
        .push(" OFFSET ")
        .push_bind(offset);

    let rows = list_qb
        .build()
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("分页查询 Wiki 词条失败: {}", e)))?;

    let records: Vec<KbWikiPageVO> = rows
        .into_iter()
        .map(|r| {
            let aliases = parse_json_strings(
                r.try_get::<Option<String>, _>("aliases")
                    .ok()
                    .flatten()
                    .as_deref(),
            );
            let source_ids = parse_json_i64s(
                r.try_get::<Option<String>, _>("source_doc_ids")
                    .ok()
                    .flatten()
                    .as_deref(),
            );
            let draft_title: Option<String> = r.try_get("draft_title").ok().flatten();
            let draft_summary: Option<String> = r.try_get("draft_summary").ok().flatten();
            let has_draft = draft_title.as_deref().is_some_and(|s| !s.trim().is_empty())
                || draft_summary
                    .as_deref()
                    .is_some_and(|s| !s.trim().is_empty());
            let need_review = r.try_get::<i8, _>("need_review").unwrap_or(0) != 0;

            KbWikiPageVO {
                id: r.get("id"),
                kb_id: r.get("kb_id"),
                kb_name: r.get("kb_name"),
                category_id: r.try_get("category_id").ok().flatten(),
                title: r.get("title"),
                aliases,
                approval_status: r.get("approval_status"),
                governance_status: r
                    .try_get::<Option<String>, _>("governance_status")
                    .ok()
                    .flatten()
                    .unwrap_or_else(|| "ACTIVE".to_string()),
                source_mode: r
                    .try_get::<Option<String>, _>("source_mode")
                    .ok()
                    .flatten()
                    .unwrap_or_else(|| "AI_AUTO".to_string()),
                has_draft,
                version: r.get("version"),
                need_review,
                source_doc_count: source_ids.len(),
                last_change_log: r.try_get("last_change_log").ok().flatten(),
                updated_at: r.get("updated_at"),
            }
        })
        .collect();

    Ok(Json(ApiResponse::ok(PageResult::of(records, total, page_num, page_size))))
}

fn apply_wiki_filters(qb: &mut QueryBuilder<'_, MySql>, tenant_id: i64, req: &WikiPageQueryReq) {
    qb.push_bind(tenant_id).push(" AND w.deleted = 0");
    if let Some(kb_id) = req.kb_id {
        if kb_id > 0 {
            qb.push(" AND w.kb_id = ").push_bind(kb_id);
        }
    }
    if let Some(status) = req
        .approval_status
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
    {
        qb.push(" AND w.approval_status = ")
            .push_bind(status.to_uppercase());
    }
    if let Some(tab) = req.tab.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
        match tab.to_uppercase().as_str() {
            "PENDING" | "REVIEW" => {
                qb.push(" AND (w.approval_status = 'PENDING' OR w.need_review = 1)");
            }
            "CONFLICT" | "DRAFT" => {
                qb.push(" AND (w.draft_summary IS NOT NULL AND w.draft_summary <> '')");
            }
            "LOCKED" => {
                qb.push(" AND w.source_mode = 'HUMAN_LOCKED'");
            }
            "PUBLISHED" | "APPROVED" => {
                qb.push(" AND w.approval_status = 'APPROVED'");
            }
            _ => {}
        }
    }
    if let Some(like) = gateway_kernel::sql_like_contains(req.keyword.as_deref()) {
        qb.push(" AND (w.title LIKE ")
            .push_bind(like.clone())
            .push(" ESCAPE '\\\\' OR w.aliases LIKE ")
            .push_bind(like)
            .push(" ESCAPE '\\\\')");
    }
}

async fn detail(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
) -> Result<Json<ApiResponse<KbWikiDetailVO>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let vo = load_wiki_detail(&state, caller.tenant_id, id).await?;
    Ok(Json(ApiResponse::ok(vo)))
}

async fn update(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
    Json(req): Json<WikiPageUpdateReq>,
) -> Result<Json<ApiResponse<KbWikiDetailVO>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let title = req.title.trim();
    let summary = req.summary.trim();
    if title.is_empty() || summary.is_empty() {
        return Err(GatewayError::BadRequest(
            "词条标题和正文不能为空".to_string(),
        ));
    }
    let aliases_json = req
        .aliases
        .as_ref()
        .map(|a| serde_json::to_string(a).unwrap_or_else(|_| "[]".to_string()));
    let change_log = req
        .last_change_log
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .unwrap_or("人工修订词条内容");

    let affected = sqlx::query(
        "UPDATE kb_wiki_page \
         SET title = ?, aliases = COALESCE(?, aliases), summary = ?, last_change_log = ?, \
             source_mode = 'HUMAN_LOCKED', need_review = 0, version = version + 1, updated_by = ? \
         WHERE id = ? AND tenant_id = ? AND deleted = 0 AND version = ?",
    )
    .bind(title)
    .bind(aliases_json)
    .bind(summary)
    .bind(change_log)
    .bind(caller.user_id)
    .bind(id)
    .bind(caller.tenant_id)
    .bind(req.version)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("更新 Wiki 词条失败: {}", e)))?
    .rows_affected();

    if affected == 0 {
        return Err(GatewayError::BadRequest(
            "词条不存在或已被他人修改，请刷新后重试".to_string(),
        ));
    }

    let vo = load_wiki_detail(&state, caller.tenant_id, id).await?;
    Ok(Json(ApiResponse::ok(vo)))
}

async fn resynthesize(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let exists: Option<i64> = sqlx::query_scalar(
        "SELECT id FROM kb_wiki_page WHERE id = ? AND tenant_id = ? AND deleted = 0",
    )
    .bind(id)
    .bind(caller.tenant_id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("查询 Wiki 词条失败: {}", e)))?;

    if exists.is_none() {
        return Err(GatewayError::NotFound("Wiki 词条不存在".to_string()));
    }

    let task_id = next_snowflake_id();
    sqlx::query(
        "INSERT INTO kb_async_task \
         (id, tenant_id, doc_id, doc_version, wiki_page_id, lane, task_type, status, retry_count) \
         VALUES (?, ?, 0, 0, ?, 'SLOW_SEMANTIC', 'WIKI_REBUILD', 'PENDING', 0) \
         ON DUPLICATE KEY UPDATE status = 'PENDING', retry_count = 0, next_retry_at = NULL, error_msg = NULL",
    )
    .bind(task_id)
    .bind(caller.tenant_id)
    .bind(id)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("入队 Wiki 重新合成任务失败: {}", e)))?;

    Ok(Json(ApiResponse::ok(json!({
        "wikiId": id,
        "status": "QUEUED",
        "taskId": task_id
    }))))
}

async fn submit_approval(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
    body: Option<Json<WikiSubmitApprovalReq>>,
) -> Result<Json<ApiResponse<WikiApprovalRecordVO>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let comment = body
        .and_then(|b| b.0.comment)
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty());

    let from_status: Option<String> = sqlx::query_scalar(
        "SELECT approval_status FROM kb_wiki_page WHERE id = ? AND tenant_id = ? AND deleted = 0",
    )
    .bind(id)
    .bind(caller.tenant_id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("查询 Wiki 审批状态失败: {}", e)))?;

    let Some(from_status) = from_status else {
        return Err(GatewayError::NotFound("Wiki 词条不存在".to_string()));
    };

    sqlx::query(
        "UPDATE kb_wiki_page SET approval_status = 'PENDING', updated_by = ? \
         WHERE id = ? AND tenant_id = ? AND deleted = 0",
    )
    .bind(caller.user_id)
    .bind(id)
    .bind(caller.tenant_id)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("提交 Wiki 审批失败: {}", e)))?;

    let rec_id = next_snowflake_id();
    sqlx::query(
        "INSERT INTO kb_approval_record \
         (id, tenant_id, biz_type, biz_id, action, from_status, to_status, operator_id, operator_name, comment, deleted, created_by, updated_by) \
         VALUES (?, ?, 'WIKI', ?, 'SUBMIT', ?, 'PENDING', ?, ?, ?, 0, ?, ?)",
    )
    .bind(rec_id)
    .bind(caller.tenant_id)
    .bind(id)
    .bind(&from_status)
    .bind(caller.user_id)
    .bind(&caller.username)
    .bind(&comment)
    .bind(caller.user_id)
    .bind(caller.user_id)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("记录审批流水失败: {}", e)))?;

    Ok(Json(ApiResponse::ok(WikiApprovalRecordVO {
        id: rec_id,
        tenant_id: caller.tenant_id,
        biz_type: "WIKI".to_string(),
        biz_id: id,
        action: "SUBMIT".to_string(),
        from_status,
        to_status: "PENDING".to_string(),
        operator_id: caller.user_id,
        operator_name: caller.username,
        comment,
    })))
}

async fn accept_draft(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
) -> Result<Json<ApiResponse<KbWikiDetailVO>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let row = sqlx::query(
        "SELECT draft_title, draft_summary FROM kb_wiki_page WHERE id = ? AND tenant_id = ? AND deleted = 0",
    )
    .bind(id)
    .bind(caller.tenant_id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("查询 Wiki 草稿失败: {}", e)))?;

    let Some(r) = row else {
        return Err(GatewayError::NotFound("Wiki 词条不存在".to_string()));
    };
    let draft_title: Option<String> = r.try_get("draft_title").ok().flatten();
    let draft_summary: Option<String> = r.try_get("draft_summary").ok().flatten();
    if draft_summary.as_deref().unwrap_or("").trim().is_empty() {
        return Err(GatewayError::BadRequest("当前词条没有待复核草稿".to_string()));
    }

    sqlx::query(
        "UPDATE kb_wiki_page \
         SET title = COALESCE(NULLIF(?, ''), title), summary = ?, \
             draft_title = NULL, draft_summary = NULL, conflict_detail = NULL, \
             need_review = 0, governance_status = 'ACTIVE', last_change_log = '人工采纳待复核草稿', \
             version = version + 1, updated_by = ? \
         WHERE id = ? AND tenant_id = ? AND deleted = 0",
    )
    .bind(draft_title.unwrap_or_default())
    .bind(draft_summary.unwrap_or_default())
    .bind(caller.user_id)
    .bind(id)
    .bind(caller.tenant_id)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("采纳草稿失败: {}", e)))?;

    let vo = load_wiki_detail(&state, caller.tenant_id, id).await?;
    Ok(Json(ApiResponse::ok(vo)))
}

async fn keep_current(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
) -> Result<Json<ApiResponse<KbWikiDetailVO>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let affected = sqlx::query(
        "UPDATE kb_wiki_page \
         SET draft_title = NULL, draft_summary = NULL, conflict_detail = NULL, \
             need_review = 0, last_change_log = '人工保留现行版本并丢弃草稿', updated_by = ? \
         WHERE id = ? AND tenant_id = ? AND deleted = 0",
    )
    .bind(caller.user_id)
    .bind(id)
    .bind(caller.tenant_id)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("保留原版失败: {}", e)))?
    .rows_affected();

    if affected == 0 {
        return Err(GatewayError::NotFound("Wiki 词条不存在".to_string()));
    }

    let vo = load_wiki_detail(&state, caller.tenant_id, id).await?;
    Ok(Json(ApiResponse::ok(vo)))
}

async fn toggle_lock(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
    body: Option<Json<ToggleLockReq>>,
) -> Result<Json<ApiResponse<KbWikiDetailVO>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let locked = body.map(|b| b.0.locked).unwrap_or(false);
    let new_mode = if locked { "HUMAN_LOCKED" } else { "AI_AUTO" };

    let affected = sqlx::query(
        "UPDATE kb_wiki_page SET source_mode = ?, updated_by = ? \
         WHERE id = ? AND tenant_id = ? AND deleted = 0",
    )
    .bind(new_mode)
    .bind(caller.user_id)
    .bind(id)
    .bind(caller.tenant_id)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("切换锁定状态失败: {}", e)))?
    .rows_affected();

    if affected == 0 {
        return Err(GatewayError::NotFound("Wiki 词条不存在".to_string()));
    }

    let vo = load_wiki_detail(&state, caller.tenant_id, id).await?;
    Ok(Json(ApiResponse::ok(vo)))
}

async fn load_wiki_detail(
    state: &KbState,
    tenant_id: i64,
    id: i64,
) -> Result<KbWikiDetailVO, GatewayError> {
    let row = sqlx::query(
        "SELECT w.id, w.kb_id, COALESCE(b.name, '') AS kb_name, w.category_id, w.title, w.aliases, \
         w.summary, w.source_doc_ids, w.approval_status, w.governance_status, w.source_mode, \
         w.draft_title, w.draft_summary, w.conflict_detail, w.version, w.need_review, \
         w.last_change_log, w.created_at, w.updated_at \
         FROM kb_wiki_page w \
         LEFT JOIN kb_base b ON b.id = w.kb_id AND b.tenant_id = w.tenant_id \
         WHERE w.id = ? AND w.tenant_id = ? AND w.deleted = 0",
    )
    .bind(id)
    .bind(tenant_id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("查询 Wiki 详情失败: {}", e)))?;

    let Some(r) = row else {
        return Err(GatewayError::NotFound("Wiki 词条不存在".to_string()));
    };

    let source_ids = parse_json_i64s(
        r.try_get::<Option<String>, _>("source_doc_ids")
            .ok()
            .flatten()
            .as_deref(),
    );
    let source_docs = load_source_docs(state, tenant_id, &source_ids).await?;

    Ok(KbWikiDetailVO {
        id: r.get("id"),
        kb_id: r.get("kb_id"),
        kb_name: r.get("kb_name"),
        category_id: r.try_get("category_id").ok().flatten(),
        title: r.get("title"),
        aliases: parse_json_strings(
            r.try_get::<Option<String>, _>("aliases")
                .ok()
                .flatten()
                .as_deref(),
        ),
        summary: r.get("summary"),
        approval_status: r.get("approval_status"),
        governance_status: r
            .try_get::<Option<String>, _>("governance_status")
            .ok()
            .flatten()
            .unwrap_or_else(|| "ACTIVE".to_string()),
        source_mode: r
            .try_get::<Option<String>, _>("source_mode")
            .ok()
            .flatten()
            .unwrap_or_else(|| "AI_AUTO".to_string()),
        draft_title: r.try_get("draft_title").ok().flatten(),
        draft_summary: r.try_get("draft_summary").ok().flatten(),
        conflict_detail: r.try_get("conflict_detail").ok().flatten(),
        version: r.get("version"),
        need_review: r.try_get::<i8, _>("need_review").unwrap_or(0) != 0,
        last_change_log: r.try_get("last_change_log").ok().flatten(),
        source_docs,
        created_at: r.get("created_at"),
        updated_at: r.get("updated_at"),
    })
}

async fn load_source_docs(
    state: &KbState,
    tenant_id: i64,
    doc_ids: &[i64],
) -> Result<Vec<SourceDocItem>, GatewayError> {
    if doc_ids.is_empty() {
        return Ok(Vec::new());
    }
    let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
        "SELECT id, kb_id, title, file_type, approval_status, sync_status \
         FROM kb_document WHERE tenant_id = ",
    );
    qb.push_bind(tenant_id);
    qb.push(" AND deleted = 0 AND id IN (");
    let mut sep = qb.separated(", ");
    for id in doc_ids {
        sep.push_bind(*id);
    }
    sep.push_unseparated(")");

    let rows = qb
        .build()
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询溯源文档失败: {}", e)))?;

    let mut by_id: HashMap<i64, SourceDocItem> = HashMap::with_capacity(rows.len());
    for r in rows {
        let id: i64 = r.get("id");
        by_id.insert(
            id,
            SourceDocItem {
                id,
                kb_id: r.get("kb_id"),
                title: r.get("title"),
                file_type: r.get("file_type"),
                approval_status: r.get("approval_status"),
                sync_status: r.get("sync_status"),
            },
        );
    }

    Ok(doc_ids.iter().filter_map(|id| by_id.remove(id)).collect())
}

fn parse_json_strings(raw: Option<&str>) -> Vec<String> {
    let Some(s) = raw.map(str::trim).filter(|s| !s.is_empty()) else {
        return Vec::new();
    };
    serde_json::from_str::<Vec<String>>(s).unwrap_or_default()
}

fn parse_json_i64s(raw: Option<&str>) -> Vec<i64> {
    let Some(s) = raw.map(str::trim).filter(|s| !s.is_empty()) else {
        return Vec::new();
    };
    serde_json::from_str::<Vec<i64>>(s).unwrap_or_default()
}
