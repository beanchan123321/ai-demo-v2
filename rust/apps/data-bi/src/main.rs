//! `data-bi` 独立进程入口（端口 9086）：
//! 与 `data-core`（端口 9087）完全解耦，通过 HTTP + 内部签名头调用数仓服务，
//! 支撑大屏驾驶舱、图表管理、发布冻结、公开链接、模板市场与 AI 分析。

use admin_infra::{
    create_mysql_pool, create_redis_manager, DatabaseConfig, InternalAuthConfig, RedisConfig,
    RedisHelper,
};
use anyhow::{Context, Result};
use axum::extract::DefaultBodyLimit;
use axum::routing::get;
use axum::{Json, Router};
use data_bi::{data_bi_router, init_data_bi, DataBiDomainConfig};
use figment::providers::{Env, Format, Toml};
use figment::Figment;
use gateway_kernel::ApiResponse;
use serde::{Deserialize, Serialize};
use std::net::SocketAddr;
use std::path::PathBuf;
use tokio::net::TcpListener;
use admin_infra::{operation_audit_middleware, OperationAuditSender};
use tower_http::trace::TraceLayer;
use tracing::{info, warn};
use tracing_subscriber::EnvFilter;

#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
struct DataBiAppConfig {
    listen_addr: String,
    #[serde(default)]
    database: DatabaseConfig,
    #[serde(default)]
    redis: RedisConfig,
    #[serde(default)]
    internal_auth: InternalAuthConfig,
    #[serde(default)]
    data_bi: DataBiDomainConfig,
}

fn config_path() -> PathBuf {
    std::env::var("DATA_BI_CONFIG_FILE")
        .map(PathBuf::from)
        .unwrap_or_else(|_| PathBuf::from("config/data-bi.toml"))
}

fn load_config() -> Result<DataBiAppConfig> {
    let figment = Figment::new()
        .merge(Toml::file(config_path()))
        .merge(Env::prefixed("DATA_BI_").split("__"));
    let mut cfg: DataBiAppConfig = figment
        .extract()
        .context("failed to load data-bi config")?;

    if let Ok(token) = std::env::var("AIDEMO_INTERNAL_TOKEN") {
        if !token.trim().is_empty() {
            cfg.internal_auth.internal_token = token;
        }
    }
    if let Ok(db_url) =
        std::env::var("DATA_BI_DATABASE_URL").or_else(|_| std::env::var("DATABASE_URL"))
    {
        if !db_url.trim().is_empty() {
            cfg.database.url = db_url;
        }
    }
    if let Ok(redis_url) = std::env::var("REDIS_URL") {
        if !redis_url.trim().is_empty() {
            cfg.redis.url = redis_url;
        }
    }
    if let Ok(dw_url) = std::env::var("WAREHOUSE_BASE_URL")
        .or_else(|_| std::env::var("DATA_WAREHOUSE_URL"))
    {
        if !dw_url.trim().is_empty() {
            cfg.data_bi.warehouse_base_url = dw_url;
        }
    }
    if let Ok(jwt_secret) = std::env::var("JWT_SECRET") {
        if !jwt_secret.trim().is_empty() {
            cfg.data_bi.jwt_secret = jwt_secret;
        }
    }
    Ok(cfg)
}

#[tokio::main]
async fn main() -> Result<()> {
    let _ = dotenvy::dotenv();
    tracing_subscriber::fmt()
        .with_env_filter(
            EnvFilter::try_from_default_env().unwrap_or_else(|_| EnvFilter::new("info")),
        )
        .json()
        .init();

    let cfg = load_config()?;
    let addr: SocketAddr = cfg
        .listen_addr
        .parse()
        .context("invalid data-bi listenAddr")?;

    let db = create_mysql_pool(&cfg.database)
        .await
        .map_err(|e| anyhow::anyhow!("mysql data_bi init failed: {}", e))?;

    let redis = if !cfg.redis.url.trim().is_empty() {
        match create_redis_manager(&cfg.redis).await {
            Ok(mgr) => Some(RedisHelper::new(mgr, cfg.redis.key_prefix.clone())),
            Err(e) => {
                warn!(error = %e, "Redis 连接失败，公开链接限流与锁定将降级为本地内存缓存");
                None
            }
        }
    } else {
        None
    };

    let bi_state = init_data_bi(
        cfg.data_bi.clone(),
        cfg.internal_auth.clone(),
        db,
        redis,
    )
    .map_err(|e| anyhow::anyhow!("data-bi init failed: {}", e))?;

    let app = Router::new()
        .route("/health", get(health_handler))
        .route("/actuator/health", get(health_handler))
        .merge(data_bi_router(bi_state))
        .layer(DefaultBodyLimit::max(25 * 1024 * 1024))
        .layer(axum::middleware::from_fn_with_state(
            OperationAuditSender::from_env("data-bi", "http://127.0.0.1:8081", cfg.internal_auth.internal_token.clone()),
            operation_audit_middleware,
        ))
        .layer(TraceLayer::new_for_http());

    info!(%addr, warehouse = %cfg.data_bi.warehouse_base_url, "starting standalone Rust data-bi service");
    let listener = TcpListener::bind(addr).await?;
    axum::serve(listener, app)
        .with_graceful_shutdown(shutdown_signal())
        .await?;

    Ok(())
}

async fn health_handler() -> Json<ApiResponse<serde_json::Value>> {
    Json(ApiResponse::ok(serde_json::json!({
        "status": "UP",
        "service": "data-bi",
        "domains": ["data-bi"]
    })))
}

async fn shutdown_signal() {
    let ctrl_c = async {
        let _ = tokio::signal::ctrl_c().await;
    };

    #[cfg(unix)]
    let terminate = async {
        if let Ok(mut sigterm) =
            tokio::signal::unix::signal(tokio::signal::unix::SignalKind::terminate())
        {
            sigterm.recv().await;
        }
    };

    #[cfg(not(unix))]
    let terminate = std::future::pending::<()>();

    tokio::select! {
        _ = ctrl_c => {},
        _ = terminate => {},
    }
}
