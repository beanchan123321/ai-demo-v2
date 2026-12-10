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
use std::collections::HashMap;
use std::sync::Arc;

pub fn routes(state: Arc<SystemState>) -> Router {
    Router::new()
        // Users
        .route("/api/admin/user/page", get(page_users))
        .route("/api/admin/user/:id", get(get_user).delete(delete_user))
        .route("/api/admin/user", post(create_user).put(update_user))
        .route("/api/admin/user/:id/status", put(update_user_status))
        .route("/api/admin/user/:id/reset-password", put(reset_user_password))
        .route("/api/admin/user/:id/roles", put(assign_user_roles))
        // Roles
        .route("/api/admin/role/page", get(page_roles))
        .route("/api/admin/role/list", get(list_roles))
        .route("/api/admin/role", post(create_role).put(update_role))
        .route("/api/admin/role/:id", delete(delete_role))
        .route("/api/admin/role/:id/permissions", put(assign_role_permissions))
        .route("/api/admin/role/:id/menus", put(assign_role_menus))
        // Role groups
        .route("/api/admin/role-group/page", get(page_role_groups))
        .route("/api/admin/role-group/list", get(list_role_groups))
        .route("/api/admin/role-group", post(create_role_group).put(update_role_group))
        .route("/api/admin/role-group/:id", delete(delete_role_group))
        // Permissions
        .route("/api/admin/permission/page", get(page_permissions))
        .route("/api/admin/permission/list", get(list_permissions))
        .route("/api/admin/permission", post(create_permission).put(update_permission))
        .route("/api/admin/permission/:id", delete(delete_permission))
        // Menus
        .route("/api/admin/menu/tree", get(menu_tree))
        .route("/api/admin/menu/list", get(list_menus))
        .route("/api/admin/menu", post(create_menu).put(update_menu))
        .route("/api/admin/menu/:id", delete(delete_menu))
        // Departments
        .route("/api/admin/department/tree", get(department_tree))
        .route("/api/admin/department/list", get(list_departments))
        .route("/api/admin/department", post(create_department).put(update_department))
        .route("/api/admin/department/:id", delete(delete_department))
        .with_state(state)
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PageQuery {
    #[serde(default = "default_page")]
    pub page_num: i64,
    #[serde(default = "default_size")]
    pub page_size: i64,
    pub keyword: Option<String>,
    pub status: Option<i16>,
    pub dept_id: Option<i64>,
}

fn default_page() -> i64 {
    1
}
fn default_size() -> i64 {
    20
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct PageResp<T: Serialize> {
    pub records: Vec<T>,
    pub total: i64,
    pub page_num: i64,
    pub page_size: i64,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CreateUserReq {
    pub username: String,
    pub password: String,
    pub nickname: Option<String>,
    pub email: Option<String>,
    pub phone: Option<String>,
    pub dept_id: Option<i64>,
    #[serde(default = "default_status_one")]
    pub status: i16,
    #[serde(default)]
    pub role_ids: Vec<i64>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UpdateUserReq {
    pub id: i64,
    pub nickname: Option<String>,
    pub email: Option<String>,
    pub phone: Option<String>,
    pub dept_id: Option<i64>,
    pub status: Option<i16>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct StatusReq {
    pub status: i16,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ResetPwdReq {
    pub new_password: String,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct IdListReq {
    pub ids: Vec<i64>,
}

fn default_status_one() -> i16 {
    1
}

// ---------------- Users ----------------

async fn page_users(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Query(q): Query<PageQuery>,
) -> Result<Json<ApiResponse<PageResp<serde_json::Value>>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let page = q.page_num.max(1);
    let size = q.page_size.clamp(1, 200);
    let offset = (page - 1) * size;

    let total: i64 = sqlx::query_scalar(
        "SELECT COUNT(*) FROM sys_user WHERE deleted = 0 \
         AND ($1::text IS NULL OR username ILIKE '%' || $1 || '%' OR nickname ILIKE '%' || $1 || '%') \
         AND ($2::int2 IS NULL OR status = $2) \
         AND ($3::int8 IS NULL OR dept_id = $3)",
    )
    .bind(q.keyword.as_deref())
    .bind(q.status)
    .bind(q.dept_id)
    .fetch_one(&state.pg)
    .await
    .unwrap_or(0);

    let rows = sqlx::query(
        "SELECT id, username, nickname, email, phone, dept_id, status, create_time \
         FROM sys_user WHERE deleted = 0 \
         AND ($1::text IS NULL OR username ILIKE '%' || $1 || '%' OR nickname ILIKE '%' || $1 || '%') \
         AND ($2::int2 IS NULL OR status = $2) \
         AND ($3::int8 IS NULL OR dept_id = $3) \
         ORDER BY id DESC LIMIT $4 OFFSET $5",
    )
    .bind(q.keyword.as_deref())
    .bind(q.status)
    .bind(q.dept_id)
    .bind(size)
    .bind(offset)
    .fetch_all(&state.pg)
    .await
    .map_err(|e| GatewayError::Internal(format!("page users failed: {}", e)))?;

    let records = rows
        .iter()
        .map(|r| {
            serde_json::json!({
                "id": r.try_get::<i64, _>("id").unwrap_or_default(),
                "username": r.try_get::<String, _>("username").unwrap_or_default(),
                "nickname": r.try_get::<Option<String>, _>("nickname").ok().flatten(),
                "email": r.try_get::<Option<String>, _>("email").ok().flatten(),
                "phone": r.try_get::<Option<String>, _>("phone").ok().flatten(),
                "deptId": r.try_get::<Option<i64>, _>("dept_id").ok().flatten(),
                "status": r.try_get::<i16, _>("status").unwrap_or(1),
                "createTime": r.try_get::<DateTime<Utc>, _>("create_time").ok(),
            })
        })
        .collect();

    Ok(Json(ApiResponse::ok(PageResp {
        records,
        total,
        page_num: page,
        page_size: size,
    })))
}

async fn get_user(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let row = sqlx::query(
        "SELECT id, username, nickname, email, phone, dept_id, status, create_time \
         FROM sys_user WHERE id = $1 AND deleted = 0",
    )
    .bind(id)
    .fetch_optional(&state.pg)
    .await
    .map_err(|e| GatewayError::Internal(format!("get user failed: {}", e)))?;

    let Some(r) = row else {
        return Err(GatewayError::NotFound("用户不存在".to_string()));
    };

    let role_ids = sqlx::query_scalar::<_, i64>(
        "SELECT role_id FROM sys_user_role WHERE user_id = $1",
    )
    .bind(id)
    .fetch_all(&state.pg)
    .await
    .unwrap_or_default();

    Ok(Json(ApiResponse::ok(serde_json::json!({
        "id": r.try_get::<i64, _>("id").unwrap_or_default(),
        "username": r.try_get::<String, _>("username").unwrap_or_default(),
        "nickname": r.try_get::<Option<String>, _>("nickname").ok().flatten(),
        "email": r.try_get::<Option<String>, _>("email").ok().flatten(),
        "phone": r.try_get::<Option<String>, _>("phone").ok().flatten(),
        "deptId": r.try_get::<Option<i64>, _>("dept_id").ok().flatten(),
        "status": r.try_get::<i16, _>("status").unwrap_or(1),
        "roleIds": role_ids,
        "createTime": r.try_get::<DateTime<Utc>, _>("create_time").ok(),
    }))))
}

async fn create_user(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<CreateUserReq>,
) -> Result<Json<ApiResponse<i64>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    if req.username.trim().is_empty() || req.password.len() < 8 {
        return Err(GatewayError::BadRequest("用户名不能为空且密码不少于8位".to_string()));
    }
    let hash = bcrypt::hash(&req.password, 10)
        .map_err(|e| GatewayError::Internal(format!("bcrypt failed: {}", e)))?;

    let id: i64 = sqlx::query_scalar(
        "INSERT INTO sys_user (username, password, nickname, email, phone, dept_id, tenant_id, status, deleted, create_time) \
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8, 0, $9) RETURNING id",
    )
    .bind(req.username.trim())
    .bind(&hash)
    .bind(req.nickname.as_deref())
    .bind(req.email.as_deref())
    .bind(req.phone.as_deref())
    .bind(req.dept_id)
    .bind(caller.tenant_id.parse::<i64>().unwrap_or(1))
    .bind(req.status)
    .bind(Utc::now())
    .fetch_one(&state.pg)
    .await
    .map_err(|e| GatewayError::BadRequest(format!("创建用户失败: {}", e)))?;

    for role_id in req.role_ids {
        let _ = sqlx::query("INSERT INTO sys_user_role (user_id, role_id) VALUES ($1, $2)")
            .bind(id)
            .bind(role_id)
            .execute(&state.pg)
            .await;
    }

    Ok(Json(ApiResponse::ok(id)))
}

async fn update_user(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<UpdateUserReq>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    sqlx::query(
        "UPDATE sys_user SET nickname = COALESCE($1, nickname), email = COALESCE($2, email), \
         phone = COALESCE($3, phone), dept_id = COALESCE($4, dept_id), \
         status = COALESCE($5, status), update_time = $6 WHERE id = $7 AND deleted = 0",
    )
    .bind(req.nickname.as_deref())
    .bind(req.email.as_deref())
    .bind(req.phone.as_deref())
    .bind(req.dept_id)
    .bind(req.status)
    .bind(Utc::now())
    .bind(req.id)
    .execute(&state.pg)
    .await
    .map_err(|e| GatewayError::Internal(format!("update user failed: {}", e)))?;

    state
        .auth
        .invalidate_user_rbac(&caller.tenant_id, &req.id.to_string())
        .await;
    Ok(Json(ApiResponse::ok(())))
}

async fn delete_user(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    sqlx::query("UPDATE sys_user SET deleted = 1, update_time = $1 WHERE id = $2")
        .bind(Utc::now())
        .bind(id)
        .execute(&state.pg)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete user failed: {}", e)))?;

    state
        .auth
        .invalidate_user_rbac(&caller.tenant_id, &id.to_string())
        .await;
    Ok(Json(ApiResponse::ok(())))
}

async fn update_user_status(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
    Json(req): Json<StatusReq>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    sqlx::query("UPDATE sys_user SET status = $1, update_time = $2 WHERE id = $3 AND deleted = 0")
        .bind(req.status)
        .bind(Utc::now())
        .bind(id)
        .execute(&state.pg)
        .await
        .map_err(|e| GatewayError::Internal(format!("update user status failed: {}", e)))?;

    state
        .auth
        .invalidate_user_rbac(&caller.tenant_id, &id.to_string())
        .await;
    Ok(Json(ApiResponse::ok(())))
}

async fn reset_user_password(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
    Json(req): Json<ResetPwdReq>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    if req.new_password.len() < 8 {
        return Err(GatewayError::BadRequest("新密码长度不能少于8位".to_string()));
    }
    let hash = bcrypt::hash(&req.new_password, 10)
        .map_err(|e| GatewayError::Internal(format!("bcrypt failed: {}", e)))?;
    sqlx::query("UPDATE sys_user SET password = $1, update_time = $2 WHERE id = $3 AND deleted = 0")
        .bind(&hash)
        .bind(Utc::now())
        .bind(id)
        .execute(&state.pg)
        .await
        .map_err(|e| GatewayError::Internal(format!("reset password failed: {}", e)))?;
    Ok(Json(ApiResponse::ok(())))
}

async fn assign_user_roles(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
    Json(req): Json<IdListReq>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    sqlx::query("DELETE FROM sys_user_role WHERE user_id = $1")
        .bind(id)
        .execute(&state.pg)
        .await
        .map_err(|e| GatewayError::Internal(format!("clear user roles failed: {}", e)))?;

    for role_id in req.ids {
        sqlx::query("INSERT INTO sys_user_role (user_id, role_id) VALUES ($1, $2)")
            .bind(id)
            .bind(role_id)
            .execute(&state.pg)
            .await
            .map_err(|e| GatewayError::Internal(format!("insert user role failed: {}", e)))?;
    }

    state
        .auth
        .invalidate_user_rbac(&caller.tenant_id, &id.to_string())
        .await;
    Ok(Json(ApiResponse::ok(())))
}

// ---------------- Roles ----------------

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RoleUpsertReq {
    pub id: Option<i64>,
    pub role_code: String,
    pub role_name: String,
    pub description: Option<String>,
    #[serde(default = "default_status_one")]
    pub status: i16,
}

async fn page_roles(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Query(q): Query<PageQuery>,
) -> Result<Json<ApiResponse<PageResp<serde_json::Value>>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let page = q.page_num.max(1);
    let size = q.page_size.clamp(1, 200);
    let offset = (page - 1) * size;

    let total: i64 = sqlx::query_scalar(
        "SELECT COUNT(*) FROM sys_role WHERE deleted = 0 \
         AND ($1::text IS NULL OR role_name ILIKE '%' || $1 || '%' OR role_code ILIKE '%' || $1 || '%')",
    )
    .bind(q.keyword.as_deref())
    .fetch_one(&state.pg)
    .await
    .unwrap_or(0);

    let rows = sqlx::query(
        "SELECT id, role_code, role_name, description, status, create_time \
         FROM sys_role WHERE deleted = 0 \
         AND ($1::text IS NULL OR role_name ILIKE '%' || $1 || '%' OR role_code ILIKE '%' || $1 || '%') \
         ORDER BY id DESC LIMIT $2 OFFSET $3",
    )
    .bind(q.keyword.as_deref())
    .bind(size)
    .bind(offset)
    .fetch_all(&state.pg)
    .await
    .map_err(|e| GatewayError::Internal(format!("page roles failed: {}", e)))?;

    let records = rows
        .iter()
        .map(|r| {
            serde_json::json!({
                "id": r.try_get::<i64, _>("id").unwrap_or_default(),
                "roleCode": r.try_get::<String, _>("role_code").unwrap_or_default(),
                "roleName": r.try_get::<String, _>("role_name").unwrap_or_default(),
                "description": r.try_get::<Option<String>, _>("description").ok().flatten(),
                "status": r.try_get::<i16, _>("status").unwrap_or(1),
                "createTime": r.try_get::<DateTime<Utc>, _>("create_time").ok(),
            })
        })
        .collect();

    Ok(Json(ApiResponse::ok(PageResp {
        records,
        total,
        page_num: page,
        page_size: size,
    })))
}

async fn list_roles(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<Vec<serde_json::Value>>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let rows = sqlx::query(
        "SELECT id, role_code, role_name, status FROM sys_role WHERE deleted = 0 AND status = 1 ORDER BY id ASC",
    )
    .fetch_all(&state.pg)
    .await
    .map_err(|e| GatewayError::Internal(format!("list roles failed: {}", e)))?;

    let list = rows
        .iter()
        .map(|r| {
            serde_json::json!({
                "id": r.try_get::<i64, _>("id").unwrap_or_default(),
                "roleCode": r.try_get::<String, _>("role_code").unwrap_or_default(),
                "roleName": r.try_get::<String, _>("role_name").unwrap_or_default(),
                "status": r.try_get::<i16, _>("status").unwrap_or(1),
            })
        })
        .collect();
    Ok(Json(ApiResponse::ok(list)))
}

async fn create_role(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<RoleUpsertReq>,
) -> Result<Json<ApiResponse<i64>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let id: i64 = sqlx::query_scalar(
        "INSERT INTO sys_role (role_code, role_name, description, status, deleted, create_time) \
         VALUES ($1, $2, $3, $4, 0, $5) RETURNING id",
    )
    .bind(req.role_code.trim())
    .bind(req.role_name.trim())
    .bind(req.description.as_deref())
    .bind(req.status)
    .bind(Utc::now())
    .fetch_one(&state.pg)
    .await
    .map_err(|e| GatewayError::BadRequest(format!("创建角色失败: {}", e)))?;
    Ok(Json(ApiResponse::ok(id)))
}

async fn update_role(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<RoleUpsertReq>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let id = req
        .id
        .ok_or_else(|| GatewayError::BadRequest("缺少角色ID".to_string()))?;
    sqlx::query(
        "UPDATE sys_role SET role_code = $1, role_name = $2, description = $3, status = $4, update_time = $5 \
         WHERE id = $6 AND deleted = 0",
    )
    .bind(req.role_code.trim())
    .bind(req.role_name.trim())
    .bind(req.description.as_deref())
    .bind(req.status)
    .bind(Utc::now())
    .bind(id)
    .execute(&state.pg)
    .await
    .map_err(|e| GatewayError::Internal(format!("update role failed: {}", e)))?;
    state.auth.rbac_cache.invalidate_all();
    Ok(Json(ApiResponse::ok(())))
}

async fn delete_role(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    sqlx::query("UPDATE sys_role SET deleted = 1, update_time = $1 WHERE id = $2")
        .bind(Utc::now())
        .bind(id)
        .execute(&state.pg)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete role failed: {}", e)))?;
    state.auth.rbac_cache.invalidate_all();
    Ok(Json(ApiResponse::ok(())))
}

async fn assign_role_permissions(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
    Json(req): Json<IdListReq>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    sqlx::query("DELETE FROM sys_role_permission WHERE role_id = $1")
        .bind(id)
        .execute(&state.pg)
        .await
        .map_err(|e| GatewayError::Internal(format!("clear role permissions failed: {}", e)))?;
    for perm_id in req.ids {
        sqlx::query("INSERT INTO sys_role_permission (role_id, permission_id) VALUES ($1, $2)")
            .bind(id)
            .bind(perm_id)
            .execute(&state.pg)
            .await
            .map_err(|e| GatewayError::Internal(format!("insert role permission failed: {}", e)))?;
    }
    state.auth.rbac_cache.invalidate_all();
    Ok(Json(ApiResponse::ok(())))
}

async fn assign_role_menus(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
    Json(req): Json<IdListReq>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    sqlx::query("DELETE FROM sys_role_menu WHERE role_id = $1")
        .bind(id)
        .execute(&state.pg)
        .await
        .map_err(|e| GatewayError::Internal(format!("clear role menus failed: {}", e)))?;
    for menu_id in req.ids {
        sqlx::query("INSERT INTO sys_role_menu (role_id, menu_id) VALUES ($1, $2)")
            .bind(id)
            .bind(menu_id)
            .execute(&state.pg)
            .await
            .map_err(|e| GatewayError::Internal(format!("insert role menu failed: {}", e)))?;
    }
    Ok(Json(ApiResponse::ok(())))
}

// ---------------- Role Groups ----------------

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RoleGroupUpsertReq {
    pub id: Option<i64>,
    pub group_code: String,
    pub group_name: String,
    pub description: Option<String>,
    #[serde(default = "default_status_one")]
    pub status: i16,
}

async fn page_role_groups(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Query(q): Query<PageQuery>,
) -> Result<Json<ApiResponse<PageResp<serde_json::Value>>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let page = q.page_num.max(1);
    let size = q.page_size.clamp(1, 200);
    let offset = (page - 1) * size;

    let total: i64 = sqlx::query_scalar(
        "SELECT COUNT(*) FROM sys_role_group WHERE deleted = 0 \
         AND ($1::text IS NULL OR group_name ILIKE '%' || $1 || '%')",
    )
    .bind(q.keyword.as_deref())
    .fetch_one(&state.pg)
    .await
    .unwrap_or(0);

    let rows = sqlx::query(
        "SELECT id, group_code, group_name, description, status, create_time \
         FROM sys_role_group WHERE deleted = 0 \
         AND ($1::text IS NULL OR group_name ILIKE '%' || $1 || '%') \
         ORDER BY id DESC LIMIT $2 OFFSET $3",
    )
    .bind(q.keyword.as_deref())
    .bind(size)
    .bind(offset)
    .fetch_all(&state.pg)
    .await
    .map_err(|e| GatewayError::Internal(format!("page role groups failed: {}", e)))?;

    let records = rows
        .iter()
        .map(|r| {
            serde_json::json!({
                "id": r.try_get::<i64, _>("id").unwrap_or_default(),
                "groupCode": r.try_get::<String, _>("group_code").unwrap_or_default(),
                "groupName": r.try_get::<String, _>("group_name").unwrap_or_default(),
                "description": r.try_get::<Option<String>, _>("description").ok().flatten(),
                "status": r.try_get::<i16, _>("status").unwrap_or(1),
                "createTime": r.try_get::<DateTime<Utc>, _>("create_time").ok(),
            })
        })
        .collect();

    Ok(Json(ApiResponse::ok(PageResp {
        records,
        total,
        page_num: page,
        page_size: size,
    })))
}

async fn list_role_groups(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<Vec<serde_json::Value>>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let rows = sqlx::query(
        "SELECT id, group_code, group_name FROM sys_role_group WHERE deleted = 0 AND status = 1 ORDER BY id ASC",
    )
    .fetch_all(&state.pg)
    .await
    .unwrap_or_default();
    let list = rows
        .iter()
        .map(|r| {
            serde_json::json!({
                "id": r.try_get::<i64, _>("id").unwrap_or_default(),
                "groupCode": r.try_get::<String, _>("group_code").unwrap_or_default(),
                "groupName": r.try_get::<String, _>("group_name").unwrap_or_default(),
            })
        })
        .collect();
    Ok(Json(ApiResponse::ok(list)))
}

async fn create_role_group(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<RoleGroupUpsertReq>,
) -> Result<Json<ApiResponse<i64>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let id: i64 = sqlx::query_scalar(
        "INSERT INTO sys_role_group (group_code, group_name, description, status, deleted, create_time) \
         VALUES ($1, $2, $3, $4, 0, $5) RETURNING id",
    )
    .bind(req.group_code.trim())
    .bind(req.group_name.trim())
    .bind(req.description.as_deref())
    .bind(req.status)
    .bind(Utc::now())
    .fetch_one(&state.pg)
    .await
    .map_err(|e| GatewayError::BadRequest(format!("创建角色组失败: {}", e)))?;
    Ok(Json(ApiResponse::ok(id)))
}

async fn update_role_group(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<RoleGroupUpsertReq>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let id = req
        .id
        .ok_or_else(|| GatewayError::BadRequest("缺少角色组ID".to_string()))?;
    sqlx::query(
        "UPDATE sys_role_group SET group_code = $1, group_name = $2, description = $3, status = $4, update_time = $5 \
         WHERE id = $6 AND deleted = 0",
    )
    .bind(req.group_code.trim())
    .bind(req.group_name.trim())
    .bind(req.description.as_deref())
    .bind(req.status)
    .bind(Utc::now())
    .bind(id)
    .execute(&state.pg)
    .await
    .map_err(|e| GatewayError::Internal(format!("update role group failed: {}", e)))?;
    Ok(Json(ApiResponse::ok(())))
}

async fn delete_role_group(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    sqlx::query("UPDATE sys_role_group SET deleted = 1, update_time = $1 WHERE id = $2")
        .bind(Utc::now())
        .bind(id)
        .execute(&state.pg)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete role group failed: {}", e)))?;
    Ok(Json(ApiResponse::ok(())))
}

// ---------------- Permissions ----------------

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PermUpsertReq {
    pub id: Option<i64>,
    pub perm_code: String,
    pub perm_name: String,
    pub api_path: Option<String>,
    pub http_method: Option<String>,
    #[serde(default = "default_status_one")]
    pub status: i16,
}

async fn page_permissions(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Query(q): Query<PageQuery>,
) -> Result<Json<ApiResponse<PageResp<serde_json::Value>>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let page = q.page_num.max(1);
    let size = q.page_size.clamp(1, 200);
    let offset = (page - 1) * size;

    let total: i64 = sqlx::query_scalar(
        "SELECT COUNT(*) FROM sys_permission WHERE deleted = 0 \
         AND ($1::text IS NULL OR perm_name ILIKE '%' || $1 || '%' OR perm_code ILIKE '%' || $1 || '%')",
    )
    .bind(q.keyword.as_deref())
    .fetch_one(&state.pg)
    .await
    .unwrap_or(0);

    let rows = sqlx::query(
        "SELECT id, perm_code, perm_name, api_path, http_method, status, create_time \
         FROM sys_permission WHERE deleted = 0 \
         AND ($1::text IS NULL OR perm_name ILIKE '%' || $1 || '%' OR perm_code ILIKE '%' || $1 || '%') \
         ORDER BY id DESC LIMIT $2 OFFSET $3",
    )
    .bind(q.keyword.as_deref())
    .bind(size)
    .bind(offset)
    .fetch_all(&state.pg)
    .await
    .map_err(|e| GatewayError::Internal(format!("page permissions failed: {}", e)))?;

    let records = rows
        .iter()
        .map(|r| {
            serde_json::json!({
                "id": r.try_get::<i64, _>("id").unwrap_or_default(),
                "permCode": r.try_get::<String, _>("perm_code").unwrap_or_default(),
                "permName": r.try_get::<String, _>("perm_name").unwrap_or_default(),
                "apiPath": r.try_get::<Option<String>, _>("api_path").ok().flatten(),
                "httpMethod": r.try_get::<Option<String>, _>("http_method").ok().flatten(),
                "status": r.try_get::<i16, _>("status").unwrap_or(1),
                "createTime": r.try_get::<DateTime<Utc>, _>("create_time").ok(),
            })
        })
        .collect();

    Ok(Json(ApiResponse::ok(PageResp {
        records,
        total,
        page_num: page,
        page_size: size,
    })))
}

async fn list_permissions(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<Vec<serde_json::Value>>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let rows = sqlx::query(
        "SELECT id, perm_code, perm_name, api_path, http_method FROM sys_permission WHERE deleted = 0 AND status = 1 ORDER BY id ASC",
    )
    .fetch_all(&state.pg)
    .await
    .unwrap_or_default();
    let list = rows
        .iter()
        .map(|r| {
            serde_json::json!({
                "id": r.try_get::<i64, _>("id").unwrap_or_default(),
                "permCode": r.try_get::<String, _>("perm_code").unwrap_or_default(),
                "permName": r.try_get::<String, _>("perm_name").unwrap_or_default(),
                "apiPath": r.try_get::<Option<String>, _>("api_path").ok().flatten(),
                "httpMethod": r.try_get::<Option<String>, _>("http_method").ok().flatten(),
            })
        })
        .collect();
    Ok(Json(ApiResponse::ok(list)))
}

async fn create_permission(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<PermUpsertReq>,
) -> Result<Json<ApiResponse<i64>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let id: i64 = sqlx::query_scalar(
        "INSERT INTO sys_permission (perm_code, perm_name, api_path, http_method, status, deleted, create_time) \
         VALUES ($1, $2, $3, $4, $5, 0, $6) RETURNING id",
    )
    .bind(req.perm_code.trim())
    .bind(req.perm_name.trim())
    .bind(req.api_path.as_deref())
    .bind(req.http_method.as_deref())
    .bind(req.status)
    .bind(Utc::now())
    .fetch_one(&state.pg)
    .await
    .map_err(|e| GatewayError::BadRequest(format!("创建权限失败: {}", e)))?;
    Ok(Json(ApiResponse::ok(id)))
}

async fn update_permission(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<PermUpsertReq>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let id = req
        .id
        .ok_or_else(|| GatewayError::BadRequest("缺少权限ID".to_string()))?;
    sqlx::query(
        "UPDATE sys_permission SET perm_code = $1, perm_name = $2, api_path = $3, http_method = $4, status = $5, update_time = $6 \
         WHERE id = $7 AND deleted = 0",
    )
    .bind(req.perm_code.trim())
    .bind(req.perm_name.trim())
    .bind(req.api_path.as_deref())
    .bind(req.http_method.as_deref())
    .bind(req.status)
    .bind(Utc::now())
    .bind(id)
    .execute(&state.pg)
    .await
    .map_err(|e| GatewayError::Internal(format!("update permission failed: {}", e)))?;
    state.auth.rbac_cache.invalidate_all();
    Ok(Json(ApiResponse::ok(())))
}

async fn delete_permission(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    sqlx::query("UPDATE sys_permission SET deleted = 1, update_time = $1 WHERE id = $2")
        .bind(Utc::now())
        .bind(id)
        .execute(&state.pg)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete permission failed: {}", e)))?;
    state.auth.rbac_cache.invalidate_all();
    Ok(Json(ApiResponse::ok(())))
}

// ---------------- Menus & Departments (Tree Builders) ----------------

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct TreeNode {
    pub id: i64,
    pub parent_id: i64,
    pub name: String,
    pub path: Option<String>,
    pub component: Option<String>,
    pub icon: Option<String>,
    pub sort_order: i32,
    pub status: i16,
    pub children: Vec<TreeNode>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MenuUpsertReq {
    pub id: Option<i64>,
    #[serde(default)]
    pub parent_id: i64,
    pub menu_name: String,
    pub path: Option<String>,
    pub component: Option<String>,
    pub icon: Option<String>,
    #[serde(default)]
    pub sort_order: i32,
    #[serde(default = "default_status_one")]
    pub status: i16,
}

async fn menu_tree(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<Vec<TreeNode>>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let rows = sqlx::query(
        "SELECT id, parent_id, menu_name, path, component, icon, sort_order, status \
         FROM sys_menu WHERE deleted = 0 ORDER BY sort_order ASC, id ASC",
    )
    .fetch_all(&state.pg)
    .await
    .map_err(|e| GatewayError::Internal(format!("query menu tree failed: {}", e)))?;

    let nodes: Vec<TreeNode> = rows
        .iter()
        .map(|r| TreeNode {
            id: r.try_get::<i64, _>("id").unwrap_or_default(),
            parent_id: r.try_get::<i64, _>("parent_id").unwrap_or(0),
            name: r.try_get::<String, _>("menu_name").unwrap_or_default(),
            path: r.try_get::<Option<String>, _>("path").ok().flatten(),
            component: r.try_get::<Option<String>, _>("component").ok().flatten(),
            icon: r.try_get::<Option<String>, _>("icon").ok().flatten(),
            sort_order: r.try_get::<i32, _>("sort_order").unwrap_or(0),
            status: r.try_get::<i16, _>("status").unwrap_or(1),
            children: Vec::new(),
        })
        .collect();

    Ok(Json(ApiResponse::ok(build_tree(nodes, 0))))
}

async fn list_menus(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<Vec<serde_json::Value>>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let rows = sqlx::query(
        "SELECT id, parent_id, menu_name, path, component, icon, sort_order, status \
         FROM sys_menu WHERE deleted = 0 ORDER BY sort_order ASC, id ASC",
    )
    .fetch_all(&state.pg)
    .await
    .unwrap_or_default();

    let list = rows
        .iter()
        .map(|r| {
            serde_json::json!({
                "id": r.try_get::<i64, _>("id").unwrap_or_default(),
                "parentId": r.try_get::<i64, _>("parent_id").unwrap_or(0),
                "menuName": r.try_get::<String, _>("menu_name").unwrap_or_default(),
                "path": r.try_get::<Option<String>, _>("path").ok().flatten(),
                "component": r.try_get::<Option<String>, _>("component").ok().flatten(),
                "icon": r.try_get::<Option<String>, _>("icon").ok().flatten(),
                "sortOrder": r.try_get::<i32, _>("sort_order").unwrap_or(0),
                "status": r.try_get::<i16, _>("status").unwrap_or(1),
            })
        })
        .collect();
    Ok(Json(ApiResponse::ok(list)))
}

async fn create_menu(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<MenuUpsertReq>,
) -> Result<Json<ApiResponse<i64>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let id: i64 = sqlx::query_scalar(
        "INSERT INTO sys_menu (parent_id, menu_name, path, component, icon, sort_order, status, deleted, create_time) \
         VALUES ($1, $2, $3, $4, $5, $6, $7, 0, $8) RETURNING id",
    )
    .bind(req.parent_id)
    .bind(req.menu_name.trim())
    .bind(req.path.as_deref())
    .bind(req.component.as_deref())
    .bind(req.icon.as_deref())
    .bind(req.sort_order)
    .bind(req.status)
    .bind(Utc::now())
    .fetch_one(&state.pg)
    .await
    .map_err(|e| GatewayError::BadRequest(format!("创建菜单失败: {}", e)))?;
    Ok(Json(ApiResponse::ok(id)))
}

async fn update_menu(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<MenuUpsertReq>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let id = req
        .id
        .ok_or_else(|| GatewayError::BadRequest("缺少菜单ID".to_string()))?;
    sqlx::query(
        "UPDATE sys_menu SET parent_id = $1, menu_name = $2, path = $3, component = $4, \
         icon = $5, sort_order = $6, status = $7, update_time = $8 WHERE id = $9 AND deleted = 0",
    )
    .bind(req.parent_id)
    .bind(req.menu_name.trim())
    .bind(req.path.as_deref())
    .bind(req.component.as_deref())
    .bind(req.icon.as_deref())
    .bind(req.sort_order)
    .bind(req.status)
    .bind(Utc::now())
    .bind(id)
    .execute(&state.pg)
    .await
    .map_err(|e| GatewayError::Internal(format!("update menu failed: {}", e)))?;
    Ok(Json(ApiResponse::ok(())))
}

async fn delete_menu(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    sqlx::query("UPDATE sys_menu SET deleted = 1, update_time = $1 WHERE id = $2")
        .bind(Utc::now())
        .bind(id)
        .execute(&state.pg)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete menu failed: {}", e)))?;
    Ok(Json(ApiResponse::ok(())))
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DeptUpsertReq {
    pub id: Option<i64>,
    #[serde(default)]
    pub parent_id: i64,
    pub dept_name: String,
    pub dept_code: Option<String>,
    #[serde(default)]
    pub sort_order: i32,
    #[serde(default = "default_status_one")]
    pub status: i16,
}

async fn department_tree(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<Vec<TreeNode>>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let rows = sqlx::query(
        "SELECT id, parent_id, dept_name, dept_code, sort_order, status \
         FROM sys_department WHERE deleted = 0 ORDER BY sort_order ASC, id ASC",
    )
    .fetch_all(&state.pg)
    .await
    .map_err(|e| GatewayError::Internal(format!("query department tree failed: {}", e)))?;

    let nodes: Vec<TreeNode> = rows
        .iter()
        .map(|r| TreeNode {
            id: r.try_get::<i64, _>("id").unwrap_or_default(),
            parent_id: r.try_get::<i64, _>("parent_id").unwrap_or(0),
            name: r.try_get::<String, _>("dept_name").unwrap_or_default(),
            path: r.try_get::<Option<String>, _>("dept_code").ok().flatten(),
            component: None,
            icon: None,
            sort_order: r.try_get::<i32, _>("sort_order").unwrap_or(0),
            status: r.try_get::<i16, _>("status").unwrap_or(1),
            children: Vec::new(),
        })
        .collect();

    Ok(Json(ApiResponse::ok(build_tree(nodes, 0))))
}

async fn list_departments(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<Vec<serde_json::Value>>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let rows = sqlx::query(
        "SELECT id, parent_id, dept_name, dept_code, sort_order, status \
         FROM sys_department WHERE deleted = 0 ORDER BY sort_order ASC, id ASC",
    )
    .fetch_all(&state.pg)
    .await
    .unwrap_or_default();

    let list = rows
        .iter()
        .map(|r| {
            serde_json::json!({
                "id": r.try_get::<i64, _>("id").unwrap_or_default(),
                "parentId": r.try_get::<i64, _>("parent_id").unwrap_or(0),
                "deptName": r.try_get::<String, _>("dept_name").unwrap_or_default(),
                "deptCode": r.try_get::<Option<String>, _>("dept_code").ok().flatten(),
                "sortOrder": r.try_get::<i32, _>("sort_order").unwrap_or(0),
                "status": r.try_get::<i16, _>("status").unwrap_or(1),
            })
        })
        .collect();
    Ok(Json(ApiResponse::ok(list)))
}

async fn create_department(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<DeptUpsertReq>,
) -> Result<Json<ApiResponse<i64>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let id: i64 = sqlx::query_scalar(
        "INSERT INTO sys_department (parent_id, dept_name, dept_code, sort_order, status, deleted, create_time) \
         VALUES ($1, $2, $3, $4, $5, 0, $6) RETURNING id",
    )
    .bind(req.parent_id)
    .bind(req.dept_name.trim())
    .bind(req.dept_code.as_deref())
    .bind(req.sort_order)
    .bind(req.status)
    .bind(Utc::now())
    .fetch_one(&state.pg)
    .await
    .map_err(|e| GatewayError::BadRequest(format!("创建部门失败: {}", e)))?;
    Ok(Json(ApiResponse::ok(id)))
}

async fn update_department(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<DeptUpsertReq>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let id = req
        .id
        .ok_or_else(|| GatewayError::BadRequest("缺少部门ID".to_string()))?;
    sqlx::query(
        "UPDATE sys_department SET parent_id = $1, dept_name = $2, dept_code = $3, sort_order = $4, \
         status = $5, update_time = $6 WHERE id = $7 AND deleted = 0",
    )
    .bind(req.parent_id)
    .bind(req.dept_name.trim())
    .bind(req.dept_code.as_deref())
    .bind(req.sort_order)
    .bind(req.status)
    .bind(Utc::now())
    .bind(id)
    .execute(&state.pg)
    .await
    .map_err(|e| GatewayError::Internal(format!("update department failed: {}", e)))?;
    Ok(Json(ApiResponse::ok(())))
}

async fn delete_department(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    sqlx::query("UPDATE sys_department SET deleted = 1, update_time = $1 WHERE id = $2")
        .bind(Utc::now())
        .bind(id)
        .execute(&state.pg)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete department failed: {}", e)))?;
    Ok(Json(ApiResponse::ok(())))
}

fn build_tree(nodes: Vec<TreeNode>, root_parent: i64) -> Vec<TreeNode> {
    let mut children_map: HashMap<i64, Vec<TreeNode>> = HashMap::new();
    for node in nodes {
        children_map.entry(node.parent_id).or_default().push(node);
    }
    attach_children(&mut children_map, root_parent)
}

fn attach_children(map: &mut HashMap<i64, Vec<TreeNode>>, parent_id: i64) -> Vec<TreeNode> {
    let Some(mut list) = map.remove(&parent_id) else {
        return Vec::new();
    };
    for item in &mut list {
        item.children = attach_children(map, item.id);
    }
    list
}
