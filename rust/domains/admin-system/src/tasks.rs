use admin_infra::RedisHelper;
use chrono::{Duration as ChronoDuration, Utc};
use sqlx::PgPool;
use std::time::Duration;
use tokio::task::JoinHandle;
use tracing::{info, warn};

/// Equivalent to `DormantAccountTask`: periodically disables accounts inactive beyond `dormant_days`,
/// coordinated across replicas via Redis distributed lock.
pub fn start_dormant_account_task(
    enabled: bool,
    dormant_days: i64,
    pg: PgPool,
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
                let cutoff = Utc::now() - ChronoDuration::days(days);
                match sqlx::query(
                    "UPDATE sys_user SET status = 0, update_time = $1 \
                     WHERE deleted = 0 AND status = 1 \
                       AND COALESCE(last_login_time, create_time) < $2 \
                       AND username <> 'admin'",
                )
                .bind(Utc::now())
                .bind(cutoff)
                .execute(&pg)
                .await
                {
                    Ok(res) => {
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
