//! 本体中心（Ontology Hub）配置项，等价于 Java `OntologyProperties`。

use serde::{Deserialize, Serialize};
use std::collections::{HashMap, HashSet};

#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct OntologyDomainConfig {
    #[serde(default = "default_data_warehouse_url")]
    pub data_warehouse_url: String,
    #[serde(default = "default_kb_service_url")]
    pub kb_service_url: String,
    #[serde(default = "default_agent_service_url")]
    pub agent_service_url: String,
    #[serde(default = "default_admin_api_url")]
    pub admin_api_url: String,
    #[serde(default = "default_monitor_service_url")]
    pub monitor_service_url: String,
    #[serde(default = "default_ai_gateway_url")]
    pub ai_gateway_url: String,
    #[serde(default = "default_preview_max_rows")]
    pub preview_max_rows: i32,
    #[serde(default = "default_cache_l1_ttl_seconds")]
    pub cache_l1_ttl_seconds: u64,
    #[serde(default = "default_cache_l2_ttl_seconds")]
    pub cache_l2_ttl_seconds: u64,
    #[serde(default = "default_downstream_timeout_seconds")]
    pub downstream_timeout_seconds: u64,
    #[serde(default = "default_approval_ticket_ttl_seconds")]
    pub approval_ticket_ttl_seconds: u64,
    #[serde(default)]
    pub masking: MaskingConfig,
    #[serde(default)]
    pub approval_gate: ApprovalGateConfig,
    #[serde(default)]
    pub messages: MessagesConfig,
}

impl Default for OntologyDomainConfig {
    fn default() -> Self {
        Self {
            data_warehouse_url: default_data_warehouse_url(),
            kb_service_url: default_kb_service_url(),
            agent_service_url: default_agent_service_url(),
            admin_api_url: default_admin_api_url(),
            monitor_service_url: default_monitor_service_url(),
            ai_gateway_url: default_ai_gateway_url(),
            preview_max_rows: default_preview_max_rows(),
            cache_l1_ttl_seconds: default_cache_l1_ttl_seconds(),
            cache_l2_ttl_seconds: default_cache_l2_ttl_seconds(),
            downstream_timeout_seconds: default_downstream_timeout_seconds(),
            approval_ticket_ttl_seconds: default_approval_ticket_ttl_seconds(),
            masking: MaskingConfig::default(),
            approval_gate: ApprovalGateConfig::default(),
            messages: MessagesConfig::default(),
        }
    }
}

fn default_data_warehouse_url() -> String {
    "http://127.0.0.1:8088".to_string()
}
fn default_kb_service_url() -> String {
    "http://127.0.0.1:8085".to_string()
}
fn default_agent_service_url() -> String {
    "http://127.0.0.1:8090".to_string()
}
fn default_admin_api_url() -> String {
    "http://127.0.0.1:8082".to_string()
}
fn default_monitor_service_url() -> String {
    "http://127.0.0.1:8084".to_string()
}
fn default_ai_gateway_url() -> String {
    "http://127.0.0.1:8093".to_string()
}
fn default_preview_max_rows() -> i32 {
    200
}
fn default_cache_l1_ttl_seconds() -> u64 {
    30
}
fn default_cache_l2_ttl_seconds() -> u64 {
    300
}
fn default_downstream_timeout_seconds() -> u64 {
    15
}
fn default_approval_ticket_ttl_seconds() -> u64 {
    900
}

#[derive(Debug, Clone, Default, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct MaskingConfig {
    #[serde(default)]
    pub ip: IpMaskingConfig,
}

#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct IpMaskingConfig {
    #[serde(default = "default_true")]
    pub enabled: bool,
    #[serde(default = "default_keep_segments")]
    pub keep_segments_v4: usize,
    #[serde(default = "default_keep_segments")]
    pub keep_segments_v6: usize,
}

impl Default for IpMaskingConfig {
    fn default() -> Self {
        Self {
            enabled: true,
            keep_segments_v4: 2,
            keep_segments_v6: 2,
        }
    }
}

fn default_true() -> bool {
    true
}
fn default_keep_segments() -> usize {
    2
}

#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ApprovalGateConfig {
    #[serde(default = "default_true")]
    pub enforce: bool,
    #[serde(default = "default_initial_status")]
    pub initial_status: String,
    #[serde(default = "default_allowed_statuses")]
    pub allowed_statuses: Vec<String>,
    #[serde(default = "default_statuses")]
    pub statuses: Vec<String>,
}

impl Default for ApprovalGateConfig {
    fn default() -> Self {
        Self {
            enforce: true,
            initial_status: default_initial_status(),
            allowed_statuses: default_allowed_statuses(),
            statuses: default_statuses(),
        }
    }
}

fn default_initial_status() -> String {
    "DRAFT".to_string()
}
fn default_allowed_statuses() -> Vec<String> {
    vec!["APPROVED".to_string()]
}
fn default_statuses() -> Vec<String> {
    vec![
        "DRAFT".to_string(),
        "PENDING".to_string(),
        "APPROVED".to_string(),
        "REJECTED".to_string(),
    ]
}

impl ApprovalGateConfig {
    pub fn normalized_allowed_set(&self) -> HashSet<String> {
        self.allowed_statuses
            .iter()
            .map(|s| s.trim().to_ascii_uppercase())
            .filter(|s| !s.is_empty())
            .collect()
    }

    pub fn normalized_valid_statuses(&self) -> HashSet<String> {
        let mut set: HashSet<String> = self
            .statuses
            .iter()
            .map(|s| s.trim().to_ascii_uppercase())
            .filter(|s| !s.is_empty())
            .collect();
        if set.is_empty() {
            for s in default_statuses() {
                set.insert(s);
            }
        }
        set
    }

    pub fn effective_initial_status(&self) -> String {
        let s = self.initial_status.trim().to_ascii_uppercase();
        if s.is_empty() {
            "DRAFT".to_string()
        } else {
            s
        }
    }

    /// 校验对象类是否允许被运行态使用（fail-closed）。
    pub fn is_status_allowed(&self, status: Option<&str>) -> Result<bool, String> {
        if !self.enforce {
            return Ok(true);
        }
        let allowed = self.normalized_allowed_set();
        if allowed.is_empty() {
            return Err("本体审批门禁配置错误：allowedStatuses 为空".to_string());
        }
        let current = status
            .map(|s| s.trim().to_ascii_uppercase())
            .unwrap_or_default();
        Ok(!current.is_empty() && allowed.contains(&current))
    }
}

#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct MessagesConfig {
    #[serde(default = "default_unapproved_class")]
    pub unapproved_class: String,
    #[serde(default = "default_invalid_approval_status")]
    pub invalid_approval_status: String,
    #[serde(default = "default_approval_gate_misconfigured")]
    pub approval_gate_misconfigured: String,
    #[serde(default = "default_missing_required_slots")]
    pub missing_required_slots: String,
    #[serde(default = "default_action_permission_denied")]
    pub action_permission_denied: String,
    #[serde(default = "default_action_pending_approval")]
    pub action_pending_approval: String,
    #[serde(default = "default_action_ticket_invalid")]
    pub action_ticket_invalid: String,
    #[serde(default = "default_action_dry_run_ok")]
    pub action_dry_run_ok: String,
    #[serde(default = "default_action_dispatched")]
    pub action_dispatched: String,
}

impl Default for MessagesConfig {
    fn default() -> Self {
        Self {
            unapproved_class: default_unapproved_class(),
            invalid_approval_status: default_invalid_approval_status(),
            approval_gate_misconfigured: default_approval_gate_misconfigured(),
            missing_required_slots: default_missing_required_slots(),
            action_permission_denied: default_action_permission_denied(),
            action_pending_approval: default_action_pending_approval(),
            action_ticket_invalid: default_action_ticket_invalid(),
            action_dry_run_ok: default_action_dry_run_ok(),
            action_dispatched: default_action_dispatched(),
        }
    }
}

fn default_unapproved_class() -> String {
    "对象类 {code} 当前审批状态为 {status}，未通过运行态审批门禁（允许状态：{allowed}）".to_string()
}
fn default_invalid_approval_status() -> String {
    "不支持的审批状态: {status}，允许值: {valid}".to_string()
}
fn default_approval_gate_misconfigured() -> String {
    "本体审批门禁配置错误：allowedStatuses 为空".to_string()
}
fn default_missing_required_slots() -> String {
    "缺少必填参数槽位: {slots}".to_string()
}
fn default_action_permission_denied() -> String {
    "无权执行动作 {actionCode}（需要权限 {permCode}）".to_string()
}
fn default_action_pending_approval() -> String {
    "动作 {actionCode} 需要审批后方可执行，已生成审批单 {ticketId}".to_string()
}
fn default_action_ticket_invalid() -> String {
    "审批单 {ticketId} 无效、未审批或参数与审批快照不一致".to_string()
}
fn default_action_dry_run_ok() -> String {
    "动作 {actionCode} 预演校验通过".to_string()
}
fn default_action_dispatched() -> String {
    "动作 {actionCode} 已派发执行".to_string()
}

/// 渲染消息模板（将 `{key}` 替换为对应值）。
pub fn render_message(template: &str, vars: &[(&str, &str)]) -> String {
    let mut out = template.to_string();
    for (k, v) in vars {
        let placeholder = format!("{{{}}}", k);
        out = out.replace(&placeholder, v);
    }
    out
}

impl OntologyDomainConfig {
    /// 按服务名解析下游基础 URL（归一化大小写、去尾斜杠）。
    pub fn resolve_service_base_url(&self, service_name: &str) -> Option<String> {
        let key = service_name.trim().to_ascii_lowercase();
        let raw = match key.as_str() {
            "data-warehouse" | "data-warehouse-service" | "dw" => &self.data_warehouse_url,
            "kb-service" | "kb" => &self.kb_service_url,
            "ai-agent-service" | "agent-service" | "agent" => &self.agent_service_url,
            "admin-api" | "admin-service" | "admin" => &self.admin_api_url,
            "monitor-service" | "monitor" => &self.monitor_service_url,
            "ai-gateway-service" | "ai-gateway" | "ai-core" => &self.ai_gateway_url,
            _ => return None,
        };
        let trimmed = raw.trim().trim_end_matches('/');
        if trimmed.is_empty() {
            None
        } else {
            Some(trimmed.to_string())
        }
    }

    pub fn service_url_map(&self) -> HashMap<String, String> {
        let mut m = HashMap::new();
        for name in [
            "data-warehouse",
            "kb-service",
            "ai-agent-service",
            "admin-api",
            "monitor-service",
            "ai-gateway-service",
        ] {
            if let Some(u) = self.resolve_service_base_url(name) {
                m.insert(name.to_string(), u);
            }
        }
        m
    }
}
