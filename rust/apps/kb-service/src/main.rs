//! `kb-service` Rust 微服务主入口（默认监听 `0.0.0.0:8092`，对齐 `ai-gateway` 路由与 Java `api/kb-service` 契约）。

use admin_infra::{
    create_mysql_pool, create_redis_manager, DatabaseConfig, InternalAuthConfig, RedisConfig,
    RedisHelper,
};
use anyhow::{Context, Result};
use axum::routing::get;
use axum::{Json, Router};
use figment::providers::{Env, Format, Toml};
use figment::Figment;
use gateway_kernel::ApiResponse;
use kb_core::{kb_router, KbDomainConfig, KbState};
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
struct KbServiceConfig {
    listen_addr: String,
    #[serde(default)]
    database: DatabaseConfig,
    #[serde(default)]
    redis: RedisConfig,
    #[serde(default)]
    internal_auth: InternalAuthConfig,
    #[serde(default)]
    kb: KbDomainConfig,
}

fn config_path() -> PathBuf {
    std::env::var("KB_SERVICE_CONFIG_FILE")
        .map(PathBuf::from)
        .unwrap_or_else(|_| PathBuf::from("config/kb-service.toml"))
}

fn load_config() -> Result<KbServiceConfig> {
    let figment = Figment::new()
        .merge(Toml::file(config_path()))
        .merge(Env::prefixed("KB_SERVICE_").split("__"));
    let mut cfg: KbServiceConfig = figment
        .extract()
        .context("failed to load kb-service config")?;

    if let Ok(token) = std::env::var("AIDEMO_INTERNAL_TOKEN") {
        if !token.trim().is_empty() {
            cfg.internal_auth.internal_token = token;
        }
    }
    if let Ok(db_url) = std::env::var("KB_DATABASE_URL").or_else(|_| std::env::var("DATABASE_URL"))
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
    if let Ok(ai_url) = std::env::var("AI_GATEWAY_URL") {
        if !ai_url.trim().is_empty() {
            cfg.kb.ai_gateway.base_url = ai_url;
        }
    }
    if let Ok(es_url) = std::env::var("ES_URIS") {
        if !es_url.trim().is_empty() {
            cfg.kb.es.base_url = es_url;
        }
    }
    if let Ok(es_pwd) = std::env::var("ELASTIC_PASSWORD") {
        if !es_pwd.trim().is_empty() {
            cfg.kb.es.password = es_pwd;
        }
    }
    if let Ok(milvus_uri) = std::env::var("MILVUS_URI") {
        if !milvus_uri.trim().is_empty() {
            cfg.kb.milvus.uri = milvus_uri;
        }
    }
    if let Ok(milvus_token) = std::env::var("MILVUS_TOKEN") {
        if !milvus_token.trim().is_empty() {
            cfg.kb.milvus.token = milvus_token;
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
        .context("invalid kb-service listenAddr")?;

    let db = create_mysql_pool(&cfg.database)
        .await
        .map_err(|e| anyhow::anyhow!("mysql kb_service init failed: {}", e))?;
    let redis_mgr = create_redis_manager(&cfg.redis)
        .await
        .map_err(|e| anyhow::anyhow!("redis init failed: {}", e))?;
    let redis = RedisHelper::new(redis_mgr, cfg.redis.key_prefix.clone());

    let state = Arc::new(KbState::new(cfg.kb, cfg.internal_auth, db, redis));

    let app = Router::new()
        .route("/health", get(health_handler))
        .route("/actuator/health", get(health_handler))
        .merge(kb_router(state))
        .layer(TraceLayer::new_for_http());

    info!(%addr, "starting Rust kb-service (aligned with Java api/kb-service V1-V19)");
    let listener = TcpListener::bind(addr).await?;
    axum::serve(listener, app)
        .with_graceful_shutdown(shutdown_signal())
        .await?;
    Ok(())
}

async fn health_handler() -> Json<ApiResponse<serde_json::Value>> {
    Json(ApiResponse::ok(serde_json::json!({
        "status": "UP",
        "service": "kb-service"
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
    info!("shutdown signal received, stopping kb-service");
}
