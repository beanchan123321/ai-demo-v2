pub mod audit_sink;
pub use audit_sink::HttpAuditLogSink;

use arc_swap::ArcSwap;
use async_trait::async_trait;
use axum::body::Body;
use axum::extract::{Request, State};
use axum::http::header::{
    ACCEPT_ENCODING, AUTHORIZATION, CONTENT_ENCODING, CONTENT_LENGTH, CONTENT_TYPE, HOST,
    TRANSFER_ENCODING, USER_AGENT,
};
use axum::http::{HeaderMap, HeaderName, HeaderValue, Method, StatusCode};
use axum::middleware::Next;
use axum::response::{IntoResponse, Response};
use axum::Json;
use bytes::Bytes;
use chrono::Utc;
use gateway_kernel::{
    sanitize_query_string, ApiResponse, ClientIpUtil, GatewayError, GatewayMarker, IdentitySigner,
    IpCidr, PathGuardUtils, HEADER_REQUEST_ID, HEADER_TRACE_ID,
};
use gateway_security::{
    AuthConfig, BodyXssChecker, CsrfChecker, DownloadSecurityHeaders, SecurityCheckConfig,
    Sm4Codec, SsrfGuard,
};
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

const AUDIT_RETRY_QUEUE_CAPACITY: usize = 10_000;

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
    #[serde(default)]
    pub ingest_url: Option<String>,
}

impl Default for AuditMqConfig {
    fn default() -> Self {
        Self {
            enabled: false,
            name_server: "127.0.0.1:9876".to_string(),
            topic: "access-audit-log".to_string(),
            producer_group: "gid-admin-gateway".to_string(),
            ingest_url: Some("http://127.0.0.1:8082/api/internal/log/ingest".to_string()),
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
            health_check_path: "/actuator/health".to_string(),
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
    #[serde(default)]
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

/// Complete gateway runtime settings aligned with Java `admin-gateway`.
#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct GatewayConfig {
    pub listen_addr: String,
    #[serde(default = "default_internal_token")]
    pub internal_token: String,
    #[serde(default = "default_request_timeout_secs")]
    pub request_timeout_secs: u64,
    #[serde(default)]
    pub auth: AuthConfig,
    #[serde(default)]
    pub security: SecurityCheckConfig,
    #[serde(default)]
    pub rate_limiter: RateLimiterConfig,
    #[serde(default)]
    pub audit_mq: AuditMqConfig,
    #[serde(default)]
    pub load_balancer: DynamicLoadBalancerConfig,
    #[serde(default = "default_routes")]
    pub routes: Vec<RouteEntry>,
}

fn default_internal_token() -> String {
    "replace-aidemo-internal-token-in-prod".to_string()
}

fn default_request_timeout_secs() -> u64 {
    60
}

fn default_routes() -> Vec<RouteEntry> {
    vec![
        route("admin-api", "/api/admin", "http://127.0.0.1:8082"),
        route("admin-overview", "/api/overview", "http://127.0.0.1:8082"),
        route("admin-auth", "/api/auth", "http://127.0.0.1:8082"),
        route("admin-log", "/api/log", "http://127.0.0.1:8082"),
        route("monitor-service", "/api/monitor", "http://127.0.0.1:8091"),
        route("kb-service", "/api/kb", "http://127.0.0.1:8092"),
        route(
            "ai-gateway-service",
            "/api/ai-gateway",
            "http://127.0.0.1:8093",
        ),
        route("ai-agent-service", "/api/agent", "http://127.0.0.1:8094"),
        route(
            "ontology-service",
            "/api/ontology",
            "http://127.0.0.1:8095",
        ),
        route("data-bi", "/api/bi", "http://127.0.0.1:8096"),
        route("data-warehouse", "/api/warehouse", "http://127.0.0.1:9087"),
        route(
            "terminal-monitoring",
            "/api/terminal-monitoring",
            "http://127.0.0.1:8098",
        ),
    ]
}

fn route(id: &str, path_prefix: &str, target: &str) -> RouteEntry {
    RouteEntry {
        id: id.to_string(),
        path_prefix: path_prefix.to_string(),
        strip_prefix: false,
        strategy: LbStrategy::RoundRobin,
        target_specs: vec![UpstreamTargetSpec::from_url(target)],
        targets: vec![target.to_string()],
    }
}

impl Default for GatewayConfig {
    fn default() -> Self {
        Self {
            listen_addr: "0.0.0.0:8080".to_string(),
            internal_token: default_internal_token(),
            request_timeout_secs: default_request_timeout_secs(),
            auth: AuthConfig::default(),
            security: SecurityCheckConfig::default(),
            rate_limiter: RateLimiterConfig::default(),
            audit_mq: AuditMqConfig::default(),
            load_balancer: DynamicLoadBalancerConfig::default(),
            routes: default_routes(),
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
            self.circuit_open_until_epoch_ms
                .store(0, Ordering::Release);
        }
    }

    pub fn record_failure(&self, failure_threshold: usize, cooldown_secs: u64, now_ms: i64) {
        self.consecutive_successes.store(0, Ordering::Release);
        let fails = self.consecutive_failures.fetch_add(1, Ordering::AcqRel) + 1;
        if fails >= failure_threshold.max(1) {
            self.healthy.store(false, Ordering::Release);
            let until = now_ms + (cooldown_secs.max(1) as i64) * 1000;
            self.circuit_open_until_epoch_ms
                .store(until, Ordering::Release);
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
        let instances = specs
            .iter()
            .map(UpstreamInstance::from_spec)
            .map(Arc::new)
            .collect();
        Self {
            id: entry.id.clone(),
            path_prefix: entry.path_prefix.clone(),
            strip_prefix: entry.strip_prefix,
            strategy: entry.strategy,
            instances,
            rr_counter: Arc::new(AtomicUsize::new(0)),
        }
    }

    pub fn matches_path(&self, path: &str) -> bool {
        PathGuardUtils::matches_segment_prefix(path, &self.path_prefix)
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

fn pick_smooth_weighted(pool: &[Arc<UpstreamInstance>]) -> Option<Arc<UpstreamInstance>> {
    if pool.is_empty() {
        return None;
    }
    let total_weight: i64 = pool.iter().map(|i| i.weight.max(1)).sum();
    let mut best_idx = 0usize;
    let mut best_weight = i64::MIN;

    for (i, inst) in pool.iter().enumerate() {
        let mut cw = inst
            .current_weight
            .lock()
            .unwrap_or_else(|e| e.into_inner());
        *cw += inst.weight.max(1);
        if *cw > best_weight {
            best_weight = *cw;
            best_idx = i;
        }
    }

    if let Some(inst) = pool.get(best_idx) {
        let mut cw = inst
            .current_weight
            .lock()
            .unwrap_or_else(|e| e.into_inner());
        *cw -= total_weight;
    }

    Some(pool[best_idx].clone())
}

/// Source abstraction for dynamic route/target discovery.
#[async_trait]
pub trait UpstreamProvider: Send + Sync {
    async fn fetch_routes(&self) -> Result<Vec<RouteEntry>, GatewayError>;
}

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
        let snapshot = build_sorted_routes(initial_routes, &HashMap::new());
        let prov = provider
            .unwrap_or_else(|| Arc::new(StaticUpstreamProvider::new(initial_routes.to_vec())));
        Self {
            config,
            routes: Arc::new(ArcSwap::from_pointee(snapshot)),
            provider: prov,
        }
    }

    pub fn current_routes(&self) -> arc_swap::Guard<Arc<Vec<DynamicRoute>>> {
        self.routes.load()
    }

    pub fn find_route(&self, path: &str) -> Option<DynamicRoute> {
        let guard = self.routes.load();
        guard.iter().find(|r| r.matches_path(path)).cloned()
    }

    pub fn apply_route_entries(&self, entries: &[RouteEntry]) {
        let prev_guard = self.routes.load();
        let mut existing_by_url: HashMap<String, Arc<UpstreamInstance>> = HashMap::new();
        for r in prev_guard.iter() {
            for inst in &r.instances {
                existing_by_url.insert(inst.url.clone(), inst.clone());
            }
        }
        let next_routes = build_sorted_routes(entries, &existing_by_url);
        self.routes.store(Arc::new(next_routes));
    }

    pub async fn refresh_once(&self) -> Result<(), GatewayError> {
        let latest = self.provider.fetch_routes().await?;
        self.apply_route_entries(&latest);
        debug!(route_count = latest.len(), "dynamic routes refreshed");
        Ok(())
    }

    pub fn start_background_tasks(
        self: &Arc<Self>,
        probe_client: reqwest::Client,
    ) -> Vec<JoinHandle<()>> {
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
                    let mut unique_instances: HashMap<String, Arc<UpstreamInstance>> =
                        HashMap::new();
                    for route in snapshot.iter() {
                        for inst in &route.instances {
                            unique_instances
                                .entry(inst.url.clone())
                                .or_insert_with(|| inst.clone());
                        }
                    }

                    for inst in unique_instances.values() {
                        let probe_url = format!("{}{}", inst.url, hc_path);
                        let client = probe_client.clone();
                        let target_inst = inst.clone();
                        tokio::spawn(async move {
                            let now_ms = Utc::now().timestamp_millis();
                            match tokio::time::timeout(timeout, client.get(&probe_url).send()).await
                            {
                                Ok(Ok(resp)) if resp.status().is_success() => {
                                    target_inst.record_success(recovery_threshold);
                                }
                                _ => {
                                    target_inst.record_failure(
                                        failure_threshold,
                                        cooldown_secs,
                                        now_ms,
                                    );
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

fn build_sorted_routes(
    entries: &[RouteEntry],
    existing_by_url: &HashMap<String, Arc<UpstreamInstance>>,
) -> Vec<DynamicRoute> {
    let mut routes: Vec<DynamicRoute> = entries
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
    // Longest prefix first to prevent shadowing
    routes.sort_by_key(|a| std::cmp::Reverse(a.path_prefix.len()));
    routes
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

/// Audit event aligned 1:1 with `admin-log` consumer (`access-audit-log` topic).
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct GatewayAuditEvent {
    pub message_id: String,
    pub user_id: Option<String>,
    pub username: Option<String>,
    pub access_uri: String,
    pub http_method: String,
    pub required_perm: Option<String>,
    pub ip: String,
    pub user_agent: Option<String>,
    pub status_code: u16,
    pub execution_time: u64,
    pub success: bool,
    pub log_type: String,
    pub service_name: Option<String>,
    pub request_id: String,
    pub query_string: Option<String>,
    pub error_message: Option<String>,
}

#[async_trait]
pub trait AuditLogSink: Send + Sync {
    async fn publish(&self, topic: &str, event: &GatewayAuditEvent) -> Result<(), String>;
}

/// Equivalent to `AuditLogSender`: non-blocking emitter with 10,000-capacity bounded retry queue.
#[derive(Clone)]
pub struct AuditLogSender {
    enabled: bool,
    topic: String,
    sink: Option<Arc<dyn AuditLogSink>>,
    retry_queue: Arc<Mutex<VecDeque<GatewayAuditEvent>>>,
}

impl AuditLogSender {
    pub fn new(
        enabled: bool,
        topic: impl Into<String>,
        sink: Option<Arc<dyn AuditLogSink>>,
    ) -> Self {
        Self {
            enabled,
            topic: topic.into(),
            sink,
            retry_queue: Arc::new(Mutex::new(VecDeque::new())),
        }
    }

    pub async fn send(&self, event: GatewayAuditEvent) {
        if !self.enabled {
            return;
        }
        if let Some(ref sink) = self.sink {
            if let Err(err) = sink.publish(&self.topic, &event).await {
                warn!(
                    topic = %self.topic,
                    message_id = %event.message_id,
                    error = %err,
                    "audit log publish failed, enqueueing for retry"
                );
                let mut q = self.retry_queue.lock().await;
                if q.len() >= AUDIT_RETRY_QUEUE_CAPACITY {
                    q.pop_front();
                    warn!("audit retry queue full (10000), dropped oldest event");
                }
                q.push_back(event);
            }
        } else {
            info!(
                topic = %self.topic,
                message_id = %event.message_id,
                log_type = %event.log_type,
                service_name = ?event.service_name,
                method = %event.http_method,
                uri = %event.access_uri,
                status = event.status_code,
                execution_time_ms = event.execution_time,
                request_id = %event.request_id,
                "audit log dispatched"
            );
        }
    }

    pub fn start_retry_task(&self) -> Option<JoinHandle<()>> {
        if !self.enabled || self.sink.is_none() {
            return None;
        }
        let sender = self.clone();
        Some(tokio::spawn(async move {
            let mut ticker = tokio::time::interval(Duration::from_secs(5));
            loop {
                ticker.tick().await;
                let Some(ref sink) = sender.sink else {
                    continue;
                };
                for _ in 0..100 {
                    let next_event = {
                        let mut q = sender.retry_queue.lock().await;
                        q.pop_front()
                    };
                    let Some(ev) = next_event else {
                        break;
                    };
                    if let Err(err) = sink.publish(&sender.topic, &ev).await {
                        warn!(error = %err, "audit retry failed, re-queueing");
                        let mut q = sender.retry_queue.lock().await;
                        if q.len() < AUDIT_RETRY_QUEUE_CAPACITY {
                            q.push_front(ev);
                        }
                        break;
                    }
                }
            }
        }))
    }
}

/// In-memory sliding window rate limiter keyed by `user:<userId>` or client IP.
#[derive(Debug, Default)]
pub struct SlidingWindowLimiter {
    buckets: Mutex<HashMap<String, VecDeque<Instant>>>,
    calls: AtomicUsize,
}

impl SlidingWindowLimiter {
    pub async fn allow(&self, key: &str, max_requests: usize, window_secs: u64) -> bool {
        let now = Instant::now();
        let window = Duration::from_secs(window_secs.max(1));
        let mut guard = self.buckets.lock().await;

        let n = self.calls.fetch_add(1, Ordering::Relaxed) + 1;
        if n % 256 == 0 || guard.len() > 1024 {
            guard.retain(|_, q| {
                while let Some(&front) = q.front() {
                    if now.duration_since(front) >= window {
                        q.pop_front();
                    } else {
                        break;
                    }
                }
                !q.is_empty()
            });
        }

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

#[derive(Debug, Clone)]
struct AuthCheckIdentity {
    user_id: String,
    username: String,
    tenant_id: String,
    roles: Vec<String>,
    required_perm: Option<String>,
}

#[derive(Clone)]
pub struct GatewayState {
    pub config: Arc<GatewayConfig>,
    pub http_client: reqwest::Client,
    pub stream_http_client: reqwest::Client,
    pub auth_client: reqwest::Client,
    pub trusted_proxies: Arc<Vec<IpCidr>>,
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

        let stream_http_client = reqwest::Client::builder()
            .connect_timeout(Duration::from_secs(10))
            .build()
            .map_err(|e| GatewayError::Internal(format!("failed to build stream http client: {}", e)))?;

        let auth_client = reqwest::Client::builder()
            .connect_timeout(Duration::from_secs(config.auth.connect_timeout_secs.max(1)))
            .timeout(Duration::from_secs(config.auth.response_timeout_secs.max(1)))
            .build()
            .map_err(|e| GatewayError::Internal(format!("failed to build auth client: {}", e)))?;

        let trusted_proxies: Vec<IpCidr> = config
            .security
            .trusted_proxies
            .iter()
            .filter_map(|s| IpCidr::parse(s))
            .collect();

        let sm4 = if config.security.sm4_enabled {
            Some(Arc::new(Sm4Codec::from_hex(
                &config.security.sm4_key_hex,
                config.security.require_sm4_mac,
            )?))
        } else {
            None
        };

        let resolved_sink = sink.or_else(|| {
            config
                .audit_mq
                .ingest_url
                .as_ref()
                .filter(|u| !u.trim().is_empty())
                .map(|url| {
                    Arc::new(HttpAuditLogSink::new(
                        http_client.clone(),
                        url.clone(),
                        config.internal_token.clone(),
                    )) as Arc<dyn AuditLogSink>
                })
        });

        let signer = Arc::new(IdentitySigner::new(config.internal_token.clone()));
        let limiter = Arc::new(SlidingWindowLimiter::default());
        let load_balancer = Arc::new(DynamicLoadBalancer::new(
            config.load_balancer.clone(),
            &config.routes,
            provider,
        ));
        let audit_sender = Arc::new(AuditLogSender::new(
            config.audit_mq.enabled,
            config.audit_mq.topic.clone(),
            resolved_sink,
        ));

        Ok(Self {
            config: Arc::new(config),
            http_client,
            stream_http_client,
            auth_client,
            trusted_proxies: Arc::new(trusted_proxies),
            signer,
            sm4,
            limiter,
            load_balancer,
            audit_sender,
        })
    }

    pub fn start_background_tasks(&self) -> Vec<JoinHandle<()>> {
        let mut handles = self
            .load_balancer
            .start_background_tasks(self.http_client.clone());
        if let Some(h) = self.audit_sender.start_retry_task() {
            handles.push(h);
        }
        handles
    }

    /// Calls `admin-auth` `POST /api/auth/check` with `{"path","method"}` and internal auth headers.
    async fn check_auth_remote(
        &self,
        path: &str,
        method: &Method,
        auth_header: &str,
        client_ip: &str,
        request_id: &str,
    ) -> Result<AuthCheckIdentity, GatewayError> {
        let body = serde_json::json!({
            "path": path,
            "method": method.as_str(),
        });

        let mut req_builder = self
            .auth_client
            .post(&self.config.auth.check_url)
            .header(AUTHORIZATION, auth_header)
            .header("X-Gateway-Verified", "1")
            .header("X-Real-IP", client_ip)
            .header("X-Request-Id", request_id)
            .json(&body);

        if !self.config.internal_token.is_empty() {
            req_builder = req_builder.header("X-Internal-Token", &self.config.internal_token);
        }

        let resp = req_builder.send().await.map_err(|e| {
            warn!(error = %e, "admin-auth /api/auth/check call failed");
            if e.is_timeout() {
                GatewayError::GatewayTimeout("auth timeout".to_string())
            } else {
                GatewayError::ServiceUnavailable("auth unavailable".to_string())
            }
        })?;

        let status = resp.status();
        let text = resp.text().await.unwrap_or_default();
        let json: serde_json::Value =
            serde_json::from_str(&text).unwrap_or(serde_json::Value::Null);

        if status == StatusCode::UNAUTHORIZED {
            let msg = extract_error_msg(&json).unwrap_or_else(|| "未认证或令牌已失效".to_string());
            return Err(GatewayError::Unauthorized(msg));
        }
        if status == StatusCode::FORBIDDEN {
            let msg = extract_error_msg(&json).unwrap_or_else(|| "无访问权限".to_string());
            return Err(GatewayError::Forbidden(msg));
        }
        if !status.is_success() {
            warn!(status = %status, "admin-auth returned unexpected status");
            return Err(GatewayError::ServiceUnavailable("auth error".to_string()));
        }

        if let Some(code) = json.get("code").and_then(|c| c.as_i64()) {
            if code != 200 {
                let msg = extract_error_msg(&json).unwrap_or_else(|| "认证校验未通过".to_string());
                return if code == 403 {
                    Err(GatewayError::Forbidden(msg))
                } else if code == 503 {
                    Err(GatewayError::ServiceUnavailable(msg))
                } else {
                    Err(GatewayError::Unauthorized(msg))
                };
            }
        }

        let data = json.get("data").unwrap_or(&json);
        if data.get("allowed").and_then(|v| v.as_bool()) == Some(false)
            || data.get("passed").and_then(|v| v.as_bool()) == Some(false)
        {
            let msg = extract_error_msg(data)
                .or_else(|| extract_error_msg(&json))
                .unwrap_or_else(|| "无访问权限".to_string());
            return Err(GatewayError::Forbidden(msg));
        }

        let user_id = value_to_string(data.get("userId").or_else(|| data.get("id")))
            .ok_or_else(|| GatewayError::Unauthorized("认证响应缺少用户标识".to_string()))?;
        let username = value_to_string(data.get("username").or_else(|| data.get("operatorName")))
            .unwrap_or_else(|| user_id.clone());
        let tenant_id = value_to_string(data.get("tenantId")).unwrap_or_else(|| "1".to_string());
        let required_perm = value_to_string(data.get("requiredPerm"));
        let roles = extract_roles(data.get("roles").or_else(|| data.get("aclRoles")));

        Ok(AuthCheckIdentity {
            user_id,
            username,
            tenant_id,
            roles,
            required_perm,
        })
    }
}

fn value_to_string(v: Option<&serde_json::Value>) -> Option<String> {
    match v? {
        serde_json::Value::String(s) if !s.trim().is_empty() => Some(s.trim().to_string()),
        serde_json::Value::Number(n) => Some(n.to_string()),
        _ => None,
    }
}

fn extract_error_msg(v: &serde_json::Value) -> Option<String> {
    value_to_string(v.get("message").or_else(|| v.get("msg")).or_else(|| v.get("reason")))
}

fn extract_roles(v: Option<&serde_json::Value>) -> Vec<String> {
    match v {
        Some(serde_json::Value::Array(arr)) => arr
            .iter()
            .filter_map(|item| value_to_string(Some(item)))
            .collect(),
        Some(serde_json::Value::String(s)) => s
            .split(',')
            .map(|r| r.trim().to_string())
            .filter(|r| !r.is_empty())
            .collect(),
        _ => Vec::new(),
    }
}

/// Core gateway pipeline middleware implementing 1:1 Java `admin-gateway` filters.
pub async fn gateway_pipeline_middleware(
    State(state): State<GatewayState>,
    mut req: Request<Body>,
    next: Next,
) -> Response {
    let started = Instant::now();
    let method = req.method().clone();
    let raw_path = req.uri().path().to_string();
    let raw_query = req.uri().query().map(|q| q.to_string());
    let sanitized_query = raw_query
        .as_deref()
        .map(sanitize_query_string)
        .filter(|s| !s.is_empty());
    let user_agent = req
        .headers()
        .get(USER_AGENT)
        .and_then(|v| v.to_str().ok())
        .map(|s| s.to_string());

    let request_id = req
        .headers()
        .get(HEADER_REQUEST_ID)
        .or_else(|| req.headers().get(HEADER_TRACE_ID))
        .and_then(|v| v.to_str().ok())
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| Uuid::new_v4().to_string());

    let remote_addr = req
        .extensions()
        .get::<axum::extract::ConnectInfo<SocketAddr>>()
        .map(|ci| ci.0);
    let client_ip = ClientIpUtil::extract(req.headers(), remote_addr, &state.trusted_proxies);

    // 0. Always strip spoofable identity & gateway marker headers on every request (including whitelist)
    IdentitySigner::strip_spoofed_identity_headers(req.headers_mut());
    GatewayMarker::strip_spoofed(req.headers_mut());

    let matched_service = state
        .load_balancer
        .find_route(&raw_path)
        .map(|r| r.id);

    let mut user_id: Option<String> = None;
    let mut username: Option<String> = None;
    let mut required_perm: Option<String> = None;

    let result: Result<Response, (GatewayError, &'static str)> = async {
        let safe_path = PathGuardUtils::decode_and_validate(&raw_path)
            .map_err(|e| (e, "ACCESS"))?;

        let method_ok = state
            .config
            .security
            .allowed_methods
            .iter()
            .any(|m| m.eq_ignore_ascii_case(method.as_str()));
        if !method_ok {
            let allow = state.config.security.allowed_methods.join(", ");
            return Err((
                GatewayError::MethodNotAllowed {
                    message: format!("不支持的HTTP方法: {}", method),
                    allow,
                },
                "ACCESS",
            ));
        }

        if state.config.security.csrf_enabled {
            CsrfChecker::check(
                &method,
                req.headers(),
                state.config.security.allow_null_origin,
            )
            .map_err(|e| (e, "ACCESS"))?;
        }
        if state.config.security.xss_enabled {
            if let Some(ref q) = raw_query {
                BodyXssChecker::check_query(q).map_err(|e| (e, "ACCESS"))?;
            }
            BodyXssChecker::check_headers(req.headers()).map_err(|e| (e, "ACCESS"))?;
        }
        if state.config.security.ssrf_enabled {
            for hdr_name in ["x-target-url", "x-callback-url"] {
                if let Some(val) = req.headers().get(hdr_name).and_then(|v| v.to_str().ok()) {
                    SsrfGuard::check_url_like_value(
                        val,
                        &state.config.security.ssrf_allowed_hosts,
                    )
                    .map_err(|e| (e, "ACCESS"))?;
                }
            }
        }

        let is_local_health = safe_path == "/health" || safe_path == "/actuator/health";
        if state.config.auth.enabled
            && method != Method::OPTIONS
            && !is_local_health
            && !state.config.auth.is_whitelisted(&safe_path)
        {
            let auth_header = req
                .headers()
                .get(&state.config.auth.token_header)
                .and_then(|v| v.to_str().ok())
                .map(str::trim)
                .filter(|s| !s.is_empty())
                .ok_or_else(|| {
                    (
                        GatewayError::Unauthorized("缺少认证令牌".to_string()),
                        "AUTH_FAILURE",
                    )
                })?;

            if !has_valid_bearer_prefix(auth_header) {
                return Err((
                    GatewayError::Unauthorized("认证令牌格式错误，需要Bearer前缀".to_string()),
                    "AUTH_FAILURE",
                ));
            }

            let identity = state
                .check_auth_remote(&safe_path, &method, auth_header, &client_ip, &request_id)
                .await
                .map_err(|e| {
                    let log_type = match e {
                        GatewayError::Unauthorized(_) | GatewayError::Forbidden(_) => {
                            "AUTH_FAILURE"
                        }
                        _ => "ACCESS",
                    };
                    (e, log_type)
                })?;

            user_id = Some(identity.user_id.clone());
            username = Some(identity.username.clone());
            required_perm = identity.required_perm.clone();

            state
                .signer
                .inject_signed_identity(
                    req.headers_mut(),
                    &identity.user_id,
                    &identity.username,
                    &identity.tenant_id,
                    &identity.roles,
                )
                .map_err(|e| (e, "ACCESS"))?;
        }

        if state.config.rate_limiter.enabled {
            let rate_key = user_id
                .as_deref()
                .map(|uid| format!("user:{}", uid))
                .unwrap_or_else(|| client_ip.clone());
            let allowed = state
                .limiter
                .allow(
                    &rate_key,
                    state.config.rate_limiter.replenish_rate,
                    state.config.rate_limiter.window_seconds,
                )
                .await;
            if !allowed {
                return Err((
                    GatewayError::TooManyRequests("请求过于频繁，请稍后重试".to_string()),
                    "ACCESS",
                ));
            }
        }

        let content_type_str = req
            .headers()
            .get(CONTENT_TYPE)
            .and_then(|v| v.to_str().ok())
            .map(|s| s.to_ascii_lowercase())
            .unwrap_or_default();
        let is_multipart = content_type_str.starts_with("multipart/form-data");

        let has_declared_body = req
            .headers()
            .get(CONTENT_LENGTH)
            .and_then(|v| v.to_str().ok())
            .and_then(|s| s.parse::<usize>().ok())
            .map(|n| n > 0)
            .unwrap_or(false)
            || req
                .headers()
                .get(TRANSFER_ENCODING)
                .and_then(|v| v.to_str().ok())
                .map(|s| s.to_ascii_lowercase().contains("chunked"))
                .unwrap_or(false);

        let sm4_method_eligible = matches!(method, Method::POST | Method::PUT)
            || (matches!(method, Method::DELETE | Method::PATCH) && has_declared_body);
        let need_sm4_decrypt = state.config.security.sm4_enabled
            && !is_multipart
            && sm4_method_eligible
            && !state.config.security.is_sm4_whitelisted(&safe_path);

        let need_body_xss = state.config.security.xss_enabled
            && !is_multipart
            && matches!(method, Method::POST | Method::PUT | Method::PATCH)
            && !BodyXssChecker::is_body_whitelisted(
                &safe_path,
                &state.config.security.xss_body_whitelist_prefixes,
            );

        if need_sm4_decrypt || need_body_xss {
            let max_bytes = state
                .config
                .security
                .sm4_max_request_bytes
                .min(state.config.security.xss_body_max_bytes);
            let (mut parts, body) = req.into_parts();
            let collected = axum::body::to_bytes(body, max_bytes)
                .await
                .map_err(|_| {
                    (
                        GatewayError::PayloadTooLarge("请求体超过10MB最大限制".to_string()),
                        "ACCESS",
                    )
                })?;

            let plain_bytes: Bytes = if need_sm4_decrypt {
                let encrypt_type = parts
                    .headers
                    .get("x-encrypt-type")
                    .and_then(|v| v.to_str().ok())
                    .map(|s| s.trim().to_ascii_uppercase());

                match encrypt_type.as_deref() {
                    Some("SM4+BASE64") | Some("SM4") => {
                        let is_base64 = encrypt_type.as_deref() == Some("SM4+BASE64");
                        if !collected.is_empty() {
                            let sm4 = state.sm4.as_ref().ok_or_else(|| {
                                (
                                    GatewayError::Internal("SM4 codec not initialized".to_string()),
                                    "ACCESS",
                                )
                            })?;
                            let decrypted = sm4
                                .decrypt_payload(&collected, is_base64)
                                .map_err(|e| (e, "ACCESS"))?;
                            parts.headers.insert(
                                CONTENT_TYPE,
                                HeaderValue::from_static("application/json;charset=UTF-8"),
                            );
                            parts.headers.remove(CONTENT_LENGTH);
                            parts.headers.remove("x-encrypt-type");
                            Bytes::from(decrypted)
                        } else {
                            collected
                        }
                    }
                    Some(_) => {
                        return Err((
                            GatewayError::BadRequest("不支持的X-Encrypt-Type加密类型".to_string()),
                            "ACCESS",
                        ));
                    }
                    None => {
                        if state.config.security.require_sm4_encryption && !collected.is_empty() {
                            return Err((
                                GatewayError::BadRequest("请求体必须使用SM4加密传输".to_string()),
                                "ACCESS",
                            ));
                        }
                        collected
                    }
                }
            } else {
                collected
            };

            if need_body_xss {
                BodyXssChecker::check_body(
                    &plain_bytes,
                    state.config.security.xss_body_scan_limit_bytes,
                )
                .map_err(|e| (e, "ACCESS"))?;
            }

            req = Request::from_parts(parts, Body::from(plain_bytes));
        }

        GatewayMarker::apply(
            req.headers_mut(),
            &state.config.internal_token,
            &request_id,
            &client_ip,
        );

        let mut response = next.run(req).await;
        DownloadSecurityHeaders::apply(response.headers_mut());
        Ok(response)
    }
    .await;

    let execution_time = started.elapsed().as_millis() as u64;
    let should_audit = method != Method::OPTIONS
        && !PathGuardUtils::matches_segment_prefix(&raw_path, "/actuator");

    match result {
        Ok(resp) => {
            let status_code = resp.status().as_u16();
            if should_audit {
                let success = status_code < 400;
                state
                    .audit_sender
                    .send(GatewayAuditEvent {
                        message_id: Uuid::new_v4().to_string(),
                        user_id,
                        username,
                        access_uri: raw_path,
                        http_method: method.to_string(),
                        required_perm,
                        ip: client_ip,
                        user_agent,
                        status_code,
                        execution_time,
                        success,
                        log_type: "ACCESS".to_string(),
                        service_name: matched_service,
                        request_id,
                        query_string: sanitized_query,
                        error_message: None,
                    })
                    .await;
            }
            resp
        }
        Err((err, log_type)) => {
            let (status, _) = err.status_and_code();
            let err_msg = err.public_message();
            if should_audit {
                state
                    .audit_sender
                    .send(GatewayAuditEvent {
                        message_id: Uuid::new_v4().to_string(),
                        user_id,
                        username,
                        access_uri: raw_path,
                        http_method: method.to_string(),
                        required_perm,
                        ip: client_ip,
                        user_agent,
                        status_code: status.as_u16(),
                        execution_time,
                        success: false,
                        log_type: log_type.to_string(),
                        service_name: matched_service,
                        request_id,
                        query_string: sanitized_query,
                        error_message: Some(err_msg),
                    })
                    .await;
            }
            err.into_response()
        }
    }
}

/// Reverse proxy handler matching routes from `ArcSwap` snapshot with dynamic load balancing,
/// SSE streaming passthrough, and selective SM4 response encryption.
pub async fn proxy_handler(
    State(state): State<GatewayState>,
    req: Request<Body>,
) -> Result<Response, GatewayError> {
    let path = req.uri().path().to_string();
    let matched_route = state
        .load_balancer
        .find_route(&path)
        .ok_or_else(|| GatewayError::NotFound("请求的资源不存在".to_string()))?;

    let now_ms = Utc::now().timestamp_millis();
    let instance = matched_route
        .pick_instance(now_ms)
        .ok_or_else(|| GatewayError::ServiceUnavailable("no available upstream".to_string()))?;

    let _conn_guard = ActiveConnGuard::new(instance.clone());

    let forward_path = if matched_route.strip_prefix {
        let stripped = path
            .strip_prefix(&matched_route.path_prefix)
            .unwrap_or(&path);
        if stripped.is_empty() {
            "/".to_string()
        } else {
            stripped.to_string()
        }
    } else {
        path.clone()
    };

    let query = req
        .uri()
        .query()
        .map(|q| format!("?{}", q))
        .unwrap_or_default();
    let target_url = format!("{}{}{}", instance.url, forward_path, query);

    let should_consider_sm4_resp = state.config.security.sm4_enabled
        && state.sm4.is_some()
        && state.config.security.should_encrypt_response_path(&path);

    let method = req.method().clone();
    let headers = req.headers().clone();
    let use_stream_client = is_streaming_request(&path, &headers);
    let body_bytes = axum::body::to_bytes(req.into_body(), 20 * 1024 * 1024)
        .await
        .map_err(|_| GatewayError::PayloadTooLarge("请求体超过最大限制".to_string()))?;

    let client = if use_stream_client {
        &state.stream_http_client
    } else {
        &state.http_client
    };
    let mut upstream_req = client.request(method, &target_url);
    for (name, value) in headers.iter() {
        if name == HOST || name == CONTENT_LENGTH {
            continue;
        }
        if should_consider_sm4_resp && name == ACCEPT_ENCODING {
            continue;
        }
        upstream_req = upstream_req.header(name, value);
    }
    upstream_req = upstream_req.body(body_bytes);

    let upstream_resp = upstream_req.send().await.map_err(|e| {
        warn!(route = %matched_route.id, error = %e, "upstream proxy error");
        let err_now_ms = Utc::now().timestamp_millis();
        instance.record_failure(
            state.config.load_balancer.failure_threshold,
            state.config.load_balancer.circuit_cooldown_secs,
            err_now_ms,
        );
        if e.is_timeout() {
            GatewayError::GatewayTimeout("upstream timeout".to_string())
        } else {
            GatewayError::ServiceUnavailable("upstream unreachable".to_string())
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
    let resp_content_type = resp_headers
        .get(CONTENT_TYPE)
        .and_then(|v| v.to_str().ok());
    let declared_len = resp_headers
        .get(CONTENT_LENGTH)
        .and_then(|v| v.to_str().ok())
        .and_then(|s| s.parse::<usize>().ok());

    let encrypt_this_response = should_consider_sm4_resp
        && Sm4Codec::should_encrypt_content_type(resp_content_type)
        && declared_len
            .map(|n| n > 0 && n <= state.config.security.sm4_max_response_bytes)
            .unwrap_or(true);

    let mut builder = Response::builder().status(status);
    if !encrypt_this_response {
        if let Some(out_headers) = builder.headers_mut() {
            copy_response_headers(&resp_headers, out_headers, false);
            apply_sse_headers(out_headers, resp_content_type);
            DownloadSecurityHeaders::apply(out_headers);
        }
        return builder
            .body(Body::from_stream(upstream_resp.bytes_stream()))
            .map_err(|e| GatewayError::Internal(format!("failed building stream response: {}", e)));
    }

    let resp_bytes = upstream_resp
        .bytes()
        .await
        .map_err(|_| GatewayError::ServiceUnavailable("failed reading upstream body".to_string()))?;

    if resp_bytes.is_empty() || resp_bytes.len() > state.config.security.sm4_max_response_bytes {
        if let Some(out_headers) = builder.headers_mut() {
            copy_response_headers(&resp_headers, out_headers, false);
            DownloadSecurityHeaders::apply(out_headers);
        }
        return builder
            .body(Body::from(resp_bytes))
            .map_err(|e| GatewayError::Internal(format!("failed building response: {}", e)));
    }

    let sm4 = state
        .sm4
        .as_ref()
        .ok_or_else(|| GatewayError::Internal("SM4 codec missing".to_string()))?;
    let encrypted_b64 = sm4.encrypt_to_base64(&resp_bytes)?;

    if let Some(out_headers) = builder.headers_mut() {
        copy_response_headers(&resp_headers, out_headers, true);
        out_headers.insert(
            CONTENT_TYPE,
            HeaderValue::from_static("text/plain;charset=UTF-8"),
        );
        out_headers.insert(
            HeaderName::from_static("x-encrypt-type"),
            HeaderValue::from_static("SM4+BASE64"),
        );
        DownloadSecurityHeaders::apply(out_headers);
    }

    builder
        .body(Body::from(Bytes::from(encrypted_b64)))
        .map_err(|e| GatewayError::Internal(format!("failed building encrypted response: {}", e)))
}

fn copy_response_headers(src: &HeaderMap, dst: &mut HeaderMap, strip_encoding: bool) {
    for (k, v) in src.iter() {
        if k == TRANSFER_ENCODING || k == CONTENT_LENGTH {
            continue;
        }
        if strip_encoding && (k == CONTENT_ENCODING || k == CONTENT_TYPE) {
            continue;
        }
        dst.append(k, v.clone());
    }
}

/// Health check endpoint for Docker / K8s probes.
pub async fn health_handler() -> impl IntoResponse {
    Json(ApiResponse::ok(
        serde_json::json!({ "status": "UP", "service": "ai-gateway" }),
    ))
}

/// Equivalent to `GatewayExceptionHandler`: fallback handler for 404/unmatched routes.
pub async fn fallback_handler() -> impl IntoResponse {
    GatewayError::NotFound("请求的资源不存在".to_string())
}

fn has_valid_bearer_prefix(raw: &str) -> bool {
    let trimmed = raw.trim();
    trimmed.len() > 7
        && trimmed[..7].eq_ignore_ascii_case("bearer ")
        && !trimmed[7..].trim().is_empty()
}

fn is_streaming_request(path: &str, headers: &HeaderMap) -> bool {
    let accept_sse = headers
        .get(axum::http::header::ACCEPT)
        .and_then(|v| v.to_str().ok())
        .map(|s| s.to_ascii_lowercase().contains("text/event-stream"))
        .unwrap_or(false);
    if accept_sse {
        return true;
    }
    let lower = path.to_ascii_lowercase();
    lower.contains("/stream")
        || lower.contains("/sse")
        || lower.contains("/export")
        || lower.contains("/download")
        || lower.contains("/file")
        || lower.contains("/chat")
        || lower.contains("/completions")
}

/// 对齐 Java `SseHeaderFilter`：当上游返回 `text/event-stream` 时注入防代理缓冲头，
/// 避免 Nginx / 网关缓冲导致流式输出卡顿。
fn apply_sse_headers(headers: &mut HeaderMap, content_type: Option<&str>) {
    if let Some(ct) = content_type {
        if ct.to_ascii_lowercase().contains("text/event-stream") {
            headers.insert(
                HeaderName::from_static("cache-control"),
                HeaderValue::from_static("no-cache"),
            );
            headers.insert(
                HeaderName::from_static("x-accel-buffering"),
                HeaderValue::from_static("no"),
            );
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn sse_headers_injected_only_for_event_stream() {
        let mut h = HeaderMap::new();
        apply_sse_headers(&mut h, Some("text/event-stream;charset=UTF-8"));
        assert_eq!(h.get("cache-control").unwrap(), "no-cache");
        assert_eq!(h.get("x-accel-buffering").unwrap(), "no");

        let mut h2 = HeaderMap::new();
        apply_sse_headers(&mut h2, Some("application/json"));
        assert!(h2.get("x-accel-buffering").is_none());
    }

    #[test]
    fn default_routes_includes_overview_and_bearer_validation() {
        let routes = default_routes();
        assert!(routes.iter().any(|r| r.path_prefix == "/api/overview"));
        assert!(has_valid_bearer_prefix("Bearer tok123"));
        assert!(has_valid_bearer_prefix("bearer tok123"));
        assert!(!has_valid_bearer_prefix("Bearer "));
        assert!(!has_valid_bearer_prefix("tok123"));
    }
}
