//! 休眠账号定时巡检禁用任务（`DormantAccountTask`），通过 Redis 分布式锁保证多副本单次执行。

use admin_infra::RedisHelper;
use chrono::{Duration as ChronoDuration, Utc};
use sqlx::MySqlPool;
use std::time::Duration;
use tokio::task::JoinHandle;
use tracing::{info, warn};

/// Equivalent to `DormantAccountTask`: periodically disables accounts inactive beyond `dormant_days`,
/// coordinated across replicas via Redis distributed lock.
pub fn start_dormant_account_task(
    enabled: bool,
    dormant_days: i64,
    db: MySqlPool,
    redis: RedisHelper,
) -> Option<JoinHandle<()>> {
    if !enabled {
        return None;
    }
    let days = dormant_days.max(7);
    Some(tokio::spawn(async move {
        let mut ticker = tokio::time::interval(Duration::from_secs(3600));
        loop {
            ticker.tick().await;
            if let Ok(true) = redis
                .try_lock("lock:admin-system:dormant-account", "admin-core", 3500)
                .await
            {
                let cutoff = (Utc::now() - ChronoDuration::days(days)).naive_utc();
                let dormant_ids: Vec<i64> = match sqlx::query_scalar(
                    "SELECT id FROM sys_user \
                     WHERE deleted = 0 AND status = 1 \
                       AND COALESCE(last_login_time, create_time) < ? \
                       AND username <> 'admin' AND id <> 1",
                )
                .bind(cutoff)
                .fetch_all(&db)
                .await
                {
                    Ok(ids) => ids,
                    Err(e) => {
                        warn!(error = %e, "dormant account query failed");
                        continue;
                    }
                };
                if dormant_ids.is_empty() {
                    continue;
                }
                match sqlx::query(
                    "UPDATE sys_user SET status = 0, update_time = NOW() \
                     WHERE deleted = 0 AND status = 1 \
                       AND COALESCE(last_login_time, create_time) < ? \
                       AND username <> 'admin' AND id <> 1",
                )
                .bind(cutoff)
                .execute(&db)
                .await
                {
                    Ok(res) => {
                        for uid in &dormant_ids {
                            let _ = redis.del_raw(&format!("auth:permissions:{}", uid)).await;
                            let set_key = format!("auth:refresh-ids:{}", uid);
                            if let Ok(jtis) = redis.smembers(&set_key).await {
                                for jti in jtis {
                                    let _ = redis.del(&format!("auth:refresh:{}", jti)).await;
                                }
                            }
                            let _ = redis.del(&set_key).await;
                            let _ = redis.del(&format!("auth:last-active:{}", uid)).await;
                        }
                        if res.rows_affected() > 0 {
                            info!(
                                disabled_count = res.rows_affected(),
                                %cutoff,
                                "dormant accounts disabled"
                            );
                        }
                    }
                    Err(e) => {
                        warn!(error = %e, "dormant account scan failed");
                    }
                }
            }
        }
    }))
}
