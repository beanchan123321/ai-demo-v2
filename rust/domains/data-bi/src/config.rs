//! `data-bi` 领域配置与共享状态定义。

use admin_infra::{InternalAuthConfig, RedisHelper};
use moka::future::Cache;
use serde::{Deserialize, Serialize};
use sqlx::MySqlPool;
use std::sync::Arc;
use std::time::Duration;

#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DataBiDomainConfig {
    #[serde(default = "default_warehouse_base_url")]
    pub warehouse_base_url: String,
    #[serde(default = "default_public_link_rl")]
    pub public_link_rate_limit_per_minute: u64,
    #[serde(default)]
    pub jwt_secret: String,
    #[serde(default = "default_ai_cache_ttl_secs")]
    pub ai_cache_ttl_seconds: u64,
    #[serde(default = "default_connect_timeout_secs")]
    pub warehouse_connect_timeout_secs: u64,
    #[serde(default = "default_read_timeout_secs")]
    pub warehouse_read_timeout_secs: u64,
}

fn default_warehouse_base_url() -> String {
    "http://127.0.0.1:9087".to_string()
}

fn default_public_link_rl() -> u64 {
    300
}

fn default_ai_cache_ttl_secs() -> u64 {
    300
}

fn default_connect_timeout_secs() -> u64 {
    5
}

fn default_read_timeout_secs() -> u64 {
    60
}

impl Default for DataBiDomainConfig {
    fn default() -> Self {
        Self {
            warehouse_base_url: default_warehouse_base_url(),
            public_link_rate_limit_per_minute: default_public_link_rl(),
            jwt_secret: String::new(),
            ai_cache_ttl_seconds: default_ai_cache_ttl_secs(),
            warehouse_connect_timeout_secs: default_connect_timeout_secs(),
            warehouse_read_timeout_secs: default_read_timeout_secs(),
        }
    }
}

#[derive(Clone)]
pub struct DataBiState {
    pub config: Arc<DataBiDomainConfig>,
    pub internal_auth: Arc<InternalAuthConfig>,
    pub db: MySqlPool,
    pub redis: Option<RedisHelper>,
    pub http: reqwest::Client,
    /// AI 分析结果本地缓存（对齐 Java `@Cacheable("ai-analysis")`）
    pub ai_cache: Cache<String, serde_json::Value>,
    /// 公开链接接口频率限制本地兜底（Redis 不可用时降级，窗口 60s）
    pub link_rl_fallback: Cache<String, u64>,
    /// 公开链接密码失败次数本地兜底（Redis 不可用时降级，窗口 15min）
    pub link_fail_fallback: Cache<String, u64>,
}

impl DataBiState {
    pub fn new(
        config: DataBiDomainConfig,
        internal_auth: InternalAuthConfig,
        db: MySqlPool,
        redis: Option<RedisHelper>,
    ) -> anyhow::Result<Self> {
        let http = reqwest::Client::builder()
            .connect_timeout(Duration::from_secs(
                config.warehouse_connect_timeout_secs.max(1),
            ))
            .timeout(Duration::from_secs(config.warehouse_read_timeout_secs.max(5)))
            .build()?;

        let ai_cache = Cache::builder()
            .max_capacity(2_000)
            .time_to_live(Duration::from_secs(config.ai_cache_ttl_seconds.max(10)))
            .build();

        let link_rl_fallback = Cache::builder()
            .max_capacity(50_000)
            .time_to_live(Duration::from_secs(60))
            .build();

        let link_fail_fallback = Cache::builder()
            .max_capacity(50_000)
            .time_to_live(Duration::from_secs(15 * 60))
            .build();

        Ok(Self {
            config: Arc::new(config),
            internal_auth: Arc::new(internal_auth),
            db,
            redis,
            http,
            ai_cache,
            link_rl_fallback,
            link_fail_fallback,
        })
    }
}

/// 原子递增 Redis 计数器并在首次创建时设置过期时间（固定窗口限流 / 失败计数）。
pub async fn redis_incr_with_ttl(
    redis: &RedisHelper,
    key: &str,
    ttl_secs: u64,
) -> Result<u64, gateway_kernel::GatewayError> {
    let mut conn = redis.manager.clone();
    let full_key = format!("{}{}", redis.prefix, key);
    let cnt: i64 = redis::cmd("INCR")
        .arg(&full_key)
        .query_async(&mut conn)
        .await
        .map_err(|e| gateway_kernel::GatewayError::Internal(format!("redis incr failed: {}", e)))?;
    if cnt == 1 {
        let _: Result<(), _> = redis::cmd("EXPIRE")
            .arg(&full_key)
            .arg(ttl_secs.max(1) as i64)
            .query_async(&mut conn)
            .await;
    }
    Ok(cnt.max(0) as u64)
}
