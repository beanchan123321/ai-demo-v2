pub mod query_utils;
pub use query_utils::{sql_like_contains, sql_like_escape, PageBounds};

use axum::http::header::{ALLOW, CONTENT_TYPE};
use axum::http::{HeaderMap, HeaderName, HeaderValue, StatusCode};
use axum::response::{IntoResponse, Response};
use chrono::Utc;
use hmac::{Hmac, Mac};
use serde::{Deserialize, Serialize};
use sha2::Sha256;
use std::net::{IpAddr, Ipv4Addr, Ipv6Addr, SocketAddr};
use thiserror::Error;

pub const HEADER_TRACE_ID: &str = "X-Trace-Id";
pub const HEADER_REQUEST_ID: &str = "X-Request-Id";
pub const HEADER_REAL_IP: &str = "X-Real-IP";
pub const HEADER_GATEWAY_VERIFIED: &str = "X-Gateway-Verified";
pub const HEADER_INTERNAL_TOKEN: &str = "X-Internal-Token";
pub const HEADER_ENCRYPT_TYPE: &str = "X-Encrypt-Type";

pub const HEADER_OPERATOR_ID: &str = "X-Operator-Id";
pub const HEADER_USER_ID: &str = "X-User-Id";
pub const HEADER_USER_SIG: &str = "X-User-Sig";
pub const HEADER_USER_TS: &str = "X-User-Ts";
pub const HEADER_OPERATOR_NAME: &str = "X-Operator-Name";
pub const HEADER_USERNAME: &str = "X-Username";
pub const HEADER_TENANT_ID: &str = "X-Tenant-Id";
pub const HEADER_TENANT_SIG: &str = "X-Tenant-Sig";
pub const HEADER_ACL_ROLES: &str = "X-Acl-Roles";

/// All 9 spoofable identity headers unconditionally stripped at gateway ingress.
pub const SPOOFABLE_IDENTITY_HEADERS: [&str; 9] = [
    "x-operator-id",
    "x-user-id",
    "x-user-sig",
    "x-user-ts",
    "x-operator-name",
    "x-username",
    "x-tenant-id",
    "x-tenant-sig",
    "x-acl-roles",
];

/// Gateway-internal marker headers stripped from external clients before re-injection.
pub const SPOOFABLE_GATEWAY_HEADERS: [&str; 3] = [
    "x-gateway-verified",
    "x-internal-token",
    "x-gateway-source",
];

/// Sensitive query parameter keys redacted in audit logs.
const SENSITIVE_QUERY_KEYS: [&str; 8] = [
    "token",
    "access_token",
    "password",
    "passwd",
    "pwd",
    "passcode",
    "secret",
    "authorization",
];

/// Unified API envelope aligned with Java `admin-gateway` responses.
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ApiResponse<T: Serialize> {
    pub code: i32,
    pub message: String,
    pub data: Option<T>,
    pub timestamp: String,
}

impl<T: Serialize> ApiResponse<T> {
    pub fn ok(data: T) -> Self {
        Self {
            code: 200,
            message: "success".to_string(),
            data: Some(data),
            timestamp: Utc::now().to_rfc3339(),
        }
    }

    pub fn fail(code: i32, message: impl Into<String>) -> Self {
        Self {
            code,
            message: message.into(),
            data: None,
            timestamp: Utc::now().to_rfc3339(),
        }
    }
}

/// Unified gateway errors mapped to HTTP status codes without leaking internal details.
#[derive(Debug, Error)]
pub enum GatewayError {
    #[error("{0}")]
    Unauthorized(String),
    #[error("{0}")]
    Forbidden(String),
    #[error("{0}")]
    BadRequest(String),
    #[error("{0}")]
    NotFound(String),
    #[error("{0}")]
    Conflict(String),
    #[error("{message}")]
    MethodNotAllowed { message: String, allow: String },
    #[error("{0}")]
    PayloadTooLarge(String),
    #[error("{0}")]
    TooManyRequests(String),
    #[error("{0}")]
    BadGateway(String),
    #[error("{0}")]
    ServiceUnavailable(String),
    #[error("{0}")]
    GatewayTimeout(String),
    #[error("{0}")]
    Internal(String),
}

impl GatewayError {
    pub fn status_and_code(&self) -> (StatusCode, i32) {
        match self {
            GatewayError::Unauthorized(_) => (StatusCode::UNAUTHORIZED, 401),
            GatewayError::Forbidden(_) => (StatusCode::FORBIDDEN, 403),
            GatewayError::BadRequest(_) => (StatusCode::BAD_REQUEST, 400),
            GatewayError::NotFound(_) => (StatusCode::NOT_FOUND, 404),
            GatewayError::Conflict(_) => (StatusCode::CONFLICT, 409),
            GatewayError::MethodNotAllowed { .. } => (StatusCode::METHOD_NOT_ALLOWED, 405),
            GatewayError::PayloadTooLarge(_) => (StatusCode::PAYLOAD_TOO_LARGE, 413),
            GatewayError::TooManyRequests(_) => (StatusCode::TOO_MANY_REQUESTS, 429),
            GatewayError::BadGateway(_) => (StatusCode::BAD_GATEWAY, 502),
            GatewayError::ServiceUnavailable(_) => (StatusCode::SERVICE_UNAVAILABLE, 503),
            GatewayError::GatewayTimeout(_) => (StatusCode::GATEWAY_TIMEOUT, 504),
            GatewayError::Internal(_) => (StatusCode::INTERNAL_SERVER_ERROR, 500),
        }
    }

    /// Public-safe message for `GatewayExceptionHandler` (never exposes internal service names or stacks).
    pub fn public_message(&self) -> String {
        match self {
            GatewayError::Unauthorized(m)
            | GatewayError::Forbidden(m)
            | GatewayError::BadRequest(m)
            | GatewayError::NotFound(m)
            | GatewayError::Conflict(m)
            | GatewayError::BadGateway(m)
            | GatewayError::PayloadTooLarge(m)
            | GatewayError::TooManyRequests(m) => m.clone(),
            GatewayError::MethodNotAllowed { message, .. } => message.clone(),
            GatewayError::ServiceUnavailable(_) => "服务暂不可用，请稍后重试".to_string(),
            GatewayError::GatewayTimeout(_) => "上游服务响应超时".to_string(),
            GatewayError::Internal(_) => "网关内部错误".to_string(),
        }
    }
}

impl IntoResponse for GatewayError {
    fn into_response(self) -> Response {
        let (status, code) = self.status_and_code();
        if status.is_server_error() {
            tracing::error!(status = %status.as_u16(), error = %self, "gateway server error");
        }
        let allow_header = match &self {
            GatewayError::MethodNotAllowed { allow, .. } => Some(allow.clone()),
            _ => None,
        };
        let body = ApiResponse::<()>::fail(code, self.public_message());
        let json_bytes = serde_json::to_vec(&body).unwrap_or_else(|_| {
            r#"{"code":500,"message":"网关内部错误","data":null,"timestamp":""}"#.as_bytes().to_vec()
        });

        let mut builder = Response::builder()
            .status(status)
            .header(CONTENT_TYPE, "application/json;charset=UTF-8")
            .header(
                HeaderName::from_static("x-content-type-options"),
                HeaderValue::from_static("nosniff"),
            );
        if let Some(allow) = allow_header {
            if let Ok(hv) = HeaderValue::from_str(&allow) {
                builder = builder.header(ALLOW, hv);
            }
        }
        builder
            .body(axum::body::Body::from(json_bytes))
            .unwrap_or_else(|_| StatusCode::INTERNAL_SERVER_ERROR.into_response())
    }
}

/// IPv4/IPv6 exact address or CIDR matcher equivalent to `IpCidr`.
#[derive(Debug, Clone)]
pub enum IpCidr {
    V4 { network: u32, mask: u32 },
    V6 { network: u128, mask: u128 },
}

impl IpCidr {
    pub fn parse(spec: &str) -> Option<Self> {
        let trimmed = spec.trim();
        if trimmed.is_empty() {
            return None;
        }
        if let Some((ip_part, prefix_part)) = trimmed.split_once('/') {
            let ip: IpAddr = ip_part.trim().parse().ok()?;
            let prefix: u32 = prefix_part.trim().parse().ok()?;
            match ip {
                IpAddr::V4(v4) => {
                    if prefix > 32 {
                        return None;
                    }
                    let mask = if prefix == 0 {
                        0u32
                    } else {
                        !0u32 << (32 - prefix)
                    };
                    let net = u32::from(v4) & mask;
                    Some(IpCidr::V4 { network: net, mask })
                }
                IpAddr::V6(v6) => {
                    if prefix > 128 {
                        return None;
                    }
                    let mask = if prefix == 0 {
                        0u128
                    } else {
                        !0u128 << (128 - prefix)
                    };
                    let net = u128::from(v6) & mask;
                    Some(IpCidr::V6 { network: net, mask })
                }
            }
        } else {
            let ip: IpAddr = trimmed.parse().ok()?;
            match ip {
                IpAddr::V4(v4) => Some(IpCidr::V4 {
                    network: u32::from(v4),
                    mask: !0u32,
                }),
                IpAddr::V6(v6) => Some(IpCidr::V6 {
                    network: u128::from(v6),
                    mask: !0u128,
                }),
            }
        }
    }

    pub fn matches(&self, ip: IpAddr) -> bool {
        match (self, normalize_ip(ip)) {
            (IpCidr::V4 { network, mask }, IpAddr::V4(v4)) => (u32::from(v4) & *mask) == *network,
            (IpCidr::V6 { network, mask }, IpAddr::V6(v6)) => (u128::from(v6) & *mask) == *network,
            _ => false,
        }
    }
}

fn normalize_ip(ip: IpAddr) -> IpAddr {
    match ip {
        IpAddr::V6(v6) => {
            if let Some(v4) = v6.to_ipv4_mapped() {
                IpAddr::V4(v4)
            } else {
                IpAddr::V6(v6)
            }
        }
        other => other,
    }
}

fn is_trusted_proxy(ip: IpAddr, trusted_proxies: &[IpCidr]) -> bool {
    trusted_proxies.iter().any(|cidr| cidr.matches(ip))
}

/// Equivalent to `ClientIpUtil` + `IpCidr`: trusted-proxy gated client IP extraction.
pub struct ClientIpUtil;

impl ClientIpUtil {
    /// Extracts real client IP:
    /// - If TCP peer `remote_addr` is NOT in `trusted_proxies`, always returns `remote_addr`.
    /// - If `remote_addr` IS a trusted proxy, performs right-to-left trusted-walk across
    ///   `X-Forwarded-For`, `Proxy-Client-IP`, `WL-Proxy-Client-IP`, falling back to `X-Real-IP`.
    pub fn extract(
        headers: &HeaderMap,
        remote_addr: Option<SocketAddr>,
        trusted_proxies: &[IpCidr],
    ) -> String {
        let peer_ip = remote_addr.map(|a| normalize_ip(a.ip()));
        let peer_is_trusted = peer_ip
            .map(|ip| is_trusted_proxy(ip, trusted_proxies))
            .unwrap_or(false);

        if !peer_is_trusted {
            return peer_ip
                .map(|ip| ip.to_string())
                .unwrap_or_else(|| "0.0.0.0".to_string());
        }

        for header_name in ["x-forwarded-for", "proxy-client-ip", "wl-proxy-client-ip"] {
            if let Some(val) = headers.get(header_name).and_then(|v| v.to_str().ok()) {
                let candidates: Vec<&str> = val
                    .split(',')
                    .map(|s| s.trim())
                    .filter(|s| !s.is_empty() && !s.eq_ignore_ascii_case("unknown"))
                    .collect();

                if !candidates.is_empty() {
                    // Right-to-left trusted-walk: skip trusted proxies from the right
                    for &candidate in candidates.iter().rev() {
                        if let Ok(parsed) = parse_ip_candidate(candidate) {
                            if !is_trusted_proxy(parsed, trusted_proxies) {
                                return parsed.to_string();
                            }
                        } else {
                            return candidate.to_string();
                        }
                    }
                    // If all hops are trusted proxies, return the leftmost valid hop
                    if let Some(&first) = candidates.first() {
                        return parse_ip_candidate(first)
                            .map(|ip| ip.to_string())
                            .unwrap_or_else(|_| first.to_string());
                    }
                }
            }
        }

        if let Some(val) = headers.get("x-real-ip").and_then(|v| v.to_str().ok()) {
            let trimmed = val.trim();
            if !trimmed.is_empty() && !trimmed.eq_ignore_ascii_case("unknown") {
                return parse_ip_candidate(trimmed)
                    .map(|ip| ip.to_string())
                    .unwrap_or_else(|_| trimmed.to_string());
            }
        }

        peer_ip
            .map(|ip| ip.to_string())
            .unwrap_or_else(|| "0.0.0.0".to_string())
    }
}

fn parse_ip_candidate(raw: &str) -> Result<IpAddr, ()> {
    if let Ok(ip) = raw.parse::<IpAddr>() {
        return Ok(normalize_ip(ip));
    }
    if let Ok(sa) = raw.parse::<SocketAddr>() {
        return Ok(normalize_ip(sa.ip()));
    }
    if let Some(stripped) = raw.strip_prefix('[').and_then(|s| s.strip_suffix(']')) {
        if let Ok(v6) = stripped.parse::<Ipv6Addr>() {
            return Ok(normalize_ip(IpAddr::V6(v6)));
        }
    }
    if let Some((host, _port)) = raw.rsplit_once(':') {
        if let Ok(v4) = host.parse::<Ipv4Addr>() {
            return Ok(IpAddr::V4(v4));
        }
    }
    Err(())
}

/// Decodes one round of `%XX` percent-encoding. Rejects malformed `%` sequences.
pub fn percent_decode_once(input: &str) -> Result<String, GatewayError> {
    let bytes = input.as_bytes();
    let mut out = Vec::with_capacity(bytes.len());
    let mut i = 0;
    while i < bytes.len() {
        if bytes[i] == b'%' {
            if i + 2 >= bytes.len() {
                return Err(GatewayError::BadRequest("非法的URL编码路径".to_string()));
            }
            let hi = hex_nibble(bytes[i + 1])
                .ok_or_else(|| GatewayError::BadRequest("非法的URL编码路径".to_string()))?;
            let lo = hex_nibble(bytes[i + 2])
                .ok_or_else(|| GatewayError::BadRequest("非法的URL编码路径".to_string()))?;
            out.push((hi << 4) | lo);
            i += 3;
        } else {
            out.push(bytes[i]);
            i += 1;
        }
    }
    String::from_utf8(out).map_err(|_| GatewayError::BadRequest("非法的UTF-8路径编码".to_string()))
}

fn hex_nibble(b: u8) -> Option<u8> {
    match b {
        b'0'..=b'9' => Some(b - b'0'),
        b'a'..=b'f' => Some(b - b'a' + 10),
        b'A'..=b'F' => Some(b - b'A' + 10),
        _ => None,
    }
}

/// Equivalent to `PathGuardUtils`: up to 3 rounds of `%XX` decoding, rejects `//`, `\`,
/// `.` / `..` segments, and `;` matrix-parameter traversal (`..;jsessionid=x`).
pub struct PathGuardUtils;

impl PathGuardUtils {
    pub fn decode_and_validate(raw_path: &str) -> Result<String, GatewayError> {
        if raw_path.is_empty() || !raw_path.starts_with('/') {
            return Err(GatewayError::BadRequest("非法请求路径".to_string()));
        }

        let mut current = raw_path.to_string();
        Self::validate_single_layer(&current)?;

        for _ in 0..3 {
            let decoded = percent_decode_once(&current)?;
            if decoded == current {
                break;
            }
            Self::validate_single_layer(&decoded)?;
            current = decoded;
        }

        Ok(current)
    }

    fn validate_single_layer(path: &str) -> Result<(), GatewayError> {
        if path.contains('\0')
            || path.contains("//")
            || path.contains('\\')
            || path.contains('\r')
            || path.contains('\n')
        {
            return Err(GatewayError::BadRequest("检测到非法路径字符".to_string()));
        }

        for seg in path.split('/').skip(1) {
            if seg.is_empty() {
                continue;
            }
            // Reject matrix parameter traversal like `..;jsessionid=x` or `.;foo`
            if seg.contains(';') {
                return Err(GatewayError::BadRequest("检测到非法路径参数穿越".to_string()));
            }
            if seg == "." || seg == ".." || seg.starts_with("../") || seg.starts_with("./") {
                return Err(GatewayError::BadRequest("检测到路径穿越攻击".to_string()));
            }
        }
        Ok(())
    }

    /// Segment-boundary matching:
    /// - `/api/admin/**` matches `/api/admin` and `/api/admin/...` (not `/api/admin2`).
    /// - `/api/admin/user/login` matches `/api/admin/user/login` and `/api/admin/user/login/...`
    ///   (not `/api/admin/user/login2`).
    pub fn matches_segment_prefix(path: &str, pattern: &str) -> bool {
        let pat = pattern.trim();
        if pat.is_empty() {
            return false;
        }
        let base = pat
            .strip_suffix("/**")
            .unwrap_or(pat)
            .trim_end_matches('/');
        if base.is_empty() {
            return path.starts_with('/');
        }
        if path == base {
            return true;
        }
        path.starts_with(base) && path.as_bytes().get(base.len()) == Some(&b'/')
    }
}

/// Equivalent to `GatewayMarkerFilter`: strips spoofed headers and injects
/// `X-Gateway-Verified: 1` and `X-Internal-Token`.
pub struct GatewayMarker;

impl GatewayMarker {
    pub fn strip_spoofed(headers: &mut HeaderMap) {
        for name in SPOOFABLE_GATEWAY_HEADERS {
            headers.remove(name);
        }
    }

    pub fn apply(headers: &mut HeaderMap, internal_token: &str, request_id: &str, client_ip: &str) {
        Self::strip_spoofed(headers);
        headers.insert(
            HeaderName::from_static("x-gateway-verified"),
            HeaderValue::from_static("1"),
        );
        if !internal_token.is_empty() {
            if let Ok(hv) = HeaderValue::from_str(internal_token) {
                headers.insert(HeaderName::from_static("x-internal-token"), hv);
            }
        }
        if let Ok(hv) = HeaderValue::from_str(request_id) {
            headers.insert(HeaderName::from_static("x-request-id"), hv.clone());
            headers.insert(HeaderName::from_static("x-trace-id"), hv);
        }
        if let Ok(hv) = HeaderValue::from_str(client_ip) {
            headers.insert(HeaderName::from_static("x-real-ip"), hv);
        }
    }
}

/// Equivalent to `IdentitySigner`:
/// - `X-User-Sig   = hex(HMAC-SHA256(userId + ":" + ts, internalToken))`
/// - `X-Tenant-Sig = hex(HMAC-SHA256(userId + ":" + tenantId + ":" + ts, internalToken))`
#[derive(Debug, Clone)]
pub struct IdentitySigner {
    internal_token: Vec<u8>,
}

impl IdentitySigner {
    pub fn new(internal_token: impl Into<String>) -> Self {
        Self {
            internal_token: internal_token.into().into_bytes(),
        }
    }

    pub fn strip_spoofed_identity_headers(headers: &mut HeaderMap) {
        for name in SPOOFABLE_IDENTITY_HEADERS {
            headers.remove(name);
        }
    }

    fn is_blank_token(&self) -> bool {
        self.internal_token.is_empty()
            || self.internal_token.iter().all(|b| b.is_ascii_whitespace())
    }

    pub fn sign_user(&self, user_id: &str, ts: i64) -> Result<String, GatewayError> {
        if self.is_blank_token() {
            return Ok(String::new());
        }
        let message = format!("{}:{}", user_id, ts);
        self.hmac_sha256_hex(message.as_bytes())
    }

    pub fn sign_tenant(
        &self,
        user_id: &str,
        tenant_id: &str,
        ts: i64,
    ) -> Result<String, GatewayError> {
        if self.is_blank_token() {
            return Ok(String::new());
        }
        let message = format!("{}:{}:{}", user_id, tenant_id, ts);
        self.hmac_sha256_hex(message.as_bytes())
    }

    pub fn inject_signed_identity(
        &self,
        headers: &mut HeaderMap,
        user_id: &str,
        username: &str,
        tenant_id: &str,
        roles: &[String],
    ) -> Result<(), GatewayError> {
        Self::strip_spoofed_identity_headers(headers);
        let eff_tenant = if tenant_id.trim().is_empty() {
            "1"
        } else {
            tenant_id.trim()
        };
        let ts = Utc::now().timestamp();
        let user_sig = self.sign_user(user_id, ts)?;
        let tenant_sig = self.sign_tenant(user_id, eff_tenant, ts)?;

        insert_header(headers, "x-user-id", user_id);
        insert_header(headers, "x-operator-id", user_id);
        insert_header(headers, "x-username", username);
        insert_header(headers, "x-operator-name", username);
        insert_header(headers, "x-tenant-id", eff_tenant);
        insert_header(headers, "x-user-ts", &ts.to_string());
        insert_header(headers, "x-user-sig", &user_sig);
        insert_header(headers, "x-tenant-sig", &tenant_sig);
        if !roles.is_empty() {
            insert_header(headers, "x-acl-roles", &roles.join(","));
        }
        Ok(())
    }

    fn hmac_sha256_hex(&self, data: &[u8]) -> Result<String, GatewayError> {
        let mut mac = Hmac::<Sha256>::new_from_slice(&self.internal_token)
            .map_err(|e| GatewayError::Internal(format!("hmac init failed: {}", e)))?;
        mac.update(data);
        let bytes = mac.finalize().into_bytes();
        Ok(bytes_to_lower_hex(&bytes))
    }
}

fn insert_header(headers: &mut HeaderMap, name: &'static str, value: &str) {
    if let Ok(hv) = HeaderValue::from_str(value) {
        headers.insert(HeaderName::from_static(name), hv);
    }
}

/// Redacts sensitive query parameters (`token`, `access_token`, `password`, `passwd`,
/// `pwd`, `passcode`, `secret`, `authorization`) with `***`.
pub fn sanitize_query_string(query: &str) -> String {
    if query.is_empty() {
        return String::new();
    }
    query
        .split('&')
        .map(|pair| {
            if let Some((k, _v)) = pair.split_once('=') {
                let is_sensitive = SENSITIVE_QUERY_KEYS
                    .iter()
                    .any(|s| k.trim().eq_ignore_ascii_case(s));
                if is_sensitive {
                    format!("{}=***", k)
                } else {
                    pair.to_string()
                }
            } else {
                pair.to_string()
            }
        })
        .collect::<Vec<_>>()
        .join("&")
}

/// 将 Snowflake `i64` 序列化为字符串，避免 JS `Number` 超过 `2^53 - 1` 丢失精度。
pub fn ser_i64_str<S: serde::Serializer>(v: &i64, s: S) -> Result<S::Ok, S::Error> {
    s.serialize_str(&v.to_string())
}

/// 将 `Option<i64>` 序列化为字符串或 null。
pub fn ser_opt_i64_str<S: serde::Serializer>(
    v: &Option<i64>,
    s: S,
) -> Result<S::Ok, S::Error> {
    match v {
        Some(n) => s.serialize_str(&n.to_string()),
        None => s.serialize_none(),
    }
}

fn parse_json_i64(v: &serde_json::Value) -> Option<i64> {
    match v {
        serde_json::Value::Number(n) => n.as_i64(),
        serde_json::Value::String(s) => s.trim().parse::<i64>().ok(),
        _ => None,
    }
}

/// 兼容前端传数字或字符串形式的 `i64` ID。
pub fn de_i64_flex<'de, D: serde::Deserializer<'de>>(d: D) -> Result<i64, D::Error> {
    let v = serde_json::Value::deserialize(d)?;
    parse_json_i64(&v).ok_or_else(|| serde::de::Error::custom("ID格式无效"))
}

/// 兼容前端传数字、字符串或空串/null 形式的 `Option<i64>`。
pub fn de_opt_i64_flex<'de, D: serde::Deserializer<'de>>(
    d: D,
) -> Result<Option<i64>, D::Error> {
    let opt = Option::<serde_json::Value>::deserialize(d)?;
    match opt {
        None | Some(serde_json::Value::Null) => Ok(None),
        Some(serde_json::Value::String(s)) if s.trim().is_empty() => Ok(None),
        Some(v) => parse_json_i64(&v)
            .map(Some)
            .ok_or_else(|| serde::de::Error::custom("ID格式无效")),
    }
}

/// 兼容前端传数字或字符串数组 `Vec<i64>`。
pub fn de_vec_i64_flex<'de, D: serde::Deserializer<'de>>(d: D) -> Result<Vec<i64>, D::Error> {
    let items = Vec::<serde_json::Value>::deserialize(d)?;
    let mut out = Vec::with_capacity(items.len());
    for item in items {
        let n = parse_json_i64(&item).ok_or_else(|| serde::de::Error::custom("ID格式无效"))?;
        out.push(n);
    }
    Ok(out)
}

/// 兼容前端传 `Option<Vec<i64>>`（支持数组 `[1, "2"]` 或逗号分隔字符串 `"1,2"` / `""`）。
pub fn de_opt_vec_i64_flex<'de, D: serde::Deserializer<'de>>(
    d: D,
) -> Result<Option<Vec<i64>>, D::Error> {
    let opt = Option::<serde_json::Value>::deserialize(d)?;
    match opt {
        None | Some(serde_json::Value::Null) => Ok(None),
        Some(serde_json::Value::String(s)) => {
            let trimmed = s.trim();
            if trimmed.is_empty() {
                return Ok(Some(Vec::new()));
            }
            let mut out = Vec::new();
            for part in trimmed.split(',') {
                let p = part.trim();
                if p.is_empty() {
                    continue;
                }
                let n = p
                    .parse::<i64>()
                    .map_err(|_| serde::de::Error::custom("ID格式无效"))?;
                out.push(n);
            }
            Ok(Some(out))
        }
        Some(serde_json::Value::Array(items)) => {
            let mut out = Vec::with_capacity(items.len());
            for item in items {
                let n =
                    parse_json_i64(&item).ok_or_else(|| serde::de::Error::custom("ID格式无效"))?;
                out.push(n);
            }
            Ok(Some(out))
        }
        _ => Err(serde::de::Error::custom("ID列表格式无效")),
    }
}

/// 将空字符串/纯空白 Query 参数反序列化为 `None`。
pub fn de_opt_str_non_empty<'de, D: serde::Deserializer<'de>>(
    d: D,
) -> Result<Option<String>, D::Error> {
    let opt = Option::<String>::deserialize(d)?;
    Ok(opt
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty()))
}

/// 将空字符串 Query/JSON 参数反序列化为 `None`，否则解析为 `i8`。
pub fn de_opt_i8_flex<'de, D: serde::Deserializer<'de>>(d: D) -> Result<Option<i8>, D::Error> {
    let opt = Option::<serde_json::Value>::deserialize(d)?;
    match opt {
        None | Some(serde_json::Value::Null) => Ok(None),
        Some(serde_json::Value::Number(n)) => n
            .as_i64()
            .and_then(|x| i8::try_from(x).ok())
            .map(Some)
            .ok_or_else(|| serde::de::Error::custom("invalid i8")),
        Some(serde_json::Value::String(s)) => {
            let t = s.trim();
            if t.is_empty() {
                Ok(None)
            } else {
                t.parse::<i8>().map(Some).map_err(serde::de::Error::custom)
            }
        }
        _ => Err(serde::de::Error::custom("invalid i8")),
    }
}

/// 将数字或数字字符串反序列化为 `i8`。
pub fn de_i8_flex<'de, D: serde::Deserializer<'de>>(d: D) -> Result<i8, D::Error> {
    de_opt_i8_flex(d)?.ok_or_else(|| serde::de::Error::custom("missing required i8"))
}

/// 将空字符串 Query/JSON 参数反序列化为 `None`，否则解析为 `i32`。
pub fn de_opt_i32_flex<'de, D: serde::Deserializer<'de>>(d: D) -> Result<Option<i32>, D::Error> {
    let opt = Option::<serde_json::Value>::deserialize(d)?;
    match opt {
        None | Some(serde_json::Value::Null) => Ok(None),
        Some(serde_json::Value::Number(n)) => n
            .as_i64()
            .and_then(|x| i32::try_from(x).ok())
            .map(Some)
            .ok_or_else(|| serde::de::Error::custom("invalid i32")),
        Some(serde_json::Value::String(s)) => {
            let t = s.trim();
            if t.is_empty() {
                Ok(None)
            } else {
                t.parse::<i32>().map(Some).map_err(serde::de::Error::custom)
            }
        }
        _ => Err(serde::de::Error::custom("invalid i32")),
    }
}

/// 将数字或数字字符串反序列化为 `i32`。
pub fn de_i32_flex<'de, D: serde::Deserializer<'de>>(d: D) -> Result<i32, D::Error> {
    de_opt_i32_flex(d)?.ok_or_else(|| serde::de::Error::custom("missing required i32"))
}

pub fn bytes_to_lower_hex(bytes: &[u8]) -> String {
    let mut out = String::with_capacity(bytes.len() * 2);
    for &b in bytes {
        use std::fmt::Write;
        let _ = write!(&mut out, "{:02x}", b);
    }
    out
}

pub fn constant_time_eq(a: &[u8], b: &[u8]) -> bool {
    if a.len() != b.len() {
        return false;
    }
    let mut diff = 0u8;
    for (&x, &y) in a.iter().zip(b.iter()) {
        diff |= x ^ y;
    }
    diff == 0
}

#[cfg(test)]
mod tests {
    use super::*;
    use axum::http::HeaderValue;
    use std::net::{IpAddr, Ipv4Addr, SocketAddr};

    #[test]
    fn path_guard_blocks_traversal_and_multi_encoding() {
        assert_eq!(
            PathGuardUtils::decode_and_validate("/api/admin/user/login").unwrap(),
            "/api/admin/user/login"
        );
        // 路径穿越、双斜杠、反斜杠与分号矩阵参数均应被拦截
        assert!(PathGuardUtils::decode_and_validate("/api/../secret").is_err());
        assert!(PathGuardUtils::decode_and_validate("/api/%2e%2e/secret").is_err());
        assert!(PathGuardUtils::decode_and_validate("/api/%252e%252e/secret").is_err());
        assert!(PathGuardUtils::decode_and_validate("/api/..;jsessionid=1/secret").is_err());
        assert!(PathGuardUtils::decode_and_validate("/api//admin").is_err());
        assert!(PathGuardUtils::decode_and_validate("/api\\admin").is_err());
    }

    #[test]
    fn path_guard_segment_prefix_matching() {
        assert!(PathGuardUtils::matches_segment_prefix("/api/admin/user", "/api/admin"));
        assert!(PathGuardUtils::matches_segment_prefix("/api/admin", "/api/admin"));
        assert!(!PathGuardUtils::matches_segment_prefix("/api/admin2", "/api/admin"));
    }

    #[test]
    fn client_ip_trusted_proxy_right_to_left_walk() {
        let trusted = vec![
            IpCidr::parse("127.0.0.1").unwrap(),
            IpCidr::parse("10.0.0.0/8").unwrap(),
        ];
        let mut headers = HeaderMap::new();
        headers.insert(
            "x-forwarded-for",
            HeaderValue::from_static("1.2.3.4, 203.0.113.9, 10.0.0.5"),
        );

        // 直连对端在可信代理网段内：自右向左跳过 10.0.0.5，返回 203.0.113.9
        let trusted_peer = Some(SocketAddr::new(IpAddr::V4(Ipv4Addr::new(10, 0, 0, 2)), 12345));
        assert_eq!(ClientIpUtil::extract(&headers, trusted_peer, &trusted), "203.0.113.9");

        // 直连对端不在可信代理内：忽略伪造 XFF，直接返回真实 TCP 对端 IP
        let untrusted_peer = Some(SocketAddr::new(IpAddr::V4(Ipv4Addr::new(198, 51, 100, 7)), 12345));
        assert_eq!(ClientIpUtil::extract(&headers, untrusted_peer, &trusted), "198.51.100.7");
    }

    #[test]
    fn identity_signer_strips_spoofed_and_signs_deterministically() {
        let signer = IdentitySigner::new("internal-secret");
        let mut headers = HeaderMap::new();
        headers.insert(HEADER_USER_ID, HeaderValue::from_static("999"));
        headers.insert(HEADER_USER_SIG, HeaderValue::from_static("fake"));

        signer
            .inject_signed_identity(&mut headers, "7", "admin", "1", &["ROLE_ADMIN".to_string()])
            .unwrap();
        assert_eq!(headers.get(HEADER_USER_ID).unwrap(), "7");
        let ts: i64 = headers.get(HEADER_USER_TS).unwrap().to_str().unwrap().parse().unwrap();
        assert!(ts < 10_000_000_000, "timestamp should be in seconds");
        let expected_u = signer.sign_user("7", ts).unwrap();
        let expected_t = signer.sign_tenant("7", "1", ts).unwrap();
        assert_eq!(headers.get(HEADER_USER_SIG).unwrap(), expected_u.as_str());
        assert_eq!(headers.get(HEADER_TENANT_SIG).unwrap(), expected_t.as_str());

        let blank_signer = IdentitySigner::new("   ");
        assert_eq!(blank_signer.sign_user("7", ts).unwrap(), "");
        assert_eq!(blank_signer.sign_tenant("7", "1", ts).unwrap(), "");
    }

    #[test]
    fn query_string_redacts_sensitive_params() {
        let out = sanitize_query_string("page=1&token=abc123&password=secret&user=alice");
        assert!(out.contains("page=1"));
        assert!(out.contains("token=***"));
        assert!(out.contains("password=***"));
        assert!(out.contains("user=alice"));
        assert!(!out.contains("abc123"));
        assert!(!out.contains("secret"));
    }
}
