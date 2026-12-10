//! `ai-model-gateway` 领域 Crate：等价替代 Java `api/ai-gateway-service`，
//! 同时对外暴露 HTTP 路由与进程内 `AiInvokeService` 直调能力，供 `ai-core` 内的
//! `ai-agent` 与 `ontology` 领域零网络开销复用。

pub mod audit;
pub mod crypto;
pub mod guardrail;
pub mod handlers;
pub mod invoke;
pub mod model_config;
pub mod models;
pub mod quota;

use crate::audit::{AiCallAuditService, AuditPipeline};
use crate::crypto::AesCryptoService;
use crate::guardrail::GuardrailService;
use crate::invoke::AiInvokeService;
use crate::model_config::{DynamicModelFactory, ModelConfigService};
use crate::quota::TenantQuotaService;
use admin_infra::RedisHelper;
use axum::Router;
use gateway_kernel::GatewayError;
use reqwest::Client;
use serde::{Deserialize, Serialize};
use sqlx::MySqlPool;
use std::sync::Arc;
use std::time::Duration;

#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct AiGatewayDomainConfig {
    #[serde(default)]
    pub aes_key: String,
    #[serde(default = "default_tenant_id")]
    pub default_tenant_id: i64,
    #[serde(default)]
    pub blocked_words: Vec<String>,
    #[serde(default = "default_audit_channel_capacity")]
    pub audit_channel_capacity: usize,
}

fn default_tenant_id() -> i64 {
    1
}

fn default_audit_channel_capacity() -> usize {
    4096
}

impl Default for AiGatewayDomainConfig {
    fn default() -> Self {
        Self {
            aes_key: String::new(),
            default_tenant_id: default_tenant_id(),
            blocked_words: Vec::new(),
            audit_channel_capacity: default_audit_channel_capacity(),
        }
    }
}

pub struct AiGatewayState {
    pub config: AiGatewayDomainConfig,
    pub db: MySqlPool,
    pub crypto: Arc<AesCryptoService>,
    pub guardrail: Arc<GuardrailService>,
    pub quota: Arc<TenantQuotaService>,
    pub factory: Arc<DynamicModelFactory>,
    pub model_config: Arc<ModelConfigService>,
    pub audit: Arc<AiCallAuditService>,
    pub invoke: Arc<AiInvokeService>,
}

/// 初始化 `ai-model-gateway` 状态与异步审计写库通道。
pub fn init_ai_gateway(
    config: AiGatewayDomainConfig,
    db: MySqlPool,
    redis: Option<RedisHelper>,
) -> Result<(Arc<AiGatewayState>, AuditPipeline), GatewayError> {
    let crypto = Arc::new(AesCryptoService::new(Some(&config.aes_key))?);
    let guardrail = Arc::new(GuardrailService::new(config.blocked_words.clone()));
    let quota = Arc::new(TenantQuotaService::new(db.clone(), redis));
    let factory = Arc::new(DynamicModelFactory::new(db.clone(), crypto.clone()));

    let http = Client::builder()
        .connect_timeout(Duration::from_secs(10))
        .pool_max_idle_per_host(32)
        .build()
        .map_err(|e| GatewayError::Internal(format!("初始化 HTTP 客户端失败: {}", e)))?;

    let model_config = Arc::new(ModelConfigService::new(
        db.clone(),
        crypto.clone(),
        factory.clone(),
        http.clone(),
    ));
    let pipeline = AuditPipeline::start(config.audit_channel_capacity, db.clone());
    let audit = Arc::new(AiCallAuditService::new(db.clone(), pipeline.sender.clone()));
    let invoke = Arc::new(AiInvokeService::new(
        factory.clone(),
        audit.clone(),
        guardrail.clone(),
        quota.clone(),
        http,
    ));

    let state = Arc::new(AiGatewayState {
        config,
        db,
        crypto,
        guardrail,
        quota,
        factory,
        model_config,
        audit,
        invoke,
    });
    Ok((state, pipeline))
}

pub fn ai_model_gateway_router(state: Arc<AiGatewayState>) -> Router {
    handlers::router(state)
}
