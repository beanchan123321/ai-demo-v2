//! `ai-agent` 领域库：完整迁移自 Java `api/ai-agent-service`，
//! 挂载于 `ai-core` 进程内，进程内零跳调用 `ai-model-gateway` 与 `ontology-hub`。

pub mod config;
pub mod dataset_parser;
pub mod semantic_router;
use crate::semantic_router::SemanticRouter;
pub mod content_version_service;
pub mod eval_service;
pub mod executor;
pub mod governance_service;
pub mod guard;
pub mod handlers;
pub mod llm;
pub mod manage_service;
pub mod mcp;
pub mod models;
pub mod orchestrator;
pub mod pending_store;

use admin_infra::{InternalAuthConfig, RedisHelper};
use async_trait::async_trait;
use ai_model_gateway::AiGatewayState;
use axum::Router;
pub use config::AiAgentDomainConfig;
use content_version_service::ContentVersionService;
use eval_service::{IntentEvalService, RouteEvalService};
use executor::PlatformToolExecutor;
use gateway_kernel::GatewayError;
use governance_service::ToolGovernanceConsistencyService;
use llm::{AgentQueryRewriteService, AiGatewayBridge};
use manage_service::{AgentManageService, SkillManageService, ToolRegistryService};
use mcp::McpSyncService;
use models::{DispatchActionReq, InternalTargetEnabledReq};
use admin_infra::TenantCtx;
use ontology_hub::{AgentInProcessBridge, OntologyHubState};
use serde_json::{Map, Value};
use orchestrator::AgentOrchestratorService;
use pending_store::PendingActionStore;
use sqlx::MySqlPool;
use std::sync::Arc;

#[derive(Clone)]
pub struct AiAgentState {
    pub auth_cfg: InternalAuthConfig,
    pub agents: AgentManageService,
    pub skills: SkillManageService,
    pub tools: ToolRegistryService,
    pub mcp: McpSyncService,
    pub governance: ToolGovernanceConsistencyService,
    pub route_eval: RouteEvalService,
    pub intent_eval: IntentEvalService,
    pub orchestrator: AgentOrchestratorService,
    pub contents: ContentVersionService,
}

/// 初始化 `ai-agent` 领域状态（注入进程内 `AiGatewayState` 与 `OntologyHubState`）。
pub fn init_ai_agent(
    cfg: AiAgentDomainConfig,
    auth_cfg: InternalAuthConfig,
    db: MySqlPool,
    redis: Option<RedisHelper>,
    ai_gw: Arc<AiGatewayState>,
    ontology: OntologyHubState,
) -> Result<AiAgentState, GatewayError> {
    let bridge = AiGatewayBridge::new(ai_gw);
    let rewriter = AgentQueryRewriteService::new(bridge.clone(), cfg.clone());
    let mcp = McpSyncService::new(
        db.clone(),
        &auth_cfg.internal_token,
        cfg.tool_timeout_seconds,
    )?;
    let executor = PlatformToolExecutor::new(cfg.clone(), auth_cfg.clone(), mcp.clone(), ontology.clone())?;
    let pending_store = PendingActionStore::new(redis, cfg.pending_action_ttl_seconds);

    let agents = AgentManageService::new(db.clone(), cfg.clone());
    let skills = SkillManageService::new(db.clone());
    let tools = ToolRegistryService::new(db.clone(), cfg.clone());
    let governance = ToolGovernanceConsistencyService::new(db.clone(), cfg.clone(), ontology);
    let route_eval = RouteEvalService::new(db.clone(), cfg.clone(), bridge.clone());
    let intent_eval = IntentEvalService::new(rewriter.clone());
    let contents = ContentVersionService::new(db.clone(), 30);
    let semantic_router = SemanticRouter::new(cfg.clone(), auth_cfg.clone());
    let orchestrator = AgentOrchestratorService::new(
        db,
        cfg,
        bridge,
        rewriter,
        executor,
        pending_store,
        semantic_router,
    );

    Ok(AiAgentState {
        auth_cfg,
        agents,
        skills,
        tools,
        mcp,
        governance,
        route_eval,
        intent_eval,
        orchestrator,
        contents,
    })
}

/// 构造智能体领域全部 `/api/agent/*` 与 `/internal/agent/*` 路由。
pub fn ai_agent_router(state: AiAgentState) -> Router {
    handlers::build_ai_agent_router(state)
}

/// 供 `ontology-hub` 进程内零跳回调 `ai-agent` 的桥接适配器。
struct InProcessAgentBridgeAdapter {
    orchestrator: AgentOrchestratorService,
}

#[async_trait]
impl AgentInProcessBridge for InProcessAgentBridgeAdapter {
    async fn dispatch_action(
        &self,
        ctx: &TenantCtx,
        action_code: &str,
        target_type: &str,
        target_code: &str,
        mapped_params: &Map<String, Value>,
    ) -> Result<Value, GatewayError> {
        let req = DispatchActionReq {
            target_type: target_type.to_string(),
            target_code: target_code.to_string(),
            params: Some(Value::Object(mapped_params.clone())),
            action_code: Some(action_code.to_string()),
            approval_ticket: None,
        };
        self.orchestrator.dispatch_action(ctx, req, None).await
    }

    async fn check_target_enabled(
        &self,
        tenant_id: i64,
        target_type: &str,
        target_code: &str,
    ) -> Result<bool, String> {
        let req = InternalTargetEnabledReq {
            tenant_id: Some(tenant_id),
            target_type: Some(target_type.to_string()),
            target_code: Some(target_code.to_string()),
        };
        self.orchestrator
            .is_target_enabled(tenant_id, req)
            .await
            .map_err(|e| e.to_string())
    }
}

impl AiAgentState {
    /// 导出零跳桥接器给 `ontology-hub::OntologyHubState::register_agent_bridge`。
    pub fn in_process_bridge(&self) -> Arc<dyn AgentInProcessBridge> {
        Arc::new(InProcessAgentBridgeAdapter {
            orchestrator: self.orchestrator.clone(),
        })
    }
}
