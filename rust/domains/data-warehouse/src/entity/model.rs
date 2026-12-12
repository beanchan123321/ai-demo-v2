//! 数据图谱（实体对齐）6 张表 DB 实体、规范化规则与请求/响应 DTO。

use crate::models::{OptSqlText, SqlText};
use chrono::NaiveDateTime;
use serde::{Deserialize, Serialize};
use serde_json::Value;
use sqlx::FromRow;

// ======================== Normalize Rule ========================

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct NormalizeRule {
    #[serde(default = "default_true")]
    pub trim: bool,
    #[serde(default = "default_true")]
    pub fullwidth_to_halfwidth: bool,
    #[serde(default = "default_true")]
    pub lowercase: bool,
    #[serde(default = "default_true")]
    pub strip_brackets: bool,
    #[serde(default)]
    pub strip_suffixes: Vec<String>,
}

impl Default for NormalizeRule {
    fn default() -> Self {
        Self {
            trim: true,
            fullwidth_to_halfwidth: true,
            lowercase: true,
            strip_brackets: true,
            strip_suffixes: vec![
                "有限责任公司".to_string(),
                "股份有限公司".to_string(),
                "集团有限公司".to_string(),
                "有限公司".to_string(),
                "总公司".to_string(),
                "公司".to_string(),
                "集团".to_string(),
            ],
        }
    }
}

fn default_true() -> bool {
    true
}

// ======================== DB Entities ========================

#[derive(Debug, Clone, Serialize, Deserialize, FromRow)]
#[serde(rename_all = "camelCase")]
pub struct DwEntityType {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub id: i64,
    pub code: String,
    pub name: String,
    #[serde(serialize_with = "gateway_kernel::ser_opt_i64_str")]
    pub ont_class_id: Option<i64>,
    #[sqlx(try_from = "OptSqlText")]
    pub normalize_rule: Option<String>,
    pub description: Option<String>,
    pub create_by: Option<String>,
    pub create_time: Option<NaiveDateTime>,
    pub update_time: Option<NaiveDateTime>,
    pub deleted: i8,
}

#[derive(Debug, Clone, Serialize, Deserialize, FromRow)]
#[serde(rename_all = "camelCase")]
pub struct DwEntity {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub id: i64,
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub type_id: i64,
    pub canonical_name: String,
    pub code: Option<String>,
    #[sqlx(try_from = "OptSqlText")]
    pub attributes: Option<String>,
    pub status: String,
    #[serde(serialize_with = "gateway_kernel::ser_opt_i64_str")]
    pub merged_into: Option<i64>,
    pub create_by: Option<String>,
    pub create_time: Option<NaiveDateTime>,
    pub update_time: Option<NaiveDateTime>,
    pub deleted: i8,
}

#[derive(Debug, Clone, Serialize, Deserialize, FromRow)]
#[serde(rename_all = "camelCase")]
pub struct DwEntityAlias {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub id: i64,
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub type_id: i64,
    #[serde(serialize_with = "gateway_kernel::ser_opt_i64_str")]
    pub entity_id: Option<i64>,
    pub suggested_entity_name: Option<String>,
    pub alias_text: String,
    pub normalized_text: String,
    pub source: String,
    pub status: String,
    pub confidence: Option<f64>,
    pub reason: Option<String>,
    pub reviewed_by: Option<String>,
    pub reviewed_time: Option<NaiveDateTime>,
    pub create_time: Option<NaiveDateTime>,
    pub update_time: Option<NaiveDateTime>,
}

#[derive(Debug, Clone, Serialize, Deserialize, FromRow)]
#[serde(rename_all = "camelCase")]
pub struct DwEntityFieldBinding {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub id: i64,
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub dataset_id: i64,
    pub field_name: String,
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub type_id: i64,
    pub enabled: i8,
    pub create_by: Option<String>,
    pub create_time: Option<NaiveDateTime>,
    pub update_time: Option<NaiveDateTime>,
}

#[derive(Debug, Clone, Serialize, Deserialize, FromRow)]
#[serde(rename_all = "camelCase")]
pub struct DwEntityOccurrence {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub id: i64,
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub binding_id: i64,
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub dataset_id: i64,
    pub field_name: String,
    #[sqlx(try_from = "SqlText")]
    pub raw_value: String,
    pub normalized_text: String,
    pub row_count: i64,
    pub last_scan_time: Option<NaiveDateTime>,
}

#[derive(Debug, Clone, Serialize, Deserialize, FromRow)]
#[serde(rename_all = "camelCase")]
pub struct DwEntityChangeLog {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub id: i64,
    pub action: String,
    pub target_type: String,
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub target_id: i64,
    #[sqlx(try_from = "OptSqlText")]
    pub before_json: Option<String>,
    #[sqlx(try_from = "OptSqlText")]
    pub after_json: Option<String>,
    pub operator: Option<String>,
    pub create_time: Option<NaiveDateTime>,
}

// ======================== Query Resolution Observability ========================

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityResolutionInfo {
    pub applied: bool,
    pub fields: Vec<EntityResolutionFieldInfo>,
    pub warnings: Vec<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityResolutionFieldInfo {
    pub field: String,
    pub entity_type: String,
    pub alias_count: usize,
}

// ======================== Request DTOs ========================

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityIdReq {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub id: i64,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityTypeListReq {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_str_non_empty")]
    pub keyword: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityTypeSaveReq {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub id: Option<i64>,
    pub code: String,
    pub name: String,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub ont_class_id: Option<i64>,
    pub normalize_rule: Option<Value>,
    pub description: Option<String>,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityListReq {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub type_id: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_str_non_empty")]
    pub status: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_str_non_empty")]
    pub keyword: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub page_num: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub page_size: Option<i64>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EntitySaveReq {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub id: Option<i64>,
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub type_id: i64,
    pub canonical_name: String,
    pub code: Option<String>,
    pub attributes: Option<Value>,
    pub status: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityMergeReq {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub source_id: i64,
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub target_id: i64,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EntitySplitReq {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub source_id: i64,
    pub new_canonical_name: String,
    pub code: Option<String>,
    #[serde(deserialize_with = "gateway_kernel::de_vec_i64_flex")]
    pub alias_ids: Vec<i64>,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityAliasListReq {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub type_id: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub entity_id: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_str_non_empty")]
    pub status: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_str_non_empty")]
    pub keyword: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub page_num: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub page_size: Option<i64>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityAliasSaveReq {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub type_id: i64,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub entity_id: Option<i64>,
    pub suggested_entity_name: Option<String>,
    pub alias_text: String,
    pub source: Option<String>,
    pub status: Option<String>,
    pub confidence: Option<f64>,
    pub reason: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityAliasConfirmReq {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub id: i64,
    /// 可选覆盖目标实体 ID（审核时直接改挂到已有实体）
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub entity_id: Option<i64>,
    /// 当目标为新建实体时，可选覆盖建议标准名
    pub canonical_name: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityAliasRejectReq {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub id: i64,
    pub reason: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityAliasReassignReq {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub id: i64,
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub target_entity_id: i64,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityBindingListReq {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub dataset_id: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub type_id: Option<i64>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityBindingSaveReq {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub id: Option<i64>,
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub dataset_id: i64,
    pub field_name: String,
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub type_id: i64,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i8_flex")]
    pub enabled: Option<i8>,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityScanReq {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub binding_id: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub dataset_id: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub type_id: Option<i64>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityScanStatusReq {
    pub task_id: String,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EntitySuggestReq {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub type_id: i64,
    #[serde(default)]
    pub use_ai: bool,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityGraphReq {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub entity_id: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub type_id: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_str_non_empty")]
    pub keyword: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub depth: Option<i32>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityResolveReq {
    pub text: String,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_str_non_empty")]
    pub type_code: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub dataset_id: Option<i64>,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityChangelogReq {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_str_non_empty")]
    pub target_type: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub target_id: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub limit: Option<i64>,
}

// ======================== Response VOs ========================

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityListItemVO {
    #[serde(flatten)]
    pub entity: DwEntity,
    pub alias_count: i64,
    pub occurrence_count: i64,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityAliasVO {
    #[serde(flatten)]
    pub alias: DwEntityAlias,
    pub canonical_name: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityDetailVO {
    pub entity: DwEntity,
    pub entity_type: Option<DwEntityType>,
    pub aliases: Vec<DwEntityAlias>,
    pub occurrences: Vec<EntityOccurrenceVO>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityOccurrenceVO {
    #[serde(flatten)]
    pub occurrence: DwEntityOccurrence,
    pub dataset_name: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityBindingVO {
    #[serde(flatten)]
    pub binding: DwEntityFieldBinding,
    pub dataset_name: Option<String>,
    pub type_code: Option<String>,
    pub type_name: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityResolveCandidate {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub entity_id: i64,
    pub canonical_name: String,
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub type_id: i64,
    pub type_code: String,
    pub type_name: String,
    pub matched_alias: String,
    pub aliases: Vec<String>,
    pub confidence: f64,
    pub match_kind: String,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityGraphNode {
    pub id: String,
    pub label: String,
    pub category: String,
    pub meta: Value,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityGraphEdge {
    pub source: String,
    pub target: String,
    pub relation: String,
    pub dashed: bool,
    pub label: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityGraphResponse {
    pub nodes: Vec<EntityGraphNode>,
    pub edges: Vec<EntityGraphEdge>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityScanTaskStatus {
    pub task_id: String,
    pub status: String,
    pub binding_count: usize,
    pub scanned_bindings: usize,
    pub total_values: usize,
    pub error_message: Option<String>,
    pub started_at: String,
    pub finished_at: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct EntitySuggestResult {
    pub scanned_values: usize,
    pub rule_candidates: usize,
    pub ai_candidates: usize,
    pub skipped_existing: usize,
    pub warnings: Vec<String>,
}
