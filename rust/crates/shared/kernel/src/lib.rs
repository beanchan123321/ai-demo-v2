use axum::http::{HeaderMap, StatusCode};
use axum::response::{IntoResponse, Response};
use axum::Json;
use chrono::Utc;
use once_cell::sync::Lazy;
use regex::Regex;
use serde::{Deserialize, Serialize};
use std::net::SocketAddr;
use thiserror::Error;

pub const HEADER_TRACE_ID: &str = "X-Trace-Id";
pub const HEADER_REQUEST_ID: &str = "X-Request-Id";
pub const HEADER_GATEWAY_MARKER: &str = "X-Gateway-Source";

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

/// Extracts real client IP from proxy headers or socket addr.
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

/// Guards request paths against traversal and malformed segments.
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

/// Stamps downstream requests with gateway origin and trace metadata.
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
