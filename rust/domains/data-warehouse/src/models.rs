//! `data-warehouse` 领域全部 13 张表实体与 HTTP 请求/响应 VO（100% 兼容 Java camelCase）。

use chrono::NaiveDateTime;
use serde::{Deserialize, Serialize};
use serde_json::Value;
use sqlx::FromRow;
use std::collections::HashMap;

// ======================== DB Entities ========================

#[derive(Debug, Clone, Serialize, Deserialize, FromRow)]
#[serde(rename_all = "camelCase")]
pub struct DwDatasource {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub id: i64,
    pub name: String,
    pub description: Option<String>,
    #[serde(rename = "type")]
    #[sqlx(rename = "type")]
    pub ds_type: String,
    #[sqlx(try_from = "SqlText")]
    pub configuration: String,
    pub status: Option<String>,
    pub version: Option<String>,
    pub create_by: Option<String>,
    pub create_time: Option<NaiveDateTime>,
    pub update_time: Option<NaiveDateTime>,
    pub deleted: Option<i8>,
}

#[derive(Debug, Clone, Serialize, Deserialize, FromRow)]
#[serde(rename_all = "camelCase")]
pub struct DwDatasetGroup {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub id: i64,
    pub name: String,
    #[serde(serialize_with = "gateway_kernel::ser_opt_i64_str")]
    pub pid: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub level: Option<i32>,
    #[serde(rename = "type")]
    #[sqlx(rename = "type")]
    pub group_type: Option<String>,
    pub create_by: Option<i64>,
    pub create_time: Option<NaiveDateTime>,
    pub update_time: Option<NaiveDateTime>,
}

#[derive(Debug, Clone, Serialize, Deserialize, FromRow)]
#[serde(rename_all = "camelCase")]
pub struct DwDatasetTable {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub id: i64,
    pub name: String,
    #[serde(serialize_with = "gateway_kernel::ser_opt_i64_str")]
    pub group_id: Option<i64>,
    #[serde(serialize_with = "gateway_kernel::ser_opt_i64_str")]
    pub datasource_id: Option<i64>,
    #[serde(rename = "type")]
    #[sqlx(rename = "type")]
    pub table_type: String,
    #[sqlx(try_from = "OptSqlText")]
    pub info: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i8_flex")]
    pub doris_sync: Option<i8>,
    pub doris_table: Option<String>,
    pub deleted: Option<i8>,
    pub create_by: Option<String>,
    pub create_time: Option<NaiveDateTime>,
    pub update_time: Option<NaiveDateTime>,
}

#[derive(Debug, Clone, Serialize, Deserialize, FromRow)]
#[serde(rename_all = "camelCase")]
pub struct DwDatasetField {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub id: i64,
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub table_id: i64,
    pub origin_name: Option<String>,
    pub name: Option<String>,
    pub group_type: Option<String>,
    #[serde(rename = "type")]
    #[sqlx(rename = "type")]
    pub field_type: Option<String>,
    pub de_type: Option<String>,
    pub checked: Option<i8>,
    pub column_index: Option<i32>,
    pub ext_field: i8,
    pub create_time: Option<NaiveDateTime>,
    pub is_primary: Option<i8>,
    pub field_length: Option<i32>,
}

#[derive(Debug, Clone, Serialize, Deserialize, FromRow)]
#[serde(rename_all = "camelCase")]
pub struct DwDatasetDigest {
    pub id: i64,
    pub dataset_id: i64,
    pub summary: String,
    pub row_count_estimate: Option<i64>,
    pub time_range: Option<String>,
    pub update_frequency: Option<String>,
    pub data_domain: Option<String>,
    pub create_time: Option<NaiveDateTime>,
    pub update_time: Option<NaiveDateTime>,
}

#[derive(Debug, Clone, Serialize, Deserialize, FromRow)]
#[serde(rename_all = "camelCase")]
pub struct DwDatasetFieldMeta {
    pub id: i64,
    pub dataset_id: i64,
    pub field_name: String,
    pub display_name: Option<String>,
    pub alias: Option<String>,
    pub enum_values: Option<String>,
    pub is_sensitive: Option<i8>,
    pub is_indexed: Option<i8>,
    pub description: Option<String>,
    pub semantic_role: Option<String>,
    pub create_time: Option<NaiveDateTime>,
    pub update_time: Option<NaiveDateTime>,
}

#[derive(Debug, Clone, Serialize, Deserialize, FromRow)]
#[serde(rename_all = "camelCase")]
pub struct DwDatasetRecommend {
    pub id: i64,
    pub dataset_id: i64,
    pub recommended_filters: Option<String>,
    pub recommended_dimensions: Option<String>,
    pub recommended_metrics: Option<String>,
    pub recommended_time_field: Option<String>,
    pub sample_queries: Option<String>,
    pub create_time: Option<NaiveDateTime>,
    pub update_time: Option<NaiveDateTime>,
}

#[derive(Debug, Clone, Serialize, Deserialize, FromRow)]
#[serde(rename_all = "camelCase")]
pub struct DwMaterializedTable {
    #[serde(serialize_with = "gateway_kernel::ser_opt_i64_str", deserialize_with = "gateway_kernel::de_opt_i64_flex", default)]
    pub id: Option<i64>,
    pub table_name: String,
    pub description: Option<String>,
    pub refresh_sql: String,
    pub sort_order: Option<i32>,
    pub enabled: Option<i8>,
    pub refresh_interval: Option<i32>,
    pub create_time: Option<NaiveDateTime>,
    pub update_time: Option<NaiveDateTime>,
}

#[derive(Debug, Clone, Serialize, Deserialize, FromRow)]
#[serde(rename_all = "camelCase")]
pub struct DwPublishedApi {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub id: i64,
    pub name: String,
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub dataset_id: i64,
    pub api_code: String,
    pub token: String,
    #[serde(skip_serializing)]
    pub token_hash: Option<String>,
    #[serde(skip_serializing)]
    pub token_salt: Option<String>,
    pub description: Option<String>,
    pub status: i8,
    pub create_by: Option<String>,
    pub create_time: Option<NaiveDateTime>,
    pub update_time: Option<NaiveDateTime>,
    pub deleted: i32,
}

#[derive(Debug, Clone, Serialize, Deserialize, FromRow)]
#[serde(rename_all = "camelCase")]
pub struct DwSeaTunnelJob {
    pub id: i64,
    pub job_id: String,
    pub job_name: Option<String>,
    pub job_type: Option<String>,
    pub status: Option<String>,
    pub start_time: Option<NaiveDateTime>,
    pub end_time: Option<NaiveDateTime>,
    pub read_row_count: Option<i64>,
    pub write_row_count: Option<i64>,
    #[sqlx(try_from = "OptSqlText")]
    pub config: Option<String>,
    pub create_time: Option<NaiveDateTime>,
    pub update_time: Option<NaiveDateTime>,
}

#[derive(Debug, Clone, Serialize, Deserialize, FromRow)]
#[serde(rename_all = "camelCase")]
pub struct DwSyncTask {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub id: i64,
    pub name: String,
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub source_datasource_id: i64,
    pub source_table: String,
    pub target_table: String,
    pub sync_mode: Option<String>,
    pub cron_expression: Option<String>,
    pub seatunnel_job_id: Option<String>,
    pub status: Option<String>,
    pub last_sync_time: Option<NaiveDateTime>,
    pub sync_count: Option<i64>,
    pub error_message: Option<String>,
    pub incremental_column: Option<String>,
    pub last_watermark: Option<String>,
    pub exclude_columns: Option<String>,
    pub create_by: Option<i64>,
    pub create_time: Option<NaiveDateTime>,
    pub update_time: Option<NaiveDateTime>,
    pub deleted: Option<i8>,
}

#[derive(Debug, Clone, Serialize, Deserialize, FromRow)]
#[serde(rename_all = "camelCase")]
pub struct DwSyncRestartBatch {
    pub batch_id: String,
    pub status: String,
    pub total: i32,
    pub processed: i32,
    pub started: i32,
    pub failed: i32,
    pub active_task_id: Option<i64>,
    pub active_table: Option<String>,
    pub errors: Option<String>,
    pub submitted_at: NaiveDateTime,
    pub finished_at: Option<NaiveDateTime>,
}

// ======================== Common Request / VO Structs ========================

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct IdSo {
    #[serde(alias = "datasetId", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub id: i64,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DatasetIdSo {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub dataset_id: i64,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TableIdSo {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub table_id: i64,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct GroupIdSo {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub group_id: i64,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UserIdSo {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub user_id: i64,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TableNameSo {
    pub table_name: String,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SeaTunnelJobIdSo {
    pub job_id: String,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CdcRestartBatchSo {
    pub batch_id: String,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DatasourceListQuery {
    #[serde(rename = "type")]
    pub ds_type: Option<String>,
    pub keyword: Option<String>,
    pub page_num: Option<u64>,
    pub page_size: Option<u64>,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SimplePageQuery {
    pub keyword: Option<String>,
    pub status: Option<String>,
    pub page_num: Option<u64>,
    pub page_size: Option<u64>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DatasourceRequest {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub id: Option<i64>,
    pub name: String,
    pub description: Option<String>,
    #[serde(rename = "type")]
    pub ds_type: String,
    pub configuration: Value,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DatasourceVO {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub id: i64,
    pub name: String,
    pub description: Option<String>,
    #[serde(rename = "type")]
    pub ds_type: String,
    pub configuration: String,
    pub status: String,
    pub version: Option<String>,
    pub create_by: Option<String>,
    pub create_time: Option<NaiveDateTime>,
    pub update_time: Option<NaiveDateTime>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DatasourceTableFieldSo {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub id: i64,
    pub table_name: String,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct CheckResult {
    pub success: bool,
    pub message: String,
    pub version: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct TableInfo {
    #[serde(rename = "tableName")]
    pub name: String,
    pub comment: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct FieldInfo {
    pub name: String,
    #[serde(rename = "type")]
    pub field_type: String,
    pub comment: Option<String>,
    pub primary_key: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct QueryResult {
    pub columns: Vec<String>,
    #[serde(default)]
    pub fields: Vec<FieldInfo>,
    pub rows: Vec<HashMap<String, Value>>,
    pub total: i64,
    pub sql: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DatasetGroupVO {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub id: i64,
    pub name: String,
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub pid: i64,
    pub level: i32,
    #[serde(rename = "type")]
    pub group_type: String,
    pub children: Vec<DatasetGroupVO>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DatasetGroupRequest {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub id: Option<i64>,
    pub name: String,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub pid: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub level: Option<i32>,
    #[serde(rename = "type")]
    pub group_type: Option<String>,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DatasetPageQuery {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub group_id: Option<i64>,
    pub keyword: Option<String>,
    pub page_num: Option<u64>,
    pub page_size: Option<u64>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DatasetTableVO {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub id: i64,
    pub name: String,
    #[serde(serialize_with = "gateway_kernel::ser_opt_i64_str")]
    pub group_id: Option<i64>,
    #[serde(serialize_with = "gateway_kernel::ser_opt_i64_str")]
    pub datasource_id: Option<i64>,
    pub datasource_name: Option<String>,
    #[serde(rename = "type")]
    pub table_type: String,
    pub info: Option<String>,
    pub doris_sync: i8,
    pub doris_table: Option<String>,
    pub create_by: Option<String>,
    pub create_time: Option<NaiveDateTime>,
    pub update_time: Option<NaiveDateTime>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DatasetTableRequest {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub id: Option<i64>,
    pub name: String,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub group_id: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub datasource_id: Option<i64>,
    #[serde(rename = "type")]
    pub table_type: Option<String>,
    pub info: Option<Value>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i8_flex")]
    pub doris_sync: Option<i8>,
    pub doris_table: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DatasetFieldVO {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub id: i64,
    #[serde(serialize_with = "gateway_kernel::ser_i64_str", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub table_id: i64,
    pub origin_name: Option<String>,
    pub name: Option<String>,
    pub group_type: Option<String>,
    #[serde(rename = "type")]
    pub field_type: Option<String>,
    pub de_type: Option<String>,
    pub checked: Option<i8>,
    pub column_index: Option<i32>,
    pub ext_field: i8,
    pub is_primary: Option<i8>,
    pub field_length: Option<i32>,
    pub semantic_role: Option<String>,
    pub role_source: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DatasetFieldCopyRequest {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub table_id: i64,
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub field_id: i64,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DatasetPreviewRequest {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub id: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub table_id: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub datasource_id: Option<i64>,
    #[serde(rename = "type")]
    pub dataset_type: Option<String>,
    pub info: Option<Value>,
    pub doris_table: Option<String>,
    pub sql: Option<String>,
    pub table_name: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub limit: Option<i32>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub page_num: Option<i32>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub page_size: Option<i32>,
    #[serde(default)]
    pub params: Option<HashMap<String, String>>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DatasetCalcFieldRequest {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub id: Option<i64>,
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub table_id: i64,
    pub name: String,
    pub origin_name: String,
    pub group_type: Option<String>,
    #[serde(rename = "type")]
    pub field_type: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DatasetFieldBatchEditItem {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub id: i64,
    pub name: Option<String>,
    pub group_type: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i8_flex")]
    pub checked: Option<i8>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i8_flex")]
    pub is_primary: Option<i8>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub field_length: Option<i32>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DatasetFieldBatchEditRequest {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub table_id: i64,
    pub fields: Vec<DatasetFieldBatchEditItem>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SemanticRoleDeclaration {
    pub field_name: String,
    pub semantic_role: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DatasetFieldSemanticRoleRequest {
    #[serde(alias = "datasetId", deserialize_with = "gateway_kernel::de_i64_flex")]
    pub table_id: i64,
    #[serde(alias = "declarations")]
    pub roles: Vec<SemanticRoleDeclaration>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DatasetUserContext {
    pub user_id: Option<i64>,
    pub username: Option<String>,
    pub dept_ids: Option<Vec<i64>>,
    pub role_codes: Option<Vec<String>>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ChartDataRequest {
    pub chart_id: Option<i64>,
    pub table_id: Option<i64>,
    #[serde(rename = "type")]
    pub chart_type: Option<String>,
    pub x_axis: Option<Value>,
    pub y_axis: Option<Value>,
    pub custom_filter: Option<String>,
    pub result_count: Option<i32>,
    pub offset: Option<i32>,
    pub params: Option<HashMap<String, String>>,
    pub user_context: Option<DatasetUserContext>,
    #[serde(default)]
    pub entity_resolve: Option<bool>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ChartDataVO {
    pub columns: Vec<String>,
    pub data: Vec<HashMap<String, Value>>,
    pub total: i64,
    pub sql: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub entity_resolution: Option<crate::entity::EntityResolutionInfo>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct FieldSpec {
    pub field: String,
    pub alias: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct FilterSpec {
    pub field: String,
    pub op: Option<String>,
    pub value: Option<Value>,
    pub value2: Option<Value>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct GroupBySpec {
    pub field: String,
    pub time_trunc: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AggregateSpec {
    pub function: Option<String>,
    pub field: Option<String>,
    pub alias: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct OrderBySpec {
    pub field: String,
    pub direction: Option<String>,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct QueryRequest {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub dataset_id: i64,
    pub fields: Option<Vec<FieldSpec>>,
    pub filters: Option<Vec<FilterSpec>>,
    pub groups: Option<Vec<GroupBySpec>>,
    pub metrics: Option<Vec<AggregateSpec>>,
    pub orders: Option<Vec<OrderBySpec>>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub offset: Option<i32>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub limit: Option<i32>,
    #[serde(default)]
    pub explain: bool,
    #[serde(default)]
    pub profile: bool,
    #[serde(default)]
    pub summary: bool,
    #[serde(default)]
    pub entity_resolve: Option<bool>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct QueryResponse {
    #[serde(serialize_with = "gateway_kernel::ser_i64_str")]
    pub dataset_id: i64,
    pub columns: Vec<String>,
    pub data: Vec<HashMap<String, Value>>,
    pub total: i64,
    pub sql: Option<String>,
    pub explain_plan: Option<Vec<HashMap<String, Value>>>,
    pub summary_text: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub entity_resolution: Option<crate::entity::EntityResolutionInfo>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PublishedApiRequest {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub id: Option<i64>,
    pub name: String,
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub dataset_id: i64,
    pub description: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i8_flex")]
    pub status: Option<i8>,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct OpenApiQuery {
    pub code: Option<String>,
    pub token: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub page_num: Option<i32>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub page_size: Option<i32>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SyncTaskRequest {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub id: Option<i64>,
    pub name: String,
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub source_datasource_id: i64,
    pub source_table: String,
    pub target_table: String,
    pub sync_mode: Option<String>,
    pub cron_expression: Option<String>,
    pub incremental_column: Option<String>,
    pub exclude_columns: Option<String>,
}


/// 兼容 MySQL/MariaDB `utf8mb4_bin` 排序规则下 `LONGTEXT`/`TEXT` 在二进制协议中被标记为 `BLOB` 的解码包装器。
#[derive(Debug, Clone, Default)]
pub struct SqlText(pub String);

impl sqlx::Type<sqlx::MySql> for SqlText {
    fn type_info() -> sqlx::mysql::MySqlTypeInfo {
        <String as sqlx::Type<sqlx::MySql>>::type_info()
    }
    fn compatible(ty: &sqlx::mysql::MySqlTypeInfo) -> bool {
        <String as sqlx::Type<sqlx::MySql>>::compatible(ty)
            || <Vec<u8> as sqlx::Type<sqlx::MySql>>::compatible(ty)
            || <serde_json::Value as sqlx::Type<sqlx::MySql>>::compatible(ty)
    }
}

impl<'r> sqlx::Decode<'r, sqlx::MySql> for SqlText {
    fn decode(
        value: sqlx::mysql::MySqlValueRef<'r>,
    ) -> Result<Self, sqlx::error::BoxDynError> {
        let bytes = <Vec<u8> as sqlx::Decode<'r, sqlx::MySql>>::decode(value)?;
        Ok(SqlText(String::from_utf8_lossy(&bytes).into_owned()))
    }
}

impl From<SqlText> for String {
    fn from(v: SqlText) -> Self {
        v.0
    }
}

#[derive(Debug, Clone, Default)]
pub struct OptSqlText(pub Option<String>);

impl sqlx::Type<sqlx::MySql> for OptSqlText {
    fn type_info() -> sqlx::mysql::MySqlTypeInfo {
        <String as sqlx::Type<sqlx::MySql>>::type_info()
    }
    fn compatible(ty: &sqlx::mysql::MySqlTypeInfo) -> bool {
        <SqlText as sqlx::Type<sqlx::MySql>>::compatible(ty)
    }
}

impl<'r> sqlx::Decode<'r, sqlx::MySql> for OptSqlText {
    fn decode(
        value: sqlx::mysql::MySqlValueRef<'r>,
    ) -> Result<Self, sqlx::error::BoxDynError> {
        let opt = <Option<SqlText> as sqlx::Decode<'r, sqlx::MySql>>::decode(value)?;
        Ok(OptSqlText(opt.map(|s| s.0)))
    }
}

impl From<OptSqlText> for Option<String> {
    fn from(v: OptSqlText) -> Self {
        v.0
    }
}
