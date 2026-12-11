//! `ai-core` 主入口：整合 `ai-model-gateway` + `ontology-hub` + `ai-agent` 三大 AI 领域，
//! 消除 `/internal/ai/v1/*` 与本体语义/动作治理调用的跨进程网络跳数，并支持优雅停机排空异步审计写库通道。

use admin_infra::{
    create_mysql_pool, create_redis_manager, DatabaseConfig, InternalAuthConfig, RedisConfig,
    RedisHelper,
};
use ai_agent::{ai_agent_router, init_ai_agent, AiAgentDomainConfig};
use ai_model_gateway::{ai_model_gateway_router, init_ai_gateway, AiGatewayDomainConfig};
use anyhow::{Context, Result};
use axum::routing::get;
use axum::{Json, Router};
use figment::providers::{Env, Format, Toml};
use figment::Figment;
use gateway_kernel::ApiResponse;
use ontology_hub::{init_ontology_hub, ontology_hub_router, OntologyDomainConfig};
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
struct AiCoreConfig {
    listen_addr: String,
    #[serde(default)]
    database: DatabaseConfig,
    #[serde(default)]
    ontology_database: Option<DatabaseConfig>,
    #[serde(default)]
    agent_database: Option<DatabaseConfig>,
    #[serde(default)]
    redis: RedisConfig,
    #[serde(default)]
    internal_auth: InternalAuthConfig,
    #[serde(default)]
    ai_gateway: AiGatewayDomainConfig,
    #[serde(default)]
    ontology: OntologyDomainConfig,
    #[serde(default)]
    ai_agent: AiAgentDomainConfig,
}

fn config_path() -> PathBuf {
    std::env::var("AI_CORE_CONFIG_FILE")
        .map(PathBuf::from)
        .unwrap_or_else(|_| PathBuf::from("config/ai-core.toml"))
}

fn load_config() -> Result<AiCoreConfig> {
    let figment = Figment::new()
        .merge(Toml::file(config_path()))
        .merge(Env::prefixed("AI_CORE_").split("__"));
    let mut cfg: AiCoreConfig = figment.extract().context("failed to load ai-core config")?;

    if let Ok(token) = std::env::var("AIDEMO_INTERNAL_TOKEN") {
        if !token.trim().is_empty() {
            cfg.internal_auth.internal_token = token;
        }
    }
    if let Ok(db_url) = std::env::var("AI_GW_DATABASE_URL").or_else(|_| std::env::var("DATABASE_URL"))
    {
        if !db_url.trim().is_empty() {
            cfg.database.url = db_url;
        }
    }
    if let Ok(ont_db_url) = std::env::var("ONTOLOGY_DATABASE_URL") {
        if !ont_db_url.trim().is_empty() {
            let mut ont_db = cfg
                .ontology_database
                .clone()
                .unwrap_or_else(|| cfg.database.clone());
            ont_db.url = ont_db_url;
            cfg.ontology_database = Some(ont_db);
        }
    }
    if let Ok(agent_db_url) = std::env::var("AI_AGENT_DATABASE_URL") {
        if !agent_db_url.trim().is_empty() {
            let mut agent_db = cfg
                .agent_database
                .clone()
                .unwrap_or_else(|| cfg.database.clone());
            agent_db.url = agent_db_url;
            cfg.agent_database = Some(agent_db);
        }
    }
    if let Ok(redis_url) = std::env::var("REDIS_URL") {
        if !redis_url.trim().is_empty() {
            cfg.redis.url = redis_url;
        }
    }
    if let Ok(aes_key) = std::env::var("AI_GATEWAY_AES_KEY") {
        if !aes_key.trim().is_empty() {
            cfg.ai_gateway.aes_key = aes_key;
        }
    }
    if let Ok(raw_tid) = std::env::var("AI_GATEWAY_DEFAULT_TENANT_ID") {
        if let Ok(tid) = raw_tid.trim().parse::<i64>() {
            cfg.ai_gateway.default_tenant_id = tid;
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
        .context("invalid ai-core listenAddr")?;

    let db = create_mysql_pool(&cfg.database)
        .await
        .map_err(|e| anyhow::anyhow!("mysql ai_gateway init failed: {}", e))?;

    let ont_db = match &cfg.ontology_database {
        Some(ont_cfg) if ont_cfg.url != cfg.database.url => create_mysql_pool(ont_cfg)
            .await
            .map_err(|e| anyhow::anyhow!("mysql ontology(kb_service) init failed: {}", e))?,
        _ => db.clone(),
    };

    let agent_db = match &cfg.agent_database {
        Some(agent_cfg) if agent_cfg.url != cfg.database.url => create_mysql_pool(agent_cfg)
            .await
            .map_err(|e| anyhow::anyhow!("mysql ai_agent init failed: {}", e))?,
        _ => db.clone(),
    };

    // Redis 不可用时自动降级为本地 moka 缓存与本地审批/澄清兜底表
    let redis = match create_redis_manager(&cfg.redis).await {
        Ok(mgr) => Some(RedisHelper::new(mgr, cfg.redis.key_prefix.clone())),
        Err(e) => {
            warn!(error = %e, "Redis 初始化失败，配额限流、审批单与待澄清状态将自动降级为本地内存缓存");
            None
        }
    };

    let (ai_gw_state, audit_pipeline) =
        init_ai_gateway(cfg.ai_gateway.clone(), db, redis.clone())
            .map_err(|e| anyhow::anyhow!("ai-model-gateway init failed: {}", e))?;

    let ont_state = init_ontology_hub(
        cfg.ontology.clone(),
        cfg.internal_auth.clone(),
        ont_db,
        redis.clone(),
    )
    .map_err(|e| anyhow::anyhow!("ontology-hub init failed: {}", e))?;

    let agent_state = init_ai_agent(
        cfg.ai_agent.clone(),
        cfg.internal_auth.clone(),
        agent_db,
        redis,
        ai_gw_state.clone(),
        ont_state.clone(),
    )
    .map_err(|e| anyhow::anyhow!("ai-agent init failed: {}", e))?;

    // 双向进程内零跳打通：ontology-hub -> ai-agent 派发与漂移检查不再走 loopback HTTP
    ont_state.register_agent_bridge(agent_state.in_process_bridge());

    let app = Router::new()
        .route("/health", get(health_handler))
        .route("/actuator/health", get(health_handler))
        .merge(ai_model_gateway_router(ai_gw_state))
        .merge(ontology_hub_router(ont_state))
        .merge(ai_agent_router(agent_state))
        .layer(axum::middleware::from_fn_with_state(
            OperationAuditSender::from_env("ai-core", "http://127.0.0.1:8081", cfg.internal_auth.internal_token.clone()),
            operation_audit_middleware,
        ))
        .layer(TraceLayer::new_for_http());

    info!(%addr, "starting Rust ai-core (ai-model-gateway + ontology-hub + ai-agent)");
    let listener = TcpListener::bind(addr).await?;
    axum::serve(listener, app)
        .with_graceful_shutdown(shutdown_signal())
        .await?;

    info!("draining ai-model-gateway async audit channel before exit");
    audit_pipeline.shutdown().await;
    Ok(())
}

async fn health_handler() -> Json<ApiResponse<serde_json::Value>> {
    Json(ApiResponse::ok(serde_json::json!({
        "status": "UP",
        "service": "ai-core",
        "domains": ["ai-model-gateway", "ontology-hub", "ai-agent"]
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
