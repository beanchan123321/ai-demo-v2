//! `data-core` 主入口：挂载 `data-warehouse` 领域（端口 9087），
//! 托管 Debezium + Redpanda + Doris Routine Load 后台巡检协程，并预留 `data-bi` 同进程合入位点。

use admin_infra::{create_mysql_pool, DatabaseConfig, InternalAuthConfig};
use anyhow::{Context, Result};
use axum::extract::DefaultBodyLimit;
use axum::routing::get;
use axum::{Json, Router};
use data_warehouse::{
    data_warehouse_router, init_data_warehouse, run_cdc_monitor_loop, DataWarehouseDomainConfig,
};
use figment::providers::{Env, Format, Toml};
use figment::Figment;
use gateway_kernel::ApiResponse;
use serde::{Deserialize, Serialize};
use sqlx::mysql::{MySqlConnectOptions, MySqlPoolOptions};
use std::str::FromStr;
use std::net::SocketAddr;
use std::path::PathBuf;
use std::time::Duration;
use tokio::net::TcpListener;
use admin_infra::{operation_audit_middleware, OperationAuditSender};
use tower_http::trace::TraceLayer;
use tracing::{info, warn};
use tracing_subscriber::EnvFilter;

#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
struct DataCoreConfig {
    listen_addr: String,
    #[serde(default)]
    database: DatabaseConfig,
    #[serde(default)]
    internal_auth: InternalAuthConfig,
    #[serde(default)]
    data_warehouse: DataWarehouseDomainConfig,
}

fn config_path() -> PathBuf {
    std::env::var("DATA_CORE_CONFIG_FILE")
        .map(PathBuf::from)
        .unwrap_or_else(|_| PathBuf::from("config/data-core.toml"))
}

fn load_config() -> Result<DataCoreConfig> {
    let figment = Figment::new()
        .merge(Toml::file(config_path()))
        .merge(Env::prefixed("DATA_CORE_").split("__"));
    let mut cfg: DataCoreConfig = figment
        .extract()
        .context("failed to load data-core config")?;

    if let Ok(token) = std::env::var("AIDEMO_INTERNAL_TOKEN") {
        if !token.trim().is_empty() {
            cfg.internal_auth.internal_token = token;
        }
    }
    if let Ok(db_url) =
        std::env::var("DW_DATABASE_URL").or_else(|_| std::env::var("DATABASE_URL"))
    {
        if !db_url.trim().is_empty() {
            cfg.database.url = db_url;
        }
    }
    if let Ok(doris_url) = std::env::var("DORIS_URL") {
        if !doris_url.trim().is_empty() {
            cfg.data_warehouse.doris.url = doris_url;
        }
    }
    // 若未单独配置 Doris Stream Load 账密，从 mysql://user:pass@host:port/db 自动派生
    if cfg.data_warehouse.doris.password.is_empty() {
        if let Some(rest) = cfg.data_warehouse.doris.url.strip_prefix("mysql://") {
            if let Some((creds, _host_part)) = rest.split_once('@') {
                if let Some((u, p)) = creds.split_once(':') {
                    if !u.is_empty() {
                        cfg.data_warehouse.doris.username = u.to_string();
                    }
                    cfg.data_warehouse.doris.password = p.to_string();
                }
            }
        }
    }
    if let Ok(fe_http) = std::env::var("DORIS_FE_HTTP_URL") {
        if !fe_http.trim().is_empty() {
            cfg.data_warehouse.doris.fe_http_url = fe_http;
        }
    }
    if let Ok(deb_url) = std::env::var("DEBEZIUM_CONNECT_URL") {
        if !deb_url.trim().is_empty() {
            cfg.data_warehouse.cdc_engine.debezium_connect_url = deb_url;
        }
    }
    if let Ok(brokers) = std::env::var("KAFKA_BOOTSTRAP_SERVERS") {
        if !brokers.trim().is_empty() {
            cfg.data_warehouse.cdc_engine.kafka_bootstrap_servers = brokers;
        }
    }
    if let Ok(secret) = std::env::var("DATASOURCE_SECRET_KEY") {
        if !secret.trim().is_empty() {
            cfg.data_warehouse.secret_key = secret;
        }
    }
    if let Ok(bi_url) = std::env::var("BI_SERVICE_URL") {
        if !bi_url.trim().is_empty() {
            cfg.data_warehouse.bi_base_url = bi_url;
        }
    }
    if let Ok(mon_url) = std::env::var("MONITOR_SERVICE_URL") {
        if !mon_url.trim().is_empty() {
            cfg.data_warehouse.monitor_base_url = mon_url;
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
        .context("invalid data-core listenAddr")?;

    let db = create_mysql_pool(&cfg.database)
        .await
        .map_err(|e| anyhow::anyhow!("mysql data_warehouse init failed: {}", e))?;

    let doris_pool = if !cfg.data_warehouse.doris.url.trim().is_empty() {
        let doris_opts = MySqlConnectOptions::from_str(&cfg.data_warehouse.doris.url)
            .map(|o| o.pipes_as_concat(false).no_engine_substitution(false));
        match doris_opts {
            Ok(opts) => match MySqlPoolOptions::new()
                .max_connections(cfg.data_warehouse.doris.max_pool_size.max(16))
                .test_before_acquire(false)
                .idle_timeout(Duration::from_secs(60))
                .acquire_timeout(Duration::from_secs(
                    cfg.data_warehouse.doris.query_timeout_seconds.clamp(5, 30),
                ))
                .connect_with(opts)
                .await
            {
                Ok(p) => Some(p),
                Err(e) => {
                    warn!(error = %e, "Doris 连接池初始化失败，将延迟降级并在配置可用时动态连接");
                    None
                }
            },
            Err(e) => {
                warn!(error = %e, "Doris URL 解析失败，将延迟降级");
                None
            }
        }
    } else {
        None
    };

    let dw_state = init_data_warehouse(
        cfg.data_warehouse.clone(),
        cfg.internal_auth.clone(),
        db,
        doris_pool,
    )
    .map_err(|e| anyhow::anyhow!("data-warehouse init failed: {}", e))?;

    let (shutdown_tx, shutdown_rx) = tokio::sync::watch::channel(false);
    let monitor_handle = if cfg.data_warehouse.cdc_engine.scheduler_enabled {
        let engine = dw_state.sync_engine.clone();
        let db_pool = dw_state.db.clone();
        let poll_secs = cfg.data_warehouse.cdc_engine.poll_interval_seconds;
        Some(tokio::spawn(run_cdc_monitor_loop(
            engine,
            db_pool,
            poll_secs,
            shutdown_rx,
        )))
    } else {
        None
    };

    let mt_handle = if cfg.data_warehouse.materialized_refresh_enabled
        && cfg.data_warehouse.cdc_engine.scheduler_enabled
    {
        let ops = dw_state.ops.clone();
        let mut rx = shutdown_tx.subscribe();
        Some(tokio::spawn(async move {
            let mut ticker = tokio::time::interval(Duration::from_secs(300));
            // 跳过启动瞬间首跳，避免冷启动阻塞 Doris
            ticker.tick().await;
            loop {
                tokio::select! {
                    _ = ticker.tick() => {
                        let _ = ops.mt_refresh_all().await;
                    }
                    _ = rx.changed() => {
                        if *rx.borrow() {
                            break;
                        }
                    }
                }
            }
        }))
    } else {
        None
    };

    let app = Router::new()
        .route("/health", get(health_handler))
        .route("/actuator/health", get(health_handler))
        .merge(data_warehouse_router(dw_state))
        .layer(DefaultBodyLimit::max(25 * 1024 * 1024))
        .layer(axum::middleware::from_fn_with_state(
            OperationAuditSender::from_env("data-core", "http://127.0.0.1:8081", cfg.internal_auth.internal_token.clone()),
            operation_audit_middleware,
        ))
        .layer(TraceLayer::new_for_http());

    info!(%addr, "starting Rust data-core (data-warehouse + debezium/stream-load)");
    let listener = TcpListener::bind(addr).await?;
    axum::serve(listener, app)
        .with_graceful_shutdown(shutdown_signal())
        .await?;

    let _ = shutdown_tx.send(true);
    if let Some(h) = monitor_handle {
        let _ = h.await;
    }
    if let Some(h) = mt_handle {
        let _ = h.await;
    }
    Ok(())
}

async fn health_handler() -> Json<ApiResponse<serde_json::Value>> {
    Json(ApiResponse::ok(serde_json::json!({
        "status": "UP",
        "service": "data-core",
        "domains": ["data-warehouse"],
        "syncEngine": "debezium-routine-load+stream-load"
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
