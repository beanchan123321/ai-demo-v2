//! 语义层数据模型与请求/响应 DTO 定义。

use serde::{Deserialize, Serialize};
use serde_json::Value;

// ======================== Entities ========================

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SemModel {
    #[serde(default, serialize_with = "gateway_kernel::ser_opt_i64_str", deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub id: Option<i64>,
    pub code: String,
    pub name: String,
    pub description: Option<String>,
    #[serde(serialize_with = "gateway_kernel::ser_i64_str", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub dataset_id: i64,
    pub ontology_object_code: Option<String>,
    pub primary_key_col: String,
    pub default_time_col: Option<String>,
    pub default_filter_sql: Option<String>,
    #[serde(default = "default_draft")]
    pub approval_status: String,
    #[serde(default = "default_one")]
    pub version: i32,
    pub approved_by: Option<String>,
    pub approved_at: Option<String>,
    pub create_by: Option<String>,
    pub update_by: Option<String>,
    pub create_time: Option<String>,
    pub update_time: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SemDimension {
    #[serde(default, serialize_with = "gateway_kernel::ser_opt_i64_str", deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub id: Option<i64>,
    #[serde(serialize_with = "gateway_kernel::ser_i64_str", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub model_id: i64,
    pub code: String,
    pub name: String,
    #[serde(default = "default_dim_type")]
    pub dim_type: String,
    pub expr: String,
    #[serde(default = "default_string_type")]
    pub data_type: String,
    #[serde(default)]
    pub is_common: i8,
    pub conformed_key: Option<String>,
    pub ontology_object_code: Option<String>,
    pub dict_mapping_json: Option<Value>,
    pub rls_policy_key: Option<String>,
    pub synonyms_json: Option<Value>,
    pub description: Option<String>,
    #[serde(default = "default_active")]
    pub status: String,
    pub create_by: Option<String>,
    pub update_by: Option<String>,
    pub create_time: Option<String>,
    pub update_time: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SemMetric {
    #[serde(default, serialize_with = "gateway_kernel::ser_opt_i64_str", deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub id: Option<i64>,
    pub code: String,
    pub name: String,
    #[serde(default = "default_metric_type")]
    pub metric_type: String,
    #[serde(default, serialize_with = "gateway_kernel::ser_opt_i64_str", deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub model_id: Option<i64>,
    pub agg_type: Option<String>,
    pub agg_expr: String,
    pub filter_expr: Option<String>,
    pub ref_metric_codes_json: Option<Value>,
    pub allowed_dim_codes_json: Option<Value>,
    pub time_dim_code: Option<String>,
    pub unit: Option<String>,
    #[serde(default = "default_scale")]
    pub precision_scale: i8,
    pub formula_desc: Option<String>,
    pub drilldown_columns_json: Option<Value>,
    pub synonyms_json: Option<Value>,
    #[serde(default = "default_draft")]
    pub approval_status: String,
    #[serde(default = "default_one")]
    pub version: i32,
    pub approved_by: Option<String>,
    pub approved_at: Option<String>,
    pub create_by: Option<String>,
    pub update_by: Option<String>,
    pub create_time: Option<String>,
    pub update_time: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SemRelation {
    #[serde(default, serialize_with = "gateway_kernel::ser_opt_i64_str", deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub id: Option<i64>,
    pub code: String,
    #[serde(serialize_with = "gateway_kernel::ser_i64_str", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub left_model_id: i64,
    #[serde(serialize_with = "gateway_kernel::ser_i64_str", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub right_model_id: i64,
    #[serde(default = "default_join_type")]
    pub join_type: String,
    pub cardinality: Option<String>,
    pub join_keys_json: Option<Value>,
    pub ontology_link_code: Option<String>,
    #[serde(default = "default_manual")]
    pub source_type: String,
    #[serde(default = "default_disabled")]
    pub status: String,
    pub create_by: Option<String>,
    pub update_by: Option<String>,
    pub create_time: Option<String>,
    pub update_time: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SemGoldenQa {
    #[serde(default, serialize_with = "gateway_kernel::ser_opt_i64_str", deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub id: Option<i64>,
    pub question: String,
    pub normalized_question: Option<String>,
    #[serde(default = "default_route_type")]
    pub route_type: String,
    pub expected_mql_json: Option<Value>,
    pub expected_sql: Option<String>,
    pub target_model_codes_json: Option<Value>,
    #[serde(default, serialize_with = "gateway_kernel::ser_opt_i64_str", deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub target_dataset_id: Option<i64>,
    pub tags_json: Option<Value>,
    pub verified_by: Option<String>,
    pub verified_at: Option<String>,
    #[serde(default)]
    pub hit_count: i64,
    #[serde(default = "default_one_i8")]
    pub is_regression_case: i8,
    #[serde(default = "default_active")]
    pub status: String,
    pub create_by: Option<String>,
    pub update_by: Option<String>,
    pub create_time: Option<String>,
    pub update_time: Option<String>,
}

fn default_draft() -> String { "DRAFT".to_string() }
fn default_one() -> i32 { 1 }
fn default_one_i8() -> i8 { 1 }
fn default_dim_type() -> String { "CATEGORICAL".to_string() }
fn default_string_type() -> String { "STRING".to_string() }
fn default_active() -> String { "ACTIVE".to_string() }
fn default_disabled() -> String { "DISABLED".to_string() }
fn default_metric_type() -> String { "ATOMIC".to_string() }
fn default_scale() -> i8 { 2 }
fn default_join_type() -> String { "LEFT".to_string() }
fn default_manual() -> String { "MANUAL".to_string() }
fn default_route_type() -> String { "SEMANTIC".to_string() }

// ======================== DTOs ========================

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SemIdReq {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub id: i64,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct InitFromDatasetReq {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub dataset_id: i64,
    pub model_code: Option<String>,
    pub model_name: Option<String>,
    pub ontology_object_code: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct InitFromDatasetResp {
    pub model: SemModel,
    pub dimensions: Vec<SemDimension>,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ModelQueryReq {
    pub keyword: Option<String>,
    pub approval_status: Option<String>,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DimensionQueryReq {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub model_id: Option<i64>,
    pub keyword: Option<String>,
    pub status: Option<String>,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MetricQueryReq {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub model_id: Option<i64>,
    pub keyword: Option<String>,
    pub approval_status: Option<String>,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RelationQueryReq {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub model_id: Option<i64>,
    pub status: Option<String>,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct GoldenQaQueryReq {
    pub route_type: Option<String>,
    pub status: Option<String>,
    pub keyword: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ApprovalReq {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub id: i64,
    pub target_status: String,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RelationStatusReq {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub id: i64,
    pub status: String,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct OntologyRelationImportResult {
    pub imported: usize,
    pub skipped: usize,
    pub codes: Vec<String>,
}

// ======================== MQL & Query DTOs ========================

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MqlQuery {
    pub version: Option<String>,
    #[serde(default)]
    pub metrics: Vec<MqlMetricRef>,
    #[serde(default)]
    pub dimensions: Vec<MqlDimensionRef>,
    pub time_range: Option<MqlTimeRange>,
    #[serde(default)]
    pub filters: Vec<MqlFilterItem>,
    #[serde(default)]
    pub having: Vec<MqlHavingItem>,
    #[serde(default)]
    pub sort: Vec<MqlSortItem>,
    pub limit: Option<i64>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MqlMetricRef {
    pub code: String,
    pub alias: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MqlDimensionRef {
    pub code: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MqlTimeRange {
    pub dim_code: Option<String>,
    pub start: Option<String>,
    pub end: Option<String>,
    pub granularity: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MqlFilterItem {
    pub dim_code: String,
    pub op: String,
    pub value: Option<Value>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MqlHavingItem {
    pub metric_code: String,
    pub op: String,
    pub value: Option<Value>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MqlSortItem {
    pub field: String,
    pub direction: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MqlExecuteReq {
    pub mql: Option<MqlQuery>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub user_id: Option<i64>,
    pub trace_id: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AskSemanticReq {
    pub question: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub user_id: Option<i64>,
    pub trace_id: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DrilldownRequest {
    pub metric_code: Option<String>,
    #[serde(default)]
    pub filters: Vec<MqlFilterItem>,
    pub time_range: Option<MqlTimeRange>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub limit: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub user_id: Option<i64>,
    pub trace_id: Option<String>,
}
