//! 验证码、登录（含 TOTP 二次认证）、登出、新人引导与个人中心接口。

use crate::totp::{decrypt_totp_secret, verify_totp_code};
use crate::{hash_password_async, verify_password_async, SystemState};
use admin_infra::{extract_verified_caller, next_snowflake_id};
use admin_log::{new_message_id, UserOperationRecord};
use axum::extract::State;
use axum::http::HeaderMap;
use axum::routing::{get, post};
use axum::{Json, Router};
use base64::{engine::general_purpose::STANDARD as BASE64_STD, Engine as _};
use chrono::{NaiveDateTime, Utc};
use gateway_kernel::{ApiResponse, GatewayError};
use rand::Rng;
use serde::{Deserialize, Serialize};
use sqlx::Row;
use std::sync::Arc;
use std::time::Instant;
use uuid::Uuid;

/// Aligned 1:1 with Java `CaptchaController` and `SysUserController` auth/profile/guide endpoints.
pub fn routes(state: Arc<SystemState>) -> Router {
    Router::new()
        .route("/api/admin/user/captcha", get(get_captcha))
        .route("/api/admin/user/login", post(login))
        .route("/api/admin/user/login/totp", post(login_totp))
        .route("/api/admin/user/logout", post(logout))
        .route("/api/admin/user/guide/status", get(guide_status))
        .route("/api/admin/user/guide/complete", post(complete_guide))
        .route("/api/admin/user/profile/current", post(current_profile))
        .route("/api/admin/user/profile/verify-password", post(verify_profile_password))
        .route("/api/admin/user/profile", post(update_profile))
        .route("/api/admin/user/password", post(change_password))
        .with_state(state)
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct CaptchaResponse {
    pub key: String,
    pub image: String,
    pub captcha_key: String,
    pub image_base64: String,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LoginRequest {
    pub username: String,
    pub password: String,
    #[serde(default)]
    pub captcha_key: Option<String>,
    #[serde(default)]
    pub captcha_code: Option<String>,
    #[serde(default)]
    pub totp_code: Option<String>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TotpLoginRequest {
    #[serde(alias = "preAuthToken")]
    pub challenge_token: String,
    #[serde(alias = "totpCode")]
    pub code: String,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct LoginResponse {
    /// 对齐 Java `LoginVO.token`（前端默认读取字段）
    pub token: String,
    pub access_token: String,
    pub refresh_token: String,
    pub expires_in: u64,
    pub token_type: String,
    pub must_change_pwd: bool,
    /// 对齐 Java `LoginVO.needTotp`
    pub need_totp: bool,
    pub totp_required: bool,
    /// 对齐 Java `LoginVO.preAuthToken`
    pub pre_auth_token: Option<String>,
    pub challenge_token: Option<String>,
    pub user: serde_json::Value,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ChangePasswordRequest {
    pub old_password: String,
    pub new_password: String,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct VerifyPasswordRequest {
    pub password: String,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ProfileUpdateRequest {
    pub real_name: Option<String>,
    pub phone: Option<String>,
    pub email: Option<String>,
    pub avatar: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i8_flex")]
    pub gender: Option<i8>,
}

async fn get_captcha(
    State(state): State<Arc<SystemState>>,
) -> Result<Json<ApiResponse<CaptchaResponse>>, GatewayError> {
    let chars: &[u8] = b"23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    let code: String = {
        let mut rng = rand::thread_rng();
        (0..4)
            .map(|_| chars[rng.gen_range(0..chars.len())] as char)
            .collect()
    };
    let key = Uuid::new_v4().to_string();
    let redis_key = format!("captcha:{}", key);
    state
        .redis
        .set_ex(&redis_key, &code, state.config.captcha_ttl_secs)
        .await?;

    let svg = render_captcha_svg(&code);
    let image_base64 = format!(
        "data:image/svg+xml;base64,{}",
        BASE64_STD.encode(svg.as_bytes())
    );
    Ok(Json(ApiResponse::ok(CaptchaResponse {
        key: key.clone(),
        image: image_base64.clone(),
        captcha_key: key,
        image_base64,
    })))
}

fn render_captcha_svg(code: &str) -> String {
    let mut rng = rand::thread_rng();
    let mut lines = String::new();
    for _ in 0..4 {
        let x1 = rng.gen_range(0..120);
        let y1 = rng.gen_range(0..40);
        let x2 = rng.gen_range(0..120);
        let y2 = rng.gen_range(0..40);
        lines.push_str(&format!(
            "<line x1=\"{}\" y1=\"{}\" x2=\"{}\" y2=\"{}\" stroke=\"#cbd5e1\" stroke-width=\"1.2\"/>",
            x1, y1, x2, y2
        ));
    }
    let mut chars_svg = String::new();
    for (idx, ch) in code.chars().enumerate() {
        let x = 18 + idx * 24;
        let y = rng.gen_range(24..31);
        let rot = rng.gen_range(-12..13);
        chars_svg.push_str(&format!(
            "<text x=\"{}\" y=\"{}\" font-family=\"monospace\" font-size=\"22\" font-weight=\"bold\" fill=\"#1e293b\" transform=\"rotate({} {} {})\">{}</text>",
            x, y, rot, x, y, ch
        ));
    }
    format!(
        "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"120\" height=\"40\" viewBox=\"0 0 120 40\"><rect width=\"120\" height=\"40\" fill=\"#f8fafc\"/>{}{}</svg>",
        lines, chars_svg
    )
}

async fn login(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<LoginRequest>,
) -> Result<Json<ApiResponse<LoginResponse>>, GatewayError> {
    let started = Instant::now();
    let client_ip = headers
        .get("x-real-ip")
        .and_then(|v| v.to_str().ok())
        .map(str::to_string);

    if state.config.captcha_enabled {
        let ck = req
            .captcha_key
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .ok_or_else(|| GatewayError::BadRequest("请先获取图形验证码".to_string()))?;
        let cc = req
            .captcha_code
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .ok_or_else(|| GatewayError::BadRequest("请输入图形验证码".to_string()))?;
        let redis_key = format!("captcha:{}", ck);
        let expected = state.redis.get_string(&redis_key).await?;
        let _ = state.redis.del(&redis_key).await;
        match expected {
            Some(exp) if exp.eq_ignore_ascii_case(cc) => {}
            _ => return Err(GatewayError::BadRequest("验证码错误或已过期".to_string())),
        }
    }

    let username = req.username.trim();
    if username.is_empty() || req.password.is_empty() {
        return Err(GatewayError::BadRequest("用户名和密码不能为空".to_string()));
    }

    let lock_key = format!("login:lock:{}", username);
    if state.redis.exists(&lock_key).await.unwrap_or(false) {
        return Err(GatewayError::Forbidden("账号登录失败次数过多，已临时锁定".to_string()));
    }

    let row = sqlx::query(
        "SELECT id, username, password, real_name, phone, email, avatar, gender, status, \
                totp_enabled, totp_secret, department_id, last_login_time, create_time, \
                pwd_reset_time, guide_completed_time \
         FROM sys_user WHERE username = ? AND deleted = 0 LIMIT 1",
    )
    .bind(username)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query sys_user failed: {}", e)))?;

    let Some(user) = row else {
        return Err(GatewayError::Unauthorized("用户名或密码错误".to_string()));
    };

    let uid: i64 = user.try_get("id").unwrap_or_default();
    let status: i8 = user.try_get("status").unwrap_or(1);
    if status != 1 {
        return Err(GatewayError::Forbidden("账号已被禁用".to_string()));
    }

    let hash: String = user.try_get("password").unwrap_or_default();
    let pwd_ok = verify_password_async(req.password.clone(), hash.clone()).await;
    let fail_key = format!("login:fail:{}", username);

    if !pwd_ok {
        let fails = state
            .redis
            .get_string(&fail_key)
            .await
            .ok()
            .flatten()
            .and_then(|s| s.parse::<i32>().ok())
            .unwrap_or(0)
            + 1;
        let _ = state
            .redis
            .set_ex(&fail_key, &fails.to_string(), (state.config.lock_minutes.max(1) * 60) as u64)
            .await;
        if fails >= state.config.max_login_failures.max(1) {
            let _ = state
                .redis
                .set_ex(&lock_key, "1", (state.config.lock_minutes.max(1) * 60) as u64)
                .await;
        }
        state.log_sender.try_send_operation(UserOperationRecord {
            message_id: new_message_id(),
            module: "用户管理".to_string(),
            operation: "login".to_string(),
            description: Some("用户登录失败".to_string()),
            http_method: Some("POST".to_string()),
            request_uri: Some("/api/admin/user/login".to_string()),
            request_params: None,
            execution_time: started.elapsed().as_millis() as u64,
            status: false,
            error_msg: Some("密码错误".to_string()),
            operator_id: Some(uid),
            operator_name: Some(username.to_string()),
            ip: client_ip,
            request_id: None,
            is_audit: true,
            risk_level: "MEDIUM".to_string(),
            resource_type: Some("SYS_USER".to_string()),
            resource_id: Some(uid.to_string()),
            before_value: None,
            after_value: None,
            trace_id: None,
            create_time: Utc::now(),
        });
        return Err(GatewayError::Unauthorized("用户名或密码错误".to_string()));
    }

    let totp_enabled: i8 = user.try_get("totp_enabled").unwrap_or(0);
    if totp_enabled == 1 {
        let secret: String = user
            .try_get::<Option<String>, _>("totp_secret")
            .ok()
            .flatten()
            .unwrap_or_default();
        if let Some(code) = req.totp_code.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            let plain_secret = decrypt_totp_secret(&state.config.sm4_key_hex, &secret);
            if !verify_totp_code(&plain_secret, code) {
                return Err(GatewayError::Unauthorized("TOTP动态口令错误".to_string()));
            }
        } else {
            let challenge = Uuid::new_v4().to_string();
            state
                .redis
                .set_ex(&format!("totp:challenge:{}", challenge), &uid.to_string(), 300)
                .await?;
            return Ok(Json(ApiResponse::ok(LoginResponse {
                token: String::new(),
                access_token: String::new(),
                refresh_token: String::new(),
                expires_in: 0,
                token_type: "Bearer".to_string(),
                must_change_pwd: false,
                need_totp: true,
                totp_required: true,
                pre_auth_token: Some(challenge.clone()),
                challenge_token: Some(challenge),
                user: serde_json::json!({ "id": uid.to_string(), "username": username }),
            })));
        }
    }

    let _ = state.redis.del(&fail_key).await;
    finish_login(&state, uid, username, client_ip, started, &user).await
}

async fn login_totp(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<TotpLoginRequest>,
) -> Result<Json<ApiResponse<LoginResponse>>, GatewayError> {
    let started = Instant::now();
    let client_ip = headers
        .get("x-real-ip")
        .and_then(|v| v.to_str().ok())
        .map(str::to_string);
    let key = format!("totp:challenge:{}", req.challenge_token.trim());
    let uid_str = state
        .redis
        .get_string(&key)
        .await?
        .ok_or_else(|| GatewayError::Unauthorized("二次验证凭证已过期".to_string()))?;
    let uid: i64 = uid_str
        .parse()
        .map_err(|_| GatewayError::Unauthorized("非法用户ID".to_string()))?;

    let user = sqlx::query(
        "SELECT id, username, real_name, phone, email, avatar, gender, status, totp_secret, \
                department_id, last_login_time, create_time, pwd_reset_time, guide_completed_time \
         FROM sys_user WHERE id = ? AND deleted = 0 LIMIT 1",
    )
    .bind(uid)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query sys_user failed: {}", e)))?
    .ok_or_else(|| GatewayError::Unauthorized("用户不存在".to_string()))?;

    let secret: String = user
        .try_get::<Option<String>, _>("totp_secret")
        .ok()
        .flatten()
        .unwrap_or_default();
    let plain_secret = decrypt_totp_secret(&state.config.sm4_key_hex, &secret);
    if !verify_totp_code(&plain_secret, &req.code) {
        return Err(GatewayError::Unauthorized("TOTP动态口令错误".to_string()));
    }
    let _ = state.redis.del(&key).await;
    let username: String = user.try_get("username").unwrap_or_default();
    finish_login(&state, uid, &username, client_ip, started, &user).await
}

async fn finish_login(
    state: &SystemState,
    uid: i64,
    username: &str,
    client_ip: Option<String>,
    started: Instant,
    user: &sqlx::mysql::MySqlRow,
) -> Result<Json<ApiResponse<LoginResponse>>, GatewayError> {
    let _ = sqlx::query(
        "UPDATE sys_user SET last_login_time = NOW(), last_login_ip = ? WHERE id = ?",
    )
    .bind(client_ip.as_deref())
    .bind(uid)
    .execute(&state.db)
    .await;

    let pair = state
        .auth
        .issue_token_pair(&uid.to_string(), username, "1")
        .await?;

    state.log_sender.try_send_operation(UserOperationRecord {
        message_id: new_message_id(),
        module: "用户管理".to_string(),
        operation: "login".to_string(),
        description: Some("用户登录成功".to_string()),
        http_method: Some("POST".to_string()),
        request_uri: Some("/api/admin/user/login".to_string()),
        request_params: None,
        execution_time: started.elapsed().as_millis() as u64,
        status: true,
        error_msg: None,
        operator_id: Some(uid),
        operator_name: Some(username.to_string()),
        ip: client_ip,
        request_id: None,
        is_audit: true,
        risk_level: "LOW".to_string(),
        resource_type: Some("SYS_USER".to_string()),
        resource_id: Some(uid.to_string()),
        before_value: None,
        after_value: None,
        trace_id: None,
        create_time: Utc::now(),
    });

    let real_name: Option<String> = user.try_get("real_name").ok().flatten();
    let phone: Option<String> = user.try_get("phone").ok().flatten();
    let email: Option<String> = user.try_get("email").ok().flatten();
    let avatar: Option<String> = user.try_get("avatar").ok().flatten();
    let gender: Option<i8> = user.try_get("gender").ok().flatten();
    let status: i8 = user.try_get("status").unwrap_or(1);
    let dept_id: Option<i64> = user.try_get("department_id").ok().flatten();
    let last_login_time = user
        .try_get::<Option<NaiveDateTime>, _>("last_login_time")
        .ok()
        .flatten()
        .map(|dt| dt.format("%Y-%m-%d %H:%M:%S").to_string());
    let create_time = user
        .try_get::<Option<NaiveDateTime>, _>("create_time")
        .ok()
        .flatten()
        .map(|dt| dt.format("%Y-%m-%d %H:%M:%S").to_string());
    let pwd_reset_time = user
        .try_get::<Option<NaiveDateTime>, _>("pwd_reset_time")
        .ok()
        .flatten();
    let need_pwd_reset = match pwd_reset_time {
        None => true,
        Some(dt) => (Utc::now().naive_utc() - dt).num_days() > 90,
    };
    let guide_completed = user
        .try_get::<Option<NaiveDateTime>, _>("guide_completed_time")
        .ok()
        .flatten()
        .is_some();

    // 同步权限快照写入 Redis `auth:permissions:{userId}`，并返回给前端与下游服务共用
    let perm_snapshot = state
        .auth
        .sync_user_permissions_to_redis(uid, need_pwd_reset)
        .await?;

    let dept_name: Option<String> = if let Some(did) = dept_id {
        sqlx::query_scalar("SELECT dept_name FROM sys_dept WHERE id = ? AND deleted = 0 LIMIT 1")
            .bind(did)
            .fetch_optional(&state.db)
            .await
            .ok()
            .flatten()
    } else {
        None
    };

    let role_ids_csv = perm_snapshot
        .role_ids
        .iter()
        .map(|id| id.to_string())
        .collect::<Vec<_>>()
        .join(",");

    Ok(Json(ApiResponse::ok(LoginResponse {
        token: pair.access_token.clone(),
        access_token: pair.access_token,
        refresh_token: pair.refresh_token,
        expires_in: pair.expires_in,
        token_type: pair.token_type,
        must_change_pwd: need_pwd_reset,
        need_totp: false,
        totp_required: false,
        pre_auth_token: None,
        challenge_token: None,
        user: serde_json::json!({
            "id": uid.to_string(),
            "username": username,
            "realName": real_name,
            "phone": phone,
            "email": email,
            "avatar": avatar,
            "gender": gender,
            "status": status,
            "roleIds": role_ids_csv,
            "roles": perm_snapshot.roles,
            "departmentId": dept_id.map(|id| id.to_string()),
            "deptName": dept_name,
            "lastLoginTime": last_login_time,
            "createTime": create_time,
            "needPasswordReset": need_pwd_reset,
            "mustChangePwd": need_pwd_reset,
            "guideCompleted": guide_completed,
            "permCodes": perm_snapshot.perm_codes,
            "apiPaths": perm_snapshot.api_paths,
            "menuPaths": perm_snapshot.menu_paths,
        }),
    })))
}

async fn logout(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    if let Some(auth) = headers.get("authorization").and_then(|v| v.to_str().ok()) {
        state.auth.revoke_token(auth).await?;
    }
    if let Ok(caller) = extract_verified_caller(&headers, &state.internal_auth) {
        state.record_operation(&caller, "用户管理", "logout", "退出登录", "POST", "/api/admin/user/logout", Some("SYS_USER"), Some(caller.user_id.clone()), "LOW");
    }
    Ok(Json(ApiResponse::ok(())))
}

async fn guide_status(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<bool>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let uid: i64 = caller
        .user_id
        .parse()
        .map_err(|_| GatewayError::Unauthorized("非法用户ID".to_string()))?;

    let done: Option<NaiveDateTime> = sqlx::query_scalar(
        "SELECT guide_completed_time FROM sys_user WHERE id = ? AND deleted = 0 LIMIT 1",
    )
    .bind(uid)
    .fetch_optional(&state.db)
    .await
    .unwrap_or(None)
    .flatten();

    Ok(Json(ApiResponse::ok(done.is_some())))
}

async fn complete_guide(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let uid: i64 = caller
        .user_id
        .parse()
        .map_err(|_| GatewayError::Unauthorized("非法用户ID".to_string()))?;

    sqlx::query("UPDATE sys_user SET guide_completed_time = NOW(), update_time = NOW() WHERE id = ?")
        .bind(uid)
        .execute(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("complete guide failed: {}", e)))?;

    state.record_operation(&caller, "用户管理", "complete_guide", "完成新人引导", "POST", "/api/admin/user/guide/complete", Some("SYS_USER"), Some(caller.user_id.clone()), "LOW");
    Ok(Json(ApiResponse::ok(())))
}

async fn current_profile(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let uid: i64 = caller
        .user_id
        .parse()
        .map_err(|_| GatewayError::Unauthorized("非法用户ID".to_string()))?;

    let row = sqlx::query(
        "SELECT id, username, real_name, phone, email, avatar, gender, department_id, post, status, totp_enabled \
         FROM sys_user WHERE id = ? AND deleted = 0 LIMIT 1",
    )
    .bind(uid)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query profile failed: {}", e)))?;

    let Some(r) = row else {
        return Err(GatewayError::NotFound("用户不存在".to_string()));
    };

    Ok(Json(ApiResponse::ok(serde_json::json!({
        "id": r.try_get::<i64, _>("id").unwrap_or_default(),
        "username": r.try_get::<String, _>("username").unwrap_or_default(),
        "realName": r.try_get::<Option<String>, _>("real_name").ok().flatten(),
        "phone": r.try_get::<Option<String>, _>("phone").ok().flatten(),
        "email": r.try_get::<Option<String>, _>("email").ok().flatten(),
        "avatar": r.try_get::<Option<String>, _>("avatar").ok().flatten(),
        "gender": r.try_get::<Option<i8>, _>("gender").ok().flatten(),
        "departmentId": r.try_get::<Option<i64>, _>("department_id").ok().flatten(),
        "post": r.try_get::<Option<String>, _>("post").ok().flatten(),
        "status": r.try_get::<i8, _>("status").unwrap_or(1),
        "totpEnabled": r.try_get::<i8, _>("totp_enabled").unwrap_or(0) == 1,
        "roles": caller.roles,
    }))))
}

async fn verify_profile_password(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<VerifyPasswordRequest>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let uid: i64 = caller
        .user_id
        .parse()
        .map_err(|_| GatewayError::Unauthorized("非法用户ID".to_string()))?;

    let hash: Option<String> =
        sqlx::query_scalar("SELECT password FROM sys_user WHERE id = ? AND deleted = 0 LIMIT 1")
            .bind(uid)
            .fetch_optional(&state.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("query password failed: {}", e)))?;

    let valid = match hash {
        Some(h) => verify_password_async(req.password.clone(), h).await,
        None => false,
    };
    if !valid {
        return Err(GatewayError::BadRequest("当前密码错误".to_string()));
    }
    Ok(Json(ApiResponse::ok(())))
}

async fn update_profile(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<ProfileUpdateRequest>,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let uid: i64 = caller
        .user_id
        .parse()
        .map_err(|_| GatewayError::Unauthorized("非法用户ID".to_string()))?;

    sqlx::query(
        "UPDATE sys_user SET \
         real_name = COALESCE(?, real_name), \
         phone = COALESCE(?, phone), \
         email = COALESCE(?, email), \
         avatar = COALESCE(?, avatar), \
         gender = COALESCE(?, gender), \
         update_by = ?, update_time = NOW() \
         WHERE id = ? AND deleted = 0",
    )
    .bind(req.real_name.as_deref())
    .bind(req.phone.as_deref())
    .bind(req.email.as_deref())
    .bind(req.avatar.as_deref())
    .bind(req.gender)
    .bind(uid)
    .bind(uid)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("update profile failed: {}", e)))?;

    state.record_operation(&caller, "个人信息", "update_profile", "修改个人信息", "POST", "/api/admin/user/profile/update", Some("SYS_USER"), Some(caller.user_id.clone()), "MEDIUM");
    current_profile(State(state), headers).await
}

async fn change_password(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<ChangePasswordRequest>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let uid: i64 = caller
        .user_id
        .parse()
        .map_err(|_| GatewayError::Unauthorized("非法用户ID".to_string()))?;

    let current_hash: String =
        sqlx::query_scalar("SELECT password FROM sys_user WHERE id = ? AND deleted = 0")
            .bind(uid)
            .fetch_optional(&state.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("query password failed: {}", e)))?
            .ok_or_else(|| GatewayError::NotFound("用户不存在".to_string()))?;

    if !verify_password_async(req.old_password.clone(), current_hash.clone()).await {
        return Err(GatewayError::BadRequest("原密码不正确".to_string()));
    }

    validate_password_complexity(&req.new_password)?;

    let hist_rows = sqlx::query(
        "SELECT password FROM sys_user_password_history WHERE user_id = ? ORDER BY create_time DESC LIMIT ?",
    )
    .bind(uid)
    .bind(state.config.password_history_limit.max(1))
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query password history failed: {}", e)))?;

    for r in hist_rows {
        let old_h: String = r.try_get("password").unwrap_or_default();
        if verify_password_async(req.new_password.clone(), old_h).await {
            return Err(GatewayError::BadRequest(format!(
                "新密码不能与最近{}次使用过的密码相同",
                state.config.password_history_limit
            )));
        }
    }

    let new_hash = hash_password_async(req.new_password.clone()).await?;

    sqlx::query(
        "UPDATE sys_user SET password = ?, pwd_reset_time = NOW(), update_by = ?, update_time = NOW() WHERE id = ?",
    )
    .bind(&new_hash)
    .bind(uid)
    .bind(uid)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("update password failed: {}", e)))?;

    sqlx::query(
        "INSERT INTO sys_user_password_history (id, user_id, password, create_time) VALUES (?, ?, ?, NOW())",
    )
    .bind(next_snowflake_id())
    .bind(uid)
    .bind(&new_hash)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("insert password history failed: {}", e)))?;

    // 吊销所有刷新令牌、刷新 Moka 缓存与 Redis 权限快照，立即解除 mustChangePwd 强制改密拦截
    state.auth.revoke_user_refresh_tokens(&uid.to_string()).await;
    state.auth.invalidate_user_rbac("1", &uid.to_string()).await;
    let _ = state.auth.sync_user_permissions_to_redis(uid, false).await;

    state.record_operation(
        &caller,
        "用户管理",
        "change_password",
        "修改个人密码",
        "POST",
        "/api/admin/user/password",
        Some("SYS_USER"),
        Some(uid.to_string()),
        "HIGH",
    );
    Ok(Json(ApiResponse::ok(())))
}

fn validate_password_complexity(pwd: &str) -> Result<(), GatewayError> {
    if pwd.chars().count() < 8 {
        return Err(GatewayError::BadRequest("新密码长度不能少于8位".to_string()));
    }
    let has_upper = pwd.chars().any(|c| c.is_ascii_uppercase());
    let has_lower = pwd.chars().any(|c| c.is_ascii_lowercase());
    let has_digit = pwd.chars().any(|c| c.is_ascii_digit());
    let has_special = pwd.chars().any(|c| !c.is_ascii_alphanumeric());
    if !(has_upper && has_lower && has_digit && has_special) {
        return Err(GatewayError::BadRequest(
            "新密码必须包含大小写字母、数字和特殊字符".to_string(),
        ));
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn password_complexity_validation() {
        assert!(validate_password_complexity("Short1!").is_err());
        assert!(validate_password_complexity("alllowercase1!").is_err());
        assert!(validate_password_complexity("ALLUPPERCASE1!").is_err());
        assert!(validate_password_complexity("NoDigitsHere!").is_err());
        assert!(validate_password_complexity("NoSpecialChar123").is_err());
        assert!(validate_password_complexity("StrongP@ss2026").is_ok());
    }
}
