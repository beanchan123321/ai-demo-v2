//! `admin-auth` 认证与 RBAC 鉴权域模块
//!
//! 合并原 Java `api/admin-auth` 服务至 `admin-core` 进程内：
//! - 提供 `POST /api/auth/check`、`POST /api/auth/refresh`、`GET /api/auth/health`；
//! - 支持 JWT 签发/解析、Redis 黑名单注销、刷新令牌轮换；
//! - 基于 `sys_user` / `sys_role` / `sys_role_group` / `sys_permission` 实现进程内 RBAC 校验与 Moka 短期缓存；
//! - 对配置了 `api_path` 的受控接口严格校验权限点，未授权直接返回 HTTP 403。

use admin_infra::{verify_internal_token, InternalAuthConfig, RedisHelper};
use axum::extract::State;
use axum::http::HeaderMap;
use axum::routing::{get, post};
use axum::{Json, Router};
use chrono::{NaiveDateTime, Utc};
use gateway_kernel::{bytes_to_lower_hex, ApiResponse, GatewayError};
use jsonwebtoken::{decode, encode, DecodingKey, EncodingKey, Header, Validation};
use moka::future::Cache;
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use sqlx::{MySqlPool, Row};
use std::collections::HashSet;
use std::sync::Arc;
use std::time::Duration;
use tracing::{debug, error, warn};
use uuid::Uuid;

/// 认证与 RBAC 缓存配置。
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
    #[serde(default = "default_idle_timeout_secs")]
    pub idle_timeout_secs: u64,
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
fn default_idle_timeout_secs() -> u64 {
    1800
}

impl Default for AuthDomainConfig {
    fn default() -> Self {
        Self {
            jwt_secret: "change-me-in-production-secret-key".to_string(),
            access_token_ttl_secs: default_access_ttl_secs(),
            refresh_token_ttl_secs: default_refresh_ttl_secs(),
            rbac_cache_ttl_secs: default_rbac_cache_ttl_secs(),
            idle_timeout_secs: default_idle_timeout_secs(),
        }
    }
}

/// JWT 声明载体。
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

/// 用户 RBAC 缓存快照（含角色编码、权限点集合与强制改密标记）。
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CachedRbacProfile {
    pub user_id: String,
    pub username: String,
    pub tenant_id: String,
    pub status: i32,
    pub roles: Vec<String>,
    pub perm_codes: Vec<String>,
    #[serde(default)]
    pub must_change_pwd: bool,
}

/// 写入 Redis `auth:permissions:{userId}` 及登录响应回传的完整权限快照（对齐 Java `TokenService.storePermissions`）。
#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PermissionSnapshot {
    pub menu_paths: Vec<String>,
    pub perm_codes: Vec<String>,
    pub api_paths: Vec<String>,
    pub role_codes: Vec<String>,
    pub roles: Vec<String>,
    pub role_ids: Vec<i64>,
    pub must_change_pwd: bool,
}

/// 网关调用 `POST /api/auth/check` 的请求体。
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AuthCheckRequest {
    pub path: String,
    pub method: String,
}

/// 网关调用 `POST /api/auth/check` 的响应体。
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

/// 令牌刷新请求体。
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AuthRefreshRequest {
    pub refresh_token: String,
}

/// 访问令牌与刷新令牌对。
#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct TokenPair {
    pub access_token: String,
    pub refresh_token: String,
    pub expires_in: u64,
    pub token_type: String,
}

/// 认证与 RBAC 鉴权核心服务。
#[derive(Clone)]
pub struct AuthService {
    pub config: AuthDomainConfig,
    pub internal_auth: InternalAuthConfig,
    pub db: MySqlPool,
    pub redis: RedisHelper,
    pub rbac_cache: Cache<String, CachedRbacProfile>,
    pub protected_routes_cache: Cache<&'static str, Vec<(String, String)>>,
}

impl AuthService {
    pub fn new(
        config: AuthDomainConfig,
        internal_auth: InternalAuthConfig,
        db: MySqlPool,
        redis: RedisHelper,
    ) -> Self {
        let ttl = Duration::from_secs(config.rbac_cache_ttl_secs.max(5));
        let rbac_cache = Cache::builder()
            .max_capacity(10_000)
            .time_to_live(ttl)
            .build();
        let protected_routes_cache = Cache::builder()
            .max_capacity(4)
            .time_to_live(ttl)
            .build();
        Self {
            config,
            internal_auth,
            db,
            redis,
            rbac_cache,
            protected_routes_cache,
        }
    }

    /// 进程内签发 Access + Refresh JWT 对（供 `admin-system` 登录零序列化开销直调）。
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

        // 将 Refresh JTI 存入 Redis，用于单次轮换与主动吊销
        let rk = format!("auth:refresh:{}", refresh_jti);
        self.redis
            .set_ex(&rk, user_id, self.config.refresh_token_ttl_secs)
            .await?;
        let _ = self
            .redis
            .sadd_ex(
                &format!("auth:refresh-ids:{}", user_id),
                &refresh_jti,
                self.config.refresh_token_ttl_secs,
            )
            .await;
        if self.config.idle_timeout_secs > 0 {
            let _ = self
                .redis
                .set_ex(
                    &format!("auth:last-active:{}", user_id),
                    &now.to_string(),
                    self.config.idle_timeout_secs,
                )
                .await;
        }

        Ok(TokenPair {
            access_token,
            refresh_token,
            expires_in: self.config.access_token_ttl_secs,
            token_type: "Bearer".to_string(),
        })
    }

    /// 查询用户有效角色/权限/菜单并写入跨服务原始 Redis Key `auth:permissions:{userId}`（TTL 对齐 Refresh Token 有效期）。
    pub async fn sync_user_permissions_to_redis(
        &self,
        user_id: i64,
        must_change_pwd: bool,
    ) -> Result<PermissionSnapshot, GatewayError> {
        let role_rows = sqlx::query(
            "SELECT DISTINCT r.id, r.role_code              FROM sys_role r              WHERE r.deleted = 0 AND r.status = 1 AND (                  r.id IN (SELECT role_id FROM sys_user_role WHERE user_id = ?)                  OR r.id IN (                      SELECT rgr.role_id FROM sys_role_group_role rgr                      INNER JOIN sys_user_role_group urg ON urg.group_id = rgr.group_id                      INNER JOIN sys_role_group rg ON rg.id = urg.group_id                      WHERE urg.user_id = ? AND rg.deleted = 0 AND rg.status = 1                  )              )",
        )
        .bind(user_id)
        .bind(user_id)
        .fetch_all(&self.db)
        .await
        .map_err(|e| {
            error!(error = %e, user_id, "sync_user_permissions: query roles failed");
            GatewayError::Internal("查询用户角色失败".to_string())
        })?;

        let mut role_ids: Vec<i64> = Vec::new();
        let mut roles: Vec<String> = Vec::new();
        for r in &role_rows {
            if let Ok(id) = r.try_get::<i64, _>("id") {
                if !role_ids.contains(&id) {
                    role_ids.push(id);
                }
            }
            if let Ok(code) = r.try_get::<String, _>("role_code") {
                let t = code.trim();
                if !t.is_empty() && !roles.iter().any(|x| x == t) {
                    roles.push(t.to_string());
                }
            }
        }

        let is_super_admin = is_super_admin_roles(&roles);

        let perm_rows = if is_super_admin {
            sqlx::query(
                "SELECT DISTINCT perm_code, api_path FROM sys_permission                  WHERE deleted = 0 AND status = 1",
            )
            .fetch_all(&self.db)
            .await
        } else {
            sqlx::query(
                "SELECT DISTINCT p.perm_code, p.api_path                  FROM sys_permission p                  INNER JOIN sys_role_permission rp ON rp.permission_id = p.id                  INNER JOIN sys_role r ON r.id = rp.role_id                  WHERE p.deleted = 0 AND p.status = 1 AND r.deleted = 0 AND r.status = 1 AND (                      r.id IN (SELECT role_id FROM sys_user_role WHERE user_id = ?)                      OR r.id IN (                          SELECT rgr.role_id FROM sys_role_group_role rgr                          INNER JOIN sys_user_role_group urg ON urg.group_id = rgr.group_id                          INNER JOIN sys_role_group rg ON rg.id = urg.group_id                          WHERE urg.user_id = ? AND rg.deleted = 0 AND rg.status = 1                      )                  )",
            )
            .bind(user_id)
            .bind(user_id)
            .fetch_all(&self.db)
            .await
        }
        .map_err(|e| {
            error!(error = %e, user_id, "sync_user_permissions: query permissions failed");
            GatewayError::Internal("查询用户权限失败".to_string())
        })?;

        let mut perm_codes: Vec<String> = Vec::new();
        let mut api_paths: Vec<String> = Vec::new();
        for r in &perm_rows {
            if let Ok(Some(code)) = r.try_get::<Option<String>, _>("perm_code") {
                let t = code.trim();
                if !t.is_empty() && !perm_codes.iter().any(|x| x == t) {
                    perm_codes.push(t.to_string());
                }
            }
            if let Ok(Some(ap)) = r.try_get::<Option<String>, _>("api_path") {
                let t = ap.trim();
                if !t.is_empty() && !api_paths.iter().any(|x| x == t) {
                    api_paths.push(t.to_string());
                }
            }
        }

        let menu_rows = if is_super_admin {
            sqlx::query(
                "SELECT DISTINCT path FROM sys_menu                  WHERE deleted = 0 AND status = 1 AND path IS NOT NULL AND TRIM(path) <> ''",
            )
            .fetch_all(&self.db)
            .await
        } else {
            sqlx::query(
                "SELECT DISTINCT m.path                  FROM sys_menu m                  INNER JOIN sys_role_menu rm ON rm.menu_id = m.id                  INNER JOIN sys_role r ON r.id = rm.role_id                  WHERE m.deleted = 0 AND m.status = 1 AND m.path IS NOT NULL AND TRIM(m.path) <> ''                    AND r.deleted = 0 AND r.status = 1 AND (                      r.id IN (SELECT role_id FROM sys_user_role WHERE user_id = ?)                      OR r.id IN (                          SELECT rgr.role_id FROM sys_role_group_role rgr                          INNER JOIN sys_user_role_group urg ON urg.group_id = rgr.group_id                          INNER JOIN sys_role_group rg ON rg.id = urg.group_id                          WHERE urg.user_id = ? AND rg.deleted = 0 AND rg.status = 1                      )                  )",
            )
            .bind(user_id)
            .bind(user_id)
            .fetch_all(&self.db)
            .await
        }
        .map_err(|e| {
            error!(error = %e, user_id, "sync_user_permissions: query menu paths failed");
            GatewayError::Internal("查询用户菜单路径失败".to_string())
        })?;

        let mut menu_paths: Vec<String> = Vec::new();
        for r in &menu_rows {
            if let Ok(Some(p)) = r.try_get::<Option<String>, _>("path") {
                let t = p.trim();
                if !t.is_empty() && !menu_paths.iter().any(|x| x == t) {
                    menu_paths.push(t.to_string());
                }
            }
        }

        let snapshot = PermissionSnapshot {
            menu_paths,
            perm_codes,
            api_paths,
            role_codes: roles.clone(),
            roles,
            role_ids,
            must_change_pwd,
        };

        let raw_key = format!("auth:permissions:{}", user_id);
        let payload = serde_json::json!({
            "menuPaths": snapshot.menu_paths,
            "permCodes": snapshot.perm_codes,
            "apiPaths": snapshot.api_paths,
            "roleCodes": snapshot.role_codes,
            "roles": snapshot.roles,
            "mustChangePwd": snapshot.must_change_pwd,
        });
        if let Ok(json_str) = serde_json::to_string(&payload) {
            if let Err(e) = self
                .redis
                .set_ex_raw(&raw_key, &json_str, self.config.refresh_token_ttl_secs)
                .await
            {
                warn!(user_id, error = %e, "写入 Redis 权限快照 auth:permissions 失败");
            }
        }

        self.rbac_cache.invalidate(&format!("1:{}", user_id)).await;
        Ok(snapshot)
    }

    /// 将访问令牌加入 Redis 黑名单直至其自然过期，同时清理该用户权限快照与进程内缓存。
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
            let _ = self
                .redis
                .set_ex(&format!("token:blacklist:{}", token), "1", remaining)
                .await;
            let _ = self
                .redis
                .del(&format!("auth:last-active:{}", claims.sub))
                .await;
            let tenant_id = claims.tenant_id.as_deref().unwrap_or("1");
            self.invalidate_user_rbac(tenant_id, &claims.sub).await;
        }
        Ok(())
    }

    /// 吊销指定用户的全部刷新令牌并清理活跃会话标记。
    pub async fn revoke_user_refresh_tokens(&self, user_id: &str) {
        let set_key = format!("auth:refresh-ids:{}", user_id);
        if let Ok(jtis) = self.redis.smembers(&set_key).await {
            for jti in jtis {
                let _ = self.redis.del(&format!("auth:refresh:{}", jti)).await;
            }
        }
        let _ = self.redis.del(&set_key).await;
        let _ = self
            .redis
            .del(&format!("auth:last-active:{}", user_id))
            .await;
    }

    /// 失效单个用户的进程内 RBAC 缓存及跨服务 Redis 权限快照 `auth:permissions:{userId}`。
    pub async fn invalidate_user_rbac(&self, tenant_id: &str, user_id: &str) {
        let key = format!("{}:{}", tenant_id, user_id);
        self.rbac_cache.invalidate(&key).await;
        let _ = self
            .redis
            .del_raw(&format!("auth:permissions:{}", user_id))
            .await;
    }

    /// 失效全部用户与受控路由权限缓存，并异步清理全部 `auth:permissions:*` 快照（角色/权限点变更时调用）。
    pub fn invalidate_all_rbac(&self) {
        self.rbac_cache.invalidate_all();
        self.protected_routes_cache.invalidate_all();
        let redis = self.redis.clone();
        tokio::spawn(async move {
            if let Err(e) = redis.del_raw_pattern("auth:permissions:*").await {
                warn!(error = %e, "批量清理 Redis auth:permissions:* 快照失败");
            }
        });
    }

    /// 核心鉴权入口：验证 JWT、黑名单、账号状态与 RBAC 路径权限。
    pub async fn check_access(
        &self,
        raw_auth_header: &str,
        path: &str,
        method: &str,
    ) -> Result<AuthCheckResponse, GatewayError> {
        if path.trim().is_empty() {
            return Err(GatewayError::Forbidden("请求路径不能为空".to_string()));
        }
        let token = strip_bearer(raw_auth_header);
        if token.is_empty() {
            return Err(GatewayError::Unauthorized("缺少认证令牌".to_string()));
        }

        let claims = self.decode_jwt(token)?;
        let bkey = blacklist_key(token, claims.jti.as_deref());
        let token_bl_key = format!("token:blacklist:{}", token);
        if self.redis.exists(&bkey).await.unwrap_or(false)
            || self.redis.exists(&token_bl_key).await.unwrap_or(false)
            || matches!(self.redis.get_raw(&token_bl_key).await, Ok(Some(_)))
        {
            return Err(GatewayError::Unauthorized("令牌已注销或失效".to_string()));
        }

        let user_id = claims.sub.clone();
        if self.config.idle_timeout_secs > 0 {
            let active_key = format!("auth:last-active:{}", user_id);
            match self.redis.get_string(&active_key).await {
                Ok(None) => {
                    return Err(GatewayError::Unauthorized(
                        "登录会话已超时，请重新登录".to_string(),
                    ));
                }
                Ok(Some(_)) => {
                    let now_ts = Utc::now().timestamp().to_string();
                    let _ = self
                        .redis
                        .set_ex(&active_key, &now_ts, self.config.idle_timeout_secs)
                        .await;
                }
                Err(_) => {}
            }
        }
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

        // 【等保2.0】初始密码强制修改拦截：仅放行改密、登出与个人骨架接口
        if profile.must_change_pwd && !is_must_change_pwd_permitted(path) {
            return Err(GatewayError::Forbidden("首次登录必须先修改初始密码".to_string()));
        }

        // 超级管理员角色直接放行
        let is_super_admin = is_super_admin_roles(&profile.roles);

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

        // 加载全量受控路径规则并校验当前用户是否持有对应权限点
        let protected_routes = self.load_protected_routes().await?;
        let required_perm = verify_rbac_authorization_with_pwd_flag(
            &protected_routes,
            &profile.perm_codes,
            path,
            Some(method),
            profile.must_change_pwd,
        )?;

        Ok(AuthCheckResponse {
            allowed: true,
            user_id: profile.user_id,
            username: profile.username,
            tenant_id: profile.tenant_id,
            roles: profile.roles,
            required_perm,
        })
    }

    /// 使用单次刷新令牌轮换签发新的令牌对。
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
        if !self.redis.exists(&rk).await? {
            return Err(GatewayError::Unauthorized("刷新令牌已过期或已使用".to_string()));
        }
        self.redis.del(&rk).await?;
        let _ = self
            .redis
            .srem(&format!("auth:refresh-ids:{}", claims.sub), jti)
            .await;

        let tenant_id = claims.tenant_id.as_deref().unwrap_or("1");
        let username = claims.username.as_deref().unwrap_or(&claims.sub);
        let pair = self
            .issue_token_pair(&claims.sub, username, tenant_id)
            .await?;

        if let Ok(uid) = claims.sub.parse::<i64>() {
            let pwd_reset: Option<NaiveDateTime> = sqlx::query_scalar(
                "SELECT pwd_reset_time FROM sys_user WHERE id = ? AND deleted = 0 LIMIT 1",
            )
            .bind(uid)
            .fetch_optional(&self.db)
            .await
            .ok()
            .flatten()
            .flatten();
            let _ = self
                .sync_user_permissions_to_redis(uid, pwd_reset.is_none())
                .await;
        }
        Ok(pair)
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

    async fn load_protected_routes(&self) -> Result<Vec<(String, String)>, GatewayError> {
        if let Some(cached) = self.protected_routes_cache.get(&"all").await {
            return Ok(cached);
        }

        let rows = sqlx::query(
            "SELECT perm_code, api_path FROM sys_permission \
             WHERE deleted = 0 AND status = 1 AND api_path IS NOT NULL AND TRIM(api_path) <> ''",
        )
        .fetch_all(&self.db)
        .await
        .map_err(|e| {
            error!(error = %e, "query protected sys_permission routes failed");
            GatewayError::Internal("加载权限路由表失败".to_string())
        })?;

        let rules: Vec<(String, String)> = rows
            .iter()
            .filter_map(|r| {
                let code: String = r.try_get("perm_code").ok()?;
                let api_path: String = r.try_get("api_path").ok()?;
                Some((code, api_path))
            })
            .collect();

        self.protected_routes_cache.insert("all", rules.clone()).await;
        Ok(rules)
    }

    async fn load_rbac_profile(
        &self,
        tenant_id: &str,
        user_id: &str,
        fallback_username: Option<&str>,
    ) -> Result<CachedRbacProfile, GatewayError> {
        let cache_key = format!("{}:{}", tenant_id, user_id);
        if let Some(cached) = self.rbac_cache.get(&cache_key).await {
            let raw_perm_key = format!("auth:permissions:{}", user_id);
            if !matches!(self.redis.get_raw(&raw_perm_key).await, Ok(None)) {
                debug!(user_id, "rbac cache hit");
                return Ok(cached);
            }
            self.rbac_cache.invalidate(&cache_key).await;
        }

        let user_id_i64: i64 = user_id
            .parse()
            .map_err(|_| GatewayError::Unauthorized("非法用户ID".to_string()))?;

        let user_row = sqlx::query(
            "SELECT id, username, status, pwd_reset_time FROM sys_user WHERE id = ? AND deleted = 0 LIMIT 1",
        )
        .bind(user_id_i64)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| {
            error!(error = %e, "query sys_user failed");
            GatewayError::Internal("查询用户信息失败".to_string())
        })?;

        let Some(row) = user_row else {
            return Err(GatewayError::Unauthorized("用户不存在或已删除".to_string()));
        };

        let username: String = row
            .try_get("username")
            .unwrap_or_else(|_| fallback_username.unwrap_or(user_id).to_string());
        let status: i32 = row
            .try_get::<i8, _>("status")
            .map(i32::from)
            .or_else(|_| row.try_get::<i32, _>("status"))
            .unwrap_or(1);

        let role_rows = sqlx::query(
            "SELECT DISTINCT r.role_code \
             FROM sys_role r \
             WHERE r.deleted = 0 AND r.status = 1 AND ( \
                 r.id IN (SELECT role_id FROM sys_user_role WHERE user_id = ?) \
                 OR r.id IN ( \
                     SELECT rgr.role_id FROM sys_role_group_role rgr \
                     INNER JOIN sys_user_role_group urg ON urg.group_id = rgr.group_id \
                     INNER JOIN sys_role_group rg ON rg.id = urg.group_id \
                     WHERE urg.user_id = ? AND rg.deleted = 0 AND rg.status = 1 \
                 ) \
             )",
        )
        .bind(user_id_i64)
        .bind(user_id_i64)
        .fetch_all(&self.db)
        .await
        .map_err(|e| {
            error!(error = %e, user_id, "query user roles failed");
            GatewayError::Internal("查询用户角色失败".to_string())
        })?;

        let roles: Vec<String> = role_rows
            .iter()
            .filter_map(|r| r.try_get::<String, _>("role_code").ok())
            .collect();

        let perm_rows = sqlx::query(
            "SELECT DISTINCT p.perm_code \
             FROM sys_permission p \
             INNER JOIN sys_role_permission rp ON rp.permission_id = p.id \
             INNER JOIN sys_role r ON r.id = rp.role_id \
             WHERE p.deleted = 0 AND p.status = 1 AND r.deleted = 0 AND r.status = 1 AND ( \
                 r.id IN (SELECT role_id FROM sys_user_role WHERE user_id = ?) \
                 OR r.id IN ( \
                     SELECT rgr.role_id FROM sys_role_group_role rgr \
                     INNER JOIN sys_user_role_group urg ON urg.group_id = rgr.group_id \
                     INNER JOIN sys_role_group rg ON rg.id = urg.group_id \
                     WHERE urg.user_id = ? AND rg.deleted = 0 AND rg.status = 1 \
                 ) \
             )",
        )
        .bind(user_id_i64)
        .bind(user_id_i64)
        .fetch_all(&self.db)
        .await
        .map_err(|e| {
            error!(error = %e, user_id, "query user permissions failed");
            GatewayError::Internal("查询用户权限失败".to_string())
        })?;

        let perm_codes: Vec<String> = perm_rows
            .iter()
            .filter_map(|r| r.try_get::<String, _>("perm_code").ok())
            .collect();

        let pwd_reset_time = row
            .try_get::<Option<NaiveDateTime>, _>("pwd_reset_time")
            .ok()
            .flatten();
        let must_change_pwd = match pwd_reset_time {
            None => true,
            Some(dt) => (Utc::now().naive_utc() - dt).num_days() > 90,
        };

        let profile = CachedRbacProfile {
            user_id: user_id.to_string(),
            username,
            tenant_id: tenant_id.to_string(),
            status,
            roles,
            perm_codes,
            must_change_pwd,
        };
        self.rbac_cache.insert(cache_key, profile.clone()).await;

        // 若 Redis 权限快照缺失（如重启或刚失效），自动按需回填，避免下游本体/数仓服务 fail-closed 误拒
        let raw_perm_key = format!("auth:permissions:{}", user_id_i64);
        if matches!(self.redis.get_raw(&raw_perm_key).await, Ok(None)) {
            let svc = self.clone();
            tokio::spawn(async move {
                let _ = svc
                    .sync_user_permissions_to_redis(user_id_i64, must_change_pwd)
                    .await;
            });
        }

        Ok(profile)
    }
}

/// 登录态自助与页面骨架公共放行路径（对齐 Java `AuthService` `permitPaths` + 自助接口）。
const AUTH_SELF_SERVICE_PERMIT_PATHS: &[&str] = &[
    "/api/admin/user/profile",
    "/api/admin/user/password",
    "/api/admin/menu/current",
    "/api/admin/message",
    "/api/admin/user/guide/",
    "/api/admin/dept/tree",
    "/api/admin/dept/list",
    "/api/admin/role/list",
    "/api/admin/role-group/list",
    "/api/bi/panel/my-published",
    "/api/bi/panel/published",
    "/api/bi/panel/home",
    "/api/monitor/alert-event/unread",
    "/api/monitor/alert-event/read",
];

fn is_super_admin_roles(roles: &[String]) -> bool {
    roles.iter().any(|r| {
        let up = r.trim().to_ascii_uppercase();
        up == "ROLE_ADMIN" || up == "ADMIN" || up == "SUPER_ADMIN" || up == "ROLE_SUPER_ADMIN"
    })
}

fn is_must_change_pwd_permitted(path: &str) -> bool {
    matches!(
        path,
        "/api/admin/user/logout"
            | "/api/admin/menu/current"
            | "/api/admin/user/password"
            | "/api/admin/user/profile/current"
    )
}

fn is_self_service_permitted(path: &str) -> bool {
    AUTH_SELF_SERVICE_PERMIT_PATHS.iter().any(|p| {
        if p.ends_with('/') {
            path.starts_with(p)
        } else {
            let base = p.trim_end_matches('/');
            path == base || path.starts_with(&format!("{}/", base))
        }
    })
}

/// 校验目标路径是否在受控权限表内，若命中则要求用户至少持有其中一个权限编码，否则返回 403。
///
/// 对齐 Java `AuthService.checkPermission`：
/// 1. 自助与页面骨架公共路径对已登录用户直接放行；
/// 2. 支持 `METHOD:/api/...` 方法限定前缀；
/// 3. 无通配符时按段边界前缀匹配（`/api/admin/user` 匹配 `/api/admin/user/page`，不误匹配 `/api/admin/user-group`）。
pub fn verify_rbac_authorization(
    protected_routes: &[(String, String)],
    user_perms: &[String],
    path: &str,
    method: Option<&str>,
) -> Result<Option<String>, GatewayError> {
    verify_rbac_authorization_with_pwd_flag(protected_routes, user_perms, path, method, false)
}

pub fn verify_rbac_authorization_with_pwd_flag(
    protected_routes: &[(String, String)],
    user_perms: &[String],
    path: &str,
    method: Option<&str>,
    must_change_pwd: bool,
) -> Result<Option<String>, GatewayError> {
    if must_change_pwd {
        if is_must_change_pwd_permitted(path) {
            return Ok(None);
        }
        return Err(GatewayError::Forbidden(
            "首次登录必须先修改初始密码".to_string(),
        ));
    }
    if is_self_service_permitted(path) {
        return Ok(None);
    }

    let mut required: Vec<&str> = Vec::new();
    for (perm_code, api_paths) in protected_routes {
        for raw_pat in api_paths.split([',', '\n', ';']) {
            let pat = raw_pat.trim();
            if !pat.is_empty() && path_matches_pattern_with_method(path, method, pat) {
                required.push(perm_code.as_str());
                break;
            }
        }
    }

    if required.is_empty() {
        return Ok(None);
    }

    let owned: HashSet<&str> = user_perms.iter().map(String::as_str).collect();
    for code in &required {
        if owned.contains(*code) {
            return Ok(Some((*code).to_string()));
        }
    }

    Err(GatewayError::Forbidden(format!(
        "无权访问该资源（缺少权限: {}）",
        required[0]
    )))
}

/// 路径模式匹配（无方法限定）：支持精确/段边界前缀与 `/**` / `*` 通配。
pub fn path_matches_pattern(path: &str, pattern: &str) -> bool {
    path_matches_pattern_with_method(path, None, pattern)
}

/// 支持 `METHOD:/path` 前缀、Ant 通配与段边界前缀的路径匹配。
pub fn path_matches_pattern_with_method(path: &str, method: Option<&str>, raw_pattern: &str) -> bool {
    let mut pat = raw_pattern.trim();
    if pat.is_empty() {
        return false;
    }
    if let Some(colon) = pat.find(':') {
        let prefix = &pat[..colon];
        if !prefix.is_empty() && !prefix.starts_with('/') {
            let Some(req_method) = method.map(str::trim).filter(|m| !m.is_empty()) else {
                return false;
            };
            if !prefix.eq_ignore_ascii_case(req_method) {
                return false;
            }
            pat = pat[colon + 1..].trim();
        }
    }

    if let Some(prefix) = pat.strip_suffix("/**") {
        let base = prefix.trim_end_matches('/');
        path == base || path.starts_with(&format!("{}/", base))
    } else if pat.contains('*') {
        let segs: Vec<&str> = pat.split('*').collect();
        let mut cursor = path;
        for (idx, seg) in segs.iter().enumerate() {
            if seg.is_empty() {
                continue;
            }
            if idx == 0 {
                let Some(rest) = cursor.strip_prefix(seg) else {
                    return false;
                };
                cursor = rest;
            } else if idx == segs.len() - 1 {
                return cursor.ends_with(seg);
            } else {
                let Some(pos) = cursor.find(seg) else {
                    return false;
                };
                cursor = &cursor[pos + seg.len()..];
            }
        }
        true
    } else {
        let base = pat.trim_end_matches('/');
        path == base || path.starts_with(&format!("{}/", base))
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

/// 构建 `/api/auth/**` 路由。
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

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn path_matches_exact_prefix_method_and_wildcard() {
        assert!(path_matches_pattern("/api/overview", "/api/overview"));
        assert!(!path_matches_pattern("/api/overview2", "/api/overview"));
        assert!(path_matches_pattern("/api/admin/user/page", "/api/admin/user"));
        assert!(!path_matches_pattern("/api/admin/user-group/list", "/api/admin/user"));
        assert!(path_matches_pattern("/api/admin/user/page", "/api/admin/user/**"));
        assert!(!path_matches_pattern("/api/admin/user2/page", "/api/admin/user/**"));
        assert!(path_matches_pattern_with_method(
            "/api/admin/config",
            Some("POST"),
            "POST:/api/admin/config"
        ));
        assert!(!path_matches_pattern_with_method(
            "/api/admin/config",
            Some("GET"),
            "POST:/api/admin/config"
        ));
    }

    #[test]
    fn rbac_authorization_enforces_protected_routes_and_allows_self_service() {
        let routes = vec![
            ("user:view".to_string(), "/api/admin/user".to_string()),
            ("micro:view".to_string(), "/api/admin/micro-app/**,/api/overview".to_string()),
        ];

        // 持有 user:view 时放行 /api/admin/user/page
        let ok = verify_rbac_authorization(
            &routes,
            &["user:view".to_string()],
            "/api/admin/user/page",
            Some("POST"),
        )
        .expect("should allow");
        assert_eq!(ok.as_deref(), Some("user:view"));

        // 无 micro:view 时拒绝 403
        let denied = verify_rbac_authorization(
            &routes,
            &["user:view".to_string()],
            "/api/overview",
            Some("GET"),
        );
        assert!(matches!(denied, Err(GatewayError::Forbidden(_))));

        // 登录态自助与页面骨架路径直接放行
        let common = verify_rbac_authorization(
            &routes,
            &[],
            "/api/admin/user/profile/current",
            Some("GET"),
        )
        .expect("self-service path allowed");
        assert!(common.is_none());

        // mustChangePwd 仅放行 4 个指定接口
        assert!(verify_rbac_authorization_with_pwd_flag(
            &routes,
            &["user:view".to_string()],
            "/api/admin/user/page",
            Some("POST"),
            true
        )
        .is_err());
        assert!(verify_rbac_authorization_with_pwd_flag(
            &routes,
            &[],
            "/api/admin/user/password",
            Some("POST"),
            true
        )
        .is_ok());
        assert!(verify_rbac_authorization_with_pwd_flag(
            &routes,
            &[],
            "/api/admin/user/logout",
            Some("POST"),
            true
        )
        .is_ok());
    }

    #[test]
    fn strip_bearer_and_blacklist_key_behavior() {
        assert_eq!(strip_bearer("Bearer abc.def"), "abc.def");
        assert_eq!(strip_bearer("bearer xyz"), "xyz");
        assert_eq!(blacklist_key("tok", Some("jti-1")), "auth:blacklist:jti-1");
        assert!(blacklist_key("tok", None).starts_with("auth:blacklist:"));
    }
}
