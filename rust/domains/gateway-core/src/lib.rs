use arc_swap::ArcSwap;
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
use gateway_security::{AuthConfig, BodyXssChecker, SecurityCheckConfig, Sm4Codec, SsrfGuard};
use serde::{Deserialize, Serialize};
use std::collections::{HashMap, VecDeque};
use std::net::SocketAddr;
use std::sync::atomic::{AtomicBool, AtomicI64, AtomicUsize, Ordering};
use std::sync::Arc;
use std::time::{Duration, Instant};
use tokio::sync::Mutex;
use tokio::task::JoinHandle;
use tracing::{debug, info, warn};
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

/// Load balancing strategy per route.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub enum LbStrategy {
    #[default]
    RoundRobin,
    WeightedRoundRobin,
    LeastConnections,
}

/// Dynamic load balancing and active health check configuration.
#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DynamicLoadBalancerConfig {
    pub enabled: bool,
    pub refresh_interval_secs: u64,
    pub health_check_enabled: bool,
    pub health_check_interval_secs: u64,
    pub health_check_timeout_ms: u64,
    pub health_check_path: String,
    pub failure_threshold: usize,
    pub recovery_threshold: usize,
    pub circuit_cooldown_secs: u64,
}

impl Default for DynamicLoadBalancerConfig {
    fn default() -> Self {
        Self {
            enabled: true,
            refresh_interval_secs: 5,
            health_check_enabled: true,
            health_check_interval_secs: 5,
            health_check_timeout_ms: 800,
            health_check_path: "/health".to_string(),
            failure_threshold: 3,
            recovery_threshold: 2,
            circuit_cooldown_secs: 15,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UpstreamTargetSpec {
    pub url: String,
    #[serde(default = "default_weight")]
    pub weight: u32,
}

fn default_weight() -> u32 {
    1
}

impl UpstreamTargetSpec {
    pub fn from_url(url: impl Into<String>) -> Self {
        Self {
            url: url.into(),
            weight: 1,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RouteEntry {
    pub id: String,
    pub path_prefix: String,
    pub strip_prefix: bool,
    #[serde(default)]
    pub strategy: LbStrategy,
    #[serde(default)]
    pub target_specs: Vec<UpstreamTargetSpec>,
    #[serde(default)]
    pub targets: Vec<String>,
}

impl RouteEntry {
    pub fn effective_targets(&self) -> Vec<UpstreamTargetSpec> {
        if !self.target_specs.is_empty() {
            return self
                .target_specs
                .iter()
                .map(|t| UpstreamTargetSpec {
                    url: t.url.clone(),
                    weight: t.weight.max(1),
                })
                .collect();
        }
        self.targets
            .iter()
            .map(UpstreamTargetSpec::from_url)
            .collect()
    }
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
    #[serde(default)]
    pub load_balancer: DynamicLoadBalancerConfig,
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
            load_balancer: DynamicLoadBalancerConfig::default(),
            routes: vec![
                RouteEntry {
                    id: "admin-auth".to_string(),
                    path_prefix: "/auth".to_string(),
                    strip_prefix: false,
                    strategy: LbStrategy::RoundRobin,
                    target_specs: vec![UpstreamTargetSpec::from_url("http://127.0.0.1:8081")],
                    targets: vec!["http://127.0.0.1:8081".to_string()],
                },
                RouteEntry {
                    id: "admin-api".to_string(),
                    path_prefix: "/admin".to_string(),
                    strip_prefix: false,
                    strategy: LbStrategy::WeightedRoundRobin,
                    target_specs: vec![UpstreamTargetSpec::from_url("http://127.0.0.1:8082")],
                    targets: vec!["http://127.0.0.1:8082".to_string()],
                },
                RouteEntry {
                    id: "admin-log".to_string(),
                    path_prefix: "/log".to_string(),
                    strip_prefix: false,
                    strategy: LbStrategy::LeastConnections,
                    target_specs: vec![UpstreamTargetSpec::from_url("http://127.0.0.1:8083")],
                    targets: vec!["http://127.0.0.1:8083".to_string()],
                },
            ],
        }
    }
}

/// Runtime state of a single upstream instance.
#[derive(Debug)]
pub struct UpstreamInstance {
    pub url: String,
    pub weight: i64,
    pub healthy: AtomicBool,
    pub active_conns: AtomicUsize,
    pub consecutive_failures: AtomicUsize,
    pub consecutive_successes: AtomicUsize,
    pub circuit_open_until_epoch_ms: AtomicI64,
    pub current_weight: std::sync::Mutex<i64>,
}

impl UpstreamInstance {
    pub fn from_spec(spec: &UpstreamTargetSpec) -> Self {
        Self {
            url: spec.url.trim_end_matches('/').to_string(),
            weight: (spec.weight.max(1)) as i64,
            healthy: AtomicBool::new(true),
            active_conns: AtomicUsize::new(0),
            consecutive_failures: AtomicUsize::new(0),
            consecutive_successes: AtomicUsize::new(0),
            circuit_open_until_epoch_ms: AtomicI64::new(0),
            current_weight: std::sync::Mutex::new(0),
        }
    }

    pub fn is_available(&self, now_ms: i64) -> bool {
        if self.healthy.load(Ordering::Acquire) {
            return true;
        }
        let open_until = self.circuit_open_until_epoch_ms.load(Ordering::Acquire);
        open_until > 0 && now_ms >= open_until
    }

    pub fn record_success(&self, recovery_threshold: usize) {
        self.consecutive_failures.store(0, Ordering::Release);
        let succ = self.consecutive_successes.fetch_add(1, Ordering::AcqRel) + 1;
        if succ >= recovery_threshold.max(1) {
            self.healthy.store(true, Ordering::Release);
            self.circuit_open_until_epoch_ms.store(0, Ordering::Release);
        }
    }

    pub fn record_failure(&self, failure_threshold: usize, cooldown_secs: u64, now_ms: i64) {
        self.consecutive_successes.store(0, Ordering::Release);
        let fails = self.consecutive_failures.fetch_add(1, Ordering::AcqRel) + 1;
        if fails >= failure_threshold.max(1) {
            self.healthy.store(false, Ordering::Release);
            let until = now_ms + (cooldown_secs.max(1) as i64) * 1000;
            self.circuit_open_until_epoch_ms.store(until, Ordering::Release);
        }
    }
}

/// Active route snapshot stored atomically inside `ArcSwap`.
#[derive(Debug, Clone)]
pub struct DynamicRoute {
    pub id: String,
    pub path_prefix: String,
    pub strip_prefix: bool,
    pub strategy: LbStrategy,
    pub instances: Vec<Arc<UpstreamInstance>>,
    pub rr_counter: Arc<AtomicUsize>,
}

impl DynamicRoute {
    pub fn from_entry(entry: &RouteEntry) -> Self {
        let specs = entry.effective_targets();
        let instances = specs.iter().map(UpstreamInstance::from_spec).map(Arc::new).collect();
        Self {
            id: entry.id.clone(),
            path_prefix: entry.path_prefix.clone(),
            strip_prefix: entry.strip_prefix,
            strategy: entry.strategy,
            instances,
            rr_counter: Arc::new(AtomicUsize::new(0)),
        }
    }

    pub fn pick_instance(&self, now_ms: i64) -> Option<Arc<UpstreamInstance>> {
        if self.instances.is_empty() {
            return None;
        }
        let available: Vec<Arc<UpstreamInstance>> = self
            .instances
            .iter()
            .filter(|inst| inst.is_available(now_ms))
            .cloned()
            .collect();

        let pool = if available.is_empty() {
            &self.instances
        } else {
            &available
        };

        match self.strategy {
            LbStrategy::RoundRobin => {
                let idx = self.rr_counter.fetch_add(1, Ordering::Relaxed);
                Some(pool[idx % pool.len()].clone())
            }
            LbStrategy::WeightedRoundRobin => pick_smooth_weighted(pool),
            LbStrategy::LeastConnections => pool
                .iter()
                .min_by_key(|inst| inst.active_conns.load(Ordering::Relaxed))
                .cloned(),
        }
    }
}

/// Nginx-style Smooth Weighted Round-Robin selection.
fn pick_smooth_weighted(pool: &[Arc<UpstreamInstance>]) -> Option<Arc<UpstreamInstance>> {
    if pool.is_empty() {
        return None;
    }
    let total_weight: i64 = pool.iter().map(|i| i.weight.max(1)).sum();
    let mut best_idx = 0usize;
    let mut best_weight = i64::MIN;

    for (i, inst) in pool.iter().enumerate() {
        let mut cw = inst.current_weight.lock().unwrap_or_else(|e| e.into_inner());
        *cw += inst.weight.max(1);
        if *cw > best_weight {
            best_weight = *cw;
            best_idx = i;
        }
    }

    for (i, inst) in pool.iter().enumerate() {
        let mut cw = inst.current_weight.lock().unwrap_or_else(|e| e.into_inner());
        if i == best_idx {
            *cw -= total_weight;
        }
    }

    Some(pool[best_idx].clone())
}

/// Source abstraction for dynamic route/target discovery.
#[async_trait]
pub trait UpstreamProvider: Send + Sync {
    async fn fetch_routes(&self) -> Result<Vec<RouteEntry>, GatewayError>;
}

/// Static configuration provider backed by initial `RouteEntry` list.
pub struct StaticUpstreamProvider {
    routes: Vec<RouteEntry>,
}

impl StaticUpstreamProvider {
    pub fn new(routes: Vec<RouteEntry>) -> Self {
        Self { routes }
    }
}

#[async_trait]
impl UpstreamProvider for StaticUpstreamProvider {
    async fn fetch_routes(&self) -> Result<Vec<RouteEntry>, GatewayError> {
        Ok(self.routes.clone())
    }
}

/// Dynamic load balancer manager holding atomic route snapshot and background refresh/health tasks.
pub struct DynamicLoadBalancer {
    pub config: DynamicLoadBalancerConfig,
    pub routes: Arc<ArcSwap<Vec<DynamicRoute>>>,
    provider: Arc<dyn UpstreamProvider>,
}

impl DynamicLoadBalancer {
    pub fn new(
        config: DynamicLoadBalancerConfig,
        initial_routes: &[RouteEntry],
        provider: Option<Arc<dyn UpstreamProvider>>,
    ) -> Self {
        let snapshot: Vec<DynamicRoute> = initial_routes.iter().map(DynamicRoute::from_entry).collect();
        let prov = provider.unwrap_or_else(|| Arc::new(StaticUpstreamProvider::new(initial_routes.to_vec())));
        Self {
            config,
            routes: Arc::new(ArcSwap::from_pointee(snapshot)),
            provider: prov,
        }
    }

    pub fn current_routes(&self) -> arc_swap::Guard<Arc<Vec<DynamicRoute>>> {
        self.routes.load()
    }

    /// Replaces the route snapshot while preserving runtime health/connection stats for unchanged target URLs.
    pub fn apply_route_entries(&self, entries: &[RouteEntry]) {
        let prev_guard = self.routes.load();
        let mut existing_by_url: HashMap<String, Arc<UpstreamInstance>> = HashMap::new();
        for r in prev_guard.iter() {
            for inst in &r.instances {
                existing_by_url.insert(inst.url.clone(), inst.clone());
            }
        }

        let next_routes: Vec<DynamicRoute> = entries
            .iter()
            .map(|entry| {
                let specs = entry.effective_targets();
                let instances: Vec<Arc<UpstreamInstance>> = specs
                    .iter()
                    .map(|spec| {
                        let norm_url = spec.url.trim_end_matches('/').to_string();
                        if let Some(prev_inst) = existing_by_url.get(&norm_url) {
                            prev_inst.clone()
                        } else {
                            Arc::new(UpstreamInstance::from_spec(spec))
                        }
                    })
                    .collect();

                DynamicRoute {
                    id: entry.id.clone(),
                    path_prefix: entry.path_prefix.clone(),
                    strip_prefix: entry.strip_prefix,
                    strategy: entry.strategy,
                    instances,
                    rr_counter: Arc::new(AtomicUsize::new(0)),
                }
            })
            .collect();

        self.routes.store(Arc::new(next_routes));
    }

    pub async fn refresh_once(&self) -> Result<(), GatewayError> {
        let latest = self.provider.fetch_routes().await?;
        self.apply_route_entries(&latest);
        debug!(route_count = latest.len(), "dynamic routes refreshed");
        Ok(())
    }

    /// Spawns background tasks for dynamic route refresh and active upstream health probing.
    pub fn start_background_tasks(self: &Arc<Self>, probe_client: reqwest::Client) -> Vec<JoinHandle<()>> {
        let mut handles = Vec::new();
        if !self.config.enabled {
            return handles;
        }

        let refresh_lb = self.clone();
        let refresh_secs = self.config.refresh_interval_secs.max(1);
        handles.push(tokio::spawn(async move {
            let mut ticker = tokio::time::interval(Duration::from_secs(refresh_secs));
            loop {
                ticker.tick().await;
                if let Err(e) = refresh_lb.refresh_once().await {
                    warn!(error = %e, "dynamic route refresh failed, keeping existing snapshot");
                }
            }
        }));

        if self.config.health_check_enabled {
            let hc_lb = self.clone();
            let hc_secs = self.config.health_check_interval_secs.max(1);
            let timeout = Duration::from_millis(self.config.health_check_timeout_ms.max(100));
            let hc_path = if self.config.health_check_path.starts_with('/') {
                self.config.health_check_path.clone()
            } else {
                format!("/{}", self.config.health_check_path)
            };
            let recovery_threshold = self.config.recovery_threshold.max(1);
            let failure_threshold = self.config.failure_threshold.max(1);
            let cooldown_secs = self.config.circuit_cooldown_secs.max(1);

            handles.push(tokio::spawn(async move {
                let mut ticker = tokio::time::interval(Duration::from_secs(hc_secs));
                loop {
                    ticker.tick().await;
                    let snapshot = hc_lb.routes.load();
                    let mut unique_instances: HashMap<String, Arc<UpstreamInstance>> = HashMap::new();
                    for route in snapshot.iter() {
                        for inst in &route.instances {
                            unique_instances.entry(inst.url.clone()).or_insert_with(|| inst.clone());
                        }
                    }

                    for inst in unique_instances.values() {
                        let probe_url = format!("{}{}", inst.url, hc_path);
                        let client = probe_client.clone();
                        let target_inst = inst.clone();
                        tokio::spawn(async move {
                            let now_ms = Utc::now().timestamp_millis();
                            match tokio::time::timeout(timeout, client.get(&probe_url).send()).await {
                                Ok(Ok(resp)) if resp.status().is_success() => {
                                    target_inst.record_success(recovery_threshold);
                                }
                                _ => {
                                    target_inst.record_failure(failure_threshold, cooldown_secs, now_ms);
                                }
                            }
                        });
                    }
                }
            }));
        }

        handles
    }
}

struct ActiveConnGuard {
    instance: Arc<UpstreamInstance>,
}

impl ActiveConnGuard {
    fn new(instance: Arc<UpstreamInstance>) -> Self {
        instance.active_conns.fetch_add(1, Ordering::Relaxed);
        Self { instance }
    }
}

impl Drop for ActiveConnGuard {
    fn drop(&mut self) {
        self.instance.active_conns.fetch_sub(1, Ordering::Relaxed);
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
        let window = Duration::from_secs(window_secs.max(1));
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

#[derive(Clone)]
pub struct GatewayState {
    pub config: Arc<GatewayConfig>,
    pub http_client: reqwest::Client,
    pub signer: Arc<IdentitySigner>,
    pub sm4: Option<Arc<Sm4Codec>>,
    pub limiter: Arc<SlidingWindowLimiter>,
    pub load_balancer: Arc<DynamicLoadBalancer>,
    pub audit_sender: Arc<AuditLogSender>,
}

impl GatewayState {
    pub fn from_config(
        config: GatewayConfig,
        sink: Option<Arc<dyn AuditLogSink>>,
        provider: Option<Arc<dyn UpstreamProvider>>,
    ) -> Result<Self, GatewayError> {
        let http_client = reqwest::Client::builder()
            .timeout(Duration::from_secs(config.request_timeout_secs.max(1)))
            .build()
            .map_err(|e| GatewayError::Internal(format!("failed to build http client: {}", e)))?;

        let sm4 = if config.security.sm4_enabled {
            Some(Arc::new(Sm4Codec::from_hex(&config.security.sm4_key_hex)?))
        } else {
            None
        };

        let signer = Arc::new(IdentitySigner::new(config.identity_secret.clone()));
        let limiter = Arc::new(SlidingWindowLimiter::default());
        let load_balancer = Arc::new(DynamicLoadBalancer::new(
            config.load_balancer.clone(),
            &config.routes,
            provider,
        ));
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
            load_balancer,
            audit_sender,
        })
    }

    pub fn start_background_tasks(&self) -> Vec<JoinHandle<()>> {
        self.load_balancer.start_background_tasks(self.http_client.clone())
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

    // 1b. SSRF guard on query string & URL-bearing headers
    if state.config.security.ssrf_enabled {
        if let Some(q) = req.uri().query() {
            SsrfGuard::check_url_like_value(q, &state.config.security.ssrf_allowed_hosts)?;
        }
        for hdr_name in ["referer", "x-forwarded-host", "x-target-url", "x-callback-url"] {
            if let Some(val) = req.headers().get(hdr_name).and_then(|v| v.to_str().ok()) {
                SsrfGuard::check_url_like_value(val, &state.config.security.ssrf_allowed_hosts)?;
            }
        }
    }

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

/// Reverse proxy handler matching routes from `ArcSwap` snapshot with dynamic load balancing.
pub async fn proxy_handler(
    State(state): State<GatewayState>,
    req: Request<Body>,
) -> Result<Response, GatewayError> {
    let path = req.uri().path();
    let routes_guard = state.load_balancer.current_routes();
    let matched_route = routes_guard
        .iter()
        .find(|r| path.starts_with(&r.path_prefix))
        .ok_or_else(|| GatewayError::BadGateway(format!("no route matched for path {}", path)))?;

    let now_ms = Utc::now().timestamp_millis();
    let instance = matched_route
        .pick_instance(now_ms)
        .ok_or_else(|| GatewayError::BadGateway("no healthy upstream target".to_string()))?;

    let _conn_guard = ActiveConnGuard::new(instance.clone());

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
    let target_url = format!("{}{}{}", instance.url, forward_path, query);

    if state.config.security.ssrf_enabled {
        SsrfGuard::validate_target_url(&target_url, &state.config.security.ssrf_allowed_hosts)?;
    }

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
        let err_now_ms = Utc::now().timestamp_millis();
        instance.record_failure(
            state.config.load_balancer.failure_threshold,
            state.config.load_balancer.circuit_cooldown_secs,
            err_now_ms,
        );
        if e.is_timeout() {
            GatewayError::GatewayTimeout(format!("upstream timeout: {}", target_url))
        } else {
            GatewayError::BadGateway(format!("upstream unreachable: {}", target_url))
        }
    })?;

    let status = upstream_resp.status();
    if status.is_server_error() {
        let err_now_ms = Utc::now().timestamp_millis();
        instance.record_failure(
            state.config.load_balancer.failure_threshold,
            state.config.load_balancer.circuit_cooldown_secs,
            err_now_ms,
        );
    } else {
        instance.record_success(state.config.load_balancer.recovery_threshold);
    }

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
