//! `ai-model-gateway` 数据模型与 DTO 定义，字段命名 100% 对齐原 Java 服务。

use chrono::NaiveDateTime;
use serde::{Deserialize, Serialize};
use sqlx::FromRow;

pub const DEFAULT_TIMEOUT_MS: i32 = 30_000;

#[derive(Debug, Clone, FromRow)]
pub struct AiModelConfigRow {
    pub id: i64,
    pub tenant_id: i64,
    pub logic_code: String,
    pub model_type: String,
    pub provider: String,
    pub base_url: String,
    pub api_key_encrypted: String,
    pub actual_model_name: String,
    pub timeout_ms: i32,
    pub is_enabled: i8,
    pub is_deleted: i64,
    pub created_at: NaiveDateTime,
    pub updated_at: NaiveDateTime,
}

#[derive(Debug, Clone, FromRow)]
pub struct AiTenantQuotaRow {
    pub id: i64,
    pub tenant_id: i64,
    pub qps_limit: i32,
    pub daily_token_limit: i64,
    pub is_enabled: i8,
    pub created_at: NaiveDateTime,
    pub updated_at: NaiveDateTime,
}

#[derive(Debug, Clone, Serialize, Deserialize, FromRow)]
#[serde(rename_all = "camelCase")]
pub struct AiCallAudit {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub id: i64,
    pub trace_id: Option<String>,
    pub tenant_id: i64,
    #[serde(serialize_with = "gateway_kernel::ser_opt_i64_str", deserialize_with = "gateway_kernel::de_opt_i64_flex", default)]
    pub user_id: Option<i64>,
    pub model_alias: String,
    pub call_type: String,
    pub prompt_tokens: i32,
    pub completion_tokens: i32,
    pub total_tokens: i32,
    pub estimated_cost: f64,
    pub latency_ms: i64,
    pub status: String,
    pub guardrail_action: String,
    pub error_code: Option<String>,
    pub created_at: NaiveDateTime,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ModelConfigReq {
    pub logic_code: String,
    pub model_type: String,
    pub provider: String,
    pub base_url: String,
    pub api_key: Option<String>,
    pub actual_model_name: String,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub timeout_ms: Option<i32>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub is_enabled: Option<i32>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ModelConfigVO {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub id: i64,
    pub tenant_id: i64,
    pub logic_code: String,
    pub model_type: String,
    pub provider: String,
    pub base_url: String,
    pub api_key_masked: String,
    pub actual_model_name: String,
    pub timeout_ms: i32,
    pub is_enabled: i32,
    pub created_at: NaiveDateTime,
    pub updated_at: NaiveDateTime,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ChatCompletionRequest {
    pub logic_code: String,
    pub system_prompt: Option<String>,
    pub user_prompt: String,
    pub temperature: Option<f64>,
    pub json_schema: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ChatCompletionResponse {
    pub model: String,
    pub content: String,
    pub input_tokens: i32,
    pub output_tokens: i32,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EmbeddingRequest {
    pub logic_code: String,
    pub texts: Vec<String>,
    pub dimensions: Option<i32>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EmbeddingResponse {
    pub model: String,
    pub vectors: Vec<Vec<f32>>,
    pub total_tokens: i32,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RerankRequest {
    pub logic_code: String,
    pub query: String,
    pub documents: Vec<String>,
    pub top_n: Option<usize>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RerankItem {
    pub index: usize,
    pub score: f64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RerankResponse {
    pub model: String,
    pub results: Vec<RerankItem>,
}
