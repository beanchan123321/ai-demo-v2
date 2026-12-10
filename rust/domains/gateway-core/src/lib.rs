use async_trait::async_trait;
use axum::body::Body;
use axum::extract::{Request, State};
use axum::http::{HeaderMap, HeaderValue, Method, StatusCode};
use axum::middleware::Next;
use axum::response::{IntoResponse, Response};
use axum::Json;
use bytes::Bytes;
use chrono::Utc;
use gateway_kernel::{
    ApiResponse, ClientIpUtil, GatewayError, GatewayMarker, IdentityPayload, IdentitySigner,
    PathGuardUtils, HEADER_GATEWAY_MARKER, HEADER_IDENTITY_ROLES, HEADER_IDENTITY_SIGN,
    HEADER_IDENTITY_TENANT_ID, HEADER_IDENTITY_TS, HEADER_IDENTITY_USER_ID,
    HEADER_IDENTITY_USERNAME, HEADER_TRACE_ID,
};
use gateway_security::{AuthConfig, BodyXssChecker, SecurityCheckConfig, Sm4Codec};
use serde::{Deserialize, Serialize};
use std::collections::{HashMap, VecDeque};
use std::net::SocketAddr;
use std::sync::Arc;
use std::time::Instant;
use tokio::sync::Mutex;
use tracing::{info, warn};
use uuid::Uuid;

/// Equivalent to `RateLimiterConfig`.
#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct RateLimiterConfig {
    pub enabled: bool,
    pub replenish_rate: usize,
    pub window_seconds: u64,
}

impl Default for RateLimiterConfig {
    fn default() -> Self {
        Self {
            enabled: true,
            replenish_rate: 200,
            window_seconds: 1,
        }
    }
}

/// Equivalent to `RocketMQConfig` / async audit log publisher abstraction.
#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct AuditMqConfig {
    pub enabled: bool,
    pub name_server: String,
    pub topic: String,
    pub producer_group: String,
}

impl Default for AuditMqConfig {
    fn default() -> Self {
        Self {
            enabled: false,
            name_server: "127.0.0.1:9876".to_string(),
            topic: "admin-gateway-audit-log".to_string(),
            producer_group: "gid-admin-gateway".to_string(),
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RouteEntry {
    pub id: String,
    pub path_prefix: String,
    pub strip_prefix: bool,
    pub targets: Vec<String>,
}

/// Equivalent to `LoadBalancedWebClientConfig` + gateway runtime settings.
#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct GatewayConfig {
    pub listen_addr: String,
    pub gateway_marker: String,
    pub identity_secret: String,
    pub request_timeout_secs: u64,
    pub auth: AuthConfig,
    pub security: SecurityCheckConfig,
    pub rate_limiter: RateLimiterConfig,
    pub audit_mq: AuditMqConfig,
    pub routes: Vec<RouteEntry>,
}

impl Default for GatewayConfig {
    fn default() -> Self {
        Self {
            listen_addr: "0.0.0.0:8080".to_string(),
            gateway_marker: "ai-gateway-rust".to_string(),
            identity_secret: "replace-identity-hmac-secret-in-prod".to_string(),
            request_timeout_secs: 30,
            auth: AuthConfig::default(),
            security: SecurityCheckConfig::default(),
            rate_limiter: RateLimiterConfig::default(),
            audit_mq: AuditMqConfig::default(),
            routes: vec![
                RouteEntry {
                    id: "admin-auth".to_string(),
                    path_prefix: "/auth".to_string(),
                    strip_prefix: false,
                    targets: vec!["http://127.0.0.1:8081".to_string()],
                },
                RouteEntry {
                    id: "admin-api".to_string(),
                    path_prefix: "/admin".to_string(),
                    strip_prefix: false,
                    targets: vec!["http://127.0.0.1:8082".to_string()],
                },
                RouteEntry {
                    id: "admin-log".to_string(),
                    path_prefix: "/log".to_string(),
                    strip_prefix: false,
                    targets: vec!["http://127.0.0.1:8083".to_string()],
                },
            ],
        }
    }
}

/// Audit record emitted by `AuditLogSender` and `GlobalLogFilter`.
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct GatewayAuditEvent {
    pub trace_id: String,
    pub client_ip: String,
    pub method: String,
    pub path: String,
    pub status_code: u16,
    pub latency_ms: u128,
    pub user_id: Option<String>,
    pub username: Option<String>,
    pub timestamp: i64,
}

#[async_trait]
pub trait AuditLogSink: Send + Sync {
    async fn publish(&self, event: GatewayAuditEvent);
}

/// Equivalent to `AuditLogSender`: non-blocking audit log emitter.
#[derive(Clone)]
pub struct AuditLogSender {
    enabled: bool,
    topic: String,
    sink: Option<Arc<dyn AuditLogSink>>,
}

impl AuditLogSender {
    pub fn new(enabled: bool, topic: impl Into<String>, sink: Option<Arc<dyn AuditLogSink>>) -> Self {
        Self {
            enabled,
            topic: topic.into(),
            sink,
        }
    }

    pub async fn send(&self, event: GatewayAuditEvent) {
        if !self.enabled {
            return;
        }
        if let Some(ref sink) = self.sink {
            sink.publish(event).await;
        } else {
            info!(
                topic = %self.topic,
                trace_id = %event.trace_id,
                method = %event.method,
                path = %event.path,
                status = event.status_code,
                latency_ms = event.latency_ms,
                "audit log dispatched"
            );
        }
    }
}

/// In-memory sliding window rate limiter keyed by client IP.
#[derive(Debug, Default)]
pub struct SlidingWindowLimiter {
    buckets: Mutex<HashMap<String, VecDeque<Instant>>>,
}

impl SlidingWindowLimiter {
    pub async fn allow(&self, key: &str, max_requests: usize, window_secs: u64) -> bool {
        let now = Instant::now();
        let window = std::time::Duration::from_secs(window_secs.max(1));
        let mut guard = self.buckets.lock().await;
        let queue = guard.entry(key.to_string()).or_default();
        while let Some(&front) = queue.front() {
            if now.duration_since(front) >= window {
                queue.pop_front();
            } else {
                break;
            }
        }
        if queue.len() >= max_requests {
            return false;
        }
        queue.push_back(now);
        true
    }
}

/// Round-robin load balancer state per route.
#[derive(Debug, Default)]
pub struct RoundRobinBalancer {
    counters: Mutex<HashMap<String, usize>>,
}

impl RoundRobinBalancer {
    pub async fn pick(&self, route_id: &str, targets: &[String]) -> Option<String> {
        if targets.is_empty() {
            return None;
        }
        let mut guard = self.counters.lock().await;
        let idx = guard.entry(route_id.to_string()).or_insert(0);
        let chosen = targets[*idx % targets.len()].clone();
        *idx = idx.wrapping_add(1);
        Some(chosen)
    }
}

#[derive(Clone)]
pub struct GatewayState {
    pub config: Arc<GatewayConfig>,
    pub http_client: reqwest::Client,
    pub signer: Arc<IdentitySigner>,
    pub sm4: Option<Arc<Sm4Codec>>,
    pub limiter: Arc<SlidingWindowLimiter>,
    pub balancer: Arc<RoundRobinBalancer>,
    pub audit_sender: Arc<AuditLogSender>,
}

impl GatewayState {
    pub fn from_config(config: GatewayConfig, sink: Option<Arc<dyn AuditLogSink>>) -> Result<Self, GatewayError> {
        let http_client = reqwest::Client::builder()
            .timeout(std::time::Duration::from_secs(config.request_timeout_secs.max(1)))
            .build()
            .map_err(|e| GatewayError::Internal(format!("failed to build http client: {}", e)))?;

        let sm4 = if config.security.sm4_enabled {
            Some(Arc::new(Sm4Codec::from_hex(&config.security.sm4_key_hex)?))
        } else {
            None
        };

        let signer = Arc::new(IdentitySigner::new(config.identity_secret.clone()));
        let limiter = Arc::new(SlidingWindowLimiter::default());
        let balancer = Arc::new(RoundRobinBalancer::default());
        let audit_sender = Arc::new(AuditLogSender::new(
            config.audit_mq.enabled,
            config.audit_mq.topic.clone(),
            sink,
        ));

        Ok(Self {
            config: Arc::new(config),
            http_client,
            signer,
            sm4,
            limiter,
            balancer,
            audit_sender,
        })
    }
}

/// Equivalent to `GlobalLogFilter`, `HttpMethodWhitelistFilter`, `SecurityCheckFilter`,
/// `AuthFilter`, `Sm4DecryptFilter`, `BodyXssChecker`, `IdentitySigner`, and `GatewayMarkerFilter`.
pub async fn gateway_pipeline_middleware(
    State(state): State<GatewayState>,
    mut req: Request<Body>,
    next: Next,
) -> Result<Response, GatewayError> {
    let started = Instant::now();
    let trace_id = req
        .headers()
        .get(HEADER_TRACE_ID)
        .and_then(|v| v.to_str().ok())
        .map(|s| s.to_string())
        .unwrap_or_else(|| Uuid::new_v4().to_string());

    let remote_addr = req
        .extensions()
        .get::<axum::extract::ConnectInfo<SocketAddr>>()
        .map(|ci| ci.0);
    let client_ip = ClientIpUtil::extract(req.headers(), remote_addr);

    // 1. Path safety check (PathGuardUtils)
    let raw_path = req.uri().path().to_string();
    let safe_path = PathGuardUtils::normalize_path(&raw_path)?;

    // 2. HTTP method whitelist (HttpMethodWhitelistFilter)
    let method = req.method().clone();
    let method_ok = state
        .config
        .security
        .allowed_methods
        .iter()
        .any(|m| m.eq_ignore_ascii_case(method.as_str()));
    if !method_ok && method != Method::OPTIONS {
        return Err(GatewayError::MethodNotAllowed(format!(
            "method {} is not allowed",
            method
        )));
    }

    // 3. Rate limiting (RateLimiterConfig)
    if state.config.rate_limiter.enabled {
        let allowed = state
            .limiter
            .allow(
                &client_ip,
                state.config.rate_limiter.replenish_rate,
                state.config.rate_limiter.window_seconds,
            )
            .await;
        if !allowed {
            return Err(GatewayError::TooManyRequests(format!(
                "rate limit exceeded for {}",
                client_ip
            )));
        }
    }

    // 4. Authentication check (AuthFilter + AuthProperties)
    let mut user_id: Option<String> = None;
    let mut username: Option<String> = None;
    let mut tenant_id: Option<String> = None;
    let mut roles: Vec<String> = Vec::new();

    if !state.config.auth.is_whitelisted(&safe_path) {
        let claims = state.config.auth.verify_token(req.headers())?;
        user_id = Some(claims.sub.clone());
        username = claims.username.clone().or_else(|| Some(claims.sub.clone()));
        tenant_id = claims.tenant_id.clone().or_else(|| Some("default".to_string()));
        roles = claims.roles.clone().unwrap_or_default();

        let ts = Utc::now().timestamp();
        let payload = IdentityPayload {
            user_id: claims.sub,
            username: username.clone().unwrap_or_default(),
            tenant_id: tenant_id.clone().unwrap_or_default(),
            roles: roles.clone(),
            timestamp: ts,
        };
        let sig = state.signer.sign(&payload)?;
        let headers = req.headers_mut();
        insert_header_str(headers, HEADER_IDENTITY_USER_ID, &payload.user_id);
        insert_header_str(headers, HEADER_IDENTITY_USERNAME, &payload.username);
        insert_header_str(headers, HEADER_IDENTITY_TENANT_ID, &payload.tenant_id);
        insert_header_str(headers, HEADER_IDENTITY_ROLES, &payload.roles.join(","));
        insert_header_str(headers, HEADER_IDENTITY_TS, &ts.to_string());
        insert_header_str(headers, HEADER_IDENTITY_SIGN, &sig);
    }

    // 5. Read body for SM4 decrypt + XSS check (Sm4DecryptFilter + BodyXssChecker + SecurityCheckFilter)
    if state.config.security.sm4_enabled || state.config.security.xss_enabled {
        let (parts, body) = req.into_parts();
        let collected = axum::body::to_bytes(body, 10 * 1024 * 1024)
            .await
            .map_err(|e| GatewayError::BadRequest(format!("failed to read body: {}", e)))?;

        let plain_bytes: Bytes = if state.config.security.sm4_enabled {
            if let Some(ref sm4) = state.sm4 {
                if !collected.is_empty() {
                    let cipher_str = std::str::from_utf8(&collected)
                        .map_err(|_| GatewayError::BadRequest("non-utf8 SM4 payload".to_string()))?;
                    Bytes::from(sm4.decrypt_from_base64(cipher_str)?)
                } else {
                    collected
                }
            } else {
                collected
            }
        } else {
            collected
        };

        if state.config.security.xss_enabled {
            BodyXssChecker::check_bytes(&plain_bytes)?;
        }

        req = Request::from_parts(parts, Body::from(plain_bytes));
    }

    // 6. Stamp gateway origin & trace headers (GatewayMarkerFilter)
    GatewayMarker::apply(req.headers_mut(), &state.config.gateway_marker, &trace_id);

    let response = next.run(req).await;
    let latency_ms = started.elapsed().as_millis();
    let status_code = response.status().as_u16();

    info!(
        trace_id = %trace_id,
        client_ip = %client_ip,
        method = %method,
        path = %safe_path,
        status = status_code,
        latency_ms = latency_ms,
        "gateway request completed"
    );

    state
        .audit_sender
        .send(GatewayAuditEvent {
            trace_id,
            client_ip,
            method: method.to_string(),
            path: safe_path,
            status_code,
            latency_ms,
            user_id,
            username,
            timestamp: Utc::now().timestamp_millis(),
        })
        .await;

    Ok(response)
}

/// Reverse proxy handler matching `admin-gateway` routes with round-robin load balancing.
pub async fn proxy_handler(
    State(state): State<GatewayState>,
    req: Request<Body>,
) -> Result<Response, GatewayError> {
    let path = req.uri().path();
    let matched_route = state
        .config
        .routes
        .iter()
        .find(|r| path.starts_with(&r.path_prefix))
        .ok_or_else(|| GatewayError::BadGateway(format!("no route matched for path {}", path)))?;

    let target_base = state
        .balancer
        .pick(&matched_route.id, &matched_route.targets)
        .await
        .ok_or_else(|| GatewayError::BadGateway("no healthy upstream target".to_string()))?;

    let forward_path = if matched_route.strip_prefix {
        let stripped = path.strip_prefix(&matched_route.path_prefix).unwrap_or(path);
        if stripped.is_empty() {
            "/".to_string()
        } else {
            stripped.to_string()
        }
    } else {
        path.to_string()
    };

    let query = req
        .uri()
        .query()
        .map(|q| format!("?{}", q))
        .unwrap_or_default();
    let target_url = format!(
        "{}{}{}",
        target_base.trim_end_matches('/'),
        forward_path,
        query
    );

    let method = req.method().clone();
    let headers = req.headers().clone();
    let body_bytes = axum::body::to_bytes(req.into_body(), 20 * 1024 * 1024)
        .await
        .map_err(|e| GatewayError::BadRequest(format!("invalid request body: {}", e)))?;

    let mut upstream_req = state.http_client.request(method, &target_url);
    for (name, value) in headers.iter() {
        if name != http::header::HOST && name != HEADER_GATEWAY_MARKER {
            upstream_req = upstream_req.header(name, value);
        }
    }
    upstream_req = upstream_req
        .header(HEADER_GATEWAY_MARKER, &state.config.gateway_marker)
        .body(body_bytes);

    let upstream_resp = upstream_req.send().await.map_err(|e| {
        warn!(url = %target_url, error = %e, "upstream proxy error");
        if e.is_timeout() {
            GatewayError::GatewayTimeout(format!("upstream timeout: {}", target_url))
        } else {
            GatewayError::BadGateway(format!("upstream unreachable: {}", target_url))
        }
    })?;

    let status = upstream_resp.status();
    let resp_headers = upstream_resp.headers().clone();
    let mut resp_bytes = upstream_resp
        .bytes()
        .await
        .map_err(|e| GatewayError::BadGateway(format!("failed reading upstream body: {}", e)))?;

    // Optional SM4 response encryption (Sm4ResponseEncryptFilter)
    if state.config.security.sm4_enabled {
        if let Some(ref sm4) = state.sm4 {
            let encrypted_b64 = sm4.encrypt_to_base64(&resp_bytes)?;
            resp_bytes = Bytes::from(encrypted_b64);
        }
    }

    let mut builder = Response::builder().status(status);
    if let Some(out_headers) = builder.headers_mut() {
        for (k, v) in resp_headers.iter() {
            if k != http::header::TRANSFER_ENCODING && k != http::header::CONTENT_LENGTH {
                out_headers.insert(k, v.clone());
            }
        }
        // Apply download security headers when attachment/download disposition is present
        let is_download = resp_headers
            .get(http::header::CONTENT_DISPOSITION)
            .and_then(|v| v.to_str().ok())
            .map(|s| s.to_ascii_lowercase().contains("attachment"))
            .unwrap_or(false);
        if is_download {
            gateway_security::DownloadSecurityHeaders::apply(out_headers);
        }
    }

    builder
        .body(Body::from(resp_bytes))
        .map_err(|e| GatewayError::Internal(format!("failed building response: {}", e)))
}

/// Health check endpoint for Docker / K8s probes.
pub async fn health_handler() -> impl IntoResponse {
    Json(ApiResponse::ok(
        serde_json::json!({ "status": "UP", "service": "ai-gateway" }),
        None,
    ))
}

/// Equivalent to `GatewayExceptionHandler`: fallback handler for 404/unmatched routes.
pub async fn fallback_handler() -> impl IntoResponse {
    (
        StatusCode::NOT_FOUND,
        Json(ApiResponse::<()>::fail(404, "route not found", None)),
    )
}

fn insert_header_str(headers: &mut HeaderMap, name: &'static str, value: &str) {
    if let Ok(hv) = HeaderValue::from_str(value) {
        headers.insert(name, hv);
    }
}
