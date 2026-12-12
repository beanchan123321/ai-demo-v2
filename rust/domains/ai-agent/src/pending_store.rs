//! 跨轮次待确认/澄清动作存储（Redis `chat:pending:{sessionId}` 5 分钟 TTL + 本地内存降级）。

use crate::models::PendingAction;
use admin_infra::RedisHelper;
use moka::future::Cache;
use redis::AsyncCommands;
use std::time::Duration;
use tracing::warn;

#[derive(Clone)]
pub struct PendingActionStore {
    redis: Option<RedisHelper>,
    local: Cache<String, PendingAction>,
    ttl_seconds: u64,
}

impl PendingActionStore {
    pub fn new(redis: Option<RedisHelper>, ttl_seconds: u64) -> Self {
        let ttl = ttl_seconds.max(30);
        let local = Cache::builder()
            .time_to_live(Duration::from_secs(ttl))
            .max_capacity(4096)
            .build();
        Self {
            redis,
            local,
            ttl_seconds: ttl,
        }
    }

    fn key(session_id: &str) -> String {
        format!("chat:pending:{}", session_id.trim())
    }

    pub async fn save(&self, action: &PendingAction) {
        let k = Self::key(&action.session_id);
        self.local.insert(k.clone(), action.clone()).await;
        if let Some(ref r) = self.redis {
            if let Ok(payload) = serde_json::to_string(action) {
                let mut conn = r.manager.clone();
                let res: Result<(), redis::RedisError> =
                    conn.set_ex(&k, payload, self.ttl_seconds).await;
                if let Err(e) = res {
                    warn!(key = %k, error = %e, "写入 Redis PendingAction 失败，已回退本地缓存");
                }
            }
        }
    }

    pub async fn get(&self, session_id: &str) -> Option<PendingAction> {
        let k = Self::key(session_id);
        if let Some(ref r) = self.redis {
            let mut conn = r.manager.clone();
            if let Ok(Some(raw)) = conn.get::<_, Option<String>>(&k).await {
                if let Ok(parsed) = serde_json::from_str::<PendingAction>(&raw) {
                    return Some(parsed);
                }
            }
        }
        self.local.get(&k).await
    }

    pub async fn clear(&self, session_id: &str) {
        let k = Self::key(session_id);
        self.local.invalidate(&k).await;
        if let Some(ref r) = self.redis {
            let mut conn = r.manager.clone();
            let _: Result<(), _> = conn.del(&k).await;
        }
    }
}
