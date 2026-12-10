use crate::totp::verify_totp_code;
use crate::SystemState;
use admin_infra::extract_verified_caller;
use admin_log::{new_message_id, UserOperationRecord};
use axum::extract::State;
use axum::http::HeaderMap;
use axum::routing::{get, post, put};
use axum::{Json, Router};
use base64::{engine::general_purpose::STANDARD as BASE64_STD, Engine as _};
use chrono::{DateTime, Duration as ChronoDuration, Utc};
use gateway_kernel::{ApiResponse, GatewayError};
use rand::Rng;
use serde::{Deserialize, Serialize};
use sqlx::Row;
use std::sync::Arc;
use std::time::Instant;
use uuid::Uuid;

pub fn routes(state: Arc<SystemState>) -> Router {
    Router::new()
        .route("/api/admin/user/captcha", get(get_captcha))
        .route("/api/admin/user/login", post(login))
        .route("/api/admin/user/logout", post(logout))
        .route("/api/admin/user/info", get(get_current_user_info))
        .route("/api/admin/user/profile", get(get_current_user_info))
        .route("/api/admin/user/password", put(change_password))
        .with_state(state)
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct CaptchaResponse {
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

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct LoginResponse {
    pub access_token: String,
    pub refresh_token: String,
    pub expires_in: u64,
    pub token_type: String,
    pub user: serde_json::Value,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ChangePasswordRequest {
    pub old_password: String,
    pub new_password: String,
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

    // Verify captcha if provided
    if let (Some(ck), Some(cc)) = (req.captcha_key.as_deref(), req.captcha_code.as_deref()) {
        let redis_key = format!("captcha:{}", ck);
        let expected = state.redis.get_string(&redis_key).await?;
        let _ = state.redis.del(&redis_key).await;
        match expected {
            Some(exp) if exp.eq_ignore_ascii_case(cc.trim()) => {}
            _ => {
                return Err(GatewayError::BadRequest("验证码错误或已过期".to_string()));
            }
        }
    }

    let row = sqlx::query(
        "SELECT id, username, nickname, password, email, phone, dept_id, tenant_id, status, \
                totp_enabled, totp_secret, login_fail_count, lock_until \
         FROM sys_user WHERE username = $1 AND deleted = 0 LIMIT 1",
    )
    .bind(req.username.trim())
    .fetch_optional(&state.pg)
    .await
    .map_err(|e| GatewayError::Internal(format!("query user failed: {}", e)))?;

    let Some(user) = row else {
        return Err(GatewayError::Unauthorized("用户名或密码错误".to_string()));
    };

    let user_id: i64 = user.try_get("id").unwrap_or_default();
    let username: String = user.try_get("username").unwrap_or_default();
    let nickname: Option<String> = user.try_get("nickname").ok();
    let password_hash: String = user.try_get("password").unwrap_or_default();
    let status: i32 = user
        .try_get::<i16, _>("status")
        .map(i32::from)
        .or_else(|_| user.try_get::<i32, _>("status"))
        .unwrap_or(1);
    let tenant_id: String = user
        .try_get::<i64, _>("tenant_id")
        .map(|v| v.to_string())
        .or_else(|_| user.try_get::<String, _>("tenant_id"))
        .unwrap_or_else(|_| "1".to_string());
    let fail_count: i32 = user.try_get::<i32, _>("login_fail_count").unwrap_or(0);
    let lock_until: Option<DateTime<Utc>> = user.try_get("lock_until").ok();

    if status != 1 {
        return Err(GatewayError::Forbidden("账号已被禁用".to_string()));
    }
    if let Some(until) = lock_until {
        if until > Utc::now() {
            return Err(GatewayError::Forbidden("账号因多次密码错误已临时锁定".to_string()));
        }
    }

    let pwd_ok = bcrypt::verify(&req.password, &password_hash).unwrap_or(false);
    if !pwd_ok {
        let next_fails = fail_count + 1;
        let next_lock = if next_fails >= state.config.max_login_failures {
            Some(Utc::now() + ChronoDuration::minutes(state.config.lock_minutes))
        } else {
            None
        };
        let _ = sqlx::query(
            "UPDATE sys_user SET login_fail_count = $1, lock_until = $2 WHERE id = $3",
        )
        .bind(next_fails)
        .bind(next_lock)
        .bind(user_id)
        .execute(&state.pg)
        .await;

        state.log_sender.try_send_operation(UserOperationRecord {
            message_id: new_message_id(),
            user_id: Some(user_id.to_string()),
            username: Some(username),
            module: "auth".to_string(),
            operation: "LOGIN".to_string(),
            method: Some("POST".to_string()),
            request_uri: Some("/api/admin/user/login".to_string()),
            request_params: None,
            ip: client_ip,
            execution_time: started.elapsed().as_millis() as u64,
            success: false,
            error_message: Some("密码错误".to_string()),
            create_time: Utc::now(),
        });
        return Err(GatewayError::Unauthorized("用户名或密码错误".to_string()));
    }

    let totp_enabled: bool = user
        .try_get::<i16, _>("totp_enabled")
        .map(|v| v == 1)
        .or_else(|_| user.try_get::<bool, _>("totp_enabled"))
        .unwrap_or(false);
    if totp_enabled {
        let secret: String = user.try_get("totp_secret").unwrap_or_default();
        let code = req
            .totp_code
            .as_deref()
            .ok_or_else(|| GatewayError::Unauthorized("请输入TOTP动态口令".to_string()))?;
        if !verify_totp_code(&secret, code) {
            return Err(GatewayError::Unauthorized("TOTP动态口令错误".to_string()));
        }
    }

    // Reset failure counter & record last login
    let _ = sqlx::query(
        "UPDATE sys_user SET login_fail_count = 0, lock_until = NULL, last_login_time = $1, last_login_ip = $2 WHERE id = $3",
    )
    .bind(Utc::now())
    .bind(client_ip.as_deref())
    .bind(user_id)
    .execute(&state.pg)
    .await;

    // Zero-serialization in-process call to admin-auth
    let user_id_str = user_id.to_string();
    let pair = state
        .auth
        .issue_token_pair(&user_id_str, &username, &tenant_id)
        .await?;

    state.log_sender.try_send_operation(UserOperationRecord {
        message_id: new_message_id(),
        user_id: Some(user_id_str.clone()),
        username: Some(username.clone()),
        module: "auth".to_string(),
        operation: "LOGIN".to_string(),
        method: Some("POST".to_string()),
        request_uri: Some("/api/admin/user/login".to_string()),
        request_params: None,
        ip: client_ip,
        execution_time: started.elapsed().as_millis() as u64,
        success: true,
        error_message: None,
        create_time: Utc::now(),
    });

    Ok(Json(ApiResponse::ok(LoginResponse {
        access_token: pair.access_token,
        refresh_token: pair.refresh_token,
        expires_in: pair.expires_in,
        token_type: pair.token_type,
        user: serde_json::json!({
            "id": user_id,
            "username": username,
            "nickname": nickname,
            "tenantId": tenant_id,
        }),
    })))
}

async fn logout(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    if let Some(raw_auth) = headers.get("authorization").and_then(|v| v.to_str().ok()) {
        state.auth.revoke_token(raw_auth).await?;
    }
    Ok(Json(ApiResponse::ok(())))
}

async fn get_current_user_info(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let uid: i64 = caller
        .user_id
        .parse()
        .map_err(|_| GatewayError::Unauthorized("非法用户ID".to_string()))?;

    let row = sqlx::query(
        "SELECT id, username, nickname, email, phone, avatar, dept_id, status \
         FROM sys_user WHERE id = $1 AND deleted = 0 LIMIT 1",
    )
    .bind(uid)
    .fetch_optional(&state.pg)
    .await
    .map_err(|e| GatewayError::Internal(format!("query profile failed: {}", e)))?;

    let Some(u) = row else {
        return Err(GatewayError::NotFound("用户不存在".to_string()));
    };

    let perms = sqlx::query_scalar::<_, String>(
        "SELECT DISTINCT p.perm_code FROM sys_permission p \
         INNER JOIN sys_role_permission rp ON rp.permission_id = p.id \
         INNER JOIN sys_user_role ur ON ur.role_id = rp.role_id \
         WHERE ur.user_id = $1 AND p.deleted = 0 AND p.status = 1",
    )
    .bind(uid)
    .fetch_all(&state.pg)
    .await
    .unwrap_or_default();

    Ok(Json(ApiResponse::ok(serde_json::json!({
        "id": u.try_get::<i64, _>("id").unwrap_or_default(),
        "username": u.try_get::<String, _>("username").unwrap_or_default(),
        "nickname": u.try_get::<Option<String>, _>("nickname").ok().flatten(),
        "email": u.try_get::<Option<String>, _>("email").ok().flatten(),
        "phone": u.try_get::<Option<String>, _>("phone").ok().flatten(),
        "avatar": u.try_get::<Option<String>, _>("avatar").ok().flatten(),
        "deptId": u.try_get::<Option<i64>, _>("dept_id").ok().flatten(),
        "tenantId": caller.tenant_id,
        "roles": caller.roles,
        "permissions": perms,
    }))))
}

async fn change_password(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<ChangePasswordRequest>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    if req.new_password.len() < 8 {
        return Err(GatewayError::BadRequest("新密码长度不能少于8位".to_string()));
    }
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let uid: i64 = caller
        .user_id
        .parse()
        .map_err(|_| GatewayError::Unauthorized("非法用户ID".to_string()))?;

    let current_hash: Option<String> =
        sqlx::query_scalar("SELECT password FROM sys_user WHERE id = $1 AND deleted = 0")
            .bind(uid)
            .fetch_optional(&state.pg)
            .await
            .map_err(|e| GatewayError::Internal(format!("query password failed: {}", e)))?;

    let Some(hash) = current_hash else {
        return Err(GatewayError::NotFound("用户不存在".to_string()));
    };
    if !bcrypt::verify(&req.old_password, &hash).unwrap_or(false) {
        return Err(GatewayError::BadRequest("原密码不正确".to_string()));
    }

    let history_hashes = sqlx::query_scalar::<_, String>(
        "SELECT password_hash FROM sys_user_password_history \
         WHERE user_id = $1 ORDER BY create_time DESC LIMIT $2",
    )
    .bind(uid)
    .bind(state.config.password_history_limit)
    .fetch_all(&state.pg)
    .await
    .unwrap_or_default();

    for old_h in history_hashes {
        if bcrypt::verify(&req.new_password, &old_h).unwrap_or(false) {
            return Err(GatewayError::BadRequest("新密码不能与最近使用过的历史密码相同".to_string()));
        }
    }

    let new_hash = bcrypt::hash(&req.new_password, 10)
        .map_err(|e| GatewayError::Internal(format!("hash password failed: {}", e)))?;

    sqlx::query("UPDATE sys_user SET password = $1, update_time = $2 WHERE id = $3")
        .bind(&new_hash)
        .bind(Utc::now())
        .bind(uid)
        .execute(&state.pg)
        .await
        .map_err(|e| GatewayError::Internal(format!("update password failed: {}", e)))?;

    let _ = sqlx::query(
        "INSERT INTO sys_user_password_history (user_id, password_hash, create_time) VALUES ($1, $2, $3)",
    )
    .bind(uid)
    .bind(&new_hash)
    .bind(Utc::now())
    .execute(&state.pg)
    .await;

    if let Some(raw_auth) = headers.get("authorization").and_then(|v| v.to_str().ok()) {
        let _ = state.auth.revoke_token(raw_auth).await;
    }

    Ok(Json(ApiResponse::ok(())))
}
