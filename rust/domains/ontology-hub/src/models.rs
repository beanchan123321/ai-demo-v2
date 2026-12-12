//! 本体中心数据库实体与 HTTP 请求/响应 DTO（完整对齐 Java `OntologyDtos`、`OntologyHubDtos` 与 7 张 `ont_*` 表）。

use chrono::NaiveDateTime;
use serde::{Deserialize, Serialize};
use serde_json::Value;
use std::collections::HashMap;

// ======================== DB Entities ========================

#[derive(Debug, Clone, Serialize, Deserialize, sqlx::FromRow)]
#[serde(rename_all = "camelCase")]
pub struct OntClass {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub id: i64,
    pub tenant_id: i64,
    #[serde(serialize_with = "gateway_kernel::ser_opt_i64_str", deserialize_with = "gateway_kernel::de_opt_i64_flex", default)]
    pub parent_id: Option<i64>,
    pub code: String,
    pub name: String,
    pub version: Option<i32>,
    pub approval_status: Option<String>,
    pub aliases_json: Option<String>,
    pub is_platform_base: Option<i32>,
    pub deleted: Option<i64>,
    pub created_by: Option<i64>,
    pub updated_by: Option<i64>,
    pub created_at: Option<NaiveDateTime>,
    pub updated_at: Option<NaiveDateTime>,
}

#[derive(Debug, Clone, Serialize, Deserialize, sqlx::FromRow)]
#[serde(rename_all = "camelCase")]
pub struct OntProperty {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub id: i64,
    pub tenant_id: i64,
    #[serde(serialize_with = "gateway_kernel::ser_i64_str", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub class_id: i64,
    pub code: String,
    pub name: String,
    pub data_type: String,
    pub is_required: Option<i32>,
    pub aliases_json: Option<String>,
    pub property_kind: Option<String>,
    pub metric_formula: Option<String>,
    pub deleted: Option<i64>,
    pub created_by: Option<i64>,
    pub updated_by: Option<i64>,
    pub created_at: Option<NaiveDateTime>,
    pub updated_at: Option<NaiveDateTime>,
}

#[derive(Debug, Clone, Serialize, Deserialize, sqlx::FromRow)]
#[serde(rename_all = "camelCase")]
pub struct OntRelation {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub id: i64,
    pub tenant_id: i64,
    #[serde(serialize_with = "gateway_kernel::ser_i64_str", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub source_class_id: i64,
    #[serde(serialize_with = "gateway_kernel::ser_i64_str", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub target_class_id: i64,
    pub code: String,
    pub name: String,
    pub aliases_json: Option<String>,
    pub deleted: Option<i64>,
    pub created_by: Option<i64>,
    pub updated_by: Option<i64>,
    pub created_at: Option<NaiveDateTime>,
    pub updated_at: Option<NaiveDateTime>,
}

#[derive(Debug, Clone, Serialize, Deserialize, sqlx::FromRow)]
#[serde(rename_all = "camelCase")]
pub struct OntDataBinding {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub id: i64,
    pub tenant_id: i64,
    #[serde(serialize_with = "gateway_kernel::ser_i64_str", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub class_id: i64,
    pub source_service: String,
    pub dataset_or_table: String,
    pub primary_key_field: String,
    pub display_field: Option<String>,
    pub field_mapping_json: Option<String>,
    pub row_scope_field: Option<String>,
    pub mask_rule_codes_json: Option<String>,
    pub drift_status: Option<String>,
    pub enabled: Option<i32>,
    pub created_at: Option<NaiveDateTime>,
    pub updated_at: Option<NaiveDateTime>,
}

#[derive(Debug, Clone, Serialize, Deserialize, sqlx::FromRow)]
#[serde(rename_all = "camelCase")]
pub struct OntKnowledgeBinding {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub id: i64,
    pub tenant_id: i64,
    #[serde(serialize_with = "gateway_kernel::ser_i64_str", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub class_id: i64,
    pub target_type: String,
    #[serde(serialize_with = "gateway_kernel::ser_i64_str", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub target_id: i64,
    pub binding_weight: Option<f64>,
    pub drift_status: Option<String>,
    pub enabled: Option<i32>,
    pub created_at: Option<NaiveDateTime>,
    pub updated_at: Option<NaiveDateTime>,
}

#[derive(Debug, Clone, Serialize, Deserialize, sqlx::FromRow)]
#[serde(rename_all = "camelCase")]
pub struct OntAction {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub id: i64,
    pub tenant_id: i64,
    #[serde(serialize_with = "gateway_kernel::ser_i64_str", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub class_id: i64,
    pub action_code: String,
    pub action_name: String,
    pub aliases_json: Option<String>,
    pub description: Option<String>,
    pub target_type: String,
    pub target_code: String,
    pub target_service: Option<String>,
    pub http_method: Option<String>,
    pub endpoint_path: Option<String>,
    pub param_mapping_json: Option<String>,
    pub required_perm_code: Option<String>,
    pub require_approval: Option<i32>,
    pub risk_level: Option<String>,
    pub requires_confirmation: Option<i32>,
    pub confusable_with: Option<String>,
    pub required_slots: Option<String>,
    pub drift_status: Option<String>,
    pub enabled: Option<i32>,
    pub created_at: Option<NaiveDateTime>,
    pub updated_at: Option<NaiveDateTime>,
}

#[derive(Debug, Clone, Serialize, Deserialize, sqlx::FromRow)]
#[serde(rename_all = "camelCase")]
pub struct OntVersionSnapshot {
    pub id: i64,
    pub tenant_id: i64,
    pub version_tag: String,
    pub snapshot_json: String,
    pub published_by: Option<i64>,
    pub created_at: Option<NaiveDateTime>,
}

// ======================== Tree / Catalog / Detail ========================

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ClassNode {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub id: i64,
    #[serde(serialize_with = "gateway_kernel::ser_opt_i64_str", deserialize_with = "gateway_kernel::de_opt_i64_flex", default)]
    pub parent_id: Option<i64>,
    pub code: String,
    pub name: String,
    pub version: Option<String>,
    pub approval_status: Option<String>,
    pub aliases: Vec<String>,
    pub is_platform_base: bool,
    pub children: Vec<ClassNode>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ClassCatalogItemVO {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub id: i64,
    pub code: String,
    pub name: String,
    pub version: Option<String>,
    pub approval_status: Option<String>,
    pub aliases: Vec<String>,
    pub is_platform_base: bool,
    pub property_count: usize,
    pub data_binding_count: usize,
    pub knowledge_binding_count: usize,
    pub action_count: usize,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ClassDetailVO {
    pub ont_class: OntClass,
    pub properties: Vec<OntProperty>,
    pub relations: Vec<OntRelation>,
    pub data_bindings: Vec<OntDataBinding>,
    pub knowledge_bindings: Vec<OntKnowledgeBinding>,
    pub actions: Vec<OntAction>,
}

// ======================== Request DTOs ========================

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ClassTreeRequest {
    pub keyword: Option<String>,
    pub include_platform_base: Option<bool>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct IdRequest {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub id: i64,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ClassIdRequest {
    #[serde(default, alias = "id", deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub class_id: Option<i64>,
    pub class_code: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CreateClassRequest {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub parent_id: Option<i64>,
    pub code: String,
    pub name: String,
    pub version: Option<String>,
    pub approval_status: Option<String>,
    pub aliases: Option<Vec<String>>,
    pub is_platform_base: Option<bool>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UpdateClassRequest {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub id: i64,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub parent_id: Option<i64>,
    pub name: Option<String>,
    pub version: Option<String>,
    pub approval_status: Option<String>,
    pub aliases: Option<Vec<String>>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CreatePropertyRequest {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub class_id: i64,
    pub code: String,
    pub name: String,
    pub data_type: String,
    pub is_required: Option<bool>,
    pub aliases: Option<Vec<String>>,
    pub property_kind: Option<String>,
    pub metric_formula: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UpdatePropertyRequest {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub id: i64,
    pub name: Option<String>,
    pub data_type: Option<String>,
    pub is_required: Option<bool>,
    pub aliases: Option<Vec<String>>,
    pub property_kind: Option<String>,
    pub metric_formula: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CreateRelationRequest {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub source_class_id: i64,
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub target_class_id: i64,
    pub code: String,
    pub name: String,
    pub aliases: Option<Vec<String>>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SaveDataBindingRequest {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub id: Option<i64>,
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub class_id: i64,
    pub source_service: String,
    pub dataset_or_table: String,
    pub primary_key_field: String,
    pub display_field: Option<String>,
    pub field_mapping_json: Option<String>,
    pub row_scope_field: Option<String>,
    pub mask_rule_codes: Option<Vec<String>>,
    pub mask_rule_codes_json: Option<String>,
    pub enabled: Option<bool>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SaveKnowledgeBindingRequest {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub id: Option<i64>,
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub class_id: i64,
    pub target_type: String,
    pub target_id: String,
    pub binding_weight: Option<f64>,
    pub enabled: Option<bool>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SaveActionRequest {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub id: Option<i64>,
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub class_id: i64,
    pub action_code: String,
    pub action_name: String,
    pub aliases: Option<Vec<String>>,
    pub description: Option<String>,
    pub target_type: String,
    pub target_code: String,
    pub target_service: Option<String>,
    pub http_method: Option<String>,
    pub endpoint_path: Option<String>,
    pub param_mapping_json: Option<String>,
    pub required_perm_code: Option<String>,
    pub require_approval: Option<bool>,
    pub risk_level: Option<String>,
    pub requires_confirmation: Option<bool>,
    pub confusable_with: Option<Vec<String>>,
    pub required_slots: Option<Vec<String>>,
    pub enabled: Option<bool>,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PreviewObjectsRequest {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub binding_id: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub limit: Option<i32>,
    pub filters: Option<HashMap<String, Value>>,
    pub expand_relations: Option<bool>,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ActionDispatchRequest {
    pub object_ids: Option<Vec<String>>,
    pub params: Option<HashMap<String, Value>>,
    pub approval_ticket_id: Option<String>,
    pub reason: Option<String>,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ApproveTicketRequest {
    pub comment: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ReverseDraftRequest {
    pub source_service: Option<String>,
    pub dataset_or_table: String,
    pub class_code: Option<String>,
    pub class_name: Option<String>,
    pub primary_key_field: Option<String>,
    pub display_field: Option<String>,
    pub row_scope_field: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PublishSnapshotRequest {
    pub version_tag: String,
}

// ======================== Engine / Governance Response DTOs ========================

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RelationPathVO {
    pub hop: i32,
    pub direction: String,
    pub relation_code: String,
    pub relation_name: String,
    pub from_class_code: String,
    pub to_class_code: String,
    pub to_class_name: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SemanticContextVO {
    pub class_id: i64,
    pub class_code: String,
    pub class_name: String,
    pub version: Option<String>,
    pub approval_status: Option<String>,
    pub aliases: Vec<String>,
    pub properties: Vec<OntProperty>,
    pub relations: Vec<RelationPathVO>,
    pub data_bindings: Vec<OntDataBinding>,
    pub knowledge_bindings: Vec<OntKnowledgeBinding>,
    pub actions: Vec<OntAction>,
    pub dataset_intelligence: Vec<Value>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PreviewObjectsVO {
    pub class_code: String,
    pub source_service: String,
    pub dataset_or_table: String,
    pub row_scope_applied: bool,
    pub total: usize,
    pub rows: Vec<serde_json::Map<String, Value>>,
    pub expanded_relations: HashMap<String, Vec<Value>>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ActionDryRunVO {
    pub action_code: String,
    pub action_name: String,
    pub target_type: String,
    pub target_code: String,
    pub target_service: Option<String>,
    pub http_method: Option<String>,
    pub endpoint_path: Option<String>,
    pub risk_level: String,
    pub require_approval: bool,
    pub requires_confirmation: bool,
    pub permission_granted: bool,
    pub missing_slots: Vec<String>,
    pub mapped_params: serde_json::Map<String, Value>,
    pub message: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ActionDispatchVO {
    pub status: String,
    pub action_code: String,
    pub approval_ticket_id: Option<String>,
    pub mapped_params: serde_json::Map<String, Value>,
    pub result: Option<Value>,
    pub message: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DriftItemVO {
    pub binding_type: String,
    pub binding_id: i64,
    pub class_id: i64,
    pub target: String,
    pub status: String,
    pub detail: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DriftCheckVO {
    pub total_checked: usize,
    pub drifted_count: usize,
    pub degraded: usize,
    pub items: Vec<DriftItemVO>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ImpactAnalysisVO {
    pub class_id: i64,
    pub class_code: String,
    pub class_name: String,
    pub child_classes: Vec<String>,
    pub related_classes: Vec<String>,
    pub data_bindings: Vec<String>,
    pub knowledge_bindings: Vec<String>,
    pub actions: Vec<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ReverseDraftVO {
    pub ont_class: OntClass,
    pub created_properties: Vec<OntProperty>,
    pub data_binding: OntDataBinding,
}

// ======================== Helpers ========================

pub fn parse_string_list_json(raw: Option<&str>) -> Vec<String> {
    let Some(s) = raw.map(str::trim).filter(|s| !s.is_empty()) else {
        return Vec::new();
    };
    serde_json::from_str::<Vec<String>>(s).unwrap_or_default()
}

pub fn to_string_list_json(items: Option<&[String]>) -> Option<String> {
    let list = items?;
    let cleaned: Vec<String> = list
        .iter()
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty())
        .collect();
    serde_json::to_string(&cleaned).ok()
}

#[derive(Debug, Clone, Serialize, Deserialize, sqlx::FromRow)]
#[serde(rename_all = "camelCase")]
pub struct OntEntityKeyRule {
    pub id: i64,
    pub tenant_id: i64,
    pub class_id: i64,
    pub id_strategy: String,
    pub metadata_field: Option<String>,
    pub sensitivity: String,
    pub enabled: Option<i8>,
    pub created_at: Option<NaiveDateTime>,
    pub updated_at: Option<NaiveDateTime>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SaveEntityKeyRuleRequest {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub class_id: i64,
    pub id_strategy: String,
    pub metadata_field: Option<String>,
    pub sensitivity: Option<String>,
    pub enabled: Option<bool>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityBindingVO {
    pub class_code: String,
    pub class_id: i64,
    pub id_strategy: String,
    pub metadata_field: Option<String>,
    pub sensitivity: String,
    pub dataset_or_table: String,
    pub primary_key_field: String,
    pub display_field: Option<String>,
    pub row_scope_field: Option<String>,
    pub mask_rule_codes: Vec<String>,
}
