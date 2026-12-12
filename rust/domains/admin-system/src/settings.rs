//! 系统配置（含 Logo 上传）、微应用注册中心、皮肤偏好与首页总览模块。

use crate::SystemState;
use admin_infra::{extract_verified_caller, next_snowflake_id, PageResult};
use axum::extract::{Multipart, State};
use axum::http::HeaderMap;
use axum::routing::{get, post};
use axum::{Json, Router};
use base64::engine::general_purpose::STANDARD as BASE64_STD;
use base64::Engine;
use chrono::NaiveDateTime;
use gateway_kernel::{ApiResponse, GatewayError};
use serde::Deserialize;
use sqlx::Row;
use std::collections::HashMap;
use std::sync::Arc;

/// Aligned 1:1 with Java `SysConfigController`, `MicroAppController`,
/// `SysUserSkinPreferenceController`, and `OverviewController`.
pub fn routes(state: Arc<SystemState>) -> Router {
    Router::new()
        // SysConfigController
        .route("/api/admin/config/public", get(get_public_configs))
        .route("/api/admin/config", get(list_configs).post(save_configs))
        .route("/api/admin/config/logo", post(upload_logo))
        // MicroAppController
        .route("/api/admin/micro-app/page", post(page_micro_apps))
        .route("/api/admin/micro-app/enabled", get(enabled_micro_apps))
        .route("/api/admin/micro-app/save", post(save_micro_app))
        .route("/api/admin/micro-app/update", post(update_micro_app))
        .route("/api/admin/micro-app/delete", post(delete_micro_app))
        .route("/api/admin/micro-app/status", post(status_micro_app))
        // SysUserSkinPreferenceController
        .route("/api/admin/user/skin", get(get_user_skin).post(save_user_skin))
        // OverviewController
        .route("/api/overview", get(get_overview))
        .with_state(state)
}

async fn get_public_configs(
    State(state): State<Arc<SystemState>>,
) -> Result<Json<ApiResponse<HashMap<String, String>>>, GatewayError> {
    let rows = sqlx::query(
        "SELECT config_key, config_value FROM sys_config WHERE is_public = 1 ORDER BY id ASC",
    )
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query public sys_config failed: {}", e)))?;

    let mut map = HashMap::new();
    for r in rows {
        let k: String = r.try_get("config_key").unwrap_or_default();
        let v: String = r.try_get::<Option<String>, _>("config_value").ok().flatten().unwrap_or_default();
        map.insert(k, v);
    }
    Ok(Json(ApiResponse::ok(map)))
}

async fn list_configs(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let rows = sqlx::query(
        "SELECT id, config_key, config_value, value_type, description, is_public, update_time \
         FROM sys_config ORDER BY id ASC",
    )
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("list sys_config failed: {}", e)))?;

    let mut kv = serde_json::Map::new();
    for r in rows {
        let k: String = r.try_get("config_key").unwrap_or_default();
        let v: String = r.try_get::<Option<String>, _>("config_value").ok().flatten().unwrap_or_default();
        kv.insert(k, serde_json::Value::String(v));
    }
    Ok(Json(ApiResponse::ok(serde_json::Value::Object(kv))))
}

async fn save_configs(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(values): Json<HashMap<String, String>>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let op_id: Option<i64> = caller.user_id.parse().ok();

    for (k, v) in values {
        sqlx::query(
            "INSERT INTO sys_config (config_key, config_value, update_by, update_time) \
             VALUES (?, ?, ?, NOW()) \
             ON DUPLICATE KEY UPDATE config_value = VALUES(config_value), update_by = VALUES(update_by), update_time = NOW()",
        )
        .bind(&k)
        .bind(&v)
        .bind(op_id)
        .execute(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("save sys_config failed: {}", e)))?;
    }

    state.record_operation(&caller, "系统配置", "save", "保存系统配置", "POST", "/api/admin/config/save", Some("SYS_CONFIG"), None, "HIGH");
    Ok(Json(ApiResponse::ok(())))
}

async fn upload_logo(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    mut multipart: Multipart,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let op_id: Option<i64> = caller.user_id.parse().ok();

    let mut file_bytes: Option<(String, Vec<u8>)> = None;
    while let Some(field) = multipart
        .next_field()
        .await
        .map_err(|e| GatewayError::BadRequest(format!("读取上传文件失败: {}", e)))?
    {
        if field.name() == Some("file") || file_bytes.is_none() {
            let ct = field
                .content_type()
                .unwrap_or("image/png")
                .to_string();
            let bytes = field
                .bytes()
                .await
                .map_err(|e| GatewayError::BadRequest(format!("读取图片失败: {}", e)))?;
            if bytes.len() > 2 * 1024 * 1024 {
                return Err(GatewayError::BadRequest("Logo 大小不能超过 2MB".to_string()));
            }
            file_bytes = Some((ct, bytes.to_vec()));
            break;
        }
    }

    let (ct, bytes) = file_bytes.ok_or_else(|| GatewayError::BadRequest("请选择Logo文件".to_string()))?;
    let data_uri = format!("data:{};base64,{}", ct, BASE64_STD.encode(&bytes));

    sqlx::query(
        "INSERT INTO sys_config (config_key, config_value, value_type, is_public, update_by, update_time) \
         VALUES ('system.logo', ?, 'textarea', 1, ?, NOW()) \
         ON DUPLICATE KEY UPDATE config_value = VALUES(config_value), update_by = VALUES(update_by), update_time = NOW()",
    )
    .bind(&data_uri)
    .bind(op_id)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("save logo failed: {}", e)))?;

    state.record_operation(&caller, "系统配置", "upload_logo", "上传系统 Logo", "POST", "/api/admin/config/upload-logo", Some("SYS_CONFIG"), None, "MEDIUM");
    Ok(Json(ApiResponse::ok(serde_json::json!({ "url": data_uri }))))
}

#[derive(Debug, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
struct MicroAppQuery {
    #[serde(default = "default_page")]
    page_num: i64,
    #[serde(default = "default_size")]
    page_size: i64,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_str_non_empty")]
    keyword: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i8_flex")]
    status: Option<i8>,
}

fn default_page() -> i64 {
    1
}
fn default_size() -> i64 {
    10
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct MicroAppRequest {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    id: Option<i64>,
    app_code: Option<String>,
    app_name: Option<String>,
    entry_url: Option<String>,
    route_prefix: Option<String>,
    version: Option<String>,
    description: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    sort_order: Option<i32>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i8_flex")]
    status: Option<i8>,
}

fn map_micro_app(r: &sqlx::mysql::MySqlRow) -> serde_json::Value {
    serde_json::json!({
        "id": r.try_get::<i64, _>("id").unwrap_or_default().to_string(),
        "appCode": r.try_get::<String, _>("app_code").unwrap_or_default(),
        "appName": r.try_get::<String, _>("app_name").unwrap_or_default(),
        "entryUrl": r.try_get::<String, _>("entry_url").unwrap_or_default(),
        "routePrefix": r.try_get::<String, _>("route_prefix").unwrap_or_default(),
        "version": r.try_get::<String, _>("version").unwrap_or_else(|_| "1.0.0".to_string()),
        "description": r.try_get::<Option<String>, _>("description").ok().flatten(),
        "sortOrder": r.try_get::<i32, _>("sort_order").unwrap_or(0),
        "status": r.try_get::<i8, _>("status").unwrap_or(1),
        "createTime": r.try_get::<NaiveDateTime, _>("create_time").ok().map(|dt| dt.format("%Y-%m-%d %H:%M:%S").to_string()),
        "updateTime": r.try_get::<NaiveDateTime, _>("update_time").ok().map(|dt| dt.format("%Y-%m-%d %H:%M:%S").to_string()),
    })
}

async fn page_micro_apps(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    body: Option<Json<MicroAppQuery>>,
) -> Result<Json<ApiResponse<PageResult<serde_json::Value>>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let q = body.map(|b| b.0).unwrap_or_default();
    let bounds = gateway_kernel::PageBounds::from_i64(q.page_num, q.page_size, 100);
    let (page, size, offset) = (bounds.page, bounds.size, bounds.offset);
    let kw = gateway_kernel::sql_like_contains(q.keyword.as_deref());

    let total: i64 = sqlx::query_scalar(
        "SELECT COUNT(*) FROM sys_micro_app \
         WHERE deleted = 0 \
           AND (? IS NULL OR app_code LIKE ? ESCAPE '\\\\' OR app_name LIKE ? ESCAPE '\\\\') \
           AND (? IS NULL OR status = ?)",
    )
    .bind(kw.as_deref())
    .bind(kw.as_deref())
    .bind(kw.as_deref())
    .bind(q.status)
    .bind(q.status)
    .fetch_one(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("count query failed: {}", e)))?;

    let rows = sqlx::query(
        "SELECT id, app_code, app_name, entry_url, route_prefix, version, description, sort_order, status, create_time, update_time \
         FROM sys_micro_app \
         WHERE deleted = 0 \
           AND (? IS NULL OR app_code LIKE ? ESCAPE '\\\\' OR app_name LIKE ? ESCAPE '\\\\') \
           AND (? IS NULL OR status = ?) \
         ORDER BY sort_order ASC, id ASC LIMIT ? OFFSET ?",
    )
    .bind(kw.as_deref())
    .bind(kw.as_deref())
    .bind(kw.as_deref())
    .bind(q.status)
    .bind(q.status)
    .bind(size)
    .bind(offset)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("page micro apps failed: {}", e)))?;

    let records = rows.iter().map(map_micro_app).collect();
    Ok(Json(ApiResponse::ok(PageResult::of(records, total, page, size))))
}

async fn enabled_micro_apps(
    State(state): State<Arc<SystemState>>,
) -> Result<Json<ApiResponse<Vec<serde_json::Value>>>, GatewayError> {
    let rows = sqlx::query(
        "SELECT id, app_code, app_name, entry_url, route_prefix, version, description, sort_order, status, create_time, update_time \
         FROM sys_micro_app WHERE deleted = 0 AND status = 1 ORDER BY sort_order ASC, id ASC",
    )
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("list enabled micro apps failed: {}", e)))?;

    Ok(Json(ApiResponse::ok(rows.iter().map(map_micro_app).collect())))
}

async fn save_micro_app(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<MicroAppRequest>,
) -> Result<Json<ApiResponse<i64>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let op_id: Option<i64> = caller.user_id.parse().ok();
    let id = next_snowflake_id();
    let app_code = req.app_code.unwrap_or_default();
    let app_name = req.app_name.unwrap_or_default();
    let entry_url = req.entry_url.unwrap_or_default();
    let route_prefix = req.route_prefix.unwrap_or_default();

    sqlx::query(
        "INSERT INTO sys_micro_app \
         (id, app_code, app_name, entry_url, route_prefix, version, description, sort_order, status, deleted, create_by, create_time, update_time) \
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, NOW(), NOW())",
    )
    .bind(id)
    .bind(app_code.trim())
    .bind(app_name.trim())
    .bind(entry_url.trim())
    .bind(route_prefix.trim())
    .bind(req.version.as_deref().unwrap_or("1.0.0"))
    .bind(req.description.as_deref())
    .bind(req.sort_order.unwrap_or(0))
    .bind(req.status.unwrap_or(1))
    .bind(op_id)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("save micro app failed: {}", e)))?;

    state.record_operation(&caller, "微应用管理", "add", "新增微应用", "POST", "/api/admin/micro-app", Some("SYS_MICRO_APP"), Some(id.to_string()), "MEDIUM");
    Ok(Json(ApiResponse::ok(id)))
}

async fn update_micro_app(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<MicroAppRequest>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let op_id: Option<i64> = caller.user_id.parse().ok();
    let id = req.id.ok_or_else(|| GatewayError::BadRequest("缺少微应用ID".to_string()))?;

    sqlx::query(
        "UPDATE sys_micro_app SET \
         app_code = COALESCE(?, app_code), \
         app_name = COALESCE(?, app_name), \
         entry_url = COALESCE(?, entry_url), \
         route_prefix = COALESCE(?, route_prefix), \
         version = COALESCE(?, version), \
         description = COALESCE(?, description), \
         sort_order = COALESCE(?, sort_order), \
         status = COALESCE(?, status), \
         update_by = ?, update_time = NOW() \
         WHERE id = ? AND deleted = 0",
    )
    .bind(req.app_code.as_deref())
    .bind(req.app_name.as_deref())
    .bind(req.entry_url.as_deref())
    .bind(req.route_prefix.as_deref())
    .bind(req.version.as_deref())
    .bind(req.description.as_deref())
    .bind(req.sort_order)
    .bind(req.status)
    .bind(op_id)
    .bind(id)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("update micro app failed: {}", e)))?;

    state.record_operation(&caller, "微应用管理", "update", "修改微应用", "POST", "/api/admin/micro-app/update", Some("SYS_MICRO_APP"), Some(id.to_string()), "MEDIUM");
    Ok(Json(ApiResponse::ok(())))
}

async fn delete_micro_app(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<MicroAppRequest>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let id = req.id.ok_or_else(|| GatewayError::BadRequest("缺少微应用ID".to_string()))?;

    sqlx::query("UPDATE sys_micro_app SET deleted = 1, update_time = NOW() WHERE id = ?")
        .bind(id)
        .execute(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete micro app failed: {}", e)))?;

    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    state.record_operation(&caller, "微应用管理", "delete", "删除微应用", "POST", "/api/admin/micro-app/delete", Some("SYS_MICRO_APP"), Some(id.to_string()), "HIGH");
    Ok(Json(ApiResponse::ok(())))
}

async fn status_micro_app(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<MicroAppRequest>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let op_id: Option<i64> = caller.user_id.parse().ok();
    let id = req.id.ok_or_else(|| GatewayError::BadRequest("缺少微应用ID".to_string()))?;
    let status = req.status.ok_or_else(|| GatewayError::BadRequest("缺少状态参数".to_string()))?;

    sqlx::query(
        "UPDATE sys_micro_app SET status = ?, update_by = ?, update_time = NOW() WHERE id = ? AND deleted = 0",
    )
    .bind(status)
    .bind(op_id)
    .bind(id)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("status micro app failed: {}", e)))?;

    state.record_operation(&caller, "微应用管理", "status", "启停微应用", "POST", "/api/admin/micro-app/status", Some("SYS_MICRO_APP"), Some(id.to_string()), "MEDIUM");
    Ok(Json(ApiResponse::ok(())))
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct SkinPreferenceRequest {
    skin_id: String,
}

async fn get_user_skin(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let uid: i64 = caller
        .user_id
        .parse()
        .map_err(|_| GatewayError::Unauthorized("非法用户ID".to_string()))?;

    let skin_id: Option<String> = sqlx::query_scalar(
        "SELECT skin_id FROM sys_user_skin_preference WHERE user_id = ? LIMIT 1",
    )
    .bind(uid)
    .fetch_optional(&state.db)
    .await
    .unwrap_or(None);

    Ok(Json(ApiResponse::ok(serde_json::json!({
        "skinId": skin_id.unwrap_or_else(|| "national-green".to_string())
    }))))
}

async fn save_user_skin(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<SkinPreferenceRequest>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let uid: i64 = caller
        .user_id
        .parse()
        .map_err(|_| GatewayError::Unauthorized("非法用户ID".to_string()))?;

    sqlx::query(
        "INSERT INTO sys_user_skin_preference (user_id, skin_id, update_time) \
         VALUES (?, ?, NOW()) \
         ON DUPLICATE KEY UPDATE skin_id = VALUES(skin_id), update_time = NOW()",
    )
    .bind(uid)
    .bind(req.skin_id.trim())
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("save skin failed: {}", e)))?;

    state.record_operation(&caller, "用户管理", "save_skin", "修改外观偏好", "POST", "/api/admin/user/skin-preference", Some("SYS_USER"), Some(caller.user_id.clone()), "LOW");
    Ok(Json(ApiResponse::ok(())))
}

async fn get_overview(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let user_count: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM sys_user WHERE deleted = 0")
        .fetch_one(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("count query failed: {}", e)))?;
    let role_count: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM sys_role WHERE deleted = 0")
        .fetch_one(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("count query failed: {}", e)))?;
    let dept_count: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM sys_dept WHERE deleted = 0")
        .fetch_one(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("count query failed: {}", e)))?;
    let menu_count: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM sys_menu WHERE deleted = 0")
        .fetch_one(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("count query failed: {}", e)))?;
    let micro_app_count: i64 =
        sqlx::query_scalar("SELECT COUNT(*) FROM sys_micro_app WHERE deleted = 0 AND status = 1")
            .fetch_one(&state.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("count query failed: {}", e)))?;

    Ok(Json(ApiResponse::ok(serde_json::json!({
        "userCount": user_count,
        "roleCount": role_count,
        "deptCount": dept_count,
        "menuCount": menu_count,
        "microAppCount": micro_app_count,
    }))))
}
