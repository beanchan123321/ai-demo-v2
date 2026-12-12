//! `admin-core` 主入口：合并 `admin-auth`、`admin-system`、`admin-log` 为单进程服务，支持优雅停机排空异步写库通道。

use admin_auth::{auth_router, AuthDomainConfig, AuthService};
use admin_infra::{
    create_mysql_pool, create_redis_manager, operation_audit_middleware, DatabaseConfig,
    InternalAuthConfig, OperationAuditSender, RedisConfig, RedisHelper,
};
use admin_log::{log_router, start_log_pipeline, LogDomainConfig, LogHttpState, UserOperationRecord};
use admin_system::messages::start_message_pipeline;
use admin_system::tasks::start_dormant_account_task;
use admin_system::{admin_system_router, SystemDomainConfig, SystemState};
use anyhow::{Context, Result};
use axum::routing::get;
use axum::{Json, Router};
use figment::providers::{Env, Format, Toml};
use figment::Figment;
use gateway_kernel::ApiResponse;
use serde::{Deserialize, Serialize};
use std::net::SocketAddr;
use std::path::PathBuf;
use std::sync::Arc;
use tokio::net::TcpListener;
use tower_http::trace::TraceLayer;
use tracing::info;
use tracing_subscriber::EnvFilter;

#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
struct AdminCoreConfig {
    listen_addr: String,
    #[serde(default)]
    database: DatabaseConfig,
    #[serde(default)]
    log_database: Option<DatabaseConfig>,
    #[serde(default)]
    redis: RedisConfig,
    #[serde(default)]
    internal_auth: InternalAuthConfig,
    #[serde(default)]
    auth: AuthDomainConfig,
    #[serde(default)]
    log: LogDomainConfig,
    #[serde(default)]
    system: SystemDomainConfig,
}

fn config_path() -> PathBuf {
    std::env::var("ADMIN_CORE_CONFIG_FILE")
        .map(PathBuf::from)
        .unwrap_or_else(|_| PathBuf::from("config/admin-core.toml"))
}

fn load_config() -> Result<AdminCoreConfig> {
    let figment = Figment::new()
        .merge(Toml::file(config_path()))
        .merge(Env::prefixed("ADMIN_CORE_").split("__"));
    let mut cfg: AdminCoreConfig = figment
        .extract()
        .context("failed to load admin-core config")?;

    if let Ok(jwt_secret) = std::env::var("JWT_SECRET") {
        if !jwt_secret.trim().is_empty() {
            cfg.auth.jwt_secret = jwt_secret;
        }
    }
    if let Ok(token) = std::env::var("AIDEMO_INTERNAL_TOKEN") {
        if !token.trim().is_empty() {
            cfg.internal_auth.internal_token = token;
        }
    }
    if let Ok(db_url) = std::env::var("DATABASE_URL") {
        if !db_url.trim().is_empty() {
            cfg.database.url = db_url;
        }
    }
    if let Ok(log_db_url) = std::env::var("LOG_DATABASE_URL") {
        if !log_db_url.trim().is_empty() {
            let mut lcfg = cfg.log_database.clone().unwrap_or_default();
            lcfg.url = log_db_url;
            cfg.log_database = Some(lcfg);
        }
    }
    if let Ok(sm4_hex) = std::env::var("SM4_KEY_HEX") {
        if !sm4_hex.trim().is_empty() {
            cfg.system.sm4_key_hex = sm4_hex;
        }
    }
    if let Ok(redis_url) = std::env::var("REDIS_URL") {
        if !redis_url.trim().is_empty() {
            cfg.redis.url = redis_url;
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
        .context("invalid admin-core listenAddr")?;

    let db = create_mysql_pool(&cfg.database)
        .await
        .map_err(|e| anyhow::anyhow!("mysql sys_user init failed: {}", e))?;
    let log_db = match &cfg.log_database {
        Some(lcfg) if !lcfg.url.trim().is_empty() => create_mysql_pool(lcfg)
            .await
            .map_err(|e| anyhow::anyhow!("mysql sys_user_log init failed: {}", e))?,
        _ => db.clone(),
    };
    let redis_mgr = create_redis_manager(&cfg.redis)
        .await
        .map_err(|e| anyhow::anyhow!("redis init failed: {}", e))?;
    let redis = RedisHelper::new(redis_mgr, cfg.redis.key_prefix.clone());

    let auth_service = Arc::new(AuthService::new(
        cfg.auth.clone(),
        cfg.internal_auth.clone(),
        db.clone(),
        redis.clone(),
    ));

    let log_pipeline = start_log_pipeline(cfg.log.clone(), log_db.clone(), redis.clone());
    let log_http_state = Arc::new(LogHttpState {
        db: log_db,
        sender: log_pipeline.sender.clone(),
        internal_auth: cfg.internal_auth.clone(),
    });

    let msg_pipeline = start_message_pipeline(
        cfg.system.message_channel_capacity,
        cfg.system.message_batch_size,
        db.clone(),
    );
    let dormant_handle = start_dormant_account_task(
        cfg.system.dormant_scan_enabled,
        cfg.system.dormant_days,
        db.clone(),
        redis.clone(),
    );

    let system_state = Arc::new(SystemState {
        config: cfg.system.clone(),
        internal_auth: cfg.internal_auth.clone(),
        db,
        redis,
        auth: auth_service.clone(),
        log_sender: log_pipeline.sender.clone(),
        message_sender: msg_pipeline.sender.clone(),
    });

    let op_log_sender = log_pipeline.sender.clone();
    let audit_sender = OperationAuditSender::from_callback("admin-core", move |val| {
        if let Ok(rec) = serde_json::from_value::<UserOperationRecord>(val) {
            op_log_sender.try_send_operation(rec);
        }
    });

    let app = Router::new()
        .route("/health", get(health_handler))
        .route("/actuator/health", get(health_handler))
        .merge(auth_router(auth_service))
        .merge(log_router(log_http_state))
        .merge(admin_system_router(system_state))
        .layer(axum::middleware::from_fn_with_state(
            audit_sender,
            operation_audit_middleware,
        ))
        .layer(TraceLayer::new_for_http());

    info!(%addr, "starting Rust admin-core (MySQL: admin-auth + admin-system + admin-log)");
    let listener = TcpListener::bind(addr).await?;
    axum::serve(listener, app)
        .with_graceful_shutdown(shutdown_signal())
        .await?;

    if let Some(h) = dormant_handle {
        h.abort();
    }
    info!("draining sys_message and admin-log async channels before exit");
    msg_pipeline.shutdown().await;
    log_pipeline.shutdown().await;
    Ok(())
}

async fn health_handler() -> Json<ApiResponse<serde_json::Value>> {
    Json(ApiResponse::ok(serde_json::json!({
        "status": "UP",
        "service": "admin-core"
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
