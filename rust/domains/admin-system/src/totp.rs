use crate::SystemState;
use admin_infra::extract_verified_caller;
use axum::extract::State;
use axum::http::HeaderMap;
use axum::routing::post;
use axum::{Json, Router};
use chrono::Utc;
use gateway_kernel::{ApiResponse, GatewayError};
use hmac::{Hmac, Mac};
use rand::RngCore;
use serde::{Deserialize, Serialize};
use sha1::Sha1;
use std::sync::Arc;

const BASE32_ALPHABET: &[u8] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

pub fn routes(state: Arc<SystemState>) -> Router {
    Router::new()
        .route("/api/admin/totp/setup", post(setup_totp))
        .route("/api/admin/totp/enable", post(enable_totp))
        .route("/api/admin/totp/disable", post(disable_totp))
        .route("/api/admin/totp/verify", post(verify_totp_endpoint))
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

async fn setup_totp(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<TotpSetupResponse>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let mut raw = [0u8; 20];
    rand::thread_rng().fill_bytes(&mut raw);
    let secret = base32_encode(&raw);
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
    let secret = req
        .secret
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .ok_or_else(|| GatewayError::BadRequest("缺少TOTP密钥".to_string()))?;

    if !verify_totp_code(secret, &req.code) {
        return Err(GatewayError::BadRequest("TOTP动态口令校验失败".to_string()));
    }

    sqlx::query(
        "UPDATE sys_user SET totp_enabled = 1, totp_secret = $1, update_time = $2 WHERE id = $3",
    )
    .bind(secret)
    .bind(Utc::now())
    .bind(uid)
    .execute(&state.pg)
    .await
    .map_err(|e| GatewayError::Internal(format!("enable totp failed: {}", e)))?;

    Ok(Json(ApiResponse::ok(())))
}

async fn disable_totp(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let uid: i64 = caller
        .user_id
        .parse()
        .map_err(|_| GatewayError::Unauthorized("非法用户ID".to_string()))?;

    sqlx::query(
        "UPDATE sys_user SET totp_enabled = 0, totp_secret = NULL, update_time = $1 WHERE id = $2",
    )
    .bind(Utc::now())
    .bind(uid)
    .execute(&state.pg)
    .await
    .map_err(|e| GatewayError::Internal(format!("disable totp failed: {}", e)))?;

    Ok(Json(ApiResponse::ok(())))
}

async fn verify_totp_endpoint(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<TotpCodeRequest>,
) -> Result<Json<ApiResponse<bool>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let uid: i64 = caller
        .user_id
        .parse()
        .map_err(|_| GatewayError::Unauthorized("非法用户ID".to_string()))?;
    let secret: Option<String> =
        sqlx::query_scalar("SELECT totp_secret FROM sys_user WHERE id = $1 AND deleted = 0")
            .bind(uid)
            .fetch_optional(&state.pg)
            .await
            .map_err(|e| GatewayError::Internal(format!("query totp secret failed: {}", e)))?;

    let valid = secret
        .as_deref()
        .map(|s| verify_totp_code(s, &req.code))
        .unwrap_or(false);
    Ok(Json(ApiResponse::ok(valid)))
}

/// Standard RFC 6238 TOTP verification (±1 30s time step tolerance).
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
