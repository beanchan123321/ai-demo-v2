//! TOTP 双因素认证模块（对齐 Java `TotpController`：`/api/admin/user/totp/*`）
//!
//! - 实现 RFC 6238（HMAC-SHA1，30s 时间步长，±1 步容差）；
//! - 落库 `sys_user.totp_secret` 时采用 SM4-CBC + HMAC-SM3 加密，读取时自动解密（并兼容历史未加密 Base32 密钥）。

use crate::SystemState;
use admin_infra::extract_verified_caller;
use axum::extract::State;
use axum::http::HeaderMap;
use axum::routing::{get, post};
use axum::{Json, Router};
use chrono::Utc;
use gateway_kernel::{ApiResponse, GatewayError};
use gateway_security::Sm4Codec;
use hmac::{Hmac, Mac};
use rand::RngCore;
use serde::{Deserialize, Serialize};
use sha1::Sha1;
use std::sync::Arc;

const BASE32_ALPHABET: &[u8] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

/// 注册 `/api/admin/user/totp/*` 路由。
pub fn routes(state: Arc<SystemState>) -> Router {
    Router::new()
        .route("/api/admin/user/totp/status", get(totp_status))
        .route("/api/admin/user/totp/bind", post(bind_totp))
        .route("/api/admin/user/totp/enable", post(enable_totp))
        .route("/api/admin/user/totp/disable", post(disable_totp))
        .with_state(state)
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct TotpSetupResponse {
    pub secret: String,
    pub otpauth_uri: String,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TotpCodeRequest {
    pub code: String,
    #[serde(default)]
    pub secret: Option<String>,
}

/// 使用 SM4-CBC + HMAC-SM3 加密 TOTP Base32 密钥后存储至数据库。
pub fn encrypt_totp_secret(sm4_key_hex: &str, plain_b32: &str) -> Result<String, GatewayError> {
    let codec = Sm4Codec::from_hex(sm4_key_hex, true)?;
    codec.encrypt_to_base64(plain_b32.as_bytes())
}

/// 解密数据库中的 `totp_secret`；若为历史明文 Base32 密钥则平滑兼容返回原文。
pub fn decrypt_totp_secret(sm4_key_hex: &str, stored: &str) -> String {
    let trimmed = stored.trim();
    if trimmed.is_empty() {
        return String::new();
    }
    if let Ok(codec) = Sm4Codec::from_hex(sm4_key_hex, false) {
        if let Ok(bytes) = codec.decrypt_payload(trimmed.as_bytes(), true) {
            if let Ok(plain) = String::from_utf8(bytes) {
                if !plain.trim().is_empty() {
                    return plain.trim().to_string();
                }
            }
        }
    }
    trimmed.to_string()
}

async fn totp_status(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let uid: i64 = caller
        .user_id
        .parse()
        .map_err(|_| GatewayError::Unauthorized("非法用户ID".to_string()))?;

    let enabled: Option<i8> = sqlx::query_scalar(
        "SELECT totp_enabled FROM sys_user WHERE id = ? AND deleted = 0 LIMIT 1",
    )
    .bind(uid)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query totp status failed: {}", e)))?;

    Ok(Json(ApiResponse::ok(serde_json::json!({
        "enabled": enabled.unwrap_or(0) == 1
    }))))
}

async fn bind_totp(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<TotpSetupResponse>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let mut raw = [0u8; 20];
    rand::thread_rng().fill_bytes(&mut raw);
    let secret = base32_encode(&raw);
    state
        .redis
        .set_ex(&format!("totp:bind:{}", caller.user_id), &secret, 600)
        .await?;
    let otpauth_uri = format!(
        "otpauth://totp/{}:{}?secret={}&issuer={}",
        state.config.totp_issuer, caller.username, secret, state.config.totp_issuer
    );
    Ok(Json(ApiResponse::ok(TotpSetupResponse {
        secret,
        otpauth_uri,
    })))
}

async fn enable_totp(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<TotpCodeRequest>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let uid: i64 = caller
        .user_id
        .parse()
        .map_err(|_| GatewayError::Unauthorized("非法用户ID".to_string()))?;

    let pending = if let Some(s) = req.secret.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
        s.to_string()
    } else {
        state
            .redis
            .get_string(&format!("totp:bind:{}", caller.user_id))
            .await?
            .ok_or_else(|| GatewayError::BadRequest("请先绑定生成TOTP密钥".to_string()))?
    };

    if !verify_totp_code(&pending, &req.code) {
        return Err(GatewayError::BadRequest("TOTP动态口令校验失败".to_string()));
    }

    let encrypted_secret = encrypt_totp_secret(&state.config.sm4_key_hex, &pending)?;
    sqlx::query(
        "UPDATE sys_user SET totp_enabled = 1, totp_secret = ?, update_time = NOW() WHERE id = ?",
    )
    .bind(&encrypted_secret)
    .bind(uid)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("enable totp failed: {}", e)))?;

    let _ = state.redis.del(&format!("totp:bind:{}", caller.user_id)).await;
    state.record_operation(
        &caller,
        "安全设置",
        "totp_enable",
        "启用TOTP双因素认证",
        "POST",
        "/api/admin/user/totp/enable",
        Some("SYS_USER"),
        Some(uid.to_string()),
        "HIGH",
    );
    Ok(Json(ApiResponse::ok(())))
}

async fn disable_totp(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    body: Option<Json<TotpCodeRequest>>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let uid: i64 = caller
        .user_id
        .parse()
        .map_err(|_| GatewayError::Unauthorized("非法用户ID".to_string()))?;

    if let Some(Json(req)) = body {
        let stored: Option<String> =
            sqlx::query_scalar("SELECT totp_secret FROM sys_user WHERE id = ? AND deleted = 0")
                .bind(uid)
                .fetch_optional(&state.db)
                .await
                .map_err(|e| GatewayError::Internal(format!("query totp secret failed: {}", e)))?;
        if let Some(raw) = stored.as_deref().filter(|s| !s.is_empty()) {
            let plain = decrypt_totp_secret(&state.config.sm4_key_hex, raw);
            if !verify_totp_code(&plain, &req.code) {
                return Err(GatewayError::BadRequest("TOTP动态口令校验失败".to_string()));
            }
        }
    }

    sqlx::query(
        "UPDATE sys_user SET totp_enabled = 0, totp_secret = NULL, update_time = NOW() WHERE id = ?",
    )
    .bind(uid)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("disable totp failed: {}", e)))?;

    state.record_operation(
        &caller,
        "安全设置",
        "totp_disable",
        "关闭TOTP双因素认证",
        "POST",
        "/api/admin/user/totp/disable",
        Some("SYS_USER"),
        Some(uid.to_string()),
        "HIGH",
    );
    Ok(Json(ApiResponse::ok(())))
}

/// 标准 RFC 6238 TOTP 校验（支持 ±1 个 30 秒时间窗口容差）。
pub fn verify_totp_code(secret_b32: &str, code: &str) -> bool {
    let trimmed = code.trim();
    if trimmed.len() != 6 || !trimmed.bytes().all(|b| b.is_ascii_digit()) {
        return false;
    }
    let Some(key) = base32_decode(secret_b32) else {
        return false;
    };
    let step = (Utc::now().timestamp() / 30) as u64;
    for offset in [-1i64, 0, 1] {
        let ctr = (step as i64 + offset).max(0) as u64;
        if let Some(expected) = hotp(&key, ctr) {
            if expected == trimmed {
                return true;
            }
        }
    }
    false
}

fn hotp(key: &[u8], counter: u64) -> Option<String> {
    let mut mac = Hmac::<Sha1>::new_from_slice(key).ok()?;
    mac.update(&counter.to_be_bytes());
    let hash = mac.finalize().into_bytes();
    let offset = (hash[19] & 0x0f) as usize;
    let binary = ((u32::from(hash[offset]) & 0x7f) << 24)
        | (u32::from(hash[offset + 1]) << 16)
        | (u32::from(hash[offset + 2]) << 8)
        | u32::from(hash[offset + 3]);
    let otp = binary % 1_000_000;
    Some(format!("{:06}", otp))
}

fn base32_encode(data: &[u8]) -> String {
    let mut out = String::new();
    let mut buf: u32 = 0;
    let mut bits: u8 = 0;
    for &b in data {
        buf = (buf << 8) | u32::from(b);
        bits += 8;
        while bits >= 5 {
            bits -= 5;
            let idx = ((buf >> bits) & 0x1f) as usize;
            out.push(BASE32_ALPHABET[idx] as char);
        }
    }
    if bits > 0 {
        let idx = ((buf << (5 - bits)) & 0x1f) as usize;
        out.push(BASE32_ALPHABET[idx] as char);
    }
    out
}

fn base32_decode(input: &str) -> Option<Vec<u8>> {
    let mut out = Vec::new();
    let mut buf: u32 = 0;
    let mut bits: u8 = 0;
    for ch in input.trim().bytes() {
        if ch == b'=' || ch == b' ' {
            continue;
        }
        let upper = ch.to_ascii_uppercase();
        let val = BASE32_ALPHABET.iter().position(|&c| c == upper)? as u32;
        buf = (buf << 5) | val;
        bits += 5;
        if bits >= 8 {
            bits -= 8;
            out.push(((buf >> bits) & 0xff) as u8);
        }
    }
    Some(out)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn base32_and_totp_verification_roundtrip() {
        let raw = b"12345678901234567890";
        let b32 = base32_encode(raw);
        assert_eq!(base32_decode(&b32).unwrap(), raw);

        let step = (Utc::now().timestamp() / 30) as u64;
        let code = hotp(raw, step).unwrap();
        assert!(verify_totp_code(&b32, &code));
        assert!(!verify_totp_code(&b32, "000000") || code == "000000");
    }

    #[test]
    fn sm4_totp_secret_encrypt_decrypt_roundtrip_and_legacy_fallback() {
        let key = "0123456789abcdeffedcba9876543210";
        let secret = "JBSWY3DPEHPK3PXP";
        let cipher = encrypt_totp_secret(key, secret).expect("encrypt");
        assert_ne!(cipher, secret);
        assert_eq!(decrypt_totp_secret(key, &cipher), secret);
        // 兼容历史明文存储
        assert_eq!(decrypt_totp_secret(key, secret), secret);
    }
}
