//! `ontology-hub` 领域库：完整迁移自 Java `api/ontology-service`，
//! 挂载于 `ai-core` 进程内，提供本体模型管理、绑定目录、语义上下文引擎、受控动作派发与治理快照能力。

pub mod approval;
pub mod auth;
pub mod binding_service;
pub mod cache;
pub mod config;
pub mod downstream;
pub mod engine_service;
pub mod governance_service;
pub mod handlers;
pub mod masking;
pub mod model_service;
pub mod models;
pub mod rules;

use admin_infra::{InternalAuthConfig, RedisHelper};
use approval::ApprovalTicketService;
use axum::Router;
use binding_service::OntBindingService;
use cache::OntologyCacheService;
pub use config::OntologyDomainConfig;
pub use downstream::AgentInProcessBridge;
use downstream::OntologyDownstreamClient;
use engine_service::OntSemanticEngineService;
use gateway_kernel::GatewayError;
use governance_service::OntGovernanceService;
use model_service::OntModelService;
use sqlx::MySqlPool;
use std::sync::Arc;

#[derive(Clone)]
pub struct OntologyHubState {
    pub auth_cfg: InternalAuthConfig,
    pub redis: Option<RedisHelper>,
    pub downstream: OntologyDownstreamClient,
    pub model: OntModelService,
    pub binding: OntBindingService,
    pub engine: OntSemanticEngineService,
    pub governance: OntGovernanceService,
}

impl OntologyHubState {
    /// 注册同进程 `ai-agent` 零跳桥接，使 `ontology-hub` 对 Agent 的派发与漂移检查零网络开销。
    pub fn register_agent_bridge(&self, bridge: Arc<dyn AgentInProcessBridge>) {
        self.downstream.register_agent_bridge(bridge);
    }
}

/// 初始化本体中心领域状态。
pub fn init_ontology_hub(
    cfg: OntologyDomainConfig,
    auth_cfg: InternalAuthConfig,
    db: MySqlPool,
    redis: Option<RedisHelper>,
) -> Result<OntologyHubState, GatewayError> {
    let cache = Arc::new(OntologyCacheService::new(
        redis.clone(),
        cfg.cache_l1_ttl_seconds,
        cfg.cache_l2_ttl_seconds,
    ));
    let approval = Arc::new(ApprovalTicketService::new(
        redis.clone(),
        cfg.approval_ticket_ttl_seconds,
    ));
    let downstream = OntologyDownstreamClient::new(cfg.clone(), auth_cfg.clone())?;
    let model = OntModelService::new(db.clone(), cfg.clone(), cache.clone());
    let binding = OntBindingService::new(
        db.clone(),
        redis.clone(),
        cfg.clone(),
        cache.clone(),
        model.clone(),
    );
    let engine = OntSemanticEngineService::new(
        db.clone(),
        redis.clone(),
        cfg.clone(),
        cache.clone(),
        approval,
        downstream.clone(),
        model.clone(),
    );
    let governance = OntGovernanceService::new(
        db,
        cfg,
        cache,
        downstream.clone(),
        model.clone(),
        binding.clone(),
    );

    Ok(OntologyHubState {
        auth_cfg,
        redis,
        downstream,
        model,
        binding,
        engine,
        governance,
    })
}

/// 构造本体中心全部 `/api/ontology/*` 路由。
pub fn ontology_hub_router(state: OntologyHubState) -> Router {
    handlers::build_ontology_router(state)
}
