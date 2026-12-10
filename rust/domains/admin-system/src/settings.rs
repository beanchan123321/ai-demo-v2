use crate::SystemState;
use admin_infra::extract_verified_caller;
use axum::extract::{Path, Query, State};
use axum::http::HeaderMap;
use axum::routing::{delete, get, post, put};
use axum::{Json, Router};
use chrono::{DateTime, Utc};
use gateway_kernel::{ApiResponse, GatewayError};
use serde::{Deserialize, Serialize};
use sqlx::Row;
use std::sync::Arc;

pub fn routes(state: Arc<SystemState>) -> Router {
    Router::new()
        // SysConfig (public endpoint requires no auth)
        .route("/api/admin/config/public", get(get_public_configs))
        .route("/api/admin/config/list", get(list_configs))
        .route("/api/admin/config", post(create_config).put(update_config))
        .route("/api/admin/config/:id", delete(delete_config))
        // MicroApp
        .route("/api/admin/micro-app/list", get(list_micro_apps))
        .route("/api/admin/micro-app", post(create_micro_app).put(update_micro_app))
        .route("/api/admin/micro-app/:id", delete(delete_micro_app))
        // User Skin Preference
        .route(
            "/api/admin/user/skin",
            get(get_user_skin).put(save_user_skin),
        )
        // Overview dashboard stats
        .route("/api/admin/overview/stats", get(get_overview_stats))
        .with_state(state)
}

// ---------------- SysConfig ----------------

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ConfigFilter {
    pub config_key: Option<String>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ConfigUpsertReq {
    pub id: Option<i64>,
    pub config_key: String,
    pub config_value: String,
    pub config_name: Option<String>,
    #[serde(default)]
    pub is_public: i16,
    pub remark: Option<String>,
}

async fn get_public_configs(
    State(state): State<Arc<SystemState>>,
) -> Result<Json<ApiResponse<serde_json::Map<String, serde_json::Value>>>, GatewayError> {
    let rows = sqlx::query(
        "SELECT config_key, config_value FROM sys_config WHERE deleted = 0 AND is_public = 1",
    )
    .fetch_all(&state.pg)
    .await
    .unwrap_or_default();

    let mut map = serde_json::Map::new();
    for r in rows {
        if let (Ok(k), Ok(v)) = (
            r.try_get::<String, _>("config_key"),
            r.try_get::<String, _>("config_value"),
        ) {
            map.insert(k, serde_json::Value::String(v));
        }
    }
    Ok(Json(ApiResponse::ok(map)))
}

async fn list_configs(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Query(q): Query<ConfigFilter>,
) -> Result<Json<ApiResponse<Vec<serde_json::Value>>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let rows = sqlx::query(
        "SELECT id, config_key, config_value, config_name, is_public, remark, create_time \
         FROM sys_config WHERE deleted = 0 \
         AND ($1::text IS NULL OR config_key ILIKE '%' || $1 || '%') \
         ORDER BY id DESC",
    )
    .bind(q.config_key.as_deref())
    .fetch_all(&state.pg)
    .await
    .map_err(|e| GatewayError::Internal(format!("list configs failed: {}", e)))?;

    let list = rows
        .iter()
        .map(|r| {
            serde_json::json!({
                "id": r.try_get::<i64, _>("id").unwrap_or_default(),
                "configKey": r.try_get::<String, _>("config_key").unwrap_or_default(),
                "configValue": r.try_get::<String, _>("config_value").unwrap_or_default(),
                "configName": r.try_get::<Option<String>, _>("config_name").ok().flatten(),
                "isPublic": r.try_get::<i16, _>("is_public").unwrap_or(0),
                "remark": r.try_get::<Option<String>, _>("remark").ok().flatten(),
                "createTime": r.try_get::<DateTime<Utc>, _>("create_time").ok(),
            })
        })
        .collect();
    Ok(Json(ApiResponse::ok(list)))
}

async fn create_config(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<ConfigUpsertReq>,
) -> Result<Json<ApiResponse<i64>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let id: i64 = sqlx::query_scalar(
        "INSERT INTO sys_config (config_key, config_value, config_name, is_public, remark, deleted, create_time) \
         VALUES ($1, $2, $3, $4, $5, 0, $6) RETURNING id",
    )
    .bind(req.config_key.trim())
    .bind(&req.config_value)
    .bind(req.config_name.as_deref())
    .bind(req.is_public)
    .bind(req.remark.as_deref())
    .bind(Utc::now())
    .fetch_one(&state.pg)
    .await
    .map_err(|e| GatewayError::BadRequest(format!("创建配置失败: {}", e)))?;
    Ok(Json(ApiResponse::ok(id)))
}

async fn update_config(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<ConfigUpsertReq>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let id = req
        .id
        .ok_or_else(|| GatewayError::BadRequest("缺少配置ID".to_string()))?;
    sqlx::query(
        "UPDATE sys_config SET config_key = $1, config_value = $2, config_name = $3, \
         is_public = $4, remark = $5, update_time = $6 WHERE id = $7 AND deleted = 0",
    )
    .bind(req.config_key.trim())
    .bind(&req.config_value)
    .bind(req.config_name.as_deref())
    .bind(req.is_public)
    .bind(req.remark.as_deref())
    .bind(Utc::now())
    .bind(id)
    .execute(&state.pg)
    .await
    .map_err(|e| GatewayError::Internal(format!("update config failed: {}", e)))?;
    Ok(Json(ApiResponse::ok(())))
}

async fn delete_config(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    sqlx::query("UPDATE sys_config SET deleted = 1, update_time = $1 WHERE id = $2")
        .bind(Utc::now())
        .bind(id)
        .execute(&state.pg)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete config failed: {}", e)))?;
    Ok(Json(ApiResponse::ok(())))
}

// ---------------- MicroApp ----------------

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MicroAppUpsertReq {
    pub id: Option<i64>,
    pub app_code: String,
    pub app_name: String,
    pub entry_url: String,
    pub active_rule: String,
    pub icon: Option<String>,
    #[serde(default)]
    pub sort_order: i32,
    #[serde(default = "default_one")]
    pub status: i16,
}

fn default_one() -> i16 {
    1
}

async fn list_micro_apps(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<Vec<serde_json::Value>>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let rows = sqlx::query(
        "SELECT id, app_code, app_name, entry_url, active_rule, icon, sort_order, status \
         FROM sys_micro_app WHERE deleted = 0 ORDER BY sort_order ASC, id ASC",
    )
    .fetch_all(&state.pg)
    .await
    .unwrap_or_default();

    let list = rows
        .iter()
        .map(|r| {
            serde_json::json!({
                "id": r.try_get::<i64, _>("id").unwrap_or_default(),
                "appCode": r.try_get::<String, _>("app_code").unwrap_or_default(),
                "appName": r.try_get::<String, _>("app_name").unwrap_or_default(),
                "entryUrl": r.try_get::<String, _>("entry_url").unwrap_or_default(),
                "activeRule": r.try_get::<String, _>("active_rule").unwrap_or_default(),
                "icon": r.try_get::<Option<String>, _>("icon").ok().flatten(),
                "sortOrder": r.try_get::<i32, _>("sort_order").unwrap_or(0),
                "status": r.try_get::<i16, _>("status").unwrap_or(1),
            })
        })
        .collect();
    Ok(Json(ApiResponse::ok(list)))
}

async fn create_micro_app(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<MicroAppUpsertReq>,
) -> Result<Json<ApiResponse<i64>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let id: i64 = sqlx::query_scalar(
        "INSERT INTO sys_micro_app (app_code, app_name, entry_url, active_rule, icon, sort_order, status, deleted, create_time) \
         VALUES ($1, $2, $3, $4, $5, $6, $7, 0, $8) RETURNING id",
    )
    .bind(req.app_code.trim())
    .bind(req.app_name.trim())
    .bind(req.entry_url.trim())
    .bind(req.active_rule.trim())
    .bind(req.icon.as_deref())
    .bind(req.sort_order)
    .bind(req.status)
    .bind(Utc::now())
    .fetch_one(&state.pg)
    .await
    .map_err(|e| GatewayError::BadRequest(format!("创建微应用失败: {}", e)))?;
    Ok(Json(ApiResponse::ok(id)))
}

async fn update_micro_app(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<MicroAppUpsertReq>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let id = req
        .id
        .ok_or_else(|| GatewayError::BadRequest("缺少微应用ID".to_string()))?;
    sqlx::query(
        "UPDATE sys_micro_app SET app_code = $1, app_name = $2, entry_url = $3, active_rule = $4, \
         icon = $5, sort_order = $6, status = $7, update_time = $8 WHERE id = $9 AND deleted = 0",
    )
    .bind(req.app_code.trim())
    .bind(req.app_name.trim())
    .bind(req.entry_url.trim())
    .bind(req.active_rule.trim())
    .bind(req.icon.as_deref())
    .bind(req.sort_order)
    .bind(req.status)
    .bind(Utc::now())
    .bind(id)
    .execute(&state.pg)
    .await
    .map_err(|e| GatewayError::Internal(format!("update micro app failed: {}", e)))?;
    Ok(Json(ApiResponse::ok(())))
}

async fn delete_micro_app(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    sqlx::query("UPDATE sys_micro_app SET deleted = 1, update_time = $1 WHERE id = $2")
        .bind(Utc::now())
        .bind(id)
        .execute(&state.pg)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete micro app failed: {}", e)))?;
    Ok(Json(ApiResponse::ok(())))
}

// ---------------- User Skin Preference ----------------

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SkinPreferenceDto {
    pub theme: String,
    pub primary_color: Option<String>,
    pub layout: Option<String>,
}

async fn get_user_skin(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<SkinPreferenceDto>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let uid: i64 = caller
        .user_id
        .parse()
        .map_err(|_| GatewayError::Unauthorized("非法用户ID".to_string()))?;

    let row = sqlx::query(
        "SELECT theme, primary_color, layout FROM sys_user_skin_preference WHERE user_id = $1 LIMIT 1",
    )
    .bind(uid)
    .fetch_optional(&state.pg)
    .await
    .unwrap_or(None);

    let pref = match row {
        Some(r) => SkinPreferenceDto {
            theme: r
                .try_get::<String, _>("theme")
                .unwrap_or_else(|_| "light".to_string()),
            primary_color: r.try_get::<Option<String>, _>("primary_color").ok().flatten(),
            layout: r.try_get::<Option<String>, _>("layout").ok().flatten(),
        },
        None => SkinPreferenceDto {
            theme: "light".to_string(),
            primary_color: None,
            layout: None,
        },
    };
    Ok(Json(ApiResponse::ok(pref)))
}

async fn save_user_skin(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<SkinPreferenceDto>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let uid: i64 = caller
        .user_id
        .parse()
        .map_err(|_| GatewayError::Unauthorized("非法用户ID".to_string()))?;

    sqlx::query(
        "INSERT INTO sys_user_skin_preference (user_id, theme, primary_color, layout, update_time) \
         VALUES ($1, $2, $3, $4, $5) \
         ON CONFLICT (user_id) DO UPDATE SET theme = EXCLUDED.theme, \
         primary_color = EXCLUDED.primary_color, layout = EXCLUDED.layout, update_time = EXCLUDED.update_time",
    )
    .bind(uid)
    .bind(req.theme.trim())
    .bind(req.primary_color.as_deref())
    .bind(req.layout.as_deref())
    .bind(Utc::now())
    .execute(&state.pg)
    .await
    .map_err(|e| GatewayError::Internal(format!("save skin preference failed: {}", e)))?;
    Ok(Json(ApiResponse::ok(())))
}

// ---------------- Overview Stats ----------------

async fn get_overview_stats(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let user_count: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM sys_user WHERE deleted = 0")
        .fetch_one(&state.pg)
        .await
        .unwrap_or(0);
    let role_count: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM sys_role WHERE deleted = 0")
        .fetch_one(&state.pg)
        .await
        .unwrap_or(0);
    let dept_count: i64 =
        sqlx::query_scalar("SELECT COUNT(*) FROM sys_department WHERE deleted = 0")
            .fetch_one(&state.pg)
            .await
            .unwrap_or(0);
    let app_count: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM sys_micro_app WHERE deleted = 0")
        .fetch_one(&state.pg)
        .await
        .unwrap_or(0);
    let today_access: i64 = sqlx::query_scalar(
        "SELECT COUNT(*) FROM sys_access_audit_log WHERE create_time >= CURRENT_DATE",
    )
    .fetch_one(&state.pg)
    .await
    .unwrap_or(0);
    let today_exceptions: i64 = sqlx::query_scalar(
        "SELECT COUNT(*) FROM sys_operation_exception_log WHERE create_time >= CURRENT_DATE",
    )
    .fetch_one(&state.pg)
    .await
    .unwrap_or(0);

    Ok(Json(ApiResponse::ok(serde_json::json!({
        "userCount": user_count,
        "roleCount": role_count,
        "departmentCount": dept_count,
        "microAppCount": app_count,
        "todayAccessCount": today_access,
        "todayExceptionCount": today_exceptions,
    }))))
}
