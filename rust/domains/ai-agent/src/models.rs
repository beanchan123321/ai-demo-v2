//! `ai-agent` 领域数据库实体与全部 HTTP/SSE DTO（100% 兼容 Java camelCase 协议）。

use chrono::NaiveDateTime;
use serde::{Deserialize, Serialize};
use serde_json::Value;
use sqlx::FromRow;
use std::collections::HashMap;

// ======================== DB Entities ========================

#[derive(Debug, Clone, Serialize, Deserialize, FromRow)]
#[serde(rename_all = "camelCase")]
pub struct AiAgent {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub id: i64,
    pub tenant_id: i64,
    pub code: String,
    pub name: String,
    pub role_type: String,
    pub description: Option<String>,
    pub system_prompt: String,
    pub model_alias: String,
    pub router_model_alias: Option<String>,
    pub kb_ids_json: Option<String>,
    pub max_steps: i32,
    pub token_budget: i32,
    pub enabled: bool,
    pub deleted: i64,
    pub created_at: NaiveDateTime,
    pub updated_at: NaiveDateTime,
}

#[derive(Debug, Clone, Serialize, Deserialize, FromRow)]
#[serde(rename_all = "camelCase")]
pub struct AiSkill {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub id: i64,
    pub tenant_id: i64,
    pub code: String,
    pub name: String,
    pub description: String,
    pub instructions_md: String,
    pub version: i32,
    pub status: String,
    pub visibility: String,
    pub deleted: i64,
    pub created_at: NaiveDateTime,
    pub updated_at: NaiveDateTime,
}

#[derive(Debug, Clone, Serialize, Deserialize, FromRow)]
#[serde(rename_all = "camelCase")]
pub struct AiToolRegistry {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub id: i64,
    pub code: String,
    pub name: String,
    pub description: String,
    pub target_service: String,
    pub http_method: String,
    pub endpoint_path: String,
    pub input_schema_json: Option<String>,
    pub request_body_template: Option<String>,
    pub risk_level: String,
    pub required_perm: Option<String>,
    pub ontology_class_code: Option<String>,
    pub source_type: String,
    pub mcp_server_id: Option<i64>,
    pub enabled: bool,
    pub created_at: NaiveDateTime,
    pub updated_at: NaiveDateTime,
}

#[derive(Debug, Clone, Serialize, Deserialize, FromRow)]
#[serde(rename_all = "camelCase")]
pub struct AiAgentRun {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub id: i64,
    pub tenant_id: i64,
    #[serde(serialize_with = "gateway_kernel::ser_i64_str", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub user_id: i64,
    pub trace_id: Option<String>,
    #[serde(serialize_with = "gateway_kernel::ser_i64_str", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub agent_id: i64,
    pub agent_code: String,
    pub agent_name: Option<String>,
    pub user_message: String,
    pub final_answer: Option<String>,
    pub status: String,
    pub step_count: i32,
    pub last_step_no: i32,
    pub total_tokens: i32,
    pub latency_ms: i64,
    pub messages_json: Option<String>,
    pub checkpoint_json: Option<String>,
    pub error_message: Option<String>,
    pub created_at: NaiveDateTime,
    pub updated_at: NaiveDateTime,
}

#[derive(Debug, Clone, Serialize, Deserialize, FromRow)]
#[serde(rename_all = "camelCase")]
pub struct AiAgentStep {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub id: i64,
    pub tenant_id: i64,
    #[serde(serialize_with = "gateway_kernel::ser_i64_str", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub run_id: i64,
    pub step_no: i32,
    pub agent_code: String,
    pub step_type: String,
    pub skill_code: Option<String>,
    pub tool_code: Option<String>,
    pub tool_args_json: Option<String>,
    pub args_hash: Option<String>,
    pub idempotency_key: Option<String>,
    pub tool_result_summary: Option<String>,
    pub approval_status: String,
    pub approval_comment: Option<String>,
    pub tokens_used: i32,
    pub latency_ms: i64,
    pub started_at: Option<NaiveDateTime>,
    pub finished_at: Option<NaiveDateTime>,
    pub guardrail_action: Option<String>,
    pub created_at: NaiveDateTime,
}

#[derive(Debug, Clone, Serialize, Deserialize, FromRow)]
#[serde(rename_all = "camelCase")]
pub struct AiMcpServer {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub id: i64,
    pub tenant_id: i64,
    pub code: String,
    pub name: String,
    pub endpoint_url: String,
    pub transport: String,
    #[serde(skip_serializing)]
    pub auth_config_enc: Option<String>,
    pub enabled: bool,
    pub last_synced_at: Option<NaiveDateTime>,
    pub created_at: NaiveDateTime,
    pub updated_at: NaiveDateTime,
}

#[derive(Debug, Clone, Serialize, Deserialize, FromRow)]
#[serde(rename_all = "camelCase")]
pub struct AiRouteEvalCase {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub id: i64,
    pub tenant_id: i64,
    pub question: String,
    pub expected_agent_code: Option<String>,
    pub expected_skill_code: Option<String>,
    pub expected_tool_code: Option<String>,
    pub enabled: bool,
    pub created_at: NaiveDateTime,
    pub updated_at: NaiveDateTime,
}

#[derive(Debug, Clone, Serialize, Deserialize, FromRow)]
#[serde(rename_all = "camelCase")]
pub struct AiRouteEvalRun {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub id: i64,
    pub tenant_id: i64,
    pub total_cases: i32,
    pub agent_accuracy: f64,
    pub skill_accuracy: f64,
    pub avg_latency_ms: i64,
    pub detail_json: Option<String>,
    pub created_at: NaiveDateTime,
}

// ======================== Request / Response DTOs ========================

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct IdReq {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub id: i64,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ToggleReq {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub id: i64,
    pub enabled: bool,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AgentQueryReq {
    pub keyword: Option<String>,
    pub role_type: Option<String>,
    pub enabled: Option<bool>,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SkillQueryReq {
    pub keyword: Option<String>,
    pub status: Option<String>,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct McpQueryReq {
    pub keyword: Option<String>,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RunQueryReq {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub agent_id: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_str_non_empty")]
    pub status: Option<String>,
    #[serde(alias = "page")]
    pub page_num: Option<u64>,
    pub page_size: Option<u64>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AgentSaveReq {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub id: Option<i64>,
    pub code: String,
    pub name: String,
    pub role_type: Option<String>,
    pub description: Option<String>,
    pub system_prompt: String,
    pub model_alias: Option<String>,
    pub router_model_alias: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_vec_i64_flex")]
    pub kb_ids: Option<Vec<i64>>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub max_steps: Option<i32>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub token_budget: Option<i32>,
    pub enabled: Option<bool>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_vec_i64_flex")]
    pub skill_ids: Option<Vec<i64>>,
    pub tool_codes: Option<Vec<String>>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct AgentDetailVO {
    #[serde(flatten)]
    pub agent: AiAgent,
    pub kb_ids: Vec<i64>,
    pub skill_ids: Vec<i64>,
    pub tool_codes: Vec<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SkillSaveReq {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub id: Option<i64>,
    pub code: String,
    pub name: String,
    pub description: String,
    pub instructions_md: String,
    pub visibility: Option<String>,
    pub tool_codes: Option<Vec<String>>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct SkillDetailVO {
    #[serde(flatten)]
    pub skill: AiSkill,
    pub tool_codes: Vec<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SkillImportMdReq {
    pub markdown: String,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ToolListReq {
    pub target_service: Option<String>,
    pub keyword: Option<String>,
    pub source_type: Option<String>,
    pub risk_level: Option<String>,
    pub enabled: Option<bool>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ToolSaveReq {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub id: Option<i64>,
    pub code: String,
    pub name: String,
    pub description: String,
    pub target_service: String,
    pub http_method: String,
    pub endpoint_path: String,
    pub input_schema_json: Option<String>,
    pub request_body_template: Option<String>,
    pub risk_level: Option<String>,
    pub required_perm: Option<String>,
    pub ontology_class_code: Option<String>,
    pub enabled: Option<bool>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct McpServerSaveReq {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub id: Option<i64>,
    pub code: String,
    pub name: String,
    pub endpoint_url: String,
    pub transport: Option<String>,
    pub auth_header_json: Option<String>,
    pub enabled: Option<bool>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct McpServerVO {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub id: i64,
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub tenant_id: i64,
    pub code: String,
    pub name: String,
    pub endpoint_url: String,
    pub transport: String,
    pub has_auth_config: bool,
    pub enabled: bool,
    pub last_synced_at: Option<NaiveDateTime>,
    pub created_at: NaiveDateTime,
    pub updated_at: NaiveDateTime,
}

impl From<AiMcpServer> for McpServerVO {
    fn from(s: AiMcpServer) -> Self {
        Self {
            id: s.id,
            tenant_id: s.tenant_id,
            code: s.code,
            name: s.name,
            endpoint_url: s.endpoint_url,
            transport: s.transport,
            has_auth_config: s
                .auth_config_enc
                .as_deref()
                .map(|v| !v.trim().is_empty())
                .unwrap_or(false),
            enabled: s.enabled,
            last_synced_at: s.last_synced_at,
            created_at: s.created_at,
            updated_at: s.updated_at,
        }
    }
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RouteEvalCaseSaveReq {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub id: Option<i64>,
    pub question: String,
    pub expected_agent_code: Option<String>,
    pub expected_skill_code: Option<String>,
    pub expected_tool_code: Option<String>,
    pub enabled: Option<bool>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RunStreamReq {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub agent_id: Option<i64>,
    pub agent_code: Option<String>,
    pub message: String,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub kb_id: Option<i64>,
    pub session_id: Option<String>,
    pub history: Option<Vec<ChatHistoryMsg>>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub max_steps: Option<i32>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub token_budget: Option<i32>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ChatHistoryMsg {
    pub role: String,
    pub content: String,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RunApproveReq {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub run_id: i64,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub step_id: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub step_no: Option<i32>,
    pub approved: bool,
    pub comment: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RunCancelReq {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub run_id: i64,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RunStepsReq {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub run_id: i64,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DispatchActionReq {
    pub target_type: String,
    pub target_code: String,
    pub params: Option<Value>,
    pub action_code: Option<String>,
    pub approval_ticket: Option<String>,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct InternalTargetEnabledReq {
    pub tenant_id: Option<i64>,
    pub target_type: Option<String>,
    pub target_code: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct IntentEvalCase {
    pub id: Option<String>,
    pub query: String,
    pub expected_intent: String,
    pub history: Option<Vec<ChatHistoryMsg>>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct IntentEvalRunReq {
    pub tenant_id: Option<i64>,
    pub cases: Vec<IntentEvalCase>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct IntentEvalItemResult {
    pub id: Option<String>,
    pub query: String,
    pub expected_intent: String,
    pub predicted_intent: String,
    pub confidence: f64,
    pub matched: bool,
    pub latency_ms: i64,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct IntentEvalRunResp {
    pub total: usize,
    pub matched: usize,
    pub accuracy: f64,
    pub avg_latency_ms: i64,
    pub confusion_matrix: HashMap<String, HashMap<String, usize>>,
    pub details: Vec<IntentEvalItemResult>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PendingAction {
    pub session_id: String,
    pub action_type: String, // CLARIFY | CONFIRM
    pub prompt: String,
    pub target_code: Option<String>,
    pub params: Option<Value>,
    pub candidate_options: Vec<String>,
    pub created_at_ms: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct QueryRewriteResult {
    pub rewritten_query: String,
    pub intent: String,
    pub confidence: f64,
    pub ambiguous: bool,
    pub candidate_options: Vec<String>,
    pub model_used: String,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct GovernanceIssue {
    pub action_code: String,
    pub target_type: String,
    pub target_code: String,
    pub issue_type: String,
    pub message: String,
    pub expected: Option<String>,
    pub actual: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct GovernanceReportVO {
    pub total_actions: usize,
    pub consistent_count: usize,
    pub issue_count: usize,
    pub issues: Vec<GovernanceIssue>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct GovernanceAlignResultVO {
    pub updated_tools: usize,
    pub created_placeholders: usize,
    pub skipped_issues: usize,
    pub details: Vec<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ReplayQuery {
    pub from_step_no: Option<i32>,
}

pub fn parse_i64_list_json(raw: Option<&str>) -> Vec<i64> {
    raw.and_then(|s| serde_json::from_str::<Vec<i64>>(s).ok())
        .unwrap_or_default()
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RunSupplementReq {
    pub message: String,
    pub session_id: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct RunSupplementResp {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub run_id: i64,
    pub status: String,
    pub accepted: bool,
    pub reason: Option<String>,
}
