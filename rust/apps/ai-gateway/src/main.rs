use anyhow::{Context, Result};
use async_trait::async_trait;
use axum::http::header::HeaderName;
use axum::middleware;
use axum::routing::{any, get};
use axum::Router;
use figment::providers::{Env, Format, Toml};
use figment::Figment;
use gateway_core::{
    fallback_handler, gateway_pipeline_middleware, health_handler, proxy_handler, GatewayConfig,
    GatewayState, RouteEntry, UpstreamProvider,
};
use gateway_kernel::GatewayError;
use std::net::SocketAddr;
use std::path::PathBuf;
use tokio::net::TcpListener;
use tower_http::cors::{Any, CorsLayer};
use tower_http::trace::TraceLayer;
use tracing::info;
use tracing_subscriber::EnvFilter;

fn config_path() -> PathBuf {
    std::env::var("AI_GW_CONFIG_FILE")
        .map(PathBuf::from)
        .unwrap_or_else(|_| PathBuf::from("config/gateway.toml"))
}

fn load_config() -> Result<GatewayConfig> {
    let figment = Figment::new()
        .merge(Toml::file(config_path()))
        .merge(Env::prefixed("AI_GW_").split("__"));
    let mut cfg: GatewayConfig = figment.extract().context("failed to load gateway config")?;
    if let Ok(token) = std::env::var("AIDEMO_INTERNAL_TOKEN") {
        if !token.trim().is_empty() {
            cfg.internal_token = token;
        }
    }
    Ok(cfg)
}

/// File-backed route provider that re-reads the TOML/env config dynamically on each refresh tick.
struct ConfigFileUpstreamProvider {
    path: PathBuf,
}

#[async_trait]
impl UpstreamProvider for ConfigFileUpstreamProvider {
    async fn fetch_routes(&self) -> Result<Vec<RouteEntry>, GatewayError> {
        let figment = Figment::new()
            .merge(Toml::file(&self.path))
            .merge(Env::prefixed("AI_GW_").split("__"));
        let cfg: GatewayConfig = figment
            .extract()
            .map_err(|e| GatewayError::Internal(format!("reload config failed: {}", e)))?;
        Ok(cfg.routes)
    }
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

    let cfg_path = config_path();
    let config = load_config()?;
    let addr: SocketAddr = config
        .listen_addr
        .parse()
        .context("invalid gateway listen_addr")?;

    let provider = std::sync::Arc::new(ConfigFileUpstreamProvider { path: cfg_path });
    let state = GatewayState::from_config(config, None, Some(provider))
        .map_err(|e| anyhow::anyhow!("gateway init error: {}", e))?;

    let bg_handles = state.start_background_tasks();

    let cors = CorsLayer::new()
        .allow_origin(Any)
        .allow_methods(Any)
        .allow_headers(Any)
        .expose_headers([
            HeaderName::from_static("authorization"),
            HeaderName::from_static("content-type"),
            HeaderName::from_static("content-disposition"),
            HeaderName::from_static("x-encrypt-type"),
        ]);

    let app = Router::new()
        .route("/health", get(health_handler))
        .route("/actuator/health", get(health_handler))
        .route("/*path", any(proxy_handler))
        .layer(middleware::from_fn_with_state(
            state.clone(),
            gateway_pipeline_middleware,
        ))
        .layer(TraceLayer::new_for_http())
        .layer(cors)
        .fallback(fallback_handler)
        .with_state(state);

    info!(%addr, "starting Rust ai-gateway service aligned with admin-gateway protocol");
    let listener = TcpListener::bind(addr).await?;
    axum::serve(
        listener,
        app.into_make_service_with_connect_info::<SocketAddr>(),
    )
    .with_graceful_shutdown(shutdown_signal())
    .await?;

    for h in bg_handles {
        h.abort();
    }

    Ok(())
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
    info!("shutdown signal received, draining connections");
}
