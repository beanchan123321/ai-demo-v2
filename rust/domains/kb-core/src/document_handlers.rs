//! 文档管理、自动切片与审批流转处理器。
//!
//! 1:1 对齐 Java `KbDocumentController`（`/api/kb/documents/**`）与 `ApprovalController`（`/api/kb/approvals/:bizType/:bizId/*`）：
//! - 完整兼容 V1–V19 字段（`file_hash`, `simhash`, `doc_version`, `superseded_by`, `lifecycle_status`,
//!   `share_type`, `acl_mode`, `topic_key`, `scope_key`, `perm_bucket_hash`, `graph_status`, `wiki_status`）；
//! - 审批通过（`DOC`）后一次审批触发 `kb_async_task` 快/慢双通道幂等任务入队（`FAST_INDEX` + `SLOW_SEMANTIC`）；
//! - 内置 Markdown 结构化切片器与前后上下文窗口扩展（`window_content`, `window_start`, `window_end`, `section_path`）。

use crate::acl::{
    compute_perm_bucket_hash, extract_kb_caller, fetch_user_dept_scope, format_csv_i64,
    is_doc_visible, parse_csv_i64, KbCaller,
};
use crate::clients::WikiIndexRecord;
use crate::KbState;
use admin_infra::{next_snowflake_id, PageResult};
use axum::extract::{Multipart, Path, Query, State};
use axum::http::HeaderMap;
use axum::routing::{get, post};
use axum::{Json, Router};
use chrono::NaiveDateTime;
use gateway_kernel::{bytes_to_lower_hex, ApiResponse, GatewayError};
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use sqlx::{MySql, QueryBuilder, Row};
use std::collections::HashMap;
use std::sync::Arc;

/// 注册 `/api/kb/documents/**` 与 `/api/kb/approvals/**` 路由。
pub fn routes(state: Arc<KbState>) -> Router {
    Router::new()
        .route("/api/kb/documents", post(create_document).get(page_documents_get))
        .route("/api/kb/documents/upload", post(upload_document))
        .route("/api/kb/documents/list", post(page_documents_post))
        .route(
            "/api/kb/documents/:id",
            get(get_document).put(update_document).delete(delete_document),
        )
        .route(
            "/api/kb/documents/:id/detail",
            get(get_document).post(get_document),
        )
        .route(
            "/api/kb/documents/:id/update",
            post(update_document).put(update_document),
        )
        .route(
            "/api/kb/documents/:id/delete",
            post(delete_document).delete(delete_document),
        )
        .route(
            "/api/kb/documents/:id/versions",
            get(list_versions).post(list_versions),
        )
        .route("/api/kb/documents/:id/new-version", post(upload_new_version))
        .route("/api/kb/documents/:id/archive", post(archive_document))
        .route("/api/kb/documents/:id/retry-semantic", post(retry_semantic))
        .route("/api/kb/documents/:docId/auto-chunk", post(auto_chunk))
        .route(
            "/api/kb/documents/:docId/chunks",
            get(list_chunks).post(list_chunks),
        )
        .route("/api/kb/approvals/:bizType/:bizId/submit", post(approval_submit))
        .route("/api/kb/approvals/:bizType/:bizId/approve", post(approval_approve))
        .route("/api/kb/approvals/:bizType/:bizId/reject", post(approval_reject))
        .route(
            "/api/kb/approvals/:bizType/:bizId/history",
            get(approval_history).post(approval_history),
        )
        .with_state(state)
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DocumentReq {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub kb_id: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub category_id: Option<i64>,
    pub title: String,
    pub tags: Option<String>,
    pub biz_entity: Option<String>,
    pub topic_key: Option<String>,
    pub scope_key: Option<String>,
    pub file_url: Option<String>,
    pub file_type: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub dept_id: Option<i64>,
    pub share_type: Option<String>,
    pub acl_mode: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_vec_i64_flex")]
    pub acl_dept_ids: Option<Vec<i64>>,
    pub content_text: Option<String>,
}

#[derive(Debug, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct DocumentQuery {
    #[serde(default = "default_page")]
    pub page_num: i64,
    #[serde(default = "default_size")]
    pub page_size: i64,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub kb_id: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub category_id: Option<i64>,
    pub approval_status: Option<String>,
    pub lifecycle_status: Option<String>,
    pub keyword: Option<String>,
}

fn default_page() -> i64 {
    1
}
fn default_size() -> i64 {
    20
}

#[derive(Debug, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct AutoChunkReq {
    pub raw_text: Option<String>,
}

#[derive(Debug, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct ApprovalReq {
    pub comment: Option<String>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UploadQuery {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub kb_id: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub category_id: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub dept_id: Option<i64>,
    pub share_type: Option<String>,
    pub title: Option<String>,
    #[serde(default)]
    pub overwrite: bool,
}

const SELECT_DOC_COLUMNS: &str = "id, tenant_id, kb_id, category_id, dept_id, share_type, acl_mode, acl_dept_ids, \
     title, tags, biz_entity, topic_key, scope_key, file_url, file_type, file_hash, simhash, \
     content_text, approval_status, sync_status, graph_status, wiki_status, retry_count, wiki_retry_count, \
     error_msg, wiki_error_msg, doc_version, superseded_by, effective_date, effective_until, \
     lifecycle_status, doc_status, org_scope, visible_roles, perm_bucket_hash, \
     CAST(authority_score AS DOUBLE) AS authority_score, embedding_model_version, content_density, \
     summary_zh, created_by, updated_by, created_at, updated_at";

fn map_doc_row(r: &sqlx::mysql::MySqlRow, join_depts: Option<&[i64]>) -> serde_json::Value {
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

    serde_json::json!({
        "id": r.try_get::<i64, _>("id").unwrap_or_default().to_string(),
        "tenantId": r.try_get::<i64, _>("tenant_id").unwrap_or(1),
        "kbId": r.try_get::<i64, _>("kb_id").unwrap_or_default().to_string(),
        "categoryId": r.try_get::<Option<i64>, _>("category_id").ok().flatten().map(|v| v.to_string()),
        "deptId": r.try_get::<Option<i64>, _>("dept_id").ok().flatten().map(|v| v.to_string()),
        "shareType": r.try_get::<String, _>("share_type").unwrap_or_else(|_| "SELF_DEPT".to_string()),
        "aclMode": r.try_get::<String, _>("acl_mode").unwrap_or_else(|_| "SPACE_INHERIT".to_string()),
        "aclDeptIds": r.try_get::<Option<String>, _>("acl_dept_ids").ok().flatten(),
        "aclDeptIdList": effective_depts,
        "title": r.try_get::<String, _>("title").unwrap_or_default(),
        "tags": r.try_get::<Option<String>, _>("tags").ok().flatten(),
        "bizEntity": r.try_get::<Option<String>, _>("biz_entity").ok().flatten(),
        "topicKey": r.try_get::<Option<String>, _>("topic_key").ok().flatten(),
        "scopeKey": r.try_get::<Option<String>, _>("scope_key").ok().flatten(),
        "fileUrl": r.try_get::<Option<String>, _>("file_url").ok().flatten(),
        "fileType": r.try_get::<Option<String>, _>("file_type").ok().flatten(),
        "fileHash": r.try_get::<Option<String>, _>("file_hash").ok().flatten(),
        "simhash": r.try_get::<Option<i64>, _>("simhash").ok().flatten(),
        "contentText": r.try_get::<Option<String>, _>("content_text").ok().flatten(),
        "approvalStatus": r.try_get::<String, _>("approval_status").unwrap_or_else(|_| "DRAFT".to_string()),
        "syncStatus": r.try_get::<String, _>("sync_status").unwrap_or_else(|_| "NONE".to_string()),
        "graphStatus": r.try_get::<String, _>("graph_status").unwrap_or_else(|_| "NONE".to_string()),
        "wikiStatus": r.try_get::<String, _>("wiki_status").unwrap_or_else(|_| "NONE".to_string()),
        "retryCount": r.try_get::<i32, _>("retry_count").unwrap_or(0),
        "wikiRetryCount": r.try_get::<i32, _>("wiki_retry_count").unwrap_or(0),
        "errorMsg": r.try_get::<Option<String>, _>("error_msg").ok().flatten(),
        "wikiErrorMsg": r.try_get::<Option<String>, _>("wiki_error_msg").ok().flatten(),
        "docVersion": r.try_get::<i32, _>("doc_version").unwrap_or(1),
        "supersededBy": r.try_get::<Option<i64>, _>("superseded_by").ok().flatten(),
        "effectiveDate": r.try_get::<Option<NaiveDateTime>, _>("effective_date").ok().flatten().map(|dt| dt.format("%Y-%m-%d %H:%M:%S").to_string()),
        "effectiveUntil": r.try_get::<Option<NaiveDateTime>, _>("effective_until").ok().flatten().map(|dt| dt.format("%Y-%m-%d %H:%M:%S").to_string()),
        "lifecycleStatus": r.try_get::<String, _>("lifecycle_status").unwrap_or_else(|_| "ACTIVE".to_string()),
        "docStatus": r.try_get::<String, _>("doc_status").unwrap_or_else(|_| "ACTIVE".to_string()),
        "orgScope": r.try_get::<Option<String>, _>("org_scope").ok().flatten(),
        "visibleRoles": r.try_get::<Option<String>, _>("visible_roles").ok().flatten(),
        "permBucketHash": r.try_get::<Option<String>, _>("perm_bucket_hash").ok().flatten(),
        "authorityScore": r.try_get::<f64, _>("authority_score").unwrap_or(1.0),
        "embeddingModelVersion": r.try_get::<String, _>("embedding_model_version").unwrap_or_else(|_| "v1".to_string()),
        "contentDensity": r.try_get::<String, _>("content_density").unwrap_or_else(|_| "NORMAL".to_string()),
        "summaryZh": r.try_get::<Option<String>, _>("summary_zh").ok().flatten(),
        "createdBy": r.try_get::<Option<i64>, _>("created_by").ok().flatten(),
        "updatedBy": r.try_get::<Option<i64>, _>("updated_by").ok().flatten(),
        "createdAt": r.try_get::<NaiveDateTime, _>("created_at").ok().map(|dt| dt.format("%Y-%m-%d %H:%M:%S").to_string()),
        "updatedAt": r.try_get::<NaiveDateTime, _>("updated_at").ok().map(|dt| dt.format("%Y-%m-%d %H:%M:%S").to_string()),
    })
}

async fn load_doc_acl_dept_map(
    state: &KbState,
    tenant_id: i64,
    doc_ids: &[i64],
) -> HashMap<i64, Vec<i64>> {
    let mut map: HashMap<i64, Vec<i64>> = HashMap::new();
    if doc_ids.is_empty() {
        return map;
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
    if let Ok(rows) = qb.build().fetch_all(&state.db).await {
        for r in rows {
            if let (Ok(did), Ok(dept_id)) = (r.try_get::<i64, _>("doc_id"), r.try_get::<i64, _>("dept_id")) {
                map.entry(did).or_default().push(dept_id);
            }
        }
    }
    map
}

async fn sync_doc_acl_depts(
    tx: &mut sqlx::Transaction<'_, MySql>,
    tenant_id: i64,
    doc_id: i64,
    dept_ids: &[i64],
) -> Result<(), GatewayError> {
    sqlx::query("DELETE FROM kb_document_acl_dept WHERE tenant_id = ? AND doc_id = ?")
        .bind(tenant_id)
        .bind(doc_id)
        .execute(&mut **tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("clear kb_document_acl_dept failed: {}", e)))?;

    let mut clean: Vec<i64> = dept_ids.iter().copied().filter(|&v| v > 0).collect();
    clean.sort_unstable();
    clean.dedup();
    for dept_id in clean {
        sqlx::query(
            "INSERT IGNORE INTO kb_document_acl_dept (id, tenant_id, doc_id, dept_id, created_at) \
             VALUES (?, ?, ?, ?, NOW())",
        )
        .bind(next_snowflake_id())
        .bind(tenant_id)
        .bind(doc_id)
        .bind(dept_id)
        .execute(&mut **tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("insert kb_document_acl_dept failed: {}", e)))?;
    }
    Ok(())
}

/// 计算正文 64 位 SimHash 指纹（用于近似文档去重，对齐 V14）。
pub fn compute_simhash64(text: &str) -> i64 {
    let mut weights = [0i32; 64];
    for token in text.split_whitespace().filter(|s| !s.is_empty()) {
        let digest = Sha256::digest(token.as_bytes());
        let h = u64::from_be_bytes([
            digest[0], digest[1], digest[2], digest[3], digest[4], digest[5], digest[6], digest[7],
        ]);
        for (bit, w) in weights.iter_mut().enumerate() {
            if (h >> bit) & 1 == 1 {
                *w += 1;
            } else {
                *w -= 1;
            }
        }
    }
    let mut fp = 0u64;
    for (bit, &w) in weights.iter().enumerate() {
        if w > 0 {
            fp |= 1u64 << bit;
        }
    }
    fp as i64
}

struct DocWriteGuard {
    kb_id: i64,
    category_id: Option<i64>,
    dept_id: Option<i64>,
    share_type: String,
    title: String,
    approval_status: String,
    doc_version: i32,
}

async fn load_and_check_doc_write_acl(
    state: &KbState,
    headers: &HeaderMap,
    caller: &KbCaller,
    doc_id: i64,
) -> Result<DocWriteGuard, GatewayError> {
    let row = sqlx::query(
        "SELECT kb_id, category_id, dept_id, share_type, acl_dept_ids, title, created_by, \
                lifecycle_status, approval_status, doc_version \
         FROM kb_document WHERE id = ? AND tenant_id = ? AND deleted = 0 LIMIT 1",
    )
    .bind(doc_id)
    .bind(caller.tenant_id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query kb_document failed: {}", e)))?
    .ok_or_else(|| GatewayError::NotFound("文档不存在".to_string()))?;

    let dept_id: Option<i64> = row.try_get("dept_id").ok().flatten();
    let share_type: String = row
        .try_get::<Option<String>, _>("share_type")
        .ok()
        .flatten()
        .unwrap_or_else(|| "SELF_DEPT".to_string());
    let created_by: Option<i64> = row.try_get("created_by").ok().flatten();

    if !caller.is_super_admin {
        let visible_depts = fetch_user_dept_scope(
            &state.http,
            &state.config.admin_core_url,
            headers,
            &state.internal_auth,
            caller.user_id,
        )
        .await;
        let dept_map = load_doc_acl_dept_map(state, caller.tenant_id, &[doc_id]).await;
        let acl_depts = dept_map.get(&doc_id).cloned().unwrap_or_else(|| {
            parse_csv_i64(
                row.try_get::<Option<String>, _>("acl_dept_ids")
                    .ok()
                    .flatten()
                    .as_deref(),
            )
        });
        if !is_doc_visible(caller, &visible_depts, dept_id, &share_type, &acl_depts, created_by) {
            return Err(GatewayError::Forbidden("无权操作该文档".to_string()));
        }
    }

    let lifecycle_status: String = row
        .try_get::<Option<String>, _>("lifecycle_status")
        .ok()
        .flatten()
        .unwrap_or_else(|| "ACTIVE".to_string());
    if lifecycle_status.eq_ignore_ascii_case("ARCHIVED")
        || lifecycle_status.eq_ignore_ascii_case("EXPIRED")
    {
        return Err(GatewayError::BadRequest(format!(
            "文档当前处于 {} 状态，禁止编辑或变更",
            lifecycle_status
        )));
    }

    Ok(DocWriteGuard {
        kb_id: row.get("kb_id"),
        category_id: row.try_get("category_id").ok().flatten(),
        dept_id,
        share_type,
        title: row.try_get("title").unwrap_or_default(),
        approval_status: row
            .try_get::<Option<String>, _>("approval_status")
            .ok()
            .flatten()
            .unwrap_or_else(|| "DRAFT".to_string()),
        doc_version: row.try_get("doc_version").unwrap_or(1),
    })
}

async fn create_document(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Json(req): Json<DocumentReq>,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let kb_id = req
        .kb_id
        .filter(|&v| v > 0)
        .ok_or_else(|| GatewayError::BadRequest("kbId 不能为空".to_string()))?;
    let category_id = req
        .category_id
        .filter(|&v| v > 0)
        .ok_or_else(|| GatewayError::BadRequest("categoryId 不能为空".to_string()))?;
    let title = req.title.trim();
    if title.is_empty() || title.chars().count() > 256 {
        return Err(GatewayError::BadRequest("文档标题不能为空且不能超过256字符".to_string()));
    }

    let base_roles = crate::base_handlers::ensure_base_visible(&state, &headers, &caller, kb_id).await?;

    let id = next_snowflake_id();
    let share_type = req
        .share_type
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .unwrap_or("SELF_DEPT");
    let acl_mode = req
        .acl_mode
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .unwrap_or("SPACE_INHERIT");
    let dept_ids = req.acl_dept_ids.clone().unwrap_or_default();
    let dept_csv = format_csv_i64(&dept_ids);
    let org_scope = dept_csv
        .clone()
        .or_else(|| req.dept_id.map(|d| d.to_string()))
        .unwrap_or_else(|| share_type.to_string());
    let perm_bucket = compute_perm_bucket_hash(
        caller.tenant_id,
        Some(&org_scope),
        base_roles.as_deref(),
    );
    let file_hash = req
        .content_text
        .as_deref()
        .map(|t| bytes_to_lower_hex(&Sha256::digest(t.as_bytes())));
    let simhash = req.content_text.as_deref().map(compute_simhash64);

    let mut tx = state
        .db
        .begin()
        .await
        .map_err(|e| GatewayError::Internal(format!("begin tx failed: {}", e)))?;

    sqlx::query(
        "INSERT INTO kb_document \
         (id, tenant_id, kb_id, category_id, dept_id, share_type, acl_mode, acl_dept_ids, \
          title, tags, biz_entity, topic_key, scope_key, file_url, file_type, file_hash, simhash, \
          content_text, approval_status, sync_status, graph_status, wiki_status, doc_version, \
          lifecycle_status, doc_status, org_scope, visible_roles, perm_bucket_hash, \
          deleted, created_by, updated_by, created_at, updated_at) \
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'DRAFT', 'NONE', 'NONE', 'NONE', 1, \
                 'ACTIVE', 'ACTIVE', ?, ?, ?, 0, ?, ?, NOW(3), NOW(3))",
    )
    .bind(id)
    .bind(caller.tenant_id)
    .bind(kb_id)
    .bind(category_id)
    .bind(req.dept_id)
    .bind(share_type)
    .bind(acl_mode)
    .bind(dept_csv.as_deref())
    .bind(title)
    .bind(req.tags.as_deref())
    .bind(req.biz_entity.as_deref())
    .bind(req.topic_key.as_deref())
    .bind(req.scope_key.as_deref())
    .bind(req.file_url.as_deref())
    .bind(req.file_type.as_deref())
    .bind(file_hash.as_deref())
    .bind(simhash)
    .bind(req.content_text.as_deref())
    .bind(&org_scope)
    .bind(base_roles.as_deref())
    .bind(&perm_bucket)
    .bind(caller.user_id)
    .bind(caller.user_id)
    .execute(&mut *tx)
    .await
    .map_err(|e| GatewayError::Internal(format!("insert kb_document failed: {}", e)))?;

    sync_doc_acl_depts(&mut tx, caller.tenant_id, id, &dept_ids).await?;
    tx.commit()
        .await
        .map_err(|e| GatewayError::Internal(format!("commit tx failed: {}", e)))?;

    fetch_doc_response(&state, caller.tenant_id, id).await
}

async fn upload_document(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Query(q): Query<UploadQuery>,
    mut multipart: Multipart,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;

    let mut kb_id = q.kb_id;
    let mut category_id = q.category_id;
    let mut dept_id = q.dept_id;
    let mut share_type = q.share_type.unwrap_or_else(|| "SELF_DEPT".to_string());
    let mut title = q.title;
    let mut overwrite = q.overwrite;
    let mut acl_dept_ids: Vec<i64> = Vec::new();
    let mut filename = String::new();
    let mut file_bytes: Vec<u8> = Vec::new();

    while let Some(field) = multipart
        .next_field()
        .await
        .map_err(|e| GatewayError::BadRequest(format!("读取上传表单失败: {}", e)))?
    {
        let field_name = field.name().unwrap_or("").to_string();
        if field_name == "file" || field.file_name().is_some() {
            filename = field.file_name().unwrap_or("document.txt").to_string();
            file_bytes = field
                .bytes()
                .await
                .map_err(|e| GatewayError::BadRequest(format!("读取上传文件失败: {}", e)))?
                .to_vec();
        } else if let Ok(txt) = field.text().await {
            match field_name.as_str() {
                "kbId" => kb_id = txt.trim().parse().ok(),
                "categoryId" => category_id = txt.trim().parse().ok(),
                "deptId" => dept_id = txt.trim().parse().ok(),
                "shareType" if !txt.trim().is_empty() => share_type = txt.trim().to_string(),
                "title" if !txt.trim().is_empty() => title = Some(txt.trim().to_string()),
                "overwrite" => overwrite = txt.trim().eq_ignore_ascii_case("true"),
                "aclDeptIds" => acl_dept_ids.extend(parse_csv_i64(Some(&txt))),
                _ => {}
            }
        }
    }

    let kb_id = kb_id
        .filter(|&v| v > 0)
        .ok_or_else(|| GatewayError::BadRequest("kbId 不能为空".to_string()))?;
    if file_bytes.is_empty() {
        return Err(GatewayError::BadRequest("上传文件不能为空".to_string()));
    }
    crate::base_handlers::ensure_base_visible(&state, &headers, &caller, kb_id).await?;

    let file_hash = bytes_to_lower_hex(&Sha256::digest(&file_bytes));
    if !overwrite {
        let dup: Option<i64> = sqlx::query_scalar(
            "SELECT id FROM kb_document WHERE tenant_id = ? AND kb_id = ? AND file_hash = ? AND deleted = 0 LIMIT 1",
        )
        .bind(caller.tenant_id)
        .bind(kb_id)
        .bind(&file_hash)
        .fetch_optional(&state.db)
        .await
        .unwrap_or(None);
        if dup.is_some() {
            return Err(GatewayError::BadRequest(
                "知识库中已存在相同内容的文档，如需覆盖请传 overwrite=true".to_string(),
            ));
        }
    }

    crate::cleaning::validate_file_security(&filename, &file_bytes)?;
    let ext = sanitize_file_ext(&filename);
    let content_text = if matches!(ext.as_str(), "txt" | "md" | "markdown" | "json" | "csv" | "yaml" | "yml") {
        Some(String::from_utf8_lossy(&file_bytes).to_string())
    } else {
        None
    };
    let final_title = title.unwrap_or_else(|| filename.clone());

    if overwrite {
        let existing_id: Option<i64> = sqlx::query_scalar(
            "SELECT id FROM kb_document \
             WHERE tenant_id = ? AND kb_id = ? AND (title = ? OR file_hash = ?) AND deleted = 0 \
             ORDER BY id DESC LIMIT 1",
        )
        .bind(caller.tenant_id)
        .bind(kb_id)
        .bind(&final_title)
        .bind(&file_hash)
        .fetch_optional(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("query existing doc for overwrite failed: {}", e)))?;

        if let Some(target_id) = existing_id {
            let guard = load_and_check_doc_write_acl(&state, &headers, &caller, target_id).await?;
            let dir = std::path::PathBuf::from(&state.config.upload_dir);
            let _ = tokio::fs::create_dir_all(&dir).await;
            let stored_path = dir.join(format!(
                "{}_{}_v{}.{}",
                caller.tenant_id,
                target_id,
                guard.doc_version + 1,
                ext
            ));
            tokio::fs::write(&stored_path, &file_bytes)
                .await
                .map_err(|e| GatewayError::Internal(format!("保存覆盖文件失败: {}", e)))?;

            let simhash = content_text.as_deref().map(compute_simhash64);
            let dept_csv = format_csv_i64(&acl_dept_ids);

            let mut tx = state
                .db
                .begin()
                .await
                .map_err(|e| GatewayError::Internal(format!("begin tx failed: {}", e)))?;

            sqlx::query(
                "UPDATE kb_document SET \
                 category_id = COALESCE(?, category_id), \
                 dept_id = COALESCE(?, dept_id), \
                 share_type = COALESCE(?, share_type), \
                 acl_dept_ids = COALESCE(?, acl_dept_ids), \
                 file_url = ?, \
                 file_type = ?, \
                 file_hash = ?, \
                 simhash = ?, \
                 content_text = ?, \
                 doc_version = doc_version + 1, \
                 approval_status = 'DRAFT', \
                 sync_status = 'NONE', \
                 updated_by = ?, updated_at = NOW(3) \
                 WHERE id = ? AND tenant_id = ? AND deleted = 0",
            )
            .bind(category_id.filter(|&v| v > 0))
            .bind(dept_id)
            .bind(Some(share_type.as_str()))
            .bind(dept_csv.as_deref())
            .bind(stored_path.to_string_lossy().as_ref())
            .bind(&ext)
            .bind(&file_hash)
            .bind(simhash)
            .bind(content_text.as_deref())
            .bind(caller.user_id)
            .bind(target_id)
            .bind(caller.tenant_id)
            .execute(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("overwrite kb_document failed: {}", e)))?;

            if !acl_dept_ids.is_empty() {
                sync_doc_acl_depts(&mut tx, caller.tenant_id, target_id, &acl_dept_ids).await?;
            }
            tx.commit()
                .await
                .map_err(|e| GatewayError::Internal(format!("commit tx failed: {}", e)))?;

            return fetch_doc_response(&state, caller.tenant_id, target_id).await;
        }
    }

    let doc_id = next_snowflake_id();
    let dir = std::path::PathBuf::from(&state.config.upload_dir);
    let _ = tokio::fs::create_dir_all(&dir).await;
    let stored_path = dir.join(format!("{}_{}.{}", caller.tenant_id, doc_id, ext));
    tokio::fs::write(&stored_path, &file_bytes)
        .await
        .map_err(|e| GatewayError::Internal(format!("保存上传文件失败: {}", e)))?;

    let req = DocumentReq {
        kb_id: Some(kb_id),
        category_id,
        title: final_title,
        tags: None,
        biz_entity: None,
        topic_key: None,
        scope_key: None,
        file_url: Some(stored_path.to_string_lossy().to_string()),
        file_type: Some(ext),
        dept_id,
        share_type: Some(share_type),
        acl_mode: Some("SPACE_INHERIT".to_string()),
        acl_dept_ids: Some(acl_dept_ids),
        content_text,
    };
    create_document(State(state), headers, Json(req)).await
}

async fn update_document(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
    Json(req): Json<DocumentReq>,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let title = req.title.trim();
    if title.is_empty() || title.chars().count() > 256 {
        return Err(GatewayError::BadRequest("文档标题不能为空且不能超过256字符".to_string()));
    }
    let guard = load_and_check_doc_write_acl(&state, &headers, &caller, id).await?;

    let dept_csv = req.acl_dept_ids.as_deref().and_then(format_csv_i64);
    let simhash = req.content_text.as_deref().map(compute_simhash64);
    let file_hash = req
        .content_text
        .as_deref()
        .map(|t| bytes_to_lower_hex(&Sha256::digest(t.as_bytes())));
    let reset_approval = guard.approval_status.eq_ignore_ascii_case("APPROVED")
        && (req.content_text.is_some() || req.file_url.is_some());
    let next_approval = if reset_approval { Some("DRAFT") } else { None };
    let next_sync = if reset_approval { Some("NONE") } else { None };

    let mut tx = state
        .db
        .begin()
        .await
        .map_err(|e| GatewayError::Internal(format!("begin tx failed: {}", e)))?;

    let res = sqlx::query(
        "UPDATE kb_document SET \
         category_id = COALESCE(?, category_id), \
         dept_id = COALESCE(?, dept_id), \
         share_type = COALESCE(?, share_type), \
         acl_mode = COALESCE(?, acl_mode), \
         acl_dept_ids = COALESCE(?, acl_dept_ids), \
         title = ?, \
         tags = COALESCE(?, tags), \
         biz_entity = COALESCE(?, biz_entity), \
         topic_key = COALESCE(?, topic_key), \
         scope_key = COALESCE(?, scope_key), \
         file_url = COALESCE(?, file_url), \
         file_type = COALESCE(?, file_type), \
         file_hash = COALESCE(?, file_hash), \
         content_text = COALESCE(?, content_text), \
         simhash = COALESCE(?, simhash), \
         approval_status = COALESCE(?, approval_status), \
         sync_status = COALESCE(?, sync_status), \
         updated_by = ?, updated_at = NOW(3) \
         WHERE id = ? AND tenant_id = ? AND deleted = 0",
    )
    .bind(req.category_id)
    .bind(req.dept_id)
    .bind(req.share_type.as_deref())
    .bind(req.acl_mode.as_deref())
    .bind(dept_csv.as_deref())
    .bind(title)
    .bind(req.tags.as_deref())
    .bind(req.biz_entity.as_deref())
    .bind(req.topic_key.as_deref())
    .bind(req.scope_key.as_deref())
    .bind(req.file_url.as_deref())
    .bind(req.file_type.as_deref())
    .bind(file_hash.as_deref())
    .bind(req.content_text.as_deref())
    .bind(simhash)
    .bind(next_approval)
    .bind(next_sync)
    .bind(caller.user_id)
    .bind(id)
    .bind(caller.tenant_id)
    .execute(&mut *tx)
    .await
    .map_err(|e| GatewayError::Internal(format!("update kb_document failed: {}", e)))?;

    if res.rows_affected() == 0 {
        return Err(GatewayError::NotFound("文档不存在".to_string()));
    }

    if let Some(ref d_ids) = req.acl_dept_ids {
        sync_doc_acl_depts(&mut tx, caller.tenant_id, id, d_ids).await?;
    }
    tx.commit()
        .await
        .map_err(|e| GatewayError::Internal(format!("commit tx failed: {}", e)))?;

    fetch_doc_response(&state, caller.tenant_id, id).await
}

async fn delete_document(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let guard = load_and_check_doc_write_acl(&state, &headers, &caller, id).await?;
    let doc_version = guard.doc_version;

    let mut tx = state
        .db
        .begin()
        .await
        .map_err(|e| GatewayError::Internal(format!("begin tx failed: {}", e)))?;

    sqlx::query(
        "UPDATE kb_document SET deleted = id, doc_status = 'DEPRECATED', updated_by = ?, updated_at = NOW(3) \
         WHERE id = ? AND tenant_id = ? AND deleted = 0",
    )
    .bind(caller.user_id)
    .bind(id)
    .bind(caller.tenant_id)
    .execute(&mut *tx)
    .await
    .map_err(|e| GatewayError::Internal(format!("delete kb_document failed: {}", e)))?;

    sqlx::query(
        "UPDATE kb_chunk SET deleted = id, doc_status = 'DEPRECATED', updated_by = ?, updated_at = NOW(3) \
         WHERE doc_id = ? AND tenant_id = ? AND deleted = 0",
    )
    .bind(caller.user_id)
    .bind(id)
    .bind(caller.tenant_id)
    .execute(&mut *tx)
    .await
    .map_err(|e| GatewayError::Internal(format!("delete kb_chunk failed: {}", e)))?;

    enqueue_async_task(&mut tx, caller.tenant_id, id, doc_version, 0, "FAST_INDEX", "DOC_CLEANUP").await?;
    tx.commit()
        .await
        .map_err(|e| GatewayError::Internal(format!("commit tx failed: {}", e)))?;

    Ok(Json(ApiResponse::ok(())))
}

async fn get_document(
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
        "SELECT {} FROM kb_document WHERE id = ? AND tenant_id = ? AND deleted = 0 LIMIT 1",
        SELECT_DOC_COLUMNS
    );
    let row = sqlx::query(&sql)
        .bind(id)
        .bind(caller.tenant_id)
        .fetch_optional(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("query kb_document failed: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound("文档不存在".to_string()))?;

    let dept_map = load_doc_acl_dept_map(&state, caller.tenant_id, &[id]).await;
    let acl_depts = dept_map.get(&id).cloned().unwrap_or_else(|| {
        parse_csv_i64(
            row.try_get::<Option<String>, _>("acl_dept_ids")
                .ok()
                .flatten()
                .as_deref(),
        )
    });
    let doc_dept_id = row.try_get::<Option<i64>, _>("dept_id").ok().flatten();
    let share_type = row
        .try_get::<String, _>("share_type")
        .unwrap_or_else(|_| "SELF_DEPT".to_string());
    let created_by = row.try_get::<Option<i64>, _>("created_by").ok().flatten();

    if !is_doc_visible(&caller, &visible_depts, doc_dept_id, &share_type, &acl_depts, created_by) {
        return Err(GatewayError::Forbidden("无权查看该文档".to_string()));
    }

    Ok(Json(ApiResponse::ok(map_doc_row(&row, Some(&acl_depts)))))
}

async fn fetch_doc_response(
    state: &KbState,
    tenant_id: i64,
    id: i64,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let sql = format!(
        "SELECT {} FROM kb_document WHERE id = ? AND tenant_id = ? AND deleted = 0 LIMIT 1",
        SELECT_DOC_COLUMNS
    );
    let row = sqlx::query(&sql)
        .bind(id)
        .bind(tenant_id)
        .fetch_optional(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("query kb_document failed: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound("文档不存在".to_string()))?;
    let dept_map = load_doc_acl_dept_map(state, tenant_id, &[id]).await;
    Ok(Json(ApiResponse::ok(map_doc_row(
        &row,
        dept_map.get(&id).map(Vec::as_slice),
    ))))
}

async fn page_documents_get(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Query(q): Query<DocumentQuery>,
) -> Result<Json<ApiResponse<PageResult<serde_json::Value>>>, GatewayError> {
    page_documents_impl(&state, &headers, q).await
}

async fn page_documents_post(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    body: Option<Json<DocumentQuery>>,
) -> Result<Json<ApiResponse<PageResult<serde_json::Value>>>, GatewayError> {
    page_documents_impl(&state, &headers, body.map(|b| b.0).unwrap_or_default()).await
}

async fn page_documents_impl(
    state: &KbState,
    headers: &HeaderMap,
    q: DocumentQuery,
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
        "SELECT {} FROM kb_document \
         WHERE tenant_id = ? AND deleted = 0 \
           AND (? IS NULL OR kb_id = ?) \
           AND (? IS NULL OR category_id = ?) \
           AND (? IS NULL OR approval_status = ?) \
           AND (? IS NULL OR lifecycle_status = ?) \
           AND (? IS NULL OR title LIKE ? ESCAPE '\\\\' OR tags LIKE ? ESCAPE '\\\\') \
         ORDER BY created_at DESC, id DESC",
        SELECT_DOC_COLUMNS
    );
    let rows = sqlx::query(&sql)
        .bind(caller.tenant_id)
        .bind(q.kb_id)
        .bind(q.kb_id)
        .bind(q.category_id)
        .bind(q.category_id)
        .bind(q.approval_status.as_deref())
        .bind(q.approval_status.as_deref())
        .bind(q.lifecycle_status.as_deref())
        .bind(q.lifecycle_status.as_deref())
        .bind(kw.as_deref())
        .bind(kw.as_deref())
        .bind(kw.as_deref())
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("list kb_document failed: {}", e)))?;

    let all_ids: Vec<i64> = rows
        .iter()
        .filter_map(|r| r.try_get::<i64, _>("id").ok())
        .collect();
    let dept_map = load_doc_acl_dept_map(state, caller.tenant_id, &all_ids).await;

    let mut visible = Vec::new();
    for r in &rows {
        let did: i64 = r.try_get("id").unwrap_or_default();
        let acl_depts = dept_map.get(&did).cloned().unwrap_or_else(|| {
            parse_csv_i64(
                r.try_get::<Option<String>, _>("acl_dept_ids")
                    .ok()
                    .flatten()
                    .as_deref(),
            )
        });
        let doc_dept_id = r.try_get::<Option<i64>, _>("dept_id").ok().flatten();
        let share_type = r
            .try_get::<String, _>("share_type")
            .unwrap_or_else(|_| "SELF_DEPT".to_string());
        let created_by = r.try_get::<Option<i64>, _>("created_by").ok().flatten();

        if is_doc_visible(&caller, &visible_depts, doc_dept_id, &share_type, &acl_depts, created_by) {
            visible.push(map_doc_row(r, Some(&acl_depts)));
        }
    }

    let total = visible.len() as i64;
    let bounds = gateway_kernel::PageBounds::from_i64(q.page_num, q.page_size, 200);
    let (page, size, start) = (bounds.page, bounds.size, bounds.offset as usize);
    let records = visible.into_iter().skip(start).take(size as usize).collect();

    Ok(Json(ApiResponse::ok(PageResult::of(records, total, page, size))))
}

async fn list_versions(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
) -> Result<Json<ApiResponse<Vec<serde_json::Value>>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let row = sqlx::query(
        "SELECT kb_id, title, biz_entity FROM kb_document WHERE id = ? AND tenant_id = ? AND deleted = 0 LIMIT 1",
    )
    .bind(id)
    .bind(caller.tenant_id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query doc failed: {}", e)))?
    .ok_or_else(|| GatewayError::NotFound("文档不存在".to_string()))?;

    let kb_id: i64 = row.try_get("kb_id").unwrap_or_default();
    let title: String = row.try_get("title").unwrap_or_default();

    let sql = format!(
        "SELECT {} FROM kb_document \
         WHERE tenant_id = ? AND kb_id = ? AND deleted = 0 \
           AND (id = ? OR superseded_by = ? OR title = ?) \
         ORDER BY doc_version DESC, id DESC LIMIT 50",
        SELECT_DOC_COLUMNS
    );
    let rows = sqlx::query(&sql)
        .bind(caller.tenant_id)
        .bind(kb_id)
        .bind(id)
        .bind(id)
        .bind(&title)
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("query versions failed: {}", e)))?;

    let list = rows.iter().map(|r| map_doc_row(r, None)).collect();
    Ok(Json(ApiResponse::ok(list)))
}

async fn upload_new_version(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Path(old_id): Path<i64>,
    mut multipart: Multipart,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let guard = load_and_check_doc_write_acl(&state, &headers, &caller, old_id).await?;

    let kb_id = guard.kb_id;
    let mut category_id = guard.category_id;
    let mut dept_id = guard.dept_id;
    let mut share_type = guard.share_type;
    let mut title = guard.title;
    let old_ver = guard.doc_version;
    let mut filename = String::new();
    let mut file_bytes = Vec::new();

    while let Some(field) = multipart
        .next_field()
        .await
        .map_err(|e| GatewayError::BadRequest(format!("读取上传表单失败: {}", e)))?
    {
        let fname = field.name().unwrap_or("").to_string();
        if fname == "file" || field.file_name().is_some() {
            filename = field.file_name().unwrap_or("document.txt").to_string();
            file_bytes = field
                .bytes()
                .await
                .map_err(|e| GatewayError::BadRequest(format!("读取文件失败: {}", e)))?
                .to_vec();
        } else if let Ok(txt) = field.text().await {
            match fname.as_str() {
                "categoryId" => category_id = txt.trim().parse().ok().or(category_id),
                "deptId" => dept_id = txt.trim().parse().ok().or(dept_id),
                "shareType" if !txt.trim().is_empty() => share_type = txt.trim().to_string(),
                "title" if !txt.trim().is_empty() => title = txt.trim().to_string(),
                _ => {}
            }
        }
    }
    if file_bytes.is_empty() {
        return Err(GatewayError::BadRequest("新版文件不能为空".to_string()));
    }

    crate::cleaning::validate_file_security(&filename, &file_bytes)?;
    let new_id = next_snowflake_id();
    let ext = sanitize_file_ext(&filename);
    let dir = std::path::PathBuf::from(&state.config.upload_dir);
    let _ = tokio::fs::create_dir_all(&dir).await;
    let stored_path = dir.join(format!("{}_{}_v{}.{}", caller.tenant_id, new_id, old_ver + 1, ext));
    tokio::fs::write(&stored_path, &file_bytes)
        .await
        .map_err(|e| GatewayError::Internal(format!("保存新版文件失败: {}", e)))?;

    let file_hash = bytes_to_lower_hex(&Sha256::digest(&file_bytes));
    let content_text = if matches!(ext.as_str(), "txt" | "md" | "markdown" | "json" | "csv") {
        Some(String::from_utf8_lossy(&file_bytes).to_string())
    } else {
        None
    };

    let mut tx = state
        .db
        .begin()
        .await
        .map_err(|e| GatewayError::Internal(format!("begin tx failed: {}", e)))?;

    sqlx::query(
        "INSERT INTO kb_document \
         (id, tenant_id, kb_id, category_id, dept_id, share_type, title, file_url, file_type, \
          file_hash, content_text, approval_status, sync_status, doc_version, lifecycle_status, \
          doc_status, deleted, created_by, updated_by, created_at, updated_at) \
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'DRAFT', 'NONE', ?, 'ACTIVE', 'ACTIVE', 0, ?, ?, NOW(3), NOW(3))",
    )
    .bind(new_id)
    .bind(caller.tenant_id)
    .bind(kb_id)
    .bind(category_id)
    .bind(dept_id)
    .bind(&share_type)
    .bind(&title)
    .bind(stored_path.to_string_lossy().as_ref())
    .bind(&ext)
    .bind(&file_hash)
    .bind(content_text.as_deref())
    .bind(old_ver + 1)
    .bind(caller.user_id)
    .bind(caller.user_id)
    .execute(&mut *tx)
    .await
    .map_err(|e| GatewayError::Internal(format!("insert new version failed: {}", e)))?;

    sqlx::query(
        "UPDATE kb_document SET superseded_by = ?, lifecycle_status = 'ARCHIVED', doc_status = 'DEPRECATED', \
         updated_by = ?, updated_at = NOW(3) WHERE id = ? AND tenant_id = ?",
    )
    .bind(new_id)
    .bind(caller.user_id)
    .bind(old_id)
    .bind(caller.tenant_id)
    .execute(&mut *tx)
    .await
    .map_err(|e| GatewayError::Internal(format!("archive old version failed: {}", e)))?;

    enqueue_async_task(&mut tx, caller.tenant_id, old_id, old_ver, 0, "FAST_INDEX", "DOC_CLEANUP").await?;
    tx.commit()
        .await
        .map_err(|e| GatewayError::Internal(format!("commit tx failed: {}", e)))?;

    fetch_doc_response(&state, caller.tenant_id, new_id).await
}

async fn archive_document(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let guard = load_and_check_doc_write_acl(&state, &headers, &caller, id).await?;
    let doc_version = guard.doc_version;

    let mut tx = state
        .db
        .begin()
        .await
        .map_err(|e| GatewayError::Internal(format!("begin tx failed: {}", e)))?;

    sqlx::query(
        "UPDATE kb_document SET lifecycle_status = 'ARCHIVED', doc_status = 'DEPRECATED', \
         updated_by = ?, updated_at = NOW(3) WHERE id = ? AND tenant_id = ? AND deleted = 0",
    )
    .bind(caller.user_id)
    .bind(id)
    .bind(caller.tenant_id)
    .execute(&mut *tx)
    .await
    .map_err(|e| GatewayError::Internal(format!("archive doc failed: {}", e)))?;

    sqlx::query(
        "UPDATE kb_chunk SET doc_status = 'DEPRECATED', updated_by = ?, updated_at = NOW(3) \
         WHERE doc_id = ? AND tenant_id = ? AND deleted = 0",
    )
    .bind(caller.user_id)
    .bind(id)
    .bind(caller.tenant_id)
    .execute(&mut *tx)
    .await
    .map_err(|e| GatewayError::Internal(format!("deprecate chunks failed: {}", e)))?;

    enqueue_async_task(&mut tx, caller.tenant_id, id, doc_version, 0, "FAST_INDEX", "DOC_CLEANUP").await?;
    tx.commit()
        .await
        .map_err(|e| GatewayError::Internal(format!("commit tx failed: {}", e)))?;

    fetch_doc_response(&state, caller.tenant_id, id).await
}

async fn retry_semantic(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let doc_version: i32 = sqlx::query_scalar(
        "SELECT doc_version FROM kb_document WHERE id = ? AND tenant_id = ? AND deleted = 0 LIMIT 1",
    )
    .bind(id)
    .bind(caller.tenant_id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query doc failed: {}", e)))?
    .ok_or_else(|| GatewayError::NotFound("文档不存在".to_string()))?;

    let mut tx = state
        .db
        .begin()
        .await
        .map_err(|e| GatewayError::Internal(format!("begin tx failed: {}", e)))?;

    sqlx::query(
        "UPDATE kb_document SET graph_status = 'NONE', wiki_status = 'NONE', wiki_error_msg = NULL, \
         updated_by = ?, updated_at = NOW(3) WHERE id = ? AND tenant_id = ?",
    )
    .bind(caller.user_id)
    .bind(id)
    .bind(caller.tenant_id)
    .execute(&mut *tx)
    .await
    .map_err(|e| GatewayError::Internal(format!("reset semantic status failed: {}", e)))?;

    enqueue_async_task(&mut tx, caller.tenant_id, id, doc_version, 0, "SLOW_SEMANTIC", "DOC_INGEST").await?;
    tx.commit()
        .await
        .map_err(|e| GatewayError::Internal(format!("commit tx failed: {}", e)))?;

    Ok(Json(ApiResponse::ok(())))
}

/// 切片输出结构（含上下文窗口与偏移量，用于 `kb_chunk` 落库）。
#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ChunkPiece {
    pub content: String,
    pub window_content: String,
    pub window_start: i32,
    pub window_end: i32,
    pub section_path: Option<String>,
}

/// Markdown 标题感知 + 自适应滑动窗口切片器（按 Unicode 字符数切片，避免中文多字节截断）。
pub fn split_markdown_chunks(
    text: &str,
    chunk_size: usize,
    overlap: usize,
    window_expand: usize,
) -> Vec<ChunkPiece> {
    let trimmed = text.trim();
    if trimmed.is_empty() {
        return Vec::new();
    }
    let size = chunk_size.clamp(80, 2000);
    let step = size.saturating_sub(overlap.min(size / 2)).max(1);
    let chars: Vec<char> = trimmed.chars().collect();
    let total = chars.len();

    // 记录每个字符位置最近的 Markdown 标题面包屑
    let mut heading_spans: Vec<(usize, String)> = Vec::new();
    let mut offset = 0usize;
    for line in trimmed.split('\n') {
        let lt = line.trim();
        if lt.starts_with('#') {
            let h = lt.trim_start_matches('#').trim();
            if !h.is_empty() {
                heading_spans.push((offset, h.to_string()));
            }
        }
        offset += line.chars().count() + 1;
    }

    let mut chunks = Vec::new();
    let mut start = 0usize;
    while start < total {
        let end = (start + size).min(total);
        let content: String = chars[start..end].iter().collect();
        let w_start = start.saturating_sub(window_expand);
        let w_end = (end + window_expand).min(total);
        let window_content: String = chars[w_start..w_end].iter().collect();
        let section_path = heading_spans
            .iter()
            .rev()
            .find(|(pos, _)| *pos <= start)
            .map(|(_, h)| h.clone());

        if !content.trim().is_empty() {
            chunks.push(ChunkPiece {
                content,
                window_content,
                window_start: w_start as i32,
                window_end: w_end as i32,
                section_path,
            });
        }
        if end >= total {
            break;
        }
        start += step;
    }
    chunks
}

async fn auto_chunk(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Path(doc_id): Path<i64>,
    body: Option<Json<AutoChunkReq>>,
) -> Result<Json<ApiResponse<Vec<serde_json::Value>>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let doc = sqlx::query(
        "SELECT d.kb_id, d.content_text, d.tags, d.biz_entity, d.topic_key, d.scope_key, \
                d.doc_version, d.org_scope, d.visible_roles, \
                COALESCE(b.rag_chunk_size, 300) AS rag_chunk_size, \
                COALESCE(b.rag_chunk_overlap, 40) AS rag_chunk_overlap \
         FROM kb_document d \
         LEFT JOIN kb_base b ON b.id = d.kb_id AND b.deleted = 0 \
         WHERE d.id = ? AND d.tenant_id = ? AND d.deleted = 0 LIMIT 1",
    )
    .bind(doc_id)
    .bind(caller.tenant_id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query doc for chunking failed: {}", e)))?
    .ok_or_else(|| GatewayError::NotFound("文档不存在".to_string()))?;

    let raw_text = body
        .and_then(|b| b.0.raw_text)
        .filter(|s| !s.trim().is_empty())
        .or_else(|| doc.try_get::<Option<String>, _>("content_text").ok().flatten())
        .ok_or_else(|| GatewayError::BadRequest("文档缺少可切片正文，请传入 rawText".to_string()))?;

    let chunk_size = doc.try_get::<i32, _>("rag_chunk_size").unwrap_or(300) as usize;
    let overlap = doc.try_get::<i32, _>("rag_chunk_overlap").unwrap_or(40) as usize;
    let (cleaned_text, _density) = crate::cleaning::clean_document_text(&raw_text);
    let pieces: Vec<ChunkPiece> = split_markdown_chunks(
        &cleaned_text,
        chunk_size,
        overlap,
        state.config.retrieval.window_expand_size,
    )
    .into_iter()
    .filter(|p| crate::cleaning::is_quality_chunk(&p.content))
    .collect();

    let tags: Option<String> = doc.try_get("tags").ok().flatten();
    let biz_entity: Option<String> = doc.try_get("biz_entity").ok().flatten();
    let topic_key: Option<String> = doc.try_get("topic_key").ok().flatten();
    let scope_key: Option<String> = doc.try_get("scope_key").ok().flatten();
    let doc_version: i32 = doc.try_get("doc_version").unwrap_or(1);
    let org_scope: Option<String> = doc.try_get("org_scope").ok().flatten();
    let visible_roles: Option<String> = doc.try_get("visible_roles").ok().flatten();

    let mut tx = state
        .db
        .begin()
        .await
        .map_err(|e| GatewayError::Internal(format!("begin tx failed: {}", e)))?;

    sqlx::query(
        "UPDATE kb_chunk SET deleted = id, updated_by = ?, updated_at = NOW(3) \
         WHERE tenant_id = ? AND doc_id = ? AND deleted = 0",
    )
    .bind(caller.user_id)
    .bind(caller.tenant_id)
    .bind(doc_id)
    .execute(&mut *tx)
    .await
    .map_err(|e| GatewayError::Internal(format!("soft delete old chunks failed: {}", e)))?;

    let mut created = Vec::with_capacity(pieces.len());
    for (idx, p) in pieces.iter().enumerate() {
        let cid = next_snowflake_id();
        sqlx::query(
            "INSERT INTO kb_chunk \
             (id, tenant_id, doc_id, content, window_content, window_start, window_end, page_no, \
              section_path, tags, biz_entity, topic_key, scope_key, doc_version, doc_status, \
              org_scope, visible_roles, sync_status, deleted, created_by, updated_by, created_at, updated_at) \
             VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'ACTIVE', ?, ?, 'NONE', 0, ?, ?, NOW(3), NOW(3))",
        )
        .bind(cid)
        .bind(caller.tenant_id)
        .bind(doc_id)
        .bind(&p.content)
        .bind(&p.window_content)
        .bind(p.window_start)
        .bind(p.window_end)
        .bind((idx + 1) as i32)
        .bind(p.section_path.as_deref())
        .bind(tags.as_deref())
        .bind(biz_entity.as_deref())
        .bind(topic_key.as_deref())
        .bind(scope_key.as_deref())
        .bind(doc_version)
        .bind(org_scope.as_deref())
        .bind(visible_roles.as_deref())
        .bind(caller.user_id)
        .bind(caller.user_id)
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("insert kb_chunk failed: {}", e)))?;

        created.push(serde_json::json!({
            "id": cid,
            "docId": doc_id,
            "content": p.content,
            "windowContent": p.window_content,
            "windowStart": p.window_start,
            "windowEnd": p.window_end,
            "pageNo": idx + 1,
            "sectionPath": p.section_path,
            "docVersion": doc_version
        }));
    }

    tx.commit()
        .await
        .map_err(|e| GatewayError::Internal(format!("commit chunks tx failed: {}", e)))?;

    Ok(Json(ApiResponse::ok(created)))
}

async fn list_chunks(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Path(doc_id): Path<i64>,
) -> Result<Json<ApiResponse<Vec<serde_json::Value>>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let rows = sqlx::query(
        "SELECT id, doc_id, content, window_content, window_start, window_end, page_no, \
                section_path, tags, biz_entity, topic_key, scope_key, doc_version, doc_status, sync_status, created_at \
         FROM kb_chunk WHERE tenant_id = ? AND doc_id = ? AND deleted = 0 ORDER BY id ASC",
    )
    .bind(caller.tenant_id)
    .bind(doc_id)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query kb_chunk failed: {}", e)))?;

    let list = rows
        .iter()
        .map(|r| {
            serde_json::json!({
                "id": r.try_get::<i64, _>("id").unwrap_or_default().to_string(),
                "docId": r.try_get::<i64, _>("doc_id").unwrap_or(doc_id),
                "content": r.try_get::<String, _>("content").unwrap_or_default(),
                "windowContent": r.try_get::<Option<String>, _>("window_content").ok().flatten(),
                "windowStart": r.try_get::<Option<i32>, _>("window_start").ok().flatten(),
                "windowEnd": r.try_get::<Option<i32>, _>("window_end").ok().flatten(),
                "pageNo": r.try_get::<Option<i32>, _>("page_no").ok().flatten(),
                "sectionPath": r.try_get::<Option<String>, _>("section_path").ok().flatten(),
                "tags": r.try_get::<Option<String>, _>("tags").ok().flatten(),
                "bizEntity": r.try_get::<Option<String>, _>("biz_entity").ok().flatten(),
                "topicKey": r.try_get::<Option<String>, _>("topic_key").ok().flatten(),
                "scopeKey": r.try_get::<Option<String>, _>("scope_key").ok().flatten(),
                "docVersion": r.try_get::<i32, _>("doc_version").unwrap_or(1),
                "docStatus": r.try_get::<String, _>("doc_status").unwrap_or_else(|_| "ACTIVE".to_string()),
                "syncStatus": r.try_get::<String, _>("sync_status").unwrap_or_else(|_| "NONE".to_string()),
                "createdAt": r.try_get::<NaiveDateTime, _>("created_at").ok().map(|dt| dt.format("%Y-%m-%d %H:%M:%S").to_string()),
            })
        })
        .collect();

    Ok(Json(ApiResponse::ok(list)))
}

async fn approval_submit(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Path((biz_type, biz_id)): Path<(String, i64)>,
    body: Option<Json<ApprovalReq>>,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    transition_approval(&state, &headers, &biz_type, biz_id, "SUBMIT", "PENDING", body.and_then(|b| b.0.comment)).await
}

async fn approval_approve(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Path((biz_type, biz_id)): Path<(String, i64)>,
    body: Option<Json<ApprovalReq>>,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    transition_approval(&state, &headers, &biz_type, biz_id, "APPROVE", "APPROVED", body.and_then(|b| b.0.comment)).await
}

async fn approval_reject(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Path((biz_type, biz_id)): Path<(String, i64)>,
    body: Option<Json<ApprovalReq>>,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    transition_approval(&state, &headers, &biz_type, biz_id, "REJECT", "REJECTED", body.and_then(|b| b.0.comment)).await
}

async fn transition_approval(
    state: &KbState,
    headers: &HeaderMap,
    raw_biz_type: &str,
    biz_id: i64,
    action: &str,
    to_status: &str,
    comment: Option<String>,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let caller = extract_kb_caller(headers, &state.internal_auth, state.config.default_tenant_id)?;
    let biz_type = raw_biz_type.trim().to_ascii_uppercase();
    if !matches!(biz_type.as_str(), "DOC" | "WIKI") {
        return Err(GatewayError::BadRequest("bizType 仅支持 DOC 或 WIKI".to_string()));
    }
    if action == "REJECT" && comment.as_deref().map(str::trim).unwrap_or("").is_empty() {
        return Err(GatewayError::BadRequest("驳回审批必须填写审批意见".to_string()));
    }

    let mut wiki_es_sync: Option<WikiIndexRecord> = None;

    let mut tx = state
        .db
        .begin()
        .await
        .map_err(|e| GatewayError::Internal(format!("begin tx failed: {}", e)))?;

    let (from_status, doc_version) = if biz_type == "DOC" {
        let row = sqlx::query(
            "SELECT approval_status, doc_version, dept_id, share_type, acl_dept_ids, created_by \
             FROM kb_document WHERE id = ? AND tenant_id = ? AND deleted = 0 LIMIT 1",
        )
        .bind(biz_id)
        .bind(caller.tenant_id)
        .fetch_optional(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("query doc approval failed: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound("文档不存在".to_string()))?;

        if !caller.is_super_admin {
            let visible_depts = fetch_user_dept_scope(
                &state.http,
                &state.config.admin_core_url,
                headers,
                &state.internal_auth,
                caller.user_id,
            )
            .await;
            let dept_map = load_doc_acl_dept_map(state, caller.tenant_id, &[biz_id]).await;
            let acl_depts = dept_map.get(&biz_id).cloned().unwrap_or_else(|| {
                parse_csv_i64(
                    row.try_get::<Option<String>, _>("acl_dept_ids")
                        .ok()
                        .flatten()
                        .as_deref(),
                )
            });
            let doc_dept_id = row.try_get::<Option<i64>, _>("dept_id").ok().flatten();
            let share_type = row
                .try_get::<Option<String>, _>("share_type")
                .ok()
                .flatten()
                .unwrap_or_else(|| "SELF_DEPT".to_string());
            let created_by = row.try_get::<Option<i64>, _>("created_by").ok().flatten();
            if !is_doc_visible(&caller, &visible_depts, doc_dept_id, &share_type, &acl_depts, created_by) {
                return Err(GatewayError::Forbidden("无权操作该文档".to_string()));
            }
        }

        let st: String = row.try_get("approval_status").unwrap_or_else(|_| "DRAFT".to_string());
        let ver: i32 = row.try_get("doc_version").unwrap_or(1);

        let valid_transition = match action {
            "SUBMIT" => matches!(st.as_str(), "DRAFT" | "REJECTED"),
            "APPROVE" | "REJECT" => st == "PENDING",
            _ => false,
        };
        if !valid_transition {
            return Err(GatewayError::BadRequest(format!(
                "当前审批状态 {} 不允许执行 {} 操作",
                st, action
            )));
        }

        let sync_st = if to_status == "APPROVED" { "PENDING" } else { "NONE" };
        let upd = sqlx::query(
            "UPDATE kb_document SET approval_status = ?, sync_status = ?, updated_by = ?, updated_at = NOW(3) \
             WHERE id = ? AND tenant_id = ? AND deleted = 0 AND approval_status = ?",
        )
        .bind(to_status)
        .bind(sync_st)
        .bind(caller.user_id)
        .bind(biz_id)
        .bind(caller.tenant_id)
        .bind(&st)
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("update doc approval failed: {}", e)))?;

        if upd.rows_affected() == 0 {
            return Err(GatewayError::BadRequest("审批状态已变更，请刷新后重试".to_string()));
        }

        if to_status == "APPROVED" {
            // 一次审批触发快慢双通道幂等入库任务（V18/V19）
            enqueue_async_task(&mut tx, caller.tenant_id, biz_id, ver, 0, "FAST_INDEX", "DOC_INGEST").await?;
            enqueue_async_task(&mut tx, caller.tenant_id, biz_id, ver, 0, "SLOW_SEMANTIC", "DOC_INGEST").await?;
        }
        (st, ver)
    } else {
        let wiki_row = sqlx::query(
            "SELECT kb_id, title, summary, perm_bucket_hash, approval_status \
             FROM kb_wiki_page WHERE id = ? AND tenant_id = ? AND deleted = 0 LIMIT 1",
        )
        .bind(biz_id)
        .bind(caller.tenant_id)
        .fetch_optional(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("query wiki approval failed: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound("Wiki词条不存在".to_string()))?;

        let kb_id: i64 = wiki_row.get("kb_id");
        crate::base_handlers::ensure_base_visible(state, headers, &caller, kb_id).await?;

        let st: String = wiki_row
            .try_get("approval_status")
            .unwrap_or_else(|_| "DRAFT".to_string());
        let valid_transition = match action {
            "SUBMIT" => matches!(st.as_str(), "DRAFT" | "REJECTED"),
            "APPROVE" | "REJECT" => st == "PENDING",
            _ => false,
        };
        if !valid_transition {
            return Err(GatewayError::BadRequest(format!(
                "当前审批状态 {} 不允许执行 {} 操作",
                st, action
            )));
        }

        let gov_st = match to_status {
            "APPROVED" => "ACTIVE",
            "REJECTED" => "ARCHIVED",
            _ => "DRAFT",
        };
        let upd = sqlx::query(
            "UPDATE kb_wiki_page SET approval_status = ?, governance_status = ?, updated_by = ?, updated_at = NOW(3) \
             WHERE id = ? AND tenant_id = ? AND deleted = 0 AND approval_status = ?",
        )
        .bind(to_status)
        .bind(gov_st)
        .bind(caller.user_id)
        .bind(biz_id)
        .bind(caller.tenant_id)
        .bind(&st)
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("update wiki approval failed: {}", e)))?;

        if upd.rows_affected() == 0 {
            return Err(GatewayError::BadRequest("审批状态已变更，请刷新后重试".to_string()));
        }

        if to_status == "APPROVED" {
            wiki_es_sync = Some(WikiIndexRecord {
                wiki_id: biz_id,
                tenant_id: caller.tenant_id,
                kb_id,
                title: wiki_row.try_get("title").unwrap_or_default(),
                summary: wiki_row
                    .try_get::<Option<String>, _>("summary")
                    .ok()
                    .flatten()
                    .unwrap_or_default(),
                approval_status: "APPROVED".to_string(),
                perm_bucket_hash: wiki_row
                    .try_get::<Option<String>, _>("perm_bucket_hash")
                    .ok()
                    .flatten()
                    .unwrap_or_default(),
            });
        }
        (st, 0)
    };

    let rec_id = next_snowflake_id();
    sqlx::query(
        "INSERT INTO kb_approval_record \
         (id, tenant_id, biz_type, biz_id, action, from_status, to_status, operator_id, operator_name, comment, \
          deleted, created_by, updated_by, created_at, updated_at) \
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, ?, NOW(3), NOW(3))",
    )
    .bind(rec_id)
    .bind(caller.tenant_id)
    .bind(&biz_type)
    .bind(biz_id)
    .bind(action)
    .bind(&from_status)
    .bind(to_status)
    .bind(caller.user_id)
    .bind(&caller.username)
    .bind(comment.as_deref())
    .bind(caller.user_id)
    .bind(caller.user_id)
    .execute(&mut *tx)
    .await
    .map_err(|e| GatewayError::Internal(format!("insert approval record failed: {}", e)))?;

    tx.commit()
        .await
        .map_err(|e| GatewayError::Internal(format!("commit approval tx failed: {}", e)))?;

    if let Some(wiki_rec) = wiki_es_sync {
        if let Err(e) = state.es.upsert_wiki(&wiki_rec).await {
            tracing::warn!(wiki_id = wiki_rec.wiki_id, error = %e, "sync approved wiki to ES kb_wiki_idx failed");
        }
    }

    Ok(Json(ApiResponse::ok(serde_json::json!({
        "id": rec_id,
        "tenantId": caller.tenant_id,
        "bizType": biz_type,
        "bizId": biz_id,
        "docVersion": doc_version,
        "action": action,
        "fromStatus": from_status,
        "toStatus": to_status,
        "operatorId": caller.user_id,
        "operatorName": caller.username,
        "comment": comment
    }))))
}

async fn approval_history(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Path((biz_type, biz_id)): Path<(String, i64)>,
) -> Result<Json<ApiResponse<Vec<serde_json::Value>>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let bt = biz_type.trim().to_ascii_uppercase();
    let rows = sqlx::query(
        "SELECT id, biz_type, biz_id, action, from_status, to_status, operator_id, operator_name, comment, created_at \
         FROM kb_approval_record \
         WHERE tenant_id = ? AND biz_type = ? AND biz_id = ? AND deleted = 0 \
         ORDER BY created_at DESC, id DESC",
    )
    .bind(caller.tenant_id)
    .bind(&bt)
    .bind(biz_id)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query approval history failed: {}", e)))?;

    let list = rows
        .iter()
        .map(|r| {
            serde_json::json!({
                "id": r.try_get::<i64, _>("id").unwrap_or_default().to_string(),
                "bizType": r.try_get::<String, _>("biz_type").unwrap_or_default(),
                "bizId": r.try_get::<i64, _>("biz_id").unwrap_or(biz_id),
                "action": r.try_get::<String, _>("action").unwrap_or_default(),
                "fromStatus": r.try_get::<String, _>("from_status").unwrap_or_default(),
                "toStatus": r.try_get::<String, _>("to_status").unwrap_or_default(),
                "operatorId": r.try_get::<i64, _>("operator_id").unwrap_or_default(),
                "operatorName": r.try_get::<Option<String>, _>("operator_name").ok().flatten(),
                "comment": r.try_get::<Option<String>, _>("comment").ok().flatten(),
                "createdAt": r.try_get::<NaiveDateTime, _>("created_at").ok().map(|dt| dt.format("%Y-%m-%d %H:%M:%S").to_string()),
            })
        })
        .collect();

    Ok(Json(ApiResponse::ok(list)))
}

async fn enqueue_async_task(
    tx: &mut sqlx::Transaction<'_, MySql>,
    tenant_id: i64,
    doc_id: i64,
    doc_version: i32,
    wiki_page_id: i64,
    lane: &str,
    task_type: &str,
) -> Result<(), GatewayError> {
    sqlx::query(
        "INSERT INTO kb_async_task \
         (id, tenant_id, doc_id, doc_version, wiki_page_id, lane, task_type, status, retry_count, created_at, updated_at) \
         VALUES (?, ?, ?, ?, ?, ?, ?, 'PENDING', 0, NOW(3), NOW(3)) \
         ON DUPLICATE KEY UPDATE status = 'PENDING', retry_count = 0, next_retry_at = NULL, error_msg = NULL, updated_at = NOW(3)",
    )
    .bind(next_snowflake_id())
    .bind(tenant_id)
    .bind(doc_id)
    .bind(doc_version)
    .bind(wiki_page_id)
    .bind(lane)
    .bind(task_type)
    .execute(&mut **tx)
    .await
    .map_err(|e| GatewayError::Internal(format!("enqueue kb_async_task failed: {}", e)))?;
    Ok(())
}


fn sanitize_file_ext(filename: &str) -> String {
    let raw = filename.rsplit('.').next().unwrap_or("txt");
    let clean: String = raw
        .chars()
        .filter(|c| c.is_ascii_alphanumeric())
        .take(12)
        .collect::<String>()
        .to_ascii_lowercase();
    if clean.is_empty() {
        "txt".to_string()
    } else {
        clean
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn markdown_chunker_tracks_headings_and_window_offsets() {
        let md = "# 第一章 总则\n本制度适用于公司全体员工。\n## 1.1 差旅标准\n出差住宿与交通补贴按照职级和城市等级执行报销审批流程。";
        let chunks = split_markdown_chunks(md, 90, 20, 30);
        assert!(!chunks.is_empty());
        assert_eq!(chunks[0].section_path.as_deref(), Some("第一章 总则"));
        assert!(chunks[0].window_end >= chunks[0].window_start);
        assert!(chunks[0].window_content.contains(&chunks[0].content));
    }

    #[test]
    fn simhash64_is_deterministic() {
        let a = compute_simhash64("企业 知识库 检索 引擎");
        let b = compute_simhash64("企业 知识库 检索 引擎");
        let c = compute_simhash64("完全 不同的 财务 报销 流程");
        assert_eq!(a, b);
        assert_ne!(a, c);
    }
}
