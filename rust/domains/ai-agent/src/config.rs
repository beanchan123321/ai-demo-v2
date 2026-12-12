//! `ai-agent` 领域配置（完整对齐 Java `AiAgentProperties` 与 `application.yaml`）。

use serde::{Deserialize, Serialize};
use std::collections::HashMap;

#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct AiAgentDomainConfig {
    #[serde(default = "default_ai_gateway_url")]
    pub ai_gateway_url: String,
    #[serde(default = "default_kb_service_url")]
    pub kb_service_url: String,
    #[serde(default = "default_dw_service_url")]
    pub dw_service_url: String,
    #[serde(default = "default_admin_service_url")]
    pub admin_service_url: String,
    #[serde(default = "default_monitor_service_url")]
    pub monitor_service_url: String,
    #[serde(default = "default_ontology_service_url")]
    pub ontology_service_url: String,

    #[serde(default = "default_max_steps")]
    pub default_max_steps: i32,
    #[serde(default = "default_token_budget")]
    pub default_token_budget: i32,
    #[serde(default = "default_model_alias")]
    pub default_model_alias: String,
    #[serde(default = "default_router_model_alias")]
    pub default_router_model_alias: String,
    #[serde(default = "default_tool_timeout_secs")]
    pub tool_timeout_seconds: u64,
    #[serde(default = "default_llm_timeout_secs")]
    pub llm_timeout_seconds: u64,
    #[serde(default = "default_tool_result_max_bytes")]
    pub tool_result_max_bytes: usize,
    #[serde(default = "default_tool_cache_ttl_secs")]
    pub tool_cache_ttl_seconds: u64,
    #[serde(default = "default_pending_action_ttl_secs")]
    pub pending_action_ttl_seconds: u64,

    #[serde(default = "default_allowed_tool_services")]
    pub allowed_tool_services: Vec<String>,
    #[serde(default = "default_builtin_tool_codes")]
    pub builtin_tool_codes: Vec<String>,
    #[serde(default = "default_cacheable_tool_codes")]
    pub cacheable_tool_codes: Vec<String>,
    #[serde(default = "default_skill_dispatch_tool_code")]
    pub skill_dispatch_tool_code: String,

    #[serde(default)]
    pub intent_rewrite: IntentRewriteConfig,
    #[serde(default)]
    pub prompt_fragments: HashMap<String, String>,
}

#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct IntentRewriteConfig {
    #[serde(default = "default_true")]
    pub enabled: bool,
    #[serde(default = "default_intent_model_alias")]
    pub model_alias: String,
    #[serde(default = "default_intent_fallback_aliases")]
    pub fallback_model_aliases: Vec<String>,
    #[serde(default = "default_confidence_threshold")]
    pub confidence_threshold: f64,
    #[serde(default = "default_max_candidate_options")]
    pub max_candidate_options: usize,
    #[serde(default = "default_quick_greetings")]
    pub quick_greetings: Vec<String>,
}

impl Default for IntentRewriteConfig {
    fn default() -> Self {
        Self {
            enabled: true,
            model_alias: default_intent_model_alias(),
            fallback_model_aliases: default_intent_fallback_aliases(),
            confidence_threshold: default_confidence_threshold(),
            max_candidate_options: default_max_candidate_options(),
            quick_greetings: default_quick_greetings(),
        }
    }
}

impl Default for AiAgentDomainConfig {
    fn default() -> Self {
        Self {
            ai_gateway_url: default_ai_gateway_url(),
            kb_service_url: default_kb_service_url(),
            dw_service_url: default_dw_service_url(),
            admin_service_url: default_admin_service_url(),
            monitor_service_url: default_monitor_service_url(),
            ontology_service_url: default_ontology_service_url(),
            default_max_steps: default_max_steps(),
            default_token_budget: default_token_budget(),
            default_model_alias: default_model_alias(),
            default_router_model_alias: default_router_model_alias(),
            tool_timeout_seconds: default_tool_timeout_secs(),
            llm_timeout_seconds: default_llm_timeout_secs(),
            tool_result_max_bytes: default_tool_result_max_bytes(),
            tool_cache_ttl_seconds: default_tool_cache_ttl_secs(),
            pending_action_ttl_seconds: default_pending_action_ttl_secs(),
            allowed_tool_services: default_allowed_tool_services(),
            builtin_tool_codes: default_builtin_tool_codes(),
            cacheable_tool_codes: default_cacheable_tool_codes(),
            skill_dispatch_tool_code: default_skill_dispatch_tool_code(),
            intent_rewrite: IntentRewriteConfig::default(),
            prompt_fragments: default_prompt_fragments(),
        }
    }
}

impl AiAgentDomainConfig {
    pub fn resolve_service_base_url(&self, target_service: &str) -> Option<&str> {
        match target_service.trim().to_ascii_lowercase().as_str() {
            "kb-service" | "kb" => Some(self.kb_service_url.as_str()),
            "data-warehouse-service" | "data-warehouse" | "dw" => Some(self.dw_service_url.as_str()),
            "admin-api" | "admin" => Some(self.admin_service_url.as_str()),
            "monitor-service" | "monitor" => Some(self.monitor_service_url.as_str()),
            "ontology-service" | "ontology" => Some(self.ontology_service_url.as_str()),
            "ai-gateway-service" | "ai-gateway" => Some(self.ai_gateway_url.as_str()),
            _ => None,
        }
    }

    pub fn is_builtin_tool(&self, code: &str) -> bool {
        self.builtin_tool_codes
            .iter()
            .any(|b| b.eq_ignore_ascii_case(code.trim()))
    }

    pub fn is_allowed_service(&self, svc: &str) -> bool {
        self.allowed_tool_services
            .iter()
            .any(|s| s.eq_ignore_ascii_case(svc.trim()))
    }

    pub fn is_cacheable_tool(&self, code: &str) -> bool {
        self.cacheable_tool_codes
            .iter()
            .any(|c| c.eq_ignore_ascii_case(code.trim()))
    }
}

fn default_true() -> bool {
    true
}
fn default_ai_gateway_url() -> String {
    "http://127.0.0.1:8093".to_string()
}
fn default_kb_service_url() -> String {
    "http://127.0.0.1:8085".to_string()
}
fn default_dw_service_url() -> String {
    "http://127.0.0.1:8088".to_string()
}
fn default_admin_service_url() -> String {
    "http://127.0.0.1:8082".to_string()
}
fn default_monitor_service_url() -> String {
    "http://127.0.0.1:8084".to_string()
}
fn default_ontology_service_url() -> String {
    "http://127.0.0.1:8093".to_string()
}
fn default_max_steps() -> i32 {
    8
}
fn default_token_budget() -> i32 {
    32_000
}
fn default_model_alias() -> String {
    "chat-default".to_string()
}
fn default_router_model_alias() -> String {
    "chat-fast".to_string()
}
fn default_tool_timeout_secs() -> u64 {
    20
}
fn default_llm_timeout_secs() -> u64 {
    60
}
fn default_tool_result_max_bytes() -> usize {
    4096
}
fn default_tool_cache_ttl_secs() -> u64 {
    60
}
fn default_pending_action_ttl_secs() -> u64 {
    300
}
fn default_intent_model_alias() -> String {
    "intent-fast".to_string()
}
fn default_intent_fallback_aliases() -> Vec<String> {
    vec!["chat-fast".to_string(), "chat-default".to_string()]
}
fn default_confidence_threshold() -> f64 {
    0.72
}
fn default_max_candidate_options() -> usize {
    4
}
fn default_quick_greetings() -> Vec<String> {
    vec![
        "你好".to_string(),
        "您好".to_string(),
        "hi".to_string(),
        "hello".to_string(),
        "在吗".to_string(),
        "早上好".to_string(),
        "下午好".to_string(),
        "晚上好".to_string(),
    ]
}
fn default_allowed_tool_services() -> Vec<String> {
    vec![
        "kb-service".to_string(),
        "data-warehouse-service".to_string(),
        "admin-api".to_string(),
        "monitor-service".to_string(),
        "ontology-service".to_string(),
    ]
}
fn default_builtin_tool_codes() -> Vec<String> {
    vec![
        "ontology_resolve_context".to_string(),
        "ontology_list_classes".to_string(),
        "ontology_list_actions".to_string(),
        "ontology_preview_objects".to_string(),
        "ontology_action_dry_run".to_string(),
        "ontology_action_dispatch".to_string(),
    ]
}
fn default_cacheable_tool_codes() -> Vec<String> {
    vec![
        "ontology_list_classes".to_string(),
        "ontology_list_actions".to_string(),
        "ontology_resolve_context".to_string(),
    ]
}
fn default_skill_dispatch_tool_code() -> String {
    "ontology_action_dispatch".to_string()
}
fn default_prompt_fragments() -> HashMap<String, String> {
    let mut m = HashMap::new();
    m.insert(
        "ontology_resolve_context".to_string(),
        "当问题涉及业务对象、数据查询或动作执行时，优先调用 ontology_resolve_context 解析本体语义与可用动作。".to_string(),
    );
    m.insert(
        "ontology_action_dry_run".to_string(),
        "执行任何写操作或高风险动作前，必须先调用 ontology_action_dry_run 预演校验并确认审批策略。".to_string(),
    );
    m
}
