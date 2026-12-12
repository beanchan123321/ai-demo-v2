//! RBAC 核心管理模块：用户、角色、角色组、菜单、权限与部门（`sys_dept`）全量接口。
//! 关联表变更均在 MySQL 事务内原子提交，密码哈希在阻塞线程池执行，并同步写入操作审计日志。

use crate::{generate_random_password, hash_password_async, SystemState};
use admin_infra::{extract_verified_caller, next_snowflake_id, IdSo, PageResult};
use axum::extract::{Query, State};
use axum::http::HeaderMap;
use axum::routing::{get, post};
use axum::{Json, Router};
use chrono::NaiveDateTime;
use gateway_kernel::{ApiResponse, GatewayError};
use serde::Deserialize;
use sqlx::{MySql, QueryBuilder, Row};
use std::collections::{HashMap, HashSet};
use std::sync::Arc;

/// Aligned 1:1 with Java `SysUserController` (CRUD), `SysRoleController`,
/// `SysRoleGroupController`, `SysMenuController`, `SysPermissionController`, and `SysDepartmentController`.
pub fn routes(state: Arc<SystemState>) -> Router {
    Router::new()
        // SysUserController
        .route("/api/admin/user/page", post(page_users))
        .route("/api/admin/user/detail", post(get_user_detail))
        .route("/api/admin/user/vo", post(get_user_detail))
        .route("/api/admin/user/access-summary", post(user_access_summary))
        .route("/api/admin/user", post(create_user))
        .route("/api/admin/user/update", post(update_user))
        .route("/api/admin/user/delete", post(delete_user))
        .route("/api/admin/user/batch-delete", post(batch_delete_users))
        .route("/api/admin/user/reset-password", post(reset_user_password))
        .route("/api/admin/user/status", post(update_user_status))
        // SysRoleController
        .route("/api/admin/role/page", post(page_roles))
        .route("/api/admin/role/detail", post(get_role_detail))
        .route("/api/admin/role/list", get(list_roles))
        .route("/api/admin/role/baseDetail", post(get_role_base_detail))
        .route("/api/admin/role", post(create_role))
        .route("/api/admin/role/update", post(update_role))
        .route("/api/admin/role/delete", post(delete_role))
        .route("/api/admin/role/menus/query", post(get_role_menus))
        .route("/api/admin/role/menus", post(assign_role_menus))
        .route("/api/admin/role/permissions/query", post(get_role_permissions))
        .route("/api/admin/role/permissions", post(assign_role_permissions))
        .route("/api/admin/role/users/query", post(get_role_users))
        .route("/api/admin/role/users", post(assign_role_users))
        // SysRoleGroupController
        .route("/api/admin/role-group/page", post(page_role_groups))
        .route("/api/admin/role-group/list", get(list_role_groups))
        .route("/api/admin/role-group/detail", post(get_role_group_detail))
        .route("/api/admin/role-group", post(create_role_group))
        .route("/api/admin/role-group/update", post(update_role_group))
        .route("/api/admin/role-group/delete", post(delete_role_group))
        .route("/api/admin/role-group/batch-delete", post(batch_delete_role_groups))
        // SysMenuController
        .route("/api/admin/menu/tree", get(menu_tree))
        .route("/api/admin/menu/current", get(current_user_menus))
        .route("/api/admin/menu/list", get(list_menus))
        .route("/api/admin/menu/detail", post(get_menu_detail))
        .route("/api/admin/menu", post(create_menu))
        .route("/api/admin/menu/update", post(update_menu))
        .route("/api/admin/menu/delete", post(delete_menu))
        // SysPermissionController
        .route("/api/admin/permission/page", post(page_permissions))
        .route("/api/admin/permission/list", get(list_permissions))
        .route("/api/admin/permission/menu", post(get_permissions_by_menu))
        .route("/api/admin/permission/detail", post(get_permission_detail))
        .route("/api/admin/permission", post(create_permission))
        .route("/api/admin/permission/update", post(update_permission))
        .route("/api/admin/permission/delete", post(delete_permission))
        // SysDepartmentController
        .route("/api/admin/dept/tree", get(dept_tree))
        .route("/api/admin/dept/list", get(list_depts))
        .route("/api/admin/dept/detail", post(get_dept_detail))
        .route("/api/admin/dept", post(create_dept))
        .route("/api/admin/dept/update", post(update_dept))
        .route("/api/admin/dept/delete", post(delete_dept))
        .with_state(state)
}

fn default_page() -> i64 {
    1
}
fn default_size() -> i64 {
    10
}

fn fmt_dt(dt: Option<NaiveDateTime>) -> Option<String> {
    dt.map(|d| d.format("%Y-%m-%d %H:%M:%S").to_string())
}

fn parse_id_list(vals: &[serde_json::Value]) -> Vec<i64> {
    vals.iter()
        .filter_map(|v| match v {
            serde_json::Value::Number(n) => n.as_i64(),
            serde_json::Value::String(s) => s.trim().parse::<i64>().ok(),
            _ => None,
        })
        .collect()
}

// ============================================================================
// Users
// ============================================================================

#[derive(Debug, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
struct UserPageQuery {
    #[serde(default = "default_page")]
    page_num: i64,
    #[serde(default = "default_size")]
    page_size: i64,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_str_non_empty")]
    username: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_str_non_empty")]
    real_name: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_str_non_empty")]
    phone: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i8_flex")]
    status: Option<i8>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    department_id: Option<i64>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct UserSaveRequest {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    id: Option<i64>,
    username: Option<String>,
    password: Option<String>,
    real_name: Option<String>,
    phone: Option<String>,
    email: Option<String>,
    avatar: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i8_flex")]
    gender: Option<i8>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    department_id: Option<i64>,
    post: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i8_flex")]
    status: Option<i8>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_vec_i64_flex")]
    role_ids: Option<Vec<i64>>,
    #[serde(default, alias = "groupIds", deserialize_with = "gateway_kernel::de_opt_vec_i64_flex")]
    role_group_ids: Option<Vec<i64>>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct IdsRequest {
    #[serde(deserialize_with = "gateway_kernel::de_vec_i64_flex")]
    ids: Vec<i64>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct ResetPasswordRequest {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    id: i64,
    password: Option<String>,
    new_password: Option<String>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct UserStatusRequest {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    id: i64,
    #[serde(deserialize_with = "gateway_kernel::de_i8_flex")]
    status: i8,
}

fn mask_phone_value(phone: Option<String>) -> Option<String> {
    phone.map(|p| {
        let trimmed = p.trim();
        let chars: Vec<char> = trimmed.chars().collect();
        if chars.len() >= 7 {
            let head: String = chars[..3].iter().collect();
            let tail: String = chars[chars.len() - 4..].iter().collect();
            format!("{}****{}", head, tail)
        } else if !chars.is_empty() {
            "****".to_string()
        } else {
            String::new()
        }
    })
}

fn mask_email_value(email: Option<String>) -> Option<String> {
    email.map(|e| {
        let trimmed = e.trim();
        if let Some((local, domain)) = trimmed.split_once('@') {
            let first = local.chars().next().unwrap_or('*');
            format!("{}***@{}", first, domain)
        } else if !trimmed.is_empty() {
            "***".to_string()
        } else {
            String::new()
        }
    })
}

fn map_user_row(r: &sqlx::mysql::MySqlRow) -> serde_json::Value {
    let phone = mask_phone_value(r.try_get::<Option<String>, _>("phone").ok().flatten());
    let email = mask_email_value(r.try_get::<Option<String>, _>("email").ok().flatten());
    serde_json::json!({
        "id": r.try_get::<i64, _>("id").unwrap_or_default().to_string(),
        "username": r.try_get::<String, _>("username").unwrap_or_default(),
        "realName": r.try_get::<Option<String>, _>("real_name").ok().flatten(),
        "phone": phone,
        "email": email,
        "avatar": r.try_get::<Option<String>, _>("avatar").ok().flatten(),
        "gender": r.try_get::<Option<i8>, _>("gender").ok().flatten(),
        "departmentId": r.try_get::<Option<i64>, _>("department_id").ok().flatten().map(|v| v.to_string()),
        "departmentName": r.try_get::<Option<String>, _>("dept_name").ok().flatten(),
        "post": r.try_get::<Option<String>, _>("post").ok().flatten(),
        "status": r.try_get::<i8, _>("status").unwrap_or(1),
        "lastLoginTime": fmt_dt(r.try_get::<Option<NaiveDateTime>, _>("last_login_time").ok().flatten()),
        "lastLoginIp": r.try_get::<Option<String>, _>("last_login_ip").ok().flatten(),
        "totpEnabled": r.try_get::<i8, _>("totp_enabled").unwrap_or(0) == 1,
        "createTime": fmt_dt(r.try_get::<NaiveDateTime, _>("create_time").ok()),
        "updateTime": fmt_dt(r.try_get::<NaiveDateTime, _>("update_time").ok()),
    })
}

async fn page_users(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    body: Option<Json<UserPageQuery>>,
) -> Result<Json<ApiResponse<PageResult<serde_json::Value>>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let q = body.map(|b| b.0).unwrap_or_default();
    let bounds = gateway_kernel::PageBounds::from_i64(q.page_num, q.page_size, 200);
    let (page, size, offset) = (bounds.page, bounds.size, bounds.offset);
    let uname = gateway_kernel::sql_like_contains(q.username.as_deref());
    let rname = gateway_kernel::sql_like_contains(q.real_name.as_deref());
    let phone = gateway_kernel::sql_like_contains(q.phone.as_deref());

    let total: i64 = sqlx::query_scalar(
        "SELECT COUNT(*) FROM sys_user u WHERE u.deleted = 0 \
         AND (? IS NULL OR u.username LIKE ? ESCAPE '\\\\') \
         AND (? IS NULL OR u.real_name LIKE ? ESCAPE '\\\\') \
         AND (? IS NULL OR u.phone LIKE ? ESCAPE '\\\\') \
         AND (? IS NULL OR u.status = ?) \
         AND (? IS NULL OR u.department_id = ?)",
    )
    .bind(uname.as_deref())
    .bind(uname.as_deref())
    .bind(rname.as_deref())
    .bind(rname.as_deref())
    .bind(phone.as_deref())
    .bind(phone.as_deref())
    .bind(q.status)
    .bind(q.status)
    .bind(q.department_id)
    .bind(q.department_id)
    .fetch_one(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("count query failed: {}", e)))?;

    let rows = sqlx::query(
        "SELECT u.id, u.username, u.real_name, u.phone, u.email, u.avatar, u.gender, \
                u.department_id, d.name AS dept_name, u.post, u.status, u.last_login_time, \
                u.last_login_ip, u.totp_enabled, u.create_time, u.update_time \
         FROM sys_user u LEFT JOIN sys_dept d ON d.id = u.department_id AND d.deleted = 0 \
         WHERE u.deleted = 0 \
           AND (? IS NULL OR u.username LIKE ? ESCAPE '\\\\') \
           AND (? IS NULL OR u.real_name LIKE ? ESCAPE '\\\\') \
           AND (? IS NULL OR u.phone LIKE ? ESCAPE '\\\\') \
           AND (? IS NULL OR u.status = ?) \
           AND (? IS NULL OR u.department_id = ?) \
         ORDER BY u.create_time DESC, u.id DESC LIMIT ? OFFSET ?",
    )
    .bind(uname.as_deref())
    .bind(uname.as_deref())
    .bind(rname.as_deref())
    .bind(rname.as_deref())
    .bind(phone.as_deref())
    .bind(phone.as_deref())
    .bind(q.status)
    .bind(q.status)
    .bind(q.department_id)
    .bind(q.department_id)
    .bind(size)
    .bind(offset)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("page users failed: {}", e)))?;

    let records = rows.iter().map(map_user_row).collect();
    Ok(Json(ApiResponse::ok(PageResult::of(records, total, page, size))))
}

async fn get_user_detail(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let row = sqlx::query(
        "SELECT u.id, u.username, u.real_name, u.phone, u.email, u.avatar, u.gender, \
                u.department_id, d.name AS dept_name, u.post, u.status, u.last_login_time, \
                u.last_login_ip, u.totp_enabled, u.create_time, u.update_time \
         FROM sys_user u LEFT JOIN sys_dept d ON d.id = u.department_id \
         WHERE u.id = ? AND u.deleted = 0 LIMIT 1",
    )
    .bind(so.id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("get user detail failed: {}", e)))?;

    let r = row.ok_or_else(|| GatewayError::NotFound("用户不存在".to_string()))?;
    let role_ids: Vec<i64> =
        sqlx::query_scalar("SELECT role_id FROM sys_user_role WHERE user_id = ?")
            .bind(so.id)
            .fetch_all(&state.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("query relation failed: {}", e)))?;
    let role_group_ids: Vec<i64> =
        sqlx::query_scalar("SELECT group_id FROM sys_user_role_group WHERE user_id = ?")
            .bind(so.id)
            .fetch_all(&state.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("query relation failed: {}", e)))?;

    let mut obj = map_user_row(&r);
    if let Some(m) = obj.as_object_mut() {
        let role_id_strs: Vec<String> = role_ids.into_iter().map(|v| v.to_string()).collect();
        let group_id_strs: Vec<String> = role_group_ids.into_iter().map(|v| v.to_string()).collect();
        m.insert("roleIds".to_string(), serde_json::json!(role_id_strs));
        m.insert("roleGroupIds".to_string(), serde_json::json!(group_id_strs));
    }
    Ok(Json(ApiResponse::ok(obj)))
}

async fn user_access_summary(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<serde_json::Value>,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let uid = req
        .get("userId")
        .or_else(|| req.get("id"))
        .and_then(|v| v.as_i64().or_else(|| v.as_str().and_then(|s| s.parse().ok())))
        .unwrap_or_else(|| caller.user_id.parse().unwrap_or(0));

    let roles: Vec<String> = sqlx::query_scalar(
        "SELECT DISTINCT r.role_code FROM sys_role r \
         WHERE r.deleted = 0 AND r.status = 1 AND ( \
             r.id IN (SELECT role_id FROM sys_user_role WHERE user_id = ?) \
             OR r.id IN (SELECT rgr.role_id FROM sys_role_group_role rgr \
                         INNER JOIN sys_user_role_group urg ON urg.group_id = rgr.group_id \
                         WHERE urg.user_id = ?) \
         )",
    )
    .bind(uid)
    .bind(uid)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query list failed: {}", e)))?;

    let perms: Vec<String> = sqlx::query_scalar(
        "SELECT DISTINCT p.perm_code FROM sys_permission p \
         INNER JOIN sys_role_permission rp ON rp.permission_id = p.id \
         WHERE p.deleted = 0 AND p.status = 1 AND ( \
             rp.role_id IN (SELECT role_id FROM sys_user_role WHERE user_id = ?) \
             OR rp.role_id IN (SELECT rgr.role_id FROM sys_role_group_role rgr \
                               INNER JOIN sys_user_role_group urg ON urg.group_id = rgr.group_id \
                               WHERE urg.user_id = ?) \
         )",
    )
    .bind(uid)
    .bind(uid)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query list failed: {}", e)))?;

    Ok(Json(ApiResponse::ok(serde_json::json!({
        "userId": uid,
        "roles": roles,
        "permissions": perms,
    }))))
}

async fn create_user(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<UserSaveRequest>,
) -> Result<Json<ApiResponse<String>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let op_id: Option<i64> = caller.user_id.parse().ok();
    let username = req
        .username
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .ok_or_else(|| GatewayError::BadRequest("用户名不能为空".to_string()))?;
    let raw_pwd = req
        .password
        .as_deref()
        .filter(|s| !s.is_empty())
        .map(str::to_string)
        .unwrap_or_else(|| generate_random_password(12));
    let hash = hash_password_async(raw_pwd).await?;

    let uid = next_snowflake_id();
    sqlx::query(
        "INSERT INTO sys_user \
         (id, username, password, real_name, phone, email, avatar, gender, department_id, post, status, deleted, create_by, create_time, update_time) \
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, NOW(), NOW())",
    )
    .bind(uid)
    .bind(username)
    .bind(&hash)
    .bind(req.real_name.as_deref())
    .bind(req.phone.as_deref())
    .bind(req.email.as_deref())
    .bind(req.avatar.as_deref())
    .bind(req.gender.unwrap_or(0))
    .bind(req.department_id)
    .bind(req.post.as_deref())
    .bind(req.status.unwrap_or(1))
    .bind(op_id)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("create user failed: {}", e)))?;

    sync_user_roles_and_groups(&state, uid, req.role_ids.as_deref(), req.role_group_ids.as_deref()).await?;
    state.record_operation(&caller, "用户管理", "add", "新增用户", "POST", "/api/admin/user", Some("SYS_USER"), Some(uid.to_string()), "MEDIUM");
    Ok(Json(ApiResponse::ok(uid.to_string())))
}

async fn update_user(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<UserSaveRequest>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let op_id: Option<i64> = caller.user_id.parse().ok();
    let uid = req.id.ok_or_else(|| GatewayError::BadRequest("缺少用户ID".to_string()))?;

    sqlx::query(
        "UPDATE sys_user SET \
         real_name = COALESCE(?, real_name), \
         phone = COALESCE(?, phone), \
         email = COALESCE(?, email), \
         avatar = COALESCE(?, avatar), \
         gender = COALESCE(?, gender), \
         department_id = COALESCE(?, department_id), \
         post = COALESCE(?, post), \
         status = COALESCE(?, status), \
         update_by = ?, update_time = NOW() \
         WHERE id = ? AND deleted = 0",
    )
    .bind(req.real_name.as_deref())
    .bind(req.phone.as_deref())
    .bind(req.email.as_deref())
    .bind(req.avatar.as_deref())
    .bind(req.gender)
    .bind(req.department_id)
    .bind(req.post.as_deref())
    .bind(req.status)
    .bind(op_id)
    .bind(uid)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("update user failed: {}", e)))?;

    sync_user_roles_and_groups(&state, uid, req.role_ids.as_deref(), req.role_group_ids.as_deref()).await?;
    state.auth.invalidate_user_rbac("1", &uid.to_string()).await;
    state.record_operation(&caller, "用户管理", "update", "更新用户", "POST", "/api/admin/user/update", Some("SYS_USER"), Some(uid.to_string()), "MEDIUM");
    Ok(Json(ApiResponse::ok(())))
}

/// 在单个 MySQL 事务中原子替换用户的角色与角色组关联，防止中途失败导致权限丢失。
async fn sync_user_roles_and_groups(
    state: &SystemState,
    uid: i64,
    role_ids: Option<&[i64]>,
    group_ids: Option<&[i64]>,
) -> Result<(), GatewayError> {
    if role_ids.is_none() && group_ids.is_none() {
        return Ok(());
    }
    let mut tx = state
        .db
        .begin()
        .await
        .map_err(|e| GatewayError::Internal(format!("begin tx failed: {}", e)))?;

    if let Some(rids) = role_ids {
        sqlx::query("DELETE FROM sys_user_role WHERE user_id = ?")
            .bind(uid)
            .execute(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("clear user roles failed: {}", e)))?;
        for &rid in rids {
            sqlx::query(
                "INSERT IGNORE INTO sys_user_role (id, user_id, role_id) VALUES (?, ?, ?)",
            )
            .bind(next_snowflake_id())
            .bind(uid)
            .bind(rid)
            .execute(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("insert user role failed: {}", e)))?;
        }
    }
    if let Some(gids) = group_ids {
        sqlx::query("DELETE FROM sys_user_role_group WHERE user_id = ?")
            .bind(uid)
            .execute(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("clear user groups failed: {}", e)))?;
        for &gid in gids {
            sqlx::query(
                "INSERT IGNORE INTO sys_user_role_group (user_id, group_id) VALUES (?, ?)",
            )
            .bind(uid)
            .bind(gid)
            .execute(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("insert user group failed: {}", e)))?;
        }
    }
    tx.commit()
        .await
        .map_err(|e| GatewayError::Internal(format!("commit user roles tx failed: {}", e)))?;
    Ok(())
}

async fn delete_user(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    if so.id == 1 {
        return Err(GatewayError::Forbidden("禁止删除超级管理员".to_string()));
    }
    sqlx::query("UPDATE sys_user SET deleted = 1, update_time = NOW() WHERE id = ?")
        .bind(so.id)
        .execute(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete user failed: {}", e)))?;
    state.auth.invalidate_user_rbac("1", &so.id.to_string()).await;
    state.auth.revoke_user_refresh_tokens(&so.id.to_string()).await;
    state.record_operation(&caller, "用户管理", "delete", "删除用户", "POST", "/api/admin/user/delete", Some("SYS_USER"), Some(so.id.to_string()), "HIGH");
    Ok(Json(ApiResponse::ok(())))
}

async fn batch_delete_users(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<IdsRequest>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    if req.ids.is_empty() {
        return Ok(Json(ApiResponse::ok(())));
    }
    if req.ids.contains(&1) {
        return Err(GatewayError::Forbidden("禁止删除超级管理员".to_string()));
    }
    let mut qb: QueryBuilder<MySql> =
        QueryBuilder::new("UPDATE sys_user SET deleted = 1, update_time = NOW() WHERE id IN (");
    let mut sep = qb.separated(", ");
    for id in &req.ids {
        sep.push_bind(*id);
    }
    sep.push_unseparated(")");
    qb.build()
        .execute(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("batch delete users failed: {}", e)))?;
    for id in req.ids {
        state.auth.invalidate_user_rbac("1", &id.to_string()).await;
        state.auth.revoke_user_refresh_tokens(&id.to_string()).await;
    }
    state.record_operation(&caller, "用户管理", "batch_delete", "批量删除用户", "POST", "/api/admin/user/batchDelete", Some("SYS_USER"), None, "HIGH");
    Ok(Json(ApiResponse::ok(())))
}

async fn reset_user_password(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<ResetPasswordRequest>,
) -> Result<Json<ApiResponse<String>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    if req.id == 1 {
        return Err(GatewayError::Forbidden("禁止重置超级管理员密码".to_string()));
    }
    let op_id: Option<i64> = caller.user_id.parse().ok();
    let new_pwd = req
        .new_password
        .as_deref()
        .or(req.password.as_deref())
        .filter(|s| !s.trim().is_empty())
        .map(str::to_string)
        .unwrap_or_else(|| generate_random_password(12));
    let hash = hash_password_async(new_pwd.clone()).await?;

    sqlx::query(
        "UPDATE sys_user SET password = ?, pwd_reset_time = NULL, update_by = ?, update_time = NOW() WHERE id = ? AND deleted = 0",
    )
    .bind(&hash)
    .bind(op_id)
    .bind(req.id)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("reset password failed: {}", e)))?;

    state.auth.invalidate_user_rbac("1", &req.id.to_string()).await;
    state.auth.revoke_user_refresh_tokens(&req.id.to_string()).await;
    state.record_operation(&caller, "用户管理", "reset_password", "重置密码", "POST", "/api/admin/user/resetPassword", Some("SYS_USER"), Some(req.id.to_string()), "HIGH");
    Ok(Json(ApiResponse::ok(new_pwd)))
}

async fn update_user_status(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<UserStatusRequest>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    if req.id == 1 && req.status != 1 {
        return Err(GatewayError::Forbidden("禁止禁用超级管理员".to_string()));
    }
    let op_id: Option<i64> = caller.user_id.parse().ok();
    sqlx::query(
        "UPDATE sys_user SET status = ?, update_by = ?, update_time = NOW() WHERE id = ? AND deleted = 0",
    )
    .bind(req.status)
    .bind(op_id)
    .bind(req.id)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("update user status failed: {}", e)))?;
    state.auth.invalidate_user_rbac("1", &req.id.to_string()).await;
    if req.status != 1 {
        state.auth.revoke_user_refresh_tokens(&req.id.to_string()).await;
    }
    state.record_operation(&caller, "用户管理", "update_status", "修改用户状态", "POST", "/api/admin/user/status", Some("SYS_USER"), Some(req.id.to_string()), "MEDIUM");
    Ok(Json(ApiResponse::ok(())))
}

// ============================================================================
// Roles
// ============================================================================

#[derive(Debug, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
struct RoleQuery {
    #[serde(default = "default_page")]
    page_num: i64,
    #[serde(default = "default_size")]
    page_size: i64,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_str_non_empty")]
    role_name: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_str_non_empty")]
    role_code: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i8_flex")]
    status: Option<i8>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct RoleRequest {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    id: Option<i64>,
    role_name: Option<String>,
    role_code: Option<String>,
    description: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    dept_id: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    sort_order: Option<i32>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i8_flex")]
    status: Option<i8>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct RoleMenusAssignRequest {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    role_id: i64,
    #[serde(deserialize_with = "gateway_kernel::de_vec_i64_flex")]
    menu_ids: Vec<i64>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct RolePermsAssignRequest {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    role_id: i64,
    permission_ids: Vec<serde_json::Value>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct RoleUsersAssignRequest {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    role_id: i64,
    #[serde(deserialize_with = "gateway_kernel::de_vec_i64_flex")]
    user_ids: Vec<i64>,
}

fn map_role_row(r: &sqlx::mysql::MySqlRow) -> serde_json::Value {
    serde_json::json!({
        "id": r.try_get::<i64, _>("id").unwrap_or_default().to_string(),
        "roleName": r.try_get::<String, _>("role_name").unwrap_or_default(),
        "roleCode": r.try_get::<String, _>("role_code").unwrap_or_default(),
        "description": r.try_get::<Option<String>, _>("description").ok().flatten(),
        "deptId": r.try_get::<Option<i64>, _>("dept_id").ok().flatten().map(|v| v.to_string()),
        "sortOrder": r.try_get::<Option<i32>, _>("sort_order").ok().flatten().unwrap_or(0),
        "status": r.try_get::<i8, _>("status").unwrap_or(1),
        "createTime": fmt_dt(r.try_get::<NaiveDateTime, _>("create_time").ok()),
        "updateTime": fmt_dt(r.try_get::<NaiveDateTime, _>("update_time").ok()),
    })
}

async fn page_roles(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    body: Option<Json<RoleQuery>>,
) -> Result<Json<ApiResponse<PageResult<serde_json::Value>>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let q = body.map(|b| b.0).unwrap_or_default();
    let bounds = gateway_kernel::PageBounds::from_i64(q.page_num, q.page_size, 200);
    let (page, size, offset) = (bounds.page, bounds.size, bounds.offset);
    let rname = gateway_kernel::sql_like_contains(q.role_name.as_deref());
    let rcode = gateway_kernel::sql_like_contains(q.role_code.as_deref());

    let total: i64 = sqlx::query_scalar(
        "SELECT COUNT(*) FROM sys_role WHERE deleted = 0 \
         AND (? IS NULL OR role_name LIKE ? ESCAPE '\\\\') \
         AND (? IS NULL OR role_code LIKE ? ESCAPE '\\\\') \
         AND (? IS NULL OR status = ?)",
    )
    .bind(rname.as_deref())
    .bind(rname.as_deref())
    .bind(rcode.as_deref())
    .bind(rcode.as_deref())
    .bind(q.status)
    .bind(q.status)
    .fetch_one(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("count query failed: {}", e)))?;

    let rows = sqlx::query(
        "SELECT id, role_name, role_code, description, dept_id, sort_order, status, create_time, update_time \
         FROM sys_role WHERE deleted = 0 \
         AND (? IS NULL OR role_name LIKE ? ESCAPE '\\\\') \
         AND (? IS NULL OR role_code LIKE ? ESCAPE '\\\\') \
         AND (? IS NULL OR status = ?) \
         ORDER BY sort_order ASC, id ASC LIMIT ? OFFSET ?",
    )
    .bind(rname.as_deref())
    .bind(rname.as_deref())
    .bind(rcode.as_deref())
    .bind(rcode.as_deref())
    .bind(q.status)
    .bind(q.status)
    .bind(size)
    .bind(offset)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("page roles failed: {}", e)))?;

    Ok(Json(ApiResponse::ok(PageResult::of(
        rows.iter().map(map_role_row).collect(),
        total,
        page,
        size,
    ))))
}

async fn list_roles(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<Vec<serde_json::Value>>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let rows = sqlx::query(
        "SELECT id, role_name, role_code, description, dept_id, sort_order, status, create_time, update_time \
         FROM sys_role WHERE deleted = 0 ORDER BY sort_order ASC, id ASC",
    )
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("list roles failed: {}", e)))?;
    Ok(Json(ApiResponse::ok(rows.iter().map(map_role_row).collect())))
}

async fn get_role_base_detail(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let r = sqlx::query(
        "SELECT id, role_name, role_code, description, dept_id, sort_order, status, create_time, update_time \
         FROM sys_role WHERE id = ? AND deleted = 0 LIMIT 1",
    )
    .bind(so.id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("get role failed: {}", e)))?
    .ok_or_else(|| GatewayError::NotFound("角色不存在".to_string()))?;
    Ok(Json(ApiResponse::ok(map_role_row(&r))))
}

async fn get_role_detail(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let r = sqlx::query(
        "SELECT id, role_name, role_code, description, dept_id, sort_order, status, create_time, update_time \
         FROM sys_role WHERE id = ? AND deleted = 0 LIMIT 1",
    )
    .bind(so.id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("get role detail failed: {}", e)))?
    .ok_or_else(|| GatewayError::NotFound("角色不存在".to_string()))?;

    let menu_ids: Vec<i64> =
        sqlx::query_scalar("SELECT menu_id FROM sys_role_menu WHERE role_id = ?")
            .bind(so.id)
            .fetch_all(&state.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("query relation failed: {}", e)))?;
    let perm_ids: Vec<i64> =
        sqlx::query_scalar("SELECT permission_id FROM sys_role_permission WHERE role_id = ?")
            .bind(so.id)
            .fetch_all(&state.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("query relation failed: {}", e)))?;

    let mut obj = map_role_row(&r);
    if let Some(m) = obj.as_object_mut() {
        m.insert(
            "menuIds".to_string(),
            serde_json::json!(menu_ids.into_iter().map(|i| i.to_string()).collect::<Vec<_>>()),
        );
        m.insert(
            "permissionIds".to_string(),
            serde_json::json!(perm_ids.into_iter().map(|i| i.to_string()).collect::<Vec<_>>()),
        );
    }
    Ok(Json(ApiResponse::ok(obj)))
}

async fn create_role(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<RoleRequest>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let op_id: Option<i64> = caller.user_id.parse().ok();
    let id = next_snowflake_id();
    sqlx::query(
        "INSERT INTO sys_role (id, role_name, role_code, description, dept_id, sort_order, status, deleted, create_by, create_time, update_time) \
         VALUES (?, ?, ?, ?, ?, ?, ?, 0, ?, NOW(), NOW())",
    )
    .bind(id)
    .bind(req.role_name.as_deref().unwrap_or_default().trim())
    .bind(req.role_code.as_deref().unwrap_or_default().trim())
    .bind(req.description.as_deref())
    .bind(req.dept_id)
    .bind(req.sort_order.unwrap_or(0))
    .bind(req.status.unwrap_or(1))
    .bind(op_id)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("create role failed: {}", e)))?;
    state.record_operation(&caller, "角色管理", "add", "新增角色", "POST", "/api/admin/role", Some("SYS_ROLE"), None, "MEDIUM");
    Ok(Json(ApiResponse::ok(())))
}

async fn update_role(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<RoleRequest>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let op_id: Option<i64> = caller.user_id.parse().ok();
    let id = req.id.ok_or_else(|| GatewayError::BadRequest("缺少角色ID".to_string()))?;
    sqlx::query(
        "UPDATE sys_role SET \
         role_name = COALESCE(?, role_name), \
         role_code = COALESCE(?, role_code), \
         description = COALESCE(?, description), \
         dept_id = COALESCE(?, dept_id), \
         sort_order = COALESCE(?, sort_order), \
         status = COALESCE(?, status), \
         update_by = ?, update_time = NOW() \
         WHERE id = ? AND deleted = 0",
    )
    .bind(req.role_name.as_deref())
    .bind(req.role_code.as_deref())
    .bind(req.description.as_deref())
    .bind(req.dept_id)
    .bind(req.sort_order)
    .bind(req.status)
    .bind(op_id)
    .bind(id)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("update role failed: {}", e)))?;
    state.auth.invalidate_all_rbac();
    state.record_operation(&caller, "角色管理", "update", "修改角色", "POST", "/api/admin/role/update", Some("SYS_ROLE"), Some(id.to_string()), "MEDIUM");
    Ok(Json(ApiResponse::ok(())))
}

async fn delete_role(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    sqlx::query("UPDATE sys_role SET deleted = 1, update_time = NOW() WHERE id = ?")
        .bind(so.id)
        .execute(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete role failed: {}", e)))?;
    state.auth.invalidate_all_rbac();
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    state.record_operation(&caller, "角色管理", "delete", "删除角色", "POST", "/api/admin/role/delete", Some("SYS_ROLE"), Some(so.id.to_string()), "HIGH");
    Ok(Json(ApiResponse::ok(())))
}

async fn get_role_menus(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<Vec<String>>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let ids: Vec<i64> = sqlx::query_scalar("SELECT menu_id FROM sys_role_menu WHERE role_id = ?")
        .bind(so.id)
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("query list failed: {}", e)))?;
    Ok(Json(ApiResponse::ok(ids.into_iter().map(|i| i.to_string()).collect())))
}

async fn assign_role_menus(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<RoleMenusAssignRequest>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let mut tx = state
        .db
        .begin()
        .await
        .map_err(|e| GatewayError::Internal(format!("begin tx failed: {}", e)))?;
    sqlx::query("DELETE FROM sys_role_menu WHERE role_id = ?")
        .bind(req.role_id)
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("clear role menus failed: {}", e)))?;
    for mid in req.menu_ids {
        sqlx::query("INSERT IGNORE INTO sys_role_menu (id, role_id, menu_id) VALUES (?, ?, ?)")
            .bind(next_snowflake_id())
            .bind(req.role_id)
            .bind(mid)
            .execute(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("insert role menu failed: {}", e)))?;
    }
    tx.commit()
        .await
        .map_err(|e| GatewayError::Internal(format!("commit role menus tx failed: {}", e)))?;
    state.auth.invalidate_all_rbac();
    state.record_operation(&caller, "角色管理", "assign_menus", "分配角色菜单", "POST", "/api/admin/role/menus", Some("SYS_ROLE"), Some(req.role_id.to_string()), "HIGH");
    Ok(Json(ApiResponse::ok(())))
}

async fn get_role_permissions(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<Vec<String>>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let ids: Vec<i64> =
        sqlx::query_scalar("SELECT permission_id FROM sys_role_permission WHERE role_id = ?")
            .bind(so.id)
            .fetch_all(&state.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("query relation failed: {}", e)))?;
    Ok(Json(ApiResponse::ok(ids.into_iter().map(|i| i.to_string()).collect())))
}

async fn assign_role_permissions(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<RolePermsAssignRequest>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let pids = parse_id_list(&req.permission_ids);
    let mut tx = state
        .db
        .begin()
        .await
        .map_err(|e| GatewayError::Internal(format!("begin tx failed: {}", e)))?;
    sqlx::query("DELETE FROM sys_role_permission WHERE role_id = ?")
        .bind(req.role_id)
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("clear role perms failed: {}", e)))?;
    for pid in pids {
        sqlx::query(
            "INSERT IGNORE INTO sys_role_permission (id, role_id, permission_id) VALUES (?, ?, ?)",
        )
        .bind(next_snowflake_id())
        .bind(req.role_id)
        .bind(pid)
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("insert role perm failed: {}", e)))?;
    }
    tx.commit()
        .await
        .map_err(|e| GatewayError::Internal(format!("commit role perms tx failed: {}", e)))?;
    state.auth.invalidate_all_rbac();
    state.record_operation(&caller, "角色管理", "assign_permissions", "分配角色权限", "POST", "/api/admin/role/permissions", Some("SYS_ROLE"), Some(req.role_id.to_string()), "HIGH");
    Ok(Json(ApiResponse::ok(())))
}

async fn get_role_users(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<Vec<String>>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let uids: Vec<i64> =
        sqlx::query_scalar("SELECT user_id FROM sys_user_role WHERE role_id = ?")
            .bind(so.id)
            .fetch_all(&state.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("query relation failed: {}", e)))?;
    Ok(Json(ApiResponse::ok(uids.into_iter().map(|i| i.to_string()).collect())))
}

async fn assign_role_users(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<RoleUsersAssignRequest>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let mut tx = state
        .db
        .begin()
        .await
        .map_err(|e| GatewayError::Internal(format!("begin tx failed: {}", e)))?;
    sqlx::query("DELETE FROM sys_user_role WHERE role_id = ?")
        .bind(req.role_id)
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("clear role users failed: {}", e)))?;
    for uid in req.user_ids {
        sqlx::query("INSERT IGNORE INTO sys_user_role (id, user_id, role_id) VALUES (?, ?, ?)")
            .bind(next_snowflake_id())
            .bind(uid)
            .bind(req.role_id)
            .execute(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("insert role user failed: {}", e)))?;
    }
    tx.commit()
        .await
        .map_err(|e| GatewayError::Internal(format!("commit role users tx failed: {}", e)))?;
    state.auth.invalidate_all_rbac();
    state.record_operation(&caller, "角色管理", "assign_users", "分配角色用户", "POST", "/api/admin/role/users", Some("SYS_ROLE"), Some(req.role_id.to_string()), "HIGH");
    Ok(Json(ApiResponse::ok(())))
}

// ============================================================================
// Role Groups
// ============================================================================

#[derive(Debug, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
struct RoleGroupQuery {
    #[serde(default = "default_page")]
    page_num: i64,
    #[serde(default = "default_size")]
    page_size: i64,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_str_non_empty")]
    group_name: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i8_flex")]
    status: Option<i8>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct RoleGroupRequest {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    id: Option<i64>,
    group_name: Option<String>,
    group_code: Option<String>,
    description: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    dept_id: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    sort_order: Option<i32>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i8_flex")]
    status: Option<i8>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_vec_i64_flex")]
    role_ids: Option<Vec<i64>>,
}

fn map_role_group_row(r: &sqlx::mysql::MySqlRow) -> serde_json::Value {
    serde_json::json!({
        "id": r.try_get::<i64, _>("id").unwrap_or_default().to_string(),
        "groupName": r.try_get::<String, _>("group_name").unwrap_or_default(),
        "groupCode": r.try_get::<Option<String>, _>("group_code").ok().flatten(),
        "description": r.try_get::<Option<String>, _>("description").ok().flatten(),
        "deptId": r.try_get::<Option<i64>, _>("dept_id").ok().flatten().map(|v| v.to_string()),
        "sortOrder": r.try_get::<Option<i32>, _>("sort_order").ok().flatten().unwrap_or(0),
        "status": r.try_get::<Option<i8>, _>("status").ok().flatten().unwrap_or(1),
        "createTime": fmt_dt(r.try_get::<Option<NaiveDateTime>, _>("create_time").ok().flatten()),
        "updateTime": fmt_dt(r.try_get::<Option<NaiveDateTime>, _>("update_time").ok().flatten()),
    })
}

async fn page_role_groups(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    body: Option<Json<RoleGroupQuery>>,
) -> Result<Json<ApiResponse<PageResult<serde_json::Value>>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let q = body.map(|b| b.0).unwrap_or_default();
    let bounds = gateway_kernel::PageBounds::from_i64(q.page_num, q.page_size, 200);
    let (page, size, offset) = (bounds.page, bounds.size, bounds.offset);
    let gname = gateway_kernel::sql_like_contains(q.group_name.as_deref());

    let total: i64 = sqlx::query_scalar(
        "SELECT COUNT(*) FROM sys_role_group WHERE deleted = 0 \
         AND (? IS NULL OR group_name LIKE ? ESCAPE '\\\\') AND (? IS NULL OR status = ?)",
    )
    .bind(gname.as_deref())
    .bind(gname.as_deref())
    .bind(q.status)
    .bind(q.status)
    .fetch_one(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("count query failed: {}", e)))?;

    let rows = sqlx::query(
        "SELECT id, group_name, group_code, description, dept_id, sort_order, status, create_time, update_time \
         FROM sys_role_group WHERE deleted = 0 \
         AND (? IS NULL OR group_name LIKE ? ESCAPE '\\\\') AND (? IS NULL OR status = ?) \
         ORDER BY sort_order ASC, id ASC LIMIT ? OFFSET ?",
    )
    .bind(gname.as_deref())
    .bind(gname.as_deref())
    .bind(q.status)
    .bind(q.status)
    .bind(size)
    .bind(offset)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("page role groups failed: {}", e)))?;

    Ok(Json(ApiResponse::ok(PageResult::of(
        rows.iter().map(map_role_group_row).collect(),
        total,
        page,
        size,
    ))))
}

async fn list_role_groups(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<Vec<serde_json::Value>>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let rows = sqlx::query(
        "SELECT id, group_name, group_code, description, dept_id, sort_order, status, create_time, update_time \
         FROM sys_role_group WHERE deleted = 0 ORDER BY sort_order ASC, id ASC",
    )
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("list role groups failed: {}", e)))?;
    Ok(Json(ApiResponse::ok(rows.iter().map(map_role_group_row).collect())))
}

async fn get_role_group_detail(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let r = sqlx::query(
        "SELECT id, group_name, group_code, description, dept_id, sort_order, status, create_time, update_time \
         FROM sys_role_group WHERE id = ? AND deleted = 0 LIMIT 1",
    )
    .bind(so.id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("get role group failed: {}", e)))?
    .ok_or_else(|| GatewayError::NotFound("角色组不存在".to_string()))?;

    let role_ids: Vec<i64> =
        sqlx::query_scalar("SELECT role_id FROM sys_role_group_role WHERE group_id = ?")
            .bind(so.id)
            .fetch_all(&state.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("query relation failed: {}", e)))?;

    let mut obj = map_role_group_row(&r);
    if let Some(m) = obj.as_object_mut() {
        m.insert("roleIds".to_string(), serde_json::json!(role_ids));
    }
    Ok(Json(ApiResponse::ok(obj)))
}

async fn create_role_group(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<RoleGroupRequest>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let op_id: Option<i64> = caller.user_id.parse().ok();
    let id = next_snowflake_id();
    sqlx::query(
        "INSERT INTO sys_role_group (id, group_name, group_code, description, dept_id, sort_order, status, deleted, create_by, create_time, update_time) \
         VALUES (?, ?, ?, ?, ?, ?, ?, 0, ?, NOW(), NOW())",
    )
    .bind(id)
    .bind(req.group_name.as_deref().unwrap_or_default().trim())
    .bind(req.group_code.as_deref())
    .bind(req.description.as_deref())
    .bind(req.dept_id)
    .bind(req.sort_order.unwrap_or(0))
    .bind(req.status.unwrap_or(1))
    .bind(op_id)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("create role group failed: {}", e)))?;

    if let Some(rids) = req.role_ids {
        for rid in rids {
            let _ = sqlx::query(
                "INSERT IGNORE INTO sys_role_group_role (group_id, role_id) VALUES (?, ?)",
            )
            .bind(id)
            .bind(rid)
            .execute(&state.db)
            .await;
        }
    }
    state.record_operation(&caller, "角色组管理", "add", "新增角色组", "POST", "/api/admin/role-group", Some("SYS_ROLE_GROUP"), None, "MEDIUM");
    Ok(Json(ApiResponse::ok(())))
}

async fn update_role_group(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<RoleGroupRequest>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let op_id: Option<i64> = caller.user_id.parse().ok();
    let id = req.id.ok_or_else(|| GatewayError::BadRequest("缺少角色组ID".to_string()))?;
    sqlx::query(
        "UPDATE sys_role_group SET \
         group_name = COALESCE(?, group_name), \
         group_code = COALESCE(?, group_code), \
         description = COALESCE(?, description), \
         dept_id = COALESCE(?, dept_id), \
         sort_order = COALESCE(?, sort_order), \
         status = COALESCE(?, status), \
         update_by = ?, update_time = NOW() \
         WHERE id = ? AND deleted = 0",
    )
    .bind(req.group_name.as_deref())
    .bind(req.group_code.as_deref())
    .bind(req.description.as_deref())
    .bind(req.dept_id)
    .bind(req.sort_order)
    .bind(req.status)
    .bind(op_id)
    .bind(id)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("update role group failed: {}", e)))?;

    if let Some(rids) = req.role_ids {
        let mut tx = state
            .db
            .begin()
            .await
            .map_err(|e| GatewayError::Internal(format!("begin tx failed: {}", e)))?;
        sqlx::query("DELETE FROM sys_role_group_role WHERE group_id = ?")
            .bind(id)
            .execute(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("clear group roles failed: {}", e)))?;
        for rid in rids {
            sqlx::query(
                "INSERT IGNORE INTO sys_role_group_role (group_id, role_id) VALUES (?, ?)",
            )
            .bind(id)
            .bind(rid)
            .execute(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("insert group role failed: {}", e)))?;
        }
        tx.commit()
            .await
            .map_err(|e| GatewayError::Internal(format!("commit group roles tx failed: {}", e)))?;
    }
    state.auth.invalidate_all_rbac();
    state.record_operation(&caller, "角色组管理", "update", "修改角色组", "POST", "/api/admin/role-group/update", Some("SYS_ROLE_GROUP"), Some(id.to_string()), "MEDIUM");
    Ok(Json(ApiResponse::ok(())))
}

async fn delete_role_group(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    sqlx::query("UPDATE sys_role_group SET deleted = 1, update_time = NOW() WHERE id = ?")
        .bind(so.id)
        .execute(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete role group failed: {}", e)))?;
    state.auth.invalidate_all_rbac();
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    state.record_operation(&caller, "角色组管理", "delete", "删除角色组", "POST", "/api/admin/role-group/delete", Some("SYS_ROLE_GROUP"), Some(so.id.to_string()), "HIGH");
    Ok(Json(ApiResponse::ok(())))
}

async fn batch_delete_role_groups(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<IdsRequest>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    if req.ids.is_empty() {
        return Ok(Json(ApiResponse::ok(())));
    }
    let mut qb: QueryBuilder<MySql> =
        QueryBuilder::new("UPDATE sys_role_group SET deleted = 1, update_time = NOW() WHERE id IN (");
    let mut sep = qb.separated(", ");
    for id in &req.ids {
        sep.push_bind(*id);
    }
    sep.push_unseparated(")");
    qb.build()
        .execute(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("batch delete role groups failed: {}", e)))?;
    state.auth.invalidate_all_rbac();
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    state.record_operation(&caller, "角色组管理", "batch_delete", "批量删除角色组", "POST", "/api/admin/role-group/batchDelete", Some("SYS_ROLE_GROUP"), None, "HIGH");
    Ok(Json(ApiResponse::ok(())))
}

// ============================================================================
// Menus
// ============================================================================

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct MenuRequest {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    id: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    parent_id: Option<i64>,
    menu_name: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i8_flex")]
    menu_type: Option<i8>,
    path: Option<String>,
    component: Option<String>,
    icon: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    sort_order: Option<i32>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i8_flex")]
    status: Option<i8>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i8_flex")]
    visible: Option<i8>,
}

fn map_menu_row(r: &sqlx::mysql::MySqlRow) -> serde_json::Value {
    serde_json::json!({
        "id": r.try_get::<i64, _>("id").unwrap_or_default().to_string(),
        "parentId": r.try_get::<Option<i64>, _>("parent_id").ok().flatten().unwrap_or(0).to_string(),
        "menuName": r.try_get::<String, _>("menu_name").unwrap_or_default(),
        "menuType": r.try_get::<Option<i8>, _>("menu_type").ok().flatten().unwrap_or(0),
        "path": r.try_get::<Option<String>, _>("path").ok().flatten(),
        "component": r.try_get::<Option<String>, _>("component").ok().flatten(),
        "icon": r.try_get::<Option<String>, _>("icon").ok().flatten(),
        "sortOrder": r.try_get::<Option<i32>, _>("sort_order").ok().flatten().unwrap_or(0),
        "status": r.try_get::<i8, _>("status").unwrap_or(1),
        "visible": r.try_get::<i8, _>("visible").unwrap_or(1),
        "createTime": fmt_dt(r.try_get::<NaiveDateTime, _>("create_time").ok()),
    })
}

fn build_tree(items: Vec<serde_json::Value>, parent_key: &str) -> Vec<serde_json::Value> {
    fn json_id(v: Option<&serde_json::Value>) -> Option<i64> {
        match v {
            Some(serde_json::Value::Number(n)) => n.as_i64(),
            Some(serde_json::Value::String(s)) => s.trim().parse::<i64>().ok(),
            _ => None,
        }
    }
    let mut by_parent: HashMap<i64, Vec<serde_json::Value>> = HashMap::new();
    let mut all_ids: HashSet<i64> = HashSet::new();
    for item in &items {
        if let Some(id) = json_id(item.get("id")) {
            all_ids.insert(id);
        }
    }
    for item in items {
        let pid = json_id(item.get(parent_key)).unwrap_or(0);
        by_parent.entry(pid).or_default().push(item);
    }

    fn attach(pid: i64, by_parent: &mut HashMap<i64, Vec<serde_json::Value>>) -> Vec<serde_json::Value> {
        let mut nodes = by_parent.remove(&pid).unwrap_or_default();
        for node in &mut nodes {
            let id = json_id(node.get("id")).unwrap_or(0);
            let children = attach(id, by_parent);
            if let Some(m) = node.as_object_mut() {
                m.insert("children".to_string(), serde_json::Value::Array(children));
            }
        }
        nodes
    }

    let mut roots = attach(0, &mut by_parent);
    let remaining_keys: Vec<i64> = by_parent
        .keys()
        .copied()
        .filter(|k| !all_ids.contains(k))
        .collect();
    for k in remaining_keys {
        roots.extend(attach(k, &mut by_parent));
    }
    roots
}

async fn menu_tree(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<Vec<serde_json::Value>>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let rows = sqlx::query(
        "SELECT id, parent_id, menu_name, menu_type, path, component, icon, sort_order, status, visible, create_time \
         FROM sys_menu WHERE deleted = 0 ORDER BY sort_order ASC, id ASC",
    )
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query menu tree failed: {}", e)))?;

    let flat: Vec<serde_json::Value> = rows.iter().map(map_menu_row).collect();
    Ok(Json(ApiResponse::ok(build_tree(flat, "parentId"))))
}

async fn current_user_menus(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<Vec<serde_json::Value>>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let uid: i64 = caller.user_id.parse().unwrap_or(0);
    let is_admin = caller.roles.iter().any(|r| {
        r.eq_ignore_ascii_case("ROLE_ADMIN")
            || r.eq_ignore_ascii_case("admin")
            || r.eq_ignore_ascii_case("super_admin")
    });

    let rows = if is_admin {
        sqlx::query(
            "SELECT id, parent_id, menu_name, menu_type, path, component, icon, sort_order, status, visible, create_time \
             FROM sys_menu WHERE deleted = 0 AND status = 1 AND visible = 1 ORDER BY sort_order ASC, id ASC",
        )
        .fetch_all(&state.db)
        .await
    } else {
        sqlx::query(
            "SELECT DISTINCT m.id, m.parent_id, m.menu_name, m.menu_type, m.path, m.component, m.icon, \
                    m.sort_order, m.status, m.visible, m.create_time \
             FROM sys_menu m \
             INNER JOIN sys_role_menu rm ON rm.menu_id = m.id \
             WHERE m.deleted = 0 AND m.status = 1 AND m.visible = 1 AND ( \
                 rm.role_id IN (SELECT role_id FROM sys_user_role WHERE user_id = ?) \
                 OR rm.role_id IN (SELECT rgr.role_id FROM sys_role_group_role rgr \
                                   INNER JOIN sys_user_role_group urg ON urg.group_id = rgr.group_id \
                                   WHERE urg.user_id = ?) \
             ) \
             ORDER BY m.sort_order ASC, m.id ASC",
        )
        .bind(uid)
        .bind(uid)
        .fetch_all(&state.db)
        .await
    }
    .map_err(|e| GatewayError::Internal(format!("query current menus failed: {}", e)))?;

    let flat: Vec<serde_json::Value> = rows.iter().map(map_menu_row).collect();
    Ok(Json(ApiResponse::ok(build_tree(flat, "parentId"))))
}

async fn list_menus(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<Vec<serde_json::Value>>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let rows = sqlx::query(
        "SELECT id, parent_id, menu_name, menu_type, path, component, icon, sort_order, status, visible, create_time \
         FROM sys_menu WHERE deleted = 0 ORDER BY sort_order ASC, id ASC",
    )
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("list menus failed: {}", e)))?;
    Ok(Json(ApiResponse::ok(rows.iter().map(map_menu_row).collect())))
}

async fn get_menu_detail(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let r = sqlx::query(
        "SELECT id, parent_id, menu_name, menu_type, path, component, icon, sort_order, status, visible, create_time \
         FROM sys_menu WHERE id = ? AND deleted = 0 LIMIT 1",
    )
    .bind(so.id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("get menu failed: {}", e)))?
    .ok_or_else(|| GatewayError::NotFound("菜单不存在".to_string()))?;
    Ok(Json(ApiResponse::ok(map_menu_row(&r))))
}

async fn create_menu(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<MenuRequest>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let op_id: Option<i64> = caller.user_id.parse().ok();
    sqlx::query(
        "INSERT INTO sys_menu \
         (id, parent_id, menu_name, menu_type, path, component, icon, sort_order, status, visible, deleted, create_by, create_time, update_time) \
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, NOW(), NOW())",
    )
    .bind(next_snowflake_id())
    .bind(req.parent_id.unwrap_or(0))
    .bind(req.menu_name.as_deref().unwrap_or_default().trim())
    .bind(req.menu_type.unwrap_or(0))
    .bind(req.path.as_deref())
    .bind(req.component.as_deref())
    .bind(req.icon.as_deref())
    .bind(req.sort_order.unwrap_or(0))
    .bind(req.status.unwrap_or(1))
    .bind(req.visible.unwrap_or(1))
    .bind(op_id)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("create menu failed: {}", e)))?;
    state.record_operation(&caller, "菜单管理", "add", "新增菜单", "POST", "/api/admin/menu", Some("SYS_MENU"), None, "MEDIUM");
    Ok(Json(ApiResponse::ok(())))
}

async fn update_menu(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<MenuRequest>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let op_id: Option<i64> = caller.user_id.parse().ok();
    let id = req.id.ok_or_else(|| GatewayError::BadRequest("缺少菜单ID".to_string()))?;
    sqlx::query(
        "UPDATE sys_menu SET \
         parent_id = COALESCE(?, parent_id), \
         menu_name = COALESCE(?, menu_name), \
         menu_type = COALESCE(?, menu_type), \
         path = COALESCE(?, path), \
         component = COALESCE(?, component), \
         icon = COALESCE(?, icon), \
         sort_order = COALESCE(?, sort_order), \
         status = COALESCE(?, status), \
         visible = COALESCE(?, visible), \
         update_by = ?, update_time = NOW() \
         WHERE id = ? AND deleted = 0",
    )
    .bind(req.parent_id)
    .bind(req.menu_name.as_deref())
    .bind(req.menu_type)
    .bind(req.path.as_deref())
    .bind(req.component.as_deref())
    .bind(req.icon.as_deref())
    .bind(req.sort_order)
    .bind(req.status)
    .bind(req.visible)
    .bind(op_id)
    .bind(id)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("update menu failed: {}", e)))?;
    state.record_operation(&caller, "菜单管理", "update", "修改菜单", "POST", "/api/admin/menu/update", Some("SYS_MENU"), Some(id.to_string()), "MEDIUM");
    Ok(Json(ApiResponse::ok(())))
}

async fn delete_menu(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    sqlx::query("UPDATE sys_menu SET deleted = 1, update_time = NOW() WHERE id = ?")
        .bind(so.id)
        .execute(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete menu failed: {}", e)))?;
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    state.record_operation(&caller, "菜单管理", "delete", "删除菜单", "POST", "/api/admin/menu/delete", Some("SYS_MENU"), Some(so.id.to_string()), "HIGH");
    Ok(Json(ApiResponse::ok(())))
}

// ============================================================================
// Permissions
// ============================================================================

#[derive(Debug, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
struct PermissionQuery {
    #[serde(default = "default_page")]
    page_num: i64,
    #[serde(default = "default_size")]
    page_size: i64,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_str_non_empty")]
    perm_name: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_str_non_empty")]
    perm_code: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i8_flex")]
    perm_type: Option<i8>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    menu_id: Option<i64>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct PermissionListParams {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i8_flex")]
    perm_type: Option<i8>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct MenuIdSo {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    menu_id: i64,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct PermissionRequest {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    id: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    menu_id: Option<i64>,
    perm_name: Option<String>,
    perm_code: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i8_flex")]
    perm_type: Option<i8>,
    api_path: Option<String>,
    description: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i8_flex")]
    status: Option<i8>,
}

fn map_perm_row(r: &sqlx::mysql::MySqlRow) -> serde_json::Value {
    serde_json::json!({
        "id": r.try_get::<i64, _>("id").unwrap_or_default().to_string(),
        "menuId": r.try_get::<Option<i64>, _>("menu_id").ok().flatten().map(|v| v.to_string()),
        "permName": r.try_get::<String, _>("perm_name").unwrap_or_default(),
        "permCode": r.try_get::<String, _>("perm_code").unwrap_or_default(),
        "permType": r.try_get::<i8, _>("perm_type").unwrap_or(0),
        "apiPath": r.try_get::<Option<String>, _>("api_path").ok().flatten(),
        "description": r.try_get::<Option<String>, _>("description").ok().flatten(),
        "status": r.try_get::<i8, _>("status").unwrap_or(1),
        "createTime": fmt_dt(r.try_get::<NaiveDateTime, _>("create_time").ok()),
    })
}

async fn page_permissions(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    body: Option<Json<PermissionQuery>>,
) -> Result<Json<ApiResponse<PageResult<serde_json::Value>>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let q = body.map(|b| b.0).unwrap_or_default();
    let bounds = gateway_kernel::PageBounds::from_i64(q.page_num, q.page_size, 200);
    let (page, size, offset) = (bounds.page, bounds.size, bounds.offset);
    let pname = gateway_kernel::sql_like_contains(q.perm_name.as_deref());
    let pcode = gateway_kernel::sql_like_contains(q.perm_code.as_deref());

    let total: i64 = sqlx::query_scalar(
        "SELECT COUNT(*) FROM sys_permission WHERE deleted = 0 \
         AND (? IS NULL OR perm_name LIKE ? ESCAPE '\\\\') \
         AND (? IS NULL OR perm_code LIKE ? ESCAPE '\\\\') \
         AND (? IS NULL OR perm_type = ?) \
         AND (? IS NULL OR menu_id = ?)",
    )
    .bind(pname.as_deref())
    .bind(pname.as_deref())
    .bind(pcode.as_deref())
    .bind(pcode.as_deref())
    .bind(q.perm_type)
    .bind(q.perm_type)
    .bind(q.menu_id)
    .bind(q.menu_id)
    .fetch_one(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("count query failed: {}", e)))?;

    let rows = sqlx::query(
        "SELECT id, menu_id, perm_name, perm_code, perm_type, api_path, description, status, create_time \
         FROM sys_permission WHERE deleted = 0 \
         AND (? IS NULL OR perm_name LIKE ? ESCAPE '\\\\') \
         AND (? IS NULL OR perm_code LIKE ? ESCAPE '\\\\') \
         AND (? IS NULL OR perm_type = ?) \
         AND (? IS NULL OR menu_id = ?) \
         ORDER BY id ASC LIMIT ? OFFSET ?",
    )
    .bind(pname.as_deref())
    .bind(pname.as_deref())
    .bind(pcode.as_deref())
    .bind(pcode.as_deref())
    .bind(q.perm_type)
    .bind(q.perm_type)
    .bind(q.menu_id)
    .bind(q.menu_id)
    .bind(size)
    .bind(offset)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("page permissions failed: {}", e)))?;

    Ok(Json(ApiResponse::ok(PageResult::of(
        rows.iter().map(map_perm_row).collect(),
        total,
        page,
        size,
    ))))
}

async fn list_permissions(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Query(q): Query<PermissionListParams>,
) -> Result<Json<ApiResponse<Vec<serde_json::Value>>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let rows = sqlx::query(
        "SELECT id, menu_id, perm_name, perm_code, perm_type, api_path, description, status, create_time \
         FROM sys_permission WHERE deleted = 0 AND (? IS NULL OR perm_type = ?) ORDER BY id ASC",
    )
    .bind(q.perm_type)
    .bind(q.perm_type)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("list permissions failed: {}", e)))?;
    Ok(Json(ApiResponse::ok(rows.iter().map(map_perm_row).collect())))
}

async fn get_permissions_by_menu(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(so): Json<MenuIdSo>,
) -> Result<Json<ApiResponse<Vec<serde_json::Value>>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let rows = sqlx::query(
        "SELECT id, menu_id, perm_name, perm_code, perm_type, api_path, description, status, create_time \
         FROM sys_permission WHERE deleted = 0 AND menu_id = ? ORDER BY id ASC",
    )
    .bind(so.menu_id)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("get menu permissions failed: {}", e)))?;
    Ok(Json(ApiResponse::ok(rows.iter().map(map_perm_row).collect())))
}

async fn get_permission_detail(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let r = sqlx::query(
        "SELECT id, menu_id, perm_name, perm_code, perm_type, api_path, description, status, create_time \
         FROM sys_permission WHERE id = ? AND deleted = 0 LIMIT 1",
    )
    .bind(so.id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("get permission failed: {}", e)))?
    .ok_or_else(|| GatewayError::NotFound("权限不存在".to_string()))?;
    Ok(Json(ApiResponse::ok(map_perm_row(&r))))
}

async fn create_permission(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<PermissionRequest>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let op_id: Option<i64> = caller.user_id.parse().ok();
    sqlx::query(
        "INSERT INTO sys_permission \
         (id, menu_id, perm_name, perm_code, perm_type, api_path, description, status, deleted, create_by, create_time, update_time) \
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0, ?, NOW(), NOW())",
    )
    .bind(next_snowflake_id())
    .bind(req.menu_id)
    .bind(req.perm_name.as_deref().unwrap_or_default().trim())
    .bind(req.perm_code.as_deref().unwrap_or_default().trim())
    .bind(req.perm_type.unwrap_or(1))
    .bind(req.api_path.as_deref())
    .bind(req.description.as_deref())
    .bind(req.status.unwrap_or(1))
    .bind(op_id)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("create permission failed: {}", e)))?;
    state.auth.invalidate_all_rbac();
    state.record_operation(&caller, "权限管理", "add", "新增权限", "POST", "/api/admin/permission", Some("SYS_PERMISSION"), None, "MEDIUM");
    Ok(Json(ApiResponse::ok(())))
}

async fn update_permission(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<PermissionRequest>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let op_id: Option<i64> = caller.user_id.parse().ok();
    let id = req.id.ok_or_else(|| GatewayError::BadRequest("缺少权限ID".to_string()))?;
    sqlx::query(
        "UPDATE sys_permission SET \
         menu_id = COALESCE(?, menu_id), \
         perm_name = COALESCE(?, perm_name), \
         perm_code = COALESCE(?, perm_code), \
         perm_type = COALESCE(?, perm_type), \
         api_path = COALESCE(?, api_path), \
         description = COALESCE(?, description), \
         status = COALESCE(?, status), \
         update_by = ?, update_time = NOW() \
         WHERE id = ? AND deleted = 0",
    )
    .bind(req.menu_id)
    .bind(req.perm_name.as_deref())
    .bind(req.perm_code.as_deref())
    .bind(req.perm_type)
    .bind(req.api_path.as_deref())
    .bind(req.description.as_deref())
    .bind(req.status)
    .bind(op_id)
    .bind(id)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("update permission failed: {}", e)))?;
    state.auth.invalidate_all_rbac();
    state.record_operation(&caller, "权限管理", "update", "修改权限", "POST", "/api/admin/permission/update", Some("SYS_PERMISSION"), Some(id.to_string()), "MEDIUM");
    Ok(Json(ApiResponse::ok(())))
}

async fn delete_permission(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    sqlx::query("UPDATE sys_permission SET deleted = 1, update_time = NOW() WHERE id = ?")
        .bind(so.id)
        .execute(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete permission failed: {}", e)))?;
    state.auth.invalidate_all_rbac();
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    state.record_operation(&caller, "权限管理", "delete", "删除权限", "POST", "/api/admin/permission/delete", Some("SYS_PERMISSION"), Some(so.id.to_string()), "HIGH");
    Ok(Json(ApiResponse::ok(())))
}

// ============================================================================
// Departments (`sys_dept`)
// ============================================================================

#[derive(Debug, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
struct DeptListQuery {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_str_non_empty")]
    name: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i8_flex")]
    status: Option<i8>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct DeptRequest {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    id: Option<i64>,
    dept_code: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    parent_id: Option<i64>,
    name: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    sort_order: Option<i32>,
    leader: Option<String>,
    phone: Option<String>,
    email: Option<String>,
    dept_type: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i8_flex")]
    status: Option<i8>,
}

fn map_dept_row(r: &sqlx::mysql::MySqlRow) -> serde_json::Value {
    serde_json::json!({
        "id": r.try_get::<i64, _>("id").unwrap_or_default().to_string(),
        "deptCode": r.try_get::<Option<String>, _>("dept_code").ok().flatten(),
        "parentId": r.try_get::<Option<i64>, _>("parent_id").ok().flatten().unwrap_or(0).to_string(),
        "name": r.try_get::<String, _>("name").unwrap_or_default(),
        "sortOrder": r.try_get::<Option<i32>, _>("sort_order").ok().flatten().unwrap_or(0),
        "leader": r.try_get::<Option<String>, _>("leader").ok().flatten(),
        "phone": r.try_get::<Option<String>, _>("phone").ok().flatten(),
        "email": r.try_get::<Option<String>, _>("email").ok().flatten(),
        "deptType": r.try_get::<Option<String>, _>("dept_type").ok().flatten(),
        "status": r.try_get::<i8, _>("status").unwrap_or(1),
        "createTime": fmt_dt(r.try_get::<NaiveDateTime, _>("create_time").ok()),
    })
}

async fn dept_tree(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<Vec<serde_json::Value>>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let rows = sqlx::query(
        "SELECT id, dept_code, parent_id, name, sort_order, leader, phone, email, dept_type, status, create_time \
         FROM sys_dept WHERE deleted = 0 ORDER BY sort_order ASC, id ASC",
    )
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query dept tree failed: {}", e)))?;

    let flat: Vec<serde_json::Value> = rows.iter().map(map_dept_row).collect();
    Ok(Json(ApiResponse::ok(build_tree(flat, "parentId"))))
}

async fn list_depts(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Query(q): Query<DeptListQuery>,
) -> Result<Json<ApiResponse<Vec<serde_json::Value>>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let name_like = gateway_kernel::sql_like_contains(q.name.as_deref());
    let rows = sqlx::query(
        "SELECT id, dept_code, parent_id, name, sort_order, leader, phone, email, dept_type, status, create_time \
         FROM sys_dept WHERE deleted = 0 \
         AND (? IS NULL OR name LIKE ? ESCAPE '\\\\') \
         AND (? IS NULL OR status = ?) \
         ORDER BY sort_order ASC, id ASC",
    )
    .bind(name_like.as_deref())
    .bind(name_like.as_deref())
    .bind(q.status)
    .bind(q.status)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("list depts failed: {}", e)))?;
    Ok(Json(ApiResponse::ok(rows.iter().map(map_dept_row).collect())))
}

async fn get_dept_detail(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let r = sqlx::query(
        "SELECT id, dept_code, parent_id, name, sort_order, leader, phone, email, dept_type, status, create_time \
         FROM sys_dept WHERE id = ? AND deleted = 0 LIMIT 1",
    )
    .bind(so.id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("get dept failed: {}", e)))?
    .ok_or_else(|| GatewayError::NotFound("部门不存在".to_string()))?;
    Ok(Json(ApiResponse::ok(map_dept_row(&r))))
}

async fn create_dept(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<DeptRequest>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let op_id: Option<i64> = caller.user_id.parse().ok();
    sqlx::query(
        "INSERT INTO sys_dept \
         (id, dept_code, parent_id, name, sort_order, leader, phone, email, dept_type, status, deleted, create_by, create_time, update_time) \
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, NOW(), NOW())",
    )
    .bind(next_snowflake_id())
    .bind(req.dept_code.as_deref())
    .bind(req.parent_id.unwrap_or(0))
    .bind(req.name.as_deref().unwrap_or_default().trim())
    .bind(req.sort_order.unwrap_or(0))
    .bind(req.leader.as_deref())
    .bind(req.phone.as_deref())
    .bind(req.email.as_deref())
    .bind(req.dept_type.as_deref())
    .bind(req.status.unwrap_or(1))
    .bind(op_id)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("create dept failed: {}", e)))?;
    state.record_operation(&caller, "部门管理", "add", "新增部门", "POST", "/api/admin/department", Some("SYS_DEPARTMENT"), None, "MEDIUM");
    Ok(Json(ApiResponse::ok(())))
}

async fn update_dept(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<DeptRequest>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let op_id: Option<i64> = caller.user_id.parse().ok();
    let id = req.id.ok_or_else(|| GatewayError::BadRequest("缺少部门ID".to_string()))?;
    sqlx::query(
        "UPDATE sys_dept SET \
         dept_code = COALESCE(?, dept_code), \
         parent_id = COALESCE(?, parent_id), \
         name = COALESCE(?, name), \
         sort_order = COALESCE(?, sort_order), \
         leader = COALESCE(?, leader), \
         phone = COALESCE(?, phone), \
         email = COALESCE(?, email), \
         dept_type = COALESCE(?, dept_type), \
         status = COALESCE(?, status), \
         update_by = ?, update_time = NOW() \
         WHERE id = ? AND deleted = 0",
    )
    .bind(req.dept_code.as_deref())
    .bind(req.parent_id)
    .bind(req.name.as_deref())
    .bind(req.sort_order)
    .bind(req.leader.as_deref())
    .bind(req.phone.as_deref())
    .bind(req.email.as_deref())
    .bind(req.dept_type.as_deref())
    .bind(req.status)
    .bind(op_id)
    .bind(id)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("update dept failed: {}", e)))?;
    state.record_operation(&caller, "部门管理", "update", "更新部门", "POST", "/api/admin/department/update", Some("SYS_DEPARTMENT"), Some(id.to_string()), "MEDIUM");
    Ok(Json(ApiResponse::ok(())))
}

async fn delete_dept(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    sqlx::query("UPDATE sys_dept SET deleted = 1, update_time = NOW() WHERE id = ?")
        .bind(so.id)
        .execute(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete dept failed: {}", e)))?;
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    state.record_operation(&caller, "部门管理", "delete", "删除部门", "POST", "/api/admin/department/delete", Some("SYS_DEPARTMENT"), Some(so.id.to_string()), "HIGH");
    Ok(Json(ApiResponse::ok(())))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn build_tree_assembles_nested_hierarchy_and_orphans() {
        let items = vec![
            serde_json::json!({"id": 1, "parentId": 0, "name": "根部门"}),
            serde_json::json!({"id": 2, "parentId": 1, "name": "研发部"}),
            serde_json::json!({"id": 3, "parentId": 2, "name": "平台组"}),
            serde_json::json!({"id": 9, "parentId": 999, "name": "孤立节点"}),
        ];
        let tree = build_tree(items, "parentId");
        assert_eq!(tree.len(), 2);
        let root_children = tree[0]["children"].as_array().unwrap();
        assert_eq!(root_children.len(), 1);
        assert_eq!(root_children[0]["id"], 2);
        assert_eq!(root_children[0]["children"][0]["id"], 3);
    }

    #[test]
    fn parse_id_list_accepts_numbers_and_numeric_strings() {
        let vals = vec![
            serde_json::json!(10),
            serde_json::json!("20"),
            serde_json::json!("invalid"),
            serde_json::json!(null),
        ];
        assert_eq!(parse_id_list(&vals), vec![10, 20]);
    }

    #[test]
    fn phone_and_email_masking_works() {
        assert_eq!(mask_phone_value(Some("13812345678".to_string())).as_deref(), Some("138****5678"));
        assert_eq!(mask_email_value(Some("alice@example.com".to_string())).as_deref(), Some("a***@example.com"));
        assert_eq!(mask_phone_value(None), None);
    }
}
