//! `admin-infra` 基础设施共享模块
//!
//! 为 `admin-core` 下的各业务域（`admin-auth`、`admin-log`、`admin-system`）提供：
//! - MySQL 连接池（`MySqlPool`）与 Redis 连接管理器（`RedisHelper`、分布式锁）；
//! - 网关内部令牌与 HMAC-SHA256 身份签名验签（等价于 Java `ServletRequestUtil`）；
//! - 通用分页结果 `PageResult<T>`、主键入参 `IdSo`；
//! - 带 `worker_id` 的分布式雪花 ID 生成器 `next_snowflake_id()`（多副本部署防撞主键）。

pub mod operation_audit;
pub use operation_audit::{operation_audit_middleware, OperationAuditSender};

use axum::extract::Request;
use axum::http::HeaderMap;
use axum::middleware::Next;
use axum::response::Response;
use chrono::{NaiveDateTime, Utc};
use gateway_kernel::{
    constant_time_eq, GatewayError, IdentitySigner, HEADER_GATEWAY_VERIFIED,
    HEADER_INTERNAL_TOKEN, HEADER_TENANT_ID, HEADER_TENANT_SIG, HEADER_USER_ID, HEADER_USER_SIG,
    HEADER_USER_TS,
};
use redis::aio::ConnectionManager;
use redis::AsyncCommands;
use serde::{Deserialize, Serialize};
use sqlx::mysql::MySqlPoolOptions;
use sqlx::MySqlPool;
use std::collections::hash_map::DefaultHasher;
use std::hash::{Hash, Hasher};
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::OnceLock;
use std::time::Duration;
use tracing::info;

/// 自定义纪元：2024-01-01T00:00:00Z（毫秒），确保 41 位时间戳可用 69 年以上。
const SNOWFLAKE_EPOCH_MS: u64 = 1_704_067_200_000;
static SNOWFLAKE_STATE: AtomicU64 = AtomicU64::new(0);
static WORKER_ID_CACHE: OnceLock<u64> = OnceLock::new();

/// 获取当前实例的 10 位 `worker_id`（0..1023）。
/// 优先读取 `ADMIN_CORE_WORKER_ID` / `WORKER_ID` 环境变量，缺省时基于 `HOSTNAME` + `PID` 稳定哈希派生。
pub fn current_worker_id() -> u64 {
    *WORKER_ID_CACHE.get_or_init(|| {
        if let Ok(raw) = std::env::var("ADMIN_CORE_WORKER_ID").or_else(|_| std::env::var("WORKER_ID"))
        {
            if let Ok(v) = raw.trim().parse::<u64>() {
                return v & 0x03FF;
            }
        }
        let host = std::env::var("HOSTNAME")
            .or_else(|_| std::env::var("COMPUTERNAME"))
            .unwrap_or_else(|_| "admin-core".to_string());
        let mut h = DefaultHasher::new();
        host.hash(&mut h);
        std::process::id().hash(&mut h);
        h.finish() & 0x03FF
    })
}

/// 生成全局单调递增的 63 位正整数雪花 ID：
/// `[1bit 0][41bit 相对毫秒时间戳][10bit worker_id][12bit 毫秒内序号]`。
///
/// 当同一毫秒内超过 4096 次生成或出现时钟回拨时，自动推进逻辑毫秒避免撞主键。
pub fn next_snowflake_id() -> i64 {
    let worker_id = current_worker_id() & 0x03FF;
    let now_ms = (Utc::now().timestamp_millis().max(0) as u64).saturating_sub(SNOWFLAKE_EPOCH_MS);

    loop {
        let prev = SNOWFLAKE_STATE.load(Ordering::Acquire);
        let prev_ts = prev >> 12;
        let prev_seq = prev & 0x0FFF;

        let (next_ts, next_seq) = if now_ms > prev_ts {
            (now_ms, 0u64)
        } else if prev_seq < 0x0FFF {
            (prev_ts, prev_seq + 1)
        } else {
            (prev_ts + 1, 0u64)
        };

        let next_state = (next_ts << 12) | next_seq;
        if SNOWFLAKE_STATE
            .compare_exchange_weak(prev, next_state, Ordering::AcqRel, Ordering::Acquire)
            .is_ok()
        {
            return (((next_ts & 0x01FF_FFFF_FFFF) << 22) | (worker_id << 12) | next_seq) as i64;
        }
    }
}

/// MySQL 数据库连接池配置。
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
            url: "mysql://root:password@127.0.0.1:3306/sys_user".to_string(),
            max_connections: default_max_connections(),
            min_connections: default_min_connections(),
            acquire_timeout_secs: default_acquire_timeout_secs(),
        }
    }
}

/// Redis 客户端配置。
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

/// 内部服务调用令牌与网关身份签名验签配置。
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

/// 通用主键请求体（`{"id": 123}`），对齐 Java `com.aidemo.api.admin.vo.IdSo`。
#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct IdSo {
    #[serde(
        serialize_with = "gateway_kernel::ser_i64_str",
        deserialize_with = "gateway_kernel::de_i64_flex"
    )]
    pub id: i64,
}

/// 通用分页响应结构，对齐 Java `com.aidemo.common.result.PageResult`。
#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct PageResult<T: Serialize> {
    pub total: i64,
    pub page_num: i64,
    pub page_size: i64,
    pub total_pages: i64,
    pub records: Vec<T>,
}

impl<T: Serialize> PageResult<T> {
    /// 按总条数和页大小计算总页数并封装分页对象。
    pub fn of(records: Vec<T>, total: i64, page_num: i64, page_size: i64) -> Self {
        let size = page_size.max(1);
        let total_pages = if total <= 0 {
            0
        } else {
            (total + size - 1) / size
        };
        Self {
            total: total.max(0),
            page_num: page_num.max(1),
            page_size: size,
            total_pages,
            records,
        }
    }
}

/// 初始化 MySQL 异步连接池。
pub async fn create_mysql_pool(cfg: &DatabaseConfig) -> Result<MySqlPool, GatewayError> {
    let pool = MySqlPoolOptions::new()
        .max_connections(cfg.max_connections.max(1))
        .min_connections(cfg.min_connections)
        .acquire_timeout(Duration::from_secs(cfg.acquire_timeout_secs.max(1)))
        .connect(&cfg.url)
        .await
        .map_err(|e| GatewayError::Internal(format!("mysql connect failed: {}", e)))?;
    info!("mysql connection pool initialized");
    Ok(pool)
}

/// 初始化带自动重连能力的 Redis `ConnectionManager`。
pub async fn create_redis_manager(cfg: &RedisConfig) -> Result<ConnectionManager, GatewayError> {
    let client = redis::Client::open(cfg.url.as_str())
        .map_err(|e| GatewayError::Internal(format!("redis client init failed: {}", e)))?;
    let mgr = ConnectionManager::new(client)
        .await
        .map_err(|e| GatewayError::Internal(format!("redis connect failed: {}", e)))?;
    info!("redis connection manager initialized");
    Ok(mgr)
}

/// 共享 Redis 操作封装：统一带业务前缀，提供字符串读写、存在判断、删除及分布式互斥锁。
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

    /// 读取不带业务前缀的原始 Redis Key（用于跨服务共享键如 `auth:permissions:{userId}`）。
    pub async fn get_raw(&self, raw_key: &str) -> Result<Option<String>, GatewayError> {
        let mut conn = self.manager.clone();
        conn.get(raw_key)
            .await
            .map_err(|e| GatewayError::Internal(format!("redis get_raw failed: {}", e)))
    }

    /// 写入不带业务前缀的原始 Redis Key 并设置过期时间。
    pub async fn set_ex_raw(
        &self,
        raw_key: &str,
        val: &str,
        ttl_secs: u64,
    ) -> Result<(), GatewayError> {
        let mut conn = self.manager.clone();
        let _: () = conn
            .set_ex(raw_key, val, ttl_secs.max(1))
            .await
            .map_err(|e| GatewayError::Internal(format!("redis set_ex_raw failed: {}", e)))?;
        Ok(())
    }

    /// 删除不带业务前缀的原始 Redis Key。
    pub async fn del_raw(&self, raw_key: &str) -> Result<(), GatewayError> {
        let mut conn = self.manager.clone();
        let _: () = conn
            .del(raw_key)
            .await
            .map_err(|e| GatewayError::Internal(format!("redis del_raw failed: {}", e)))?;
        Ok(())
    }

    /// 使用非阻塞 `SCAN` 按通配模式批量删除原始 Redis Key（避免 `KEYS *` 阻塞）。
    pub async fn del_raw_pattern(&self, pattern: &str) -> Result<u64, GatewayError> {
        let mut conn = self.manager.clone();
        let mut cursor: u64 = 0;
        let mut deleted: u64 = 0;
        loop {
            let (next_cursor, keys): (u64, Vec<String>) = redis::cmd("SCAN")
                .arg(cursor)
                .arg("MATCH")
                .arg(pattern)
                .arg("COUNT")
                .arg(200)
                .query_async(&mut conn)
                .await
                .map_err(|e| GatewayError::Internal(format!("redis scan failed: {}", e)))?;
            if !keys.is_empty() {
                let n: u64 = conn
                    .del(&keys)
                    .await
                    .map_err(|e| GatewayError::Internal(format!("redis batch del failed: {}", e)))?;
                deleted += n;
            }
            cursor = next_cursor;
            if cursor == 0 {
                break;
            }
        }
        Ok(deleted)
    }

    /// 使用 `SET key owner NX EX ttl` 抢占分布式任务互斥锁。
    pub async fn try_lock(
        &self,
        lock_key: &str,
        owner: &str,
        ttl_secs: u64,
    ) -> Result<bool, GatewayError> {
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

    /// 向带业务前缀的 Set 添加成员并刷新过期时间。
    pub async fn sadd_ex(&self, k: &str, member: &str, ttl_secs: u64) -> Result<(), GatewayError> {
        let mut conn = self.manager.clone();
        let full_key = self.key(k);
        let _: () = conn
            .sadd(&full_key, member)
            .await
            .map_err(|e| GatewayError::Internal(format!("redis sadd failed: {}", e)))?;
        let _: () = conn
            .expire(&full_key, ttl_secs.max(1) as i64)
            .await
            .map_err(|e| GatewayError::Internal(format!("redis expire failed: {}", e)))?;
        Ok(())
    }

    /// 从带业务前缀的 Set 移除成员。
    pub async fn srem(&self, k: &str, member: &str) -> Result<(), GatewayError> {
        let mut conn = self.manager.clone();
        let _: () = conn
            .srem(self.key(k), member)
            .await
            .map_err(|e| GatewayError::Internal(format!("redis srem failed: {}", e)))?;
        Ok(())
    }

    /// 读取带业务前缀的 Set 全部成员。
    pub async fn smembers(&self, k: &str) -> Result<Vec<String>, GatewayError> {
        let mut conn = self.manager.clone();
        conn.smembers(self.key(k))
            .await
            .map_err(|e| GatewayError::Internal(format!("redis smembers failed: {}", e)))
    }
}

/// 经网关 HMAC-SHA256 验签后提取的可信调用方身份（等价于 Java `ServletRequestUtil`）。
#[derive(Debug, Clone)]
pub struct VerifiedCaller {
    pub user_id: String,
    pub username: String,
    pub tenant_id: String,
    pub roles: Vec<String>,
}

/// 校验内部调用头：`X-Gateway-Verified: 1` 与常量时间比较的 `X-Internal-Token`。
pub fn verify_internal_token(
    headers: &HeaderMap,
    cfg: &InternalAuthConfig,
) -> Result<(), GatewayError> {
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

/// 校验网关注入的 `X-User-Sig`、`X-Tenant-Sig` 及 `X-User-Ts` 时间窗口，返回可信调用方身份。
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

    let ts_ms = if ts < 10_000_000_000 { ts * 1000 } else { ts };
    let now_ms = Utc::now().timestamp_millis();
    if (now_ms - ts_ms).abs() > cfg.max_timestamp_skew_ms {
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

    if !constant_time_eq(
        expected_user_sig.as_bytes(),
        user_sig.to_ascii_lowercase().as_bytes(),
    ) || !constant_time_eq(
        expected_tenant_sig.as_bytes(),
        tenant_sig.to_ascii_lowercase().as_bytes(),
    ) {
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

/// Axum 中间件：在受保护内部路由上强制校验 `X-Internal-Token` + `X-Gateway-Verified: 1`。
pub async fn require_internal_token_middleware(
    axum::extract::State(cfg): axum::extract::State<InternalAuthConfig>,
    req: Request,
    next: Next,
) -> Result<Response, GatewayError> {
    verify_internal_token(req.headers(), &cfg)?;
    Ok(next.run(req).await)
}


/// 从请求头提取非空去首尾空白的字符串值（统一各域重复的 `header_str` 实现）。
pub fn header_str(headers: &HeaderMap, name: &str) -> Option<String> {
    headers
        .get(name)
        .and_then(|v| v.to_str().ok())
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(str::to_string)
}

/// 从请求头提取可选 `x-user-id`（解析为 `i64`）。
pub fn extract_user_id_opt(headers: &HeaderMap) -> Option<i64> {
    header_str(headers, HEADER_USER_ID).and_then(|v| v.parse::<i64>().ok())
}

/// 从请求头提取可选 `x-trace-id` / `x-request-id`。
pub fn extract_trace_id(headers: &HeaderMap) -> Option<String> {
    header_str(headers, "x-trace-id").or_else(|| header_str(headers, "x-request-id"))
}

/// 统一时间格式化：`YYYY-MM-DD HH:MM:SS`。
pub fn fmt_dt(dt: NaiveDateTime) -> String {
    dt.format("%Y-%m-%d %H:%M:%S").to_string()
}

/// 统一可选时间格式化。
pub fn fmt_dt_opt(dt: Option<NaiveDateTime>) -> Option<String> {
    dt.map(fmt_dt)
}

/// 统一构建带连接池与超时策略的 `reqwest::Client`，替代各域分散的 `Client::builder()`。
pub fn build_http_client(timeout_secs: u64) -> reqwest::Client {
    build_http_client_with_connect(timeout_secs, 5)
}

/// 统一构建自定义请求超时与连接超时的 `reqwest::Client`。
pub fn build_http_client_with_connect(timeout_secs: u64, connect_timeout_secs: u64) -> reqwest::Client {
    reqwest::Client::builder()
        .timeout(Duration::from_secs(timeout_secs.max(1)))
        .connect_timeout(Duration::from_secs(connect_timeout_secs.max(1)))
        .pool_idle_timeout(Duration::from_secs(60))
        .build()
        .unwrap_or_else(|_| reqwest::Client::new())
}

/// 经网关验签后的租户与操作人上下文（供 `ontology-hub`、`ai-agent` 等多域共用，消除域间强耦合）。
#[derive(Debug, Clone)]
pub struct TenantCtx {
    pub tenant_id: i64,
    pub user_id: i64,
    pub username: String,
    pub header_roles: Vec<String>,
}

/// 从请求头验签并提取租户与操作人上下文。
pub fn extract_tenant_ctx(
    headers: &HeaderMap,
    auth_cfg: &InternalAuthConfig,
) -> Result<TenantCtx, GatewayError> {
    let caller = extract_verified_caller(headers, auth_cfg)?;
    let user_id: i64 = caller
        .user_id
        .trim()
        .parse()
        .map_err(|_| GatewayError::Unauthorized("非法的用户身份标识".to_string()))?;
    let tenant_id: i64 = caller
        .tenant_id
        .trim()
        .parse()
        .map_err(|_| GatewayError::Unauthorized("非法的租户标识".to_string()))?;
    if tenant_id <= 0 {
        return Err(GatewayError::Unauthorized("租户标识无效".to_string()));
    }
    Ok(TenantCtx {
        tenant_id,
        user_id,
        username: caller.username,
        header_roles: caller.roles,
    })
}

/// 跨服务共享的内部用户组织/角色上下文 DTO（用于 `admin-system` -> `data-warehouse`/`data-bi` 内部鉴权与 RLS 过滤）。
#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct InternalUserContext {
    pub user_id: i64,
    pub username: Option<String>,
    #[serde(default)]
    pub dept_ids: Vec<i64>,
    #[serde(default)]
    pub role_codes: Vec<String>,
    #[serde(default)]
    pub role_ids: Vec<i64>,
    #[serde(default)]
    pub role_group_ids: Vec<i64>,
}

#[cfg(test)]
mod tests {
    use super::*;
    use axum::http::HeaderValue;
    use gateway_kernel::GatewayMarker;
    use std::collections::HashSet;

    #[test]
    fn snowflake_ids_are_positive_strictly_increasing_and_unique() {
        let mut set = HashSet::with_capacity(5000);
        let mut prev = 0i64;
        for _ in 0..5000 {
            let id = next_snowflake_id();
            assert!(id > 0);
            assert!(id > prev, "snowflake id must be strictly increasing");
            assert!(set.insert(id), "duplicate snowflake id detected");
            prev = id;
        }
    }

    #[test]
    fn page_result_calculates_total_pages_boundaries() {
        let p0: PageResult<i32> = PageResult::of(vec![], 0, 0, 0);
        assert_eq!(p0.total, 0);
        assert_eq!(p0.page_num, 1);
        assert_eq!(p0.page_size, 1);
        assert_eq!(p0.total_pages, 0);

        let p1 = PageResult::of(vec![1, 2], 21, 2, 10);
        assert_eq!(p1.total_pages, 3);
        assert_eq!(p1.page_num, 2);
    }

    #[test]
    fn verify_internal_token_and_extract_verified_caller_roundtrip() {
        let cfg = InternalAuthConfig {
            enabled: true,
            internal_token: "test-secret-token-123".to_string(),
            max_timestamp_skew_ms: 60_000,
        };
        let mut headers = HeaderMap::new();
        GatewayMarker::apply(&mut headers, &cfg.internal_token, "req-1", "127.0.0.1");
        let signer = IdentitySigner::new(cfg.internal_token.clone());
        signer
            .inject_signed_identity(
                &mut headers,
                "42",
                "alice",
                "1",
                &["ROLE_ADMIN".to_string(), "ROLE_USER".to_string()],
            )
            .expect("sign headers");

        let caller = extract_verified_caller(&headers, &cfg).expect("valid caller");
        assert_eq!(caller.user_id, "42");
        assert_eq!(caller.username, "alice");
        assert_eq!(caller.tenant_id, "1");
        assert_eq!(caller.roles, vec!["ROLE_ADMIN", "ROLE_USER"]);

        // 篡改签名必须被拒绝
        headers.insert(HEADER_USER_SIG, HeaderValue::from_static("deadbeef"));
        assert!(extract_verified_caller(&headers, &cfg).is_err());

        // 兼容毫秒级时间戳
        let ts_ms = Utc::now().timestamp_millis();
        headers.insert(HEADER_USER_TS, HeaderValue::from_str(&ts_ms.to_string()).unwrap());
        headers.insert(HEADER_USER_SIG, HeaderValue::from_str(&signer.sign_user("42", ts_ms).unwrap()).unwrap());
        headers.insert(HEADER_TENANT_SIG, HeaderValue::from_str(&signer.sign_tenant("42", "1", ts_ms).unwrap()).unwrap());
        assert!(extract_verified_caller(&headers, &cfg).is_ok());
    }
}
