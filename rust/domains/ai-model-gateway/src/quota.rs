//! 多租户 QPS 与每日 Token 熔断服务（优先 Redis，异常时自动降级本地 `moka` 缓存）。

use crate::models::AiTenantQuotaRow;
use admin_infra::RedisHelper;
use chrono::Local;
use gateway_kernel::GatewayError;
use moka::future::Cache;
use redis::AsyncCommands;
use sqlx::MySqlPool;
use std::sync::atomic::{AtomicI64, Ordering};
use std::sync::Arc;
use std::time::{Duration, SystemTime, UNIX_EPOCH};
use tracing::debug;

const QPS_WINDOW_SECS: u64 = 2;
const DAILY_CACHE_EXPIRE_HOURS: u64 = 25;
const CACHE_MAX_SIZE: u64 = 10_000;

pub struct TenantQuotaService {
    db: MySqlPool,
    redis: Option<RedisHelper>,
    local_qps_cache: Cache<String, Arc<AtomicI64>>,
    local_daily_token_cache: Cache<String, Arc<AtomicI64>>,
}

impl TenantQuotaService {
    pub fn new(db: MySqlPool, redis: Option<RedisHelper>) -> Self {
        let local_qps_cache = Cache::builder()
            .max_capacity(CACHE_MAX_SIZE)
            .time_to_live(Duration::from_secs(QPS_WINDOW_SECS))
            .build();
        let local_daily_token_cache = Cache::builder()
            .max_capacity(CACHE_MAX_SIZE)
            .time_to_live(Duration::from_secs(DAILY_CACHE_EXPIRE_HOURS * 3600))
            .build();
        Self {
            db,
            redis,
            local_qps_cache,
            local_daily_token_cache,
        }
    }

    /// 调用前检查租户 QPS 与每日 Token 配额，超限返回 429 错误。
    pub async fn check_quota_before_call(&self, tenant_id: i64) -> Result<(), GatewayError> {
        let quota: Option<AiTenantQuotaRow> = sqlx::query_as(
            "SELECT id, tenant_id, qps_limit, daily_token_limit, is_enabled, created_at, updated_at \
             FROM ai_tenant_quota WHERE tenant_id = ? AND is_enabled = 1 LIMIT 1",
        )
        .bind(tenant_id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询租户配额失败: {}", e)))?;

        let Some(quota) = quota else {
            return Ok(());
        };

        if quota.qps_limit > 0 {
            let qps = self.increment_qps(tenant_id).await;
            if qps > i64::from(quota.qps_limit) {
                return Err(GatewayError::TooManyRequests(
                    "租户 QPS 超限 (429 Too Many Requests)".to_string(),
                ));
            }
        }
        if quota.daily_token_limit > 0 {
            let used = self.get_daily_tokens(tenant_id).await;
            if used >= quota.daily_token_limit {
                return Err(GatewayError::TooManyRequests(
                    "租户每日 Token 配额已耗尽 (429 Too Many Requests)".to_string(),
                ));
            }
        }
        Ok(())
    }

    /// 累计租户当日 Token 用量（Redis 优先，异常降级本地缓存）。
    pub async fn record_token_usage(&self, tenant_id: i64, tokens: i64) {
        if tokens <= 0 {
            return;
        }
        let key = daily_key(tenant_id);
        if let Some(redis) = &self.redis {
            let mut conn = redis.manager.clone();
            let incr_res: redis::RedisResult<i64> = conn.incr(&key, tokens).await;
            if incr_res.is_ok() {
                let _: redis::RedisResult<bool> = conn
                    .expire(&key, (DAILY_CACHE_EXPIRE_HOURS * 3600) as i64)
                    .await;
                return;
            }
            if let Err(e) = incr_res {
                debug!(error = %e, "Redis 记录 Token 降级 moka");
            }
        }
        let counter = self
            .local_daily_token_cache
            .get_with(key, async { Arc::new(AtomicI64::new(0)) }).await;
        counter.fetch_add(tokens, Ordering::Relaxed);
    }

    async fn increment_qps(&self, tenant_id: i64) -> i64 {
        let sec = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map(|d| d.as_secs())
            .unwrap_or(0);
        let key = format!("ai:gw:qps:{}:{}", tenant_id, sec);
        if let Some(redis) = &self.redis {
            let mut conn = redis.manager.clone();
            match conn.incr::<_, _, i64>(&key, 1).await {
                Ok(val) => {
                    let _: redis::RedisResult<bool> =
                        conn.expire(&key, QPS_WINDOW_SECS as i64).await;
                    return val;
                }
                Err(e) => {
                    debug!(error = %e, "Redis QPS 计数降级 moka");
                }
            }
        }
        let counter = self
            .local_qps_cache
            .get_with(key, async { Arc::new(AtomicI64::new(0)) }).await;
        counter.fetch_add(1, Ordering::Relaxed) + 1
    }

    async fn get_daily_tokens(&self, tenant_id: i64) -> i64 {
        let key = daily_key(tenant_id);
        if let Some(redis) = &self.redis {
            let mut conn = redis.manager.clone();
            match conn.get::<_, Option<String>>(&key).await {
                Ok(Some(v)) => {
                    if let Ok(parsed) = v.parse::<i64>() {
                        return parsed;
                    }
                }
                Ok(None) => return 0,
                Err(e) => {
                    debug!(error = %e, "Redis 读取日 Token 降级 moka");
                }
            }
        }
        self.local_daily_token_cache
            .get(&key)
            .await
            .map(|c| c.load(Ordering::Relaxed))
            .unwrap_or(0)
    }
}

fn daily_key(tenant_id: i64) -> String {
    let today = Local::now().format("%Y-%m-%d");
    format!("ai:gw:tokens:{}:{}", tenant_id, today)
}
