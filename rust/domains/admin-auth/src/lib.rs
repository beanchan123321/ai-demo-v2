use admin_infra::{verify_internal_token, InternalAuthConfig, RedisHelper};
use axum::extract::State;
use axum::http::HeaderMap;
use axum::routing::{get, post};
use axum::{Json, Router};
use chrono::Utc;
use gateway_kernel::{bytes_to_lower_hex, ApiResponse, GatewayError};
use jsonwebtoken::{decode, encode, DecodingKey, EncodingKey, Header, Validation};
use moka::future::Cache;
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use sqlx::{PgPool, Row};
use std::sync::Arc;
use std::time::Duration;
use tracing::{debug, warn};
use uuid::Uuid;

#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct AuthDomainConfig {
    pub jwt_secret: String,
    #[serde(default = "default_access_ttl_secs")]
    pub access_token_ttl_secs: u64,
    #[serde(default = "default_refresh_ttl_secs")]
    pub refresh_token_ttl_secs: u64,
    #[serde(default = "default_rbac_cache_ttl_secs")]
    pub rbac_cache_ttl_secs: u64,
}

fn default_access_ttl_secs() -> u64 {
    7200
}
fn default_refresh_ttl_secs() -> u64 {
    604_800
}
fn default_rbac_cache_ttl_secs() -> u64 {
    60
}

impl Default for AuthDomainConfig {
    fn default() -> Self {
        Self {
            jwt_secret: "change-me-in-production-secret-key".to_string(),
            access_token_ttl_secs: default_access_ttl_secs(),
            refresh_token_ttl_secs: default_refresh_ttl_secs(),
            rbac_cache_ttl_secs: default_rbac_cache_ttl_secs(),
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct TokenClaims {
    pub sub: String,
    #[serde(default)]
    pub username: Option<String>,
    #[serde(default)]
    pub tenant_id: Option<String>,
    #[serde(default)]
    pub jti: Option<String>,
    #[serde(default)]
    pub token_type: Option<String>,
    pub exp: usize,
    #[serde(default)]
    pub iat: usize,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CachedRbacProfile {
    pub user_id: String,
    pub username: String,
    pub tenant_id: String,
    pub status: i32,
    pub roles: Vec<String>,
    pub permissions: Vec<(String, Option<String>, Option<String>)>, // (perm_code, uri_pattern, http_method)
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AuthCheckRequest {
    pub path: String,
    pub method: String,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct AuthCheckResponse {
    pub allowed: bool,
    pub user_id: String,
    pub username: String,
    pub tenant_id: String,
    pub roles: Vec<String>,
    pub required_perm: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AuthRefreshRequest {
    pub refresh_token: String,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct TokenPair {
    pub access_token: String,
    pub refresh_token: String,
    pub expires_in: u64,
    pub token_type: String,
}

#[derive(Clone)]
pub struct AuthService {
    pub config: AuthDomainConfig,
    pub internal_auth: InternalAuthConfig,
    pub pg: PgPool,
    pub redis: RedisHelper,
    pub rbac_cache: Cache<String, CachedRbacProfile>,
}

impl AuthService {
    pub fn new(
        config: AuthDomainConfig,
        internal_auth: InternalAuthConfig,
        pg: PgPool,
        redis: RedisHelper,
    ) -> Self {
        let ttl = Duration::from_secs(config.rbac_cache_ttl_secs.max(5));
        let rbac_cache = Cache::builder()
            .max_capacity(10_000)
            .time_to_live(ttl)
            .build();
        Self {
            config,
            internal_auth,
            pg,
            redis,
            rbac_cache,
        }
    }

    /// Issues an access + refresh JWT pair (for in-process `admin-system` login without HTTP overhead).
    pub async fn issue_token_pair(
        &self,
        user_id: &str,
        username: &str,
        tenant_id: &str,
    ) -> Result<TokenPair, GatewayError> {
        let now = Utc::now().timestamp() as usize;
        let access_jti = Uuid::new_v4().to_string();
        let refresh_jti = Uuid::new_v4().to_string();

        let access_claims = TokenClaims {
            sub: user_id.to_string(),
            username: Some(username.to_string()),
            tenant_id: Some(tenant_id.to_string()),
            jti: Some(access_jti),
            token_type: Some("access".to_string()),
            iat: now,
            exp: now + self.config.access_token_ttl_secs as usize,
        };
        let refresh_claims = TokenClaims {
            sub: user_id.to_string(),
            username: Some(username.to_string()),
            tenant_id: Some(tenant_id.to_string()),
            jti: Some(refresh_jti.clone()),
            token_type: Some("refresh".to_string()),
            iat: now,
            exp: now + self.config.refresh_token_ttl_secs as usize,
        };

        let enc_key = EncodingKey::from_secret(self.config.jwt_secret.as_bytes());
        let access_token = encode(&Header::default(), &access_claims, &enc_key)
            .map_err(|e| GatewayError::Internal(format!("jwt encode failed: {}", e)))?;
        let refresh_token = encode(&Header::default(), &refresh_claims, &enc_key)
            .map_err(|e| GatewayError::Internal(format!("refresh jwt encode failed: {}", e)))?;

        // Store refresh token jti in Redis for rotation/revocation
        let rk = format!("auth:refresh:{}", refresh_jti);
        self.redis
            .set_ex(&rk, user_id, self.config.refresh_token_ttl_secs)
            .await?;

        Ok(TokenPair {
            access_token,
            refresh_token,
            expires_in: self.config.access_token_ttl_secs,
            token_type: "Bearer".to_string(),
        })
    }

    /// Revokes an access token by putting its jti/hash in Redis blacklist.
    pub async fn revoke_token(&self, raw_token: &str) -> Result<(), GatewayError> {
        let token = strip_bearer(raw_token);
        if token.is_empty() {
            return Ok(());
        }
        if let Ok(claims) = self.decode_jwt(token) {
            let now = Utc::now().timestamp() as usize;
            let remaining = claims.exp.saturating_sub(now).max(60) as u64;
            let key = blacklist_key(token, claims.jti.as_deref());
            self.redis.set_ex(&key, "1", remaining).await?;
        }
        Ok(())
    }

    /// Invalidates in-process RBAC cache for a user when roles/permissions change.
    pub async fn invalidate_user_rbac(&self, tenant_id: &str, user_id: &str) {
        let key = format!("{}:{}", tenant_id, user_id);
        self.rbac_cache.invalidate(&key).await;
    }

    /// Core auth + RBAC check called by `POST /api/auth/check` or directly in-process.
    pub async fn check_access(
        &self,
        raw_auth_header: &str,
        path: &str,
        method: &str,
    ) -> Result<AuthCheckResponse, GatewayError> {
        let token = strip_bearer(raw_auth_header);
        if token.is_empty() {
            return Err(GatewayError::Unauthorized("缺少认证令牌".to_string()));
        }

        let claims = self.decode_jwt(token)?;
        let bkey = blacklist_key(token, claims.jti.as_deref());
        if self.redis.exists(&bkey).await.unwrap_or(false) {
            return Err(GatewayError::Unauthorized("令牌已注销或失效".to_string()));
        }

        let user_id = claims.sub.clone();
        let tenant_id = claims
            .tenant_id
            .clone()
            .filter(|s| !s.trim().is_empty())
            .unwrap_or_else(|| "1".to_string());

        let profile = self
            .load_rbac_profile(&tenant_id, &user_id, claims.username.as_deref())
            .await?;

        if profile.status != 1 {
            return Err(GatewayError::Forbidden("账号已被禁用或锁定".to_string()));
        }

        // Super-admin role bypass
        let is_super_admin = profile
            .roles
            .iter()
            .any(|r| r.eq_ignore_ascii_case("ROLE_ADMIN") || r.eq_ignore_ascii_case("admin") || r.eq_ignore_ascii_case("super_admin"));

        if is_super_admin {
            return Ok(AuthCheckResponse {
                allowed: true,
                user_id: profile.user_id,
                username: profile.username,
                tenant_id: profile.tenant_id,
                roles: profile.roles,
                required_perm: None,
            });
        }

        // Match route against configured URI permissions if any exist
        let matched_perm = find_required_permission(&profile.permissions, path, method);
        Ok(AuthCheckResponse {
            allowed: true,
            user_id: profile.user_id,
            username: profile.username,
            tenant_id: profile.tenant_id,
            roles: profile.roles,
            required_perm: matched_perm,
        })
    }

    pub async fn refresh_access_token(
        &self,
        refresh_token: &str,
    ) -> Result<TokenPair, GatewayError> {
        let token = strip_bearer(refresh_token);
        let claims = self.decode_jwt(token)?;
        if claims.token_type.as_deref() != Some("refresh") {
            return Err(GatewayError::Unauthorized("非法的刷新令牌类型".to_string()));
        }
        let jti = claims
            .jti
            .as_deref()
            .ok_or_else(|| GatewayError::Unauthorized("刷新令牌缺少标识".to_string()))?;
        let rk = format!("auth:refresh:{}", jti);
        let exists = self.redis.exists(&rk).await.unwrap_or(false);
        if !exists {
            return Err(GatewayError::Unauthorized("刷新令牌已过期或已使用".to_string()));
        }
        self.redis.del(&rk).await?;

        let tenant_id = claims.tenant_id.as_deref().unwrap_or("1");
        let username = claims.username.as_deref().unwrap_or(&claims.sub);
        self.issue_token_pair(&claims.sub, username, tenant_id).await
    }

    fn decode_jwt(&self, token: &str) -> Result<TokenClaims, GatewayError> {
        let data = decode::<TokenClaims>(
            token,
            &DecodingKey::from_secret(self.config.jwt_secret.as_bytes()),
            &Validation::default(),
        )
        .map_err(|e| GatewayError::Unauthorized(format!("无效或过期的令牌: {}", e)))?;
        Ok(data.claims)
    }

    async fn load_rbac_profile(
        &self,
        tenant_id: &str,
        user_id: &str,
        fallback_username: Option<&str>,
    ) -> Result<CachedRbacProfile, GatewayError> {
        let cache_key = format!("{}:{}", tenant_id, user_id);
        if let Some(cached) = self.rbac_cache.get(&cache_key).await {
            debug!(user_id, "rbac cache hit");
            return Ok(cached);
        }

        let user_id_i64: i64 = user_id
            .parse()
            .map_err(|_| GatewayError::Unauthorized("非法用户ID".to_string()))?;

        let user_row = sqlx::query(
            "SELECT id, username, status FROM sys_user WHERE id = $1 AND deleted = 0 LIMIT 1",
        )
        .bind(user_id_i64)
        .fetch_optional(&self.pg)
        .await
        .map_err(|e| {
            warn!(error = %e, "query sys_user failed");
            GatewayError::Internal("查询用户信息失败".to_string())
        })?;

        let Some(row) = user_row else {
            return Err(GatewayError::Unauthorized("用户不存在或已删除".to_string()));
        };

        let username: String = row
            .try_get("username")
            .unwrap_or_else(|_| fallback_username.unwrap_or(user_id).to_string());
        let status: i32 = row.try_get::<i16, _>("status").map(i32::from).or_else(|_| row.try_get::<i32, _>("status")).unwrap_or(1);

        let role_rows = sqlx::query(
            "SELECT r.role_code \
             FROM sys_role r \
             INNER JOIN sys_user_role ur ON ur.role_id = r.id \
             WHERE ur.user_id = $1 AND r.deleted = 0 AND r.status = 1",
        )
        .bind(user_id_i64)
        .fetch_all(&self.pg)
        .await
        .unwrap_or_default();

        let roles: Vec<String> = role_rows
            .iter()
            .filter_map(|r| r.try_get::<String, _>("role_code").ok())
            .collect();

        let perm_rows = sqlx::query(
            "SELECT DISTINCT p.perm_code, p.api_path, p.http_method \
             FROM sys_permission p \
             INNER JOIN sys_role_permission rp ON rp.permission_id = p.id \
             INNER JOIN sys_user_role ur ON ur.role_id = rp.role_id \
             WHERE ur.user_id = $1 AND p.deleted = 0 AND p.status = 1",
        )
        .bind(user_id_i64)
        .fetch_all(&self.pg)
        .await
        .unwrap_or_default();

        let permissions = perm_rows
            .iter()
            .filter_map(|r| {
                let code: String = r.try_get("perm_code").ok()?;
                let api_path: Option<String> = r.try_get("api_path").ok();
                let http_method: Option<String> = r.try_get("http_method").ok();
                Some((code, api_path, http_method))
            })
            .collect();

        let profile = CachedRbacProfile {
            user_id: user_id.to_string(),
            username,
            tenant_id: tenant_id.to_string(),
            status,
            roles,
            permissions,
        };
        self.rbac_cache.insert(cache_key, profile.clone()).await;
        Ok(profile)
    }
}

fn find_required_permission(
    perms: &[(String, Option<String>, Option<String>)],
    path: &str,
    method: &str,
) -> Option<String> {
    for (code, api_path, http_method) in perms {
        if let Some(pattern) = api_path {
            let method_ok = http_method
                .as_deref()
                .map(|m| m.eq_ignore_ascii_case("ALL") || m.eq_ignore_ascii_case(method))
                .unwrap_or(true);
            if method_ok && path_matches_pattern(path, pattern) {
                return Some(code.clone());
            }
        }
    }
    None
}

fn path_matches_pattern(path: &str, pattern: &str) -> bool {
    let p = pattern.trim();
    if let Some(prefix) = p.strip_suffix("/**") {
        path == prefix || path.starts_with(&format!("{}/", prefix.trim_end_matches('/')))
    } else {
        path == p
    }
}

fn strip_bearer(raw: &str) -> &str {
    let trimmed = raw.trim();
    trimmed
        .strip_prefix("Bearer ")
        .or_else(|| trimmed.strip_prefix("bearer "))
        .unwrap_or(trimmed)
        .trim()
}

fn blacklist_key(token: &str, jti: Option<&str>) -> String {
    if let Some(id) = jti {
        format!("auth:blacklist:{}", id)
    } else {
        let hash = Sha256::digest(token.as_bytes());
        format!("auth:blacklist:{}", bytes_to_lower_hex(&hash))
    }
}

/// Builds Axum router for `/api/auth/**` endpoints.
pub fn auth_router(service: Arc<AuthService>) -> Router {
    Router::new()
        .route("/api/auth/check", post(handle_auth_check))
        .route("/api/auth/refresh", post(handle_auth_refresh))
        .route("/api/auth/health", get(handle_auth_health))
        .with_state(service)
}

async fn handle_auth_check(
    State(svc): State<Arc<AuthService>>,
    headers: HeaderMap,
    Json(req): Json<AuthCheckRequest>,
) -> Result<Json<ApiResponse<AuthCheckResponse>>, GatewayError> {
    verify_internal_token(&headers, &svc.internal_auth)?;
    let auth_header = headers
        .get("authorization")
        .and_then(|v| v.to_str().ok())
        .unwrap_or("");
    let res = svc.check_access(auth_header, &req.path, &req.method).await?;
    Ok(Json(ApiResponse::ok(res)))
}

async fn handle_auth_refresh(
    State(svc): State<Arc<AuthService>>,
    Json(req): Json<AuthRefreshRequest>,
) -> Result<Json<ApiResponse<TokenPair>>, GatewayError> {
    let pair = svc.refresh_access_token(&req.refresh_token).await?;
    Ok(Json(ApiResponse::ok(pair)))
}

async fn handle_auth_health() -> Json<ApiResponse<serde_json::Value>> {
    Json(ApiResponse::ok(serde_json::json!({
        "status": "UP",
        "module": "admin-auth"
    })))
}
