use axum::extract::Request;
use axum::http::HeaderMap;
use axum::middleware::Next;
use axum::response::Response;
use chrono::Utc;
use gateway_kernel::{
    constant_time_eq, GatewayError, IdentitySigner, HEADER_GATEWAY_VERIFIED,
    HEADER_INTERNAL_TOKEN, HEADER_TENANT_ID, HEADER_TENANT_SIG, HEADER_USER_ID, HEADER_USER_SIG,
    HEADER_USER_TS,
};
use redis::aio::ConnectionManager;
use redis::AsyncCommands;
use serde::{Deserialize, Serialize};
use sqlx::postgres::PgPoolOptions;
use sqlx::PgPool;
use std::time::Duration;
use tracing::info;

#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DatabaseConfig {
    pub url: String,
    #[serde(default = "default_max_connections")]
    pub max_connections: u32,
    #[serde(default = "default_min_connections")]
    pub min_connections: u32,
    #[serde(default = "default_acquire_timeout_secs")]
    pub acquire_timeout_secs: u64,
}

fn default_max_connections() -> u32 {
    20
}
fn default_min_connections() -> u32 {
    2
}
fn default_acquire_timeout_secs() -> u64 {
    5
}

impl Default for DatabaseConfig {
    fn default() -> Self {
        Self {
            url: "postgres://postgres:postgres@127.0.0.1:5432/aidemo".to_string(),
            max_connections: default_max_connections(),
            min_connections: default_min_connections(),
            acquire_timeout_secs: default_acquire_timeout_secs(),
        }
    }
}

#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct RedisConfig {
    pub url: String,
    #[serde(default = "default_redis_prefix")]
    pub key_prefix: String,
}

fn default_redis_prefix() -> String {
    "aidemo:".to_string()
}

impl Default for RedisConfig {
    fn default() -> Self {
        Self {
            url: "redis://127.0.0.1:6379/0".to_string(),
            key_prefix: default_redis_prefix(),
        }
    }
}

#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct InternalAuthConfig {
    #[serde(default = "default_true")]
    pub enabled: bool,
    pub internal_token: String,
    #[serde(default = "default_max_skew_ms")]
    pub max_timestamp_skew_ms: i64,
}

fn default_true() -> bool {
    true
}
fn default_max_skew_ms() -> i64 {
    300_000
}

impl Default for InternalAuthConfig {
    fn default() -> Self {
        Self {
            enabled: true,
            internal_token: "replace-aidemo-internal-token-in-prod".to_string(),
            max_timestamp_skew_ms: default_max_skew_ms(),
        }
    }
}

pub async fn create_pg_pool(cfg: &DatabaseConfig) -> Result<PgPool, GatewayError> {
    let pool = PgPoolOptions::new()
        .max_connections(cfg.max_connections.max(1))
        .min_connections(cfg.min_connections)
        .acquire_timeout(Duration::from_secs(cfg.acquire_timeout_secs.max(1)))
        .connect(&cfg.url)
        .await
        .map_err(|e| GatewayError::Internal(format!("postgres connect failed: {}", e)))?;
    info!("postgres connection pool initialized");
    Ok(pool)
}

pub async fn create_redis_manager(cfg: &RedisConfig) -> Result<ConnectionManager, GatewayError> {
    let client = redis::Client::open(cfg.url.as_str())
        .map_err(|e| GatewayError::Internal(format!("redis client init failed: {}", e)))?;
    let mgr = ConnectionManager::new(client)
        .await
        .map_err(|e| GatewayError::Internal(format!("redis connect failed: {}", e)))?;
    info!("redis connection manager initialized");
    Ok(mgr)
}

/// Shared Redis helper for distributed locks, token blacklists, and cache invalidation.
#[derive(Clone)]
pub struct RedisHelper {
    pub manager: ConnectionManager,
    pub prefix: String,
}

impl RedisHelper {
    pub fn new(manager: ConnectionManager, prefix: impl Into<String>) -> Self {
        Self {
            manager,
            prefix: prefix.into(),
        }
    }

    fn key(&self, k: &str) -> String {
        format!("{}{}", self.prefix, k)
    }

    pub async fn get_string(&self, k: &str) -> Result<Option<String>, GatewayError> {
        let mut conn = self.manager.clone();
        conn.get(self.key(k))
            .await
            .map_err(|e| GatewayError::Internal(format!("redis get failed: {}", e)))
    }

    pub async fn set_ex(&self, k: &str, val: &str, ttl_secs: u64) -> Result<(), GatewayError> {
        let mut conn = self.manager.clone();
        let _: () = conn
            .set_ex(self.key(k), val, ttl_secs.max(1))
            .await
            .map_err(|e| GatewayError::Internal(format!("redis set_ex failed: {}", e)))?;
        Ok(())
    }

    pub async fn exists(&self, k: &str) -> Result<bool, GatewayError> {
        let mut conn = self.manager.clone();
        conn.exists(self.key(k))
            .await
            .map_err(|e| GatewayError::Internal(format!("redis exists failed: {}", e)))
    }

    pub async fn del(&self, k: &str) -> Result<(), GatewayError> {
        let mut conn = self.manager.clone();
        let _: () = conn
            .del(self.key(k))
            .await
            .map_err(|e| GatewayError::Internal(format!("redis del failed: {}", e)))?;
        Ok(())
    }

    /// Acquires a simple Redis distributed lock using `SET key value NX EX ttl`.
    pub async fn try_lock(&self, lock_key: &str, owner: &str, ttl_secs: u64) -> Result<bool, GatewayError> {
        let mut conn = self.manager.clone();
        let res: Option<String> = redis::cmd("SET")
            .arg(self.key(lock_key))
            .arg(owner)
            .arg("NX")
            .arg("EX")
            .arg(ttl_secs.max(1))
            .query_async(&mut conn)
            .await
            .map_err(|e| GatewayError::Internal(format!("redis try_lock failed: {}", e)))?;
        Ok(res.as_deref() == Some("OK"))
    }
}

/// Verified caller identity extracted from gateway-signed headers (`ServletRequestUtil` equivalent).
#[derive(Debug, Clone)]
pub struct VerifiedCaller {
    pub user_id: String,
    pub username: String,
    pub tenant_id: String,
    pub roles: Vec<String>,
}

/// Verifies `X-Internal-Token` and `X-Gateway-Verified: 1` for internal service-to-service endpoints.
pub fn verify_internal_token(headers: &HeaderMap, cfg: &InternalAuthConfig) -> Result<(), GatewayError> {
    if !cfg.enabled {
        return Ok(());
    }
    let verified = headers
        .get(HEADER_GATEWAY_VERIFIED)
        .and_then(|v| v.to_str().ok())
        .map(|s| s.trim() == "1")
        .unwrap_or(false);
    let token = headers
        .get(HEADER_INTERNAL_TOKEN)
        .and_then(|v| v.to_str().ok())
        .map(str::trim)
        .unwrap_or("");

    if !verified || !constant_time_eq(token.as_bytes(), cfg.internal_token.as_bytes()) {
        return Err(GatewayError::Forbidden("内部服务认证失败".to_string()));
    }
    Ok(())
}

/// Verifies `X-User-Sig` and `X-Tenant-Sig` HMAC-SHA256 signatures injected by `ai-gateway`.
pub fn extract_verified_caller(
    headers: &HeaderMap,
    cfg: &InternalAuthConfig,
) -> Result<VerifiedCaller, GatewayError> {
    verify_internal_token(headers, cfg)?;

    let user_id = headers
        .get(HEADER_USER_ID)
        .and_then(|v| v.to_str().ok())
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .ok_or_else(|| GatewayError::Unauthorized("缺少用户身份标识".to_string()))?;

    let tenant_id = headers
        .get(HEADER_TENANT_ID)
        .and_then(|v| v.to_str().ok())
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .unwrap_or("1");

    let ts_str = headers
        .get(HEADER_USER_TS)
        .and_then(|v| v.to_str().ok())
        .map(str::trim)
        .ok_or_else(|| GatewayError::Unauthorized("缺少身份签名时间戳".to_string()))?;
    let ts: i64 = ts_str
        .parse()
        .map_err(|_| GatewayError::Unauthorized("非法的身份签名时间戳".to_string()))?;

    let now_ms = Utc::now().timestamp_millis();
    if (now_ms - ts).abs() > cfg.max_timestamp_skew_ms {
        return Err(GatewayError::Unauthorized("身份签名已过期".to_string()));
    }

    let user_sig = headers
        .get(HEADER_USER_SIG)
        .and_then(|v| v.to_str().ok())
        .map(str::trim)
        .ok_or_else(|| GatewayError::Unauthorized("缺少用户身份签名".to_string()))?;
    let tenant_sig = headers
        .get(HEADER_TENANT_SIG)
        .and_then(|v| v.to_str().ok())
        .map(str::trim)
        .ok_or_else(|| GatewayError::Unauthorized("缺少租户身份签名".to_string()))?;

    let signer = IdentitySigner::new(cfg.internal_token.clone());
    let expected_user_sig = signer.sign_user(user_id, ts)?;
    let expected_tenant_sig = signer.sign_tenant(user_id, tenant_id, ts)?;

    if !constant_time_eq(expected_user_sig.as_bytes(), user_sig.to_ascii_lowercase().as_bytes())
        || !constant_time_eq(
            expected_tenant_sig.as_bytes(),
            tenant_sig.to_ascii_lowercase().as_bytes(),
        )
    {
        return Err(GatewayError::Unauthorized("身份签名校验失败".to_string()));
    }

    let username = headers
        .get("x-username")
        .and_then(|v| v.to_str().ok())
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| user_id.to_string());

    let roles = headers
        .get("x-acl-roles")
        .and_then(|v| v.to_str().ok())
        .map(|s| {
            s.split(',')
                .map(|r| r.trim().to_string())
                .filter(|r| !r.is_empty())
                .collect()
        })
        .unwrap_or_default();

    Ok(VerifiedCaller {
        user_id: user_id.to_string(),
        username,
        tenant_id: tenant_id.to_string(),
        roles,
    })
}

/// Axum middleware enforcing `X-Internal-Token` + `X-Gateway-Verified: 1` on protected internal routes.
pub async fn require_internal_token_middleware(
    axum::extract::State(cfg): axum::extract::State<InternalAuthConfig>,
    req: Request,
    next: Next,
) -> Result<Response, GatewayError> {
    verify_internal_token(req.headers(), &cfg)?;
    Ok(next.run(req).await)
}
