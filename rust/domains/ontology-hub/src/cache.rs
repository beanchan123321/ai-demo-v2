//! 语义上下文两级缓存（L1 `moka::future::Cache` + L2 Redis `ont:sem:{tenantId}:{classCode}`），
//! 等价于 Java `OntologyCacheService`。

use crate::models::SemanticContextVO;
use admin_infra::RedisHelper;
use moka::future::Cache;
use redis::AsyncCommands;
use std::time::Duration;
use tracing::warn;

const REDIS_PREFIX: &str = "ont:sem:";

pub struct OntologyCacheService {
    l1: Cache<String, SemanticContextVO>,
    redis: Option<RedisHelper>,
    l2_ttl_secs: u64,
}

impl OntologyCacheService {
    pub fn new(redis: Option<RedisHelper>, l1_ttl_secs: u64, l2_ttl_secs: u64) -> Self {
        let l1 = Cache::builder()
            .max_capacity(1000)
            .time_to_live(Duration::from_secs(l1_ttl_secs.max(5)))
            .build();
        Self {
            l1,
            redis,
            l2_ttl_secs: l2_ttl_secs.max(10),
        }
    }

    fn key(tenant_id: i64, class_code: &str) -> String {
        format!("{}{}:{}", REDIS_PREFIX, tenant_id, class_code.trim())
    }

    pub async fn get(&self, tenant_id: i64, class_code: &str) -> Option<SemanticContextVO> {
        let key = Self::key(tenant_id, class_code);
        if let Some(hit) = self.l1.get(&key).await {
            return Some(hit);
        }
        if let Some(r) = &self.redis {
            let mut conn = r.manager.clone();
            match conn.get::<_, Option<String>>(&key).await {
                Ok(Some(raw)) => {
                    if let Ok(ctx) = serde_json::from_str::<SemanticContextVO>(&raw) {
                        self.l1.insert(key, ctx.clone()).await;
                        return Some(ctx);
                    }
                }
                Ok(None) => {}
                Err(e) => {
                    warn!(tenant_id, class_code, error = %e, "读取 Redis 语义上下文缓存失败");
                }
            }
        }
        None
    }

    pub async fn put(&self, tenant_id: i64, class_code: &str, ctx: &SemanticContextVO) {
        let key = Self::key(tenant_id, class_code);
        self.l1.insert(key.clone(), ctx.clone()).await;
        if let Some(r) = &self.redis {
            if let Ok(raw) = serde_json::to_string(ctx) {
                let mut conn = r.manager.clone();
                let _: Result<(), _> = conn.set_ex(&key, raw, self.l2_ttl_secs).await;
            }
        }
    }

    pub async fn evict_class(&self, tenant_id: i64, class_code: &str) {
        let key = Self::key(tenant_id, class_code);
        self.l1.invalidate(&key).await;
        if let Some(r) = &self.redis {
            let mut conn = r.manager.clone();
            let _: Result<(), _> = conn.del(&key).await;
        }
    }

    pub async fn evict_tenant_all(&self, tenant_id: i64) {
        self.l1.invalidate_all();
        if let Some(r) = &self.redis {
            let pattern = format!("{}{}:*", REDIS_PREFIX, tenant_id);
            let mut conn = r.manager.clone();
            if let Ok(keys) = redis::cmd("KEYS")
                .arg(&pattern)
                .query_async::<Vec<String>>(&mut conn)
                .await
            {
                if !keys.is_empty() {
                    let _: Result<(), _> = conn.del(keys).await;
                }
            }
        }
    }
}
