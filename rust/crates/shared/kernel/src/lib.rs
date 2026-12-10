use axum::http::{HeaderMap, StatusCode};
use axum::response::{IntoResponse, Response};
use axum::Json;
use chrono::Utc;
use hmac::{Hmac, Mac};
use once_cell::sync::Lazy;
use regex::Regex;
use serde::{Deserialize, Serialize};
use sha2::Sha256;
use std::net::SocketAddr;
use thiserror::Error;

pub const HEADER_TRACE_ID: &str = "X-Trace-Id";
pub const HEADER_REQUEST_ID: &str = "X-Request-Id";
pub const HEADER_GATEWAY_MARKER: &str = "X-Gateway-Source";
pub const HEADER_IDENTITY_USER_ID: &str = "X-User-Id";
pub const HEADER_IDENTITY_USERNAME: &str = "X-Username";
pub const HEADER_IDENTITY_TENANT_ID: &str = "X-Tenant-Id";
pub const HEADER_IDENTITY_ROLES: &str = "X-User-Roles";
pub const HEADER_IDENTITY_SIGN: &str = "X-Identity-Signature";
pub const HEADER_IDENTITY_TS: &str = "X-Identity-Timestamp";

static TRAVERSAL_RE: Lazy<Regex> = Lazy::new(|| {
    Regex::new(r"(?i)(\.\./|\.\.\\|%2e%2e%2f|%2e%2e/|%2e%2e%5c|\.\.%2f|\.\.%5c)")
        .expect("valid traversal regex")
});

/// Unified API envelope aligned with Java enterprise gateway responses.
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ApiResponse<T: Serialize> {
    pub code: i32,
    pub message: String,
    pub data: Option<T>,
    pub trace_id: Option<String>,
    pub timestamp: i64,
}

impl<T: Serialize> ApiResponse<T> {
    pub fn ok(data: T, trace_id: Option<String>) -> Self {
        Self {
            code: 200,
            message: "success".to_string(),
            data: Some(data),
            trace_id,
            timestamp: Utc::now().timestamp_millis(),
        }
    }

    pub fn fail(code: i32, message: impl Into<String>, trace_id: Option<String>) -> Self {
        Self {
            code,
            message: message.into(),
            data: None,
            trace_id,
            timestamp: Utc::now().timestamp_millis(),
        }
    }
}

/// Unified gateway errors mapped to HTTP status codes and business error codes.
#[derive(Debug, Error)]
pub enum GatewayError {
    #[error("unauthorized: {0}")]
    Unauthorized(String),
    #[error("forbidden: {0}")]
    Forbidden(String),
    #[error("bad request: {0}")]
    BadRequest(String),
    #[error("method not allowed: {0}")]
    MethodNotAllowed(String),
    #[error("too many requests: {0}")]
    TooManyRequests(String),
    #[error("bad gateway: {0}")]
    BadGateway(String),
    #[error("gateway timeout: {0}")]
    GatewayTimeout(String),
    #[error("internal error: {0}")]
    Internal(String),
}

impl GatewayError {
    pub fn status_and_code(&self) -> (StatusCode, i32) {
        match self {
            GatewayError::Unauthorized(_) => (StatusCode::UNAUTHORIZED, 401),
            GatewayError::Forbidden(_) => (StatusCode::FORBIDDEN, 403),
            GatewayError::BadRequest(_) => (StatusCode::BAD_REQUEST, 400),
            GatewayError::MethodNotAllowed(_) => (StatusCode::METHOD_NOT_ALLOWED, 405),
            GatewayError::TooManyRequests(_) => (StatusCode::TOO_MANY_REQUESTS, 429),
            GatewayError::BadGateway(_) => (StatusCode::BAD_GATEWAY, 502),
            GatewayError::GatewayTimeout(_) => (StatusCode::GATEWAY_TIMEOUT, 504),
            GatewayError::Internal(_) => (StatusCode::INTERNAL_SERVER_ERROR, 500),
        }
    }
}

impl IntoResponse for GatewayError {
    fn into_response(self) -> Response {
        let (status, code) = self.status_and_code();
        let body = ApiResponse::<()>::fail(code, self.to_string(), None);
        (status, Json(body)).into_response()
    }
}

/// Equivalent to `ClientIpUtil`: extracts real client IP from proxy headers or socket addr.
pub struct ClientIpUtil;

impl ClientIpUtil {
    pub fn extract(headers: &HeaderMap, remote_addr: Option<SocketAddr>) -> String {
        for header_name in ["x-forwarded-for", "x-real-ip", "cf-connecting-ip", "x-client-ip"] {
            if let Some(val) = headers.get(header_name).and_then(|v| v.to_str().ok()) {
                for candidate in val.split(',') {
                    let ip = candidate.trim();
                    if !ip.is_empty() && !ip.eq_ignore_ascii_case("unknown") {
                        return ip.to_string();
                    }
                }
            }
        }
        remote_addr
            .map(|addr| addr.ip().to_string())
            .unwrap_or_else(|| "0.0.0.0".to_string())
    }
}

/// Equivalent to `PathGuardUtils`: guards request paths against traversal and malformed segments.
pub struct PathGuardUtils;

impl PathGuardUtils {
    pub fn is_safe_path(path: &str) -> bool {
        if path.is_empty() || !path.starts_with('/') {
            return false;
        }
        if path.contains('\0') {
            return false;
        }
        !TRAVERSAL_RE.is_match(path)
    }

    pub fn normalize_path(path: &str) -> Result<String, GatewayError> {
        if !Self::is_safe_path(path) {
            return Err(GatewayError::BadRequest(format!(
                "unsafe or invalid request path: {}",
                path
            )));
        }
        let mut segments: Vec<&str> = Vec::new();
        for seg in path.split('/') {
            match seg {
                "" | "." => {}
                ".." => {
                    return Err(GatewayError::BadRequest(
                        "parent directory traversal is forbidden".to_string(),
                    ));
                }
                other => segments.push(other),
            }
        }
        Ok(format!("/{}", segments.join("/")))
    }
}

/// Equivalent to `GatewayMarkerFilter`: stamps downstream requests with gateway origin metadata.
pub struct GatewayMarker;

impl GatewayMarker {
    pub fn apply(headers: &mut HeaderMap, marker_value: &str, trace_id: &str) {
        if let Ok(val) = marker_value.parse() {
            headers.insert(HEADER_GATEWAY_MARKER, val);
        }
        if let Ok(tid) = trace_id.parse() {
            headers.insert(HEADER_TRACE_ID, tid);
            headers.entry(HEADER_REQUEST_ID).or_insert(tid);
        }
    }
}

/// Equivalent to `IdentitySigner`: signs forwarded identity headers with HMAC-SHA256.
#[derive(Debug, Clone)]
pub struct IdentitySigner {
    secret: Vec<u8>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct IdentityPayload {
    pub user_id: String,
    pub username: String,
    pub tenant_id: String,
    pub roles: Vec<String>,
    pub timestamp: i64,
}

impl IdentitySigner {
    pub fn new(secret: impl Into<String>) -> Self {
        Self {
            secret: secret.into().into_bytes(),
        }
    }

    pub fn sign(&self, payload: &IdentityPayload) -> Result<String, GatewayError> {
        let canonical = format!(
            "{}|{}|{}|{}|{}",
            payload.user_id,
            payload.username,
            payload.tenant_id,
            payload.roles.join(","),
            payload.timestamp
        );
        let mut mac = Hmac::<Sha256>::new_from_slice(&self.secret)
            .map_err(|e| GatewayError::Internal(format!("hmac init failed: {}", e)))?;
        mac.update(canonical.as_bytes());
        let result = mac.finalize().into_bytes();
        Ok(result.iter().map(|b| format!("{:02x}", b)).collect())
    }

    pub fn verify(&self, payload: &IdentityPayload, signature: &str) -> bool {
        let Ok(expected) = self.sign(payload) else {
            return false;
        };
        constant_time_eq(expected.as_bytes(), signature.as_bytes())
    }
}

fn constant_time_eq(a: &[u8], b: &[u8]) -> bool {
    if a.len() != b.len() {
        return false;
    }
    let mut diff = 0u8;
    for (x, y) in a.iter().zip(b.iter()) {
        diff |= x ^ y;
    }
    diff == 0
}
