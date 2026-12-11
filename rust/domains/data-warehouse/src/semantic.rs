//! V10 双轨语义层（Semantic Layer）：5 张元数据表 CRUD（27 路由）+ 确定性 MQL 编译器、
//! 双路问数路由、明细下钻与 fail-closed 权限守卫（6 路由）。

use crate::dataset_service::DatasetService;
use crate::models::QueryResponse;
use crate::sql_guard::BiSqlValidator;
use crate::DataWarehouseState;
use axum::http::HeaderMap;
use chrono::{NaiveDateTime, Utc};
use gateway_kernel::{sql_like_contains, GatewayError};
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use sqlx::{MySql, MySqlPool, QueryBuilder, Row};
use std::collections::{HashMap, HashSet};
use std::sync::Arc;

pub const SEMANTIC_MANAGE_PERM: &str = "warehouse:semantic:manage";
const SUPER_ADMIN_ROLE: &str = "SUPER_ADMIN";

// ======================== Entities ========================

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SemModel {
    pub id: Option<i64>,
    pub code: String,
    pub name: String,
    pub description: Option<String>,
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
    pub id: Option<i64>,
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
    pub id: Option<i64>,
    pub code: String,
    pub name: String,
    #[serde(default = "default_metric_type")]
    pub metric_type: String,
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
    pub id: Option<i64>,
    pub code: String,
    pub left_model_id: i64,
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
    pub id: Option<i64>,
    pub question: String,
    pub normalized_question: Option<String>,
    #[serde(default = "default_route_type")]
    pub route_type: String,
    pub expected_mql_json: Option<Value>,
    pub expected_sql: Option<String>,
    pub target_model_codes_json: Option<Value>,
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
    pub id: i64,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct InitFromDatasetReq {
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
    pub model_id: Option<i64>,
    pub keyword: Option<String>,
    pub status: Option<String>,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MetricQueryReq {
    pub model_id: Option<i64>,
    pub keyword: Option<String>,
    pub approval_status: Option<String>,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RelationQueryReq {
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
    pub id: i64,
    pub target_status: String,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RelationStatusReq {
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
    pub user_id: Option<i64>,
    pub trace_id: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AskSemanticReq {
    pub question: Option<String>,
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
    pub limit: Option<i64>,
    pub user_id: Option<i64>,
    pub trace_id: Option<String>,
}

// ======================== SemanticAccessGuard (Fail-Closed) ========================

pub struct SemanticAccessGuard;

impl SemanticAccessGuard {
    pub fn resolve_user_id(headers: &HeaderMap) -> Option<i64> {
        for key in ["x-operator-id", "x-user-id"] {
            if let Some(raw) = headers.get(key).and_then(|v| v.to_str().ok()) {
                if let Ok(uid) = raw.trim().parse::<i64>() {
                    if uid > 0 {
                        return Some(uid);
                    }
                }
            }
        }
        None
    }

    pub fn resolve_operator_name(headers: &HeaderMap) -> String {
        for key in ["x-operator-name", "x-username", "x-user-name", "x-user-id"] {
            if let Some(val) = headers
                .get(key)
                .and_then(|v| v.to_str().ok())
                .map(str::trim)
                .filter(|s| !s.is_empty())
            {
                return val.to_string();
            }
        }
        "system".to_string()
    }

    pub fn require_authenticated_user(headers: &HeaderMap) -> Result<i64, GatewayError> {
        Self::resolve_user_id(headers)
            .ok_or_else(|| GatewayError::Unauthorized("未登录或缺少有效用户身份".to_string()))
    }

    /// Fail-closed 管理端权限守卫：校验操作人身份与 `warehouse:semantic:manage` / `SUPER_ADMIN`。
    pub fn assure_manage_access(headers: &HeaderMap) -> Result<String, GatewayError> {
        let _uid = Self::require_authenticated_user(headers)?;
        let mut tokens: HashSet<String> = HashSet::new();
        for key in ["x-acl-roles", "x-user-roles", "x-permissions", "x-user-permissions"] {
            if let Some(raw) = headers.get(key).and_then(|v| v.to_str().ok()) {
                for item in raw.split([',', ';', ' ']) {
                    let t = item.trim();
                    if !t.is_empty() {
                        tokens.insert(t.to_string());
                    }
                }
            }
        }
        let allowed = tokens.contains(SEMANTIC_MANAGE_PERM)
            || tokens.contains(SUPER_ADMIN_ROLE)
            || tokens.contains("ROLE_SUPER_ADMIN")
            || tokens.contains("ROLE_ADMIN");
        if !allowed {
            return Err(GatewayError::Forbidden(format!(
                "缺少语义层管理权限: {}",
                SEMANTIC_MANAGE_PERM
            )));
        }
        Ok(Self::resolve_operator_name(headers))
    }
}

// ======================== Helpers ========================

fn next_snowflake_like_id() -> i64 {
    let ms = Utc::now().timestamp_millis();
    let rnd: u32 = rand::random::<u32>() & 0x3F_FFFF;
    ((ms & 0x1FF_FFFF_FFFF) << 22) | i64::from(rnd)
}

fn fmt_dt(row: &sqlx::mysql::MySqlRow, col: &str) -> Option<String> {
    row.try_get::<Option<NaiveDateTime>, _>(col)
        .ok()
        .flatten()
        .map(|dt| dt.format("%Y-%m-%d %H:%M:%S").to_string())
}

fn parse_json_col(row: &sqlx::mysql::MySqlRow, col: &str) -> Option<Value> {
    row.try_get::<Option<Value>, _>(col)
        .ok()
        .flatten()
        .or_else(|| {
            row.try_get::<Option<String>, _>(col)
                .ok()
                .flatten()
                .and_then(|s| serde_json::from_str(&s).ok())
        })
}

fn json_to_str(val: &Option<Value>) -> Option<String> {
    val.as_ref().and_then(|v| serde_json::to_string(v).ok())
}

fn validate_code(code: &str, label: &str) -> Result<String, GatewayError> {
    let trimmed = code.trim();
    if trimmed.is_empty() || trimmed.len() > 64 {
        return Err(GatewayError::BadRequest(format!("{} 不能为空且长度不超过 64", label)));
    }
    let valid = trimmed
        .chars()
        .enumerate()
        .all(|(i, c)| (i == 0 && (c.is_ascii_alphabetic() || c == '_')) || (i > 0 && (c.is_ascii_alphanumeric() || c == '_' || c == '-')));
    if !valid {
        return Err(GatewayError::BadRequest(format!("{} 格式不合法: {}", label, trimmed)));
    }
    Ok(trimmed.to_string())
}

pub fn validate_approval_transition(current: &str, target: &str) -> Result<String, GatewayError> {
    let cur = current.trim().to_uppercase();
    let tgt = target.trim().to_uppercase();
    let allowed = matches!(
        (cur.as_str(), tgt.as_str()),
        ("DRAFT", "PENDING_APPROVAL" | "PUBLISHED")
            | ("PENDING_APPROVAL", "PUBLISHED" | "REJECTED" | "DRAFT")
            | ("PUBLISHED", "OFFLINE" | "DRAFT")
            | ("REJECTED", "DRAFT" | "PENDING_APPROVAL" | "PUBLISHED")
            | ("OFFLINE", "DRAFT" | "PUBLISHED")
    );
    if !allowed {
        return Err(GatewayError::BadRequest(format!(
            "不支持的审批状态流转: {} -> {}",
            cur, tgt
        )));
    }
    Ok(tgt)
}

fn sanitize_ident(ident: &str, label: &str) -> Result<String, GatewayError> {
    let t = ident.trim();
    if t.is_empty() || !t.chars().all(|c| c.is_ascii_alphanumeric() || c == '_') {
        return Err(GatewayError::BadRequest(format!("非法{}: {}", label, ident)));
    }
    Ok(format!("`{}`", t))
}

fn quote_sql_literal(v: &Value) -> String {
    match v {
        Value::Number(n) => n.to_string(),
        Value::Bool(b) => if *b { "1".to_string() } else { "0".to_string() },
        Value::String(s) => format!("'{}'", s.replace('\\', "\\\\").replace('\'', "''")),
        _ => format!("'{}'", v.to_string().replace('\\', "\\\\").replace('\'', "''")),
    }
}

// ======================== Row Mappers ========================

fn map_model_row(r: &sqlx::mysql::MySqlRow) -> SemModel {
    SemModel {
        id: r.try_get("id").ok(),
        code: r.try_get("code").unwrap_or_default(),
        name: r.try_get("name").unwrap_or_default(),
        description: r.try_get("description").ok().flatten(),
        dataset_id: r.try_get("dataset_id").unwrap_or_default(),
        ontology_object_code: r.try_get("ontology_object_code").ok().flatten(),
        primary_key_col: r.try_get("primary_key_col").unwrap_or_default(),
        default_time_col: r.try_get("default_time_col").ok().flatten(),
        default_filter_sql: r.try_get("default_filter_sql").ok().flatten(),
        approval_status: r.try_get("approval_status").unwrap_or_else(|_| "DRAFT".to_string()),
        version: r.try_get("version").unwrap_or(1),
        approved_by: r.try_get("approved_by").ok().flatten(),
        approved_at: fmt_dt(r, "approved_at"),
        create_by: r.try_get("create_by").ok().flatten(),
        update_by: r.try_get("update_by").ok().flatten(),
        create_time: fmt_dt(r, "create_time"),
        update_time: fmt_dt(r, "update_time"),
    }
}

fn map_dim_row(r: &sqlx::mysql::MySqlRow) -> SemDimension {
    SemDimension {
        id: r.try_get("id").ok(),
        model_id: r.try_get("model_id").unwrap_or_default(),
        code: r.try_get("code").unwrap_or_default(),
        name: r.try_get("name").unwrap_or_default(),
        dim_type: r.try_get("dim_type").unwrap_or_else(|_| "CATEGORICAL".to_string()),
        expr: r.try_get("expr").unwrap_or_default(),
        data_type: r.try_get("data_type").unwrap_or_else(|_| "STRING".to_string()),
        is_common: r.try_get("is_common").unwrap_or(0),
        conformed_key: r.try_get("conformed_key").ok().flatten(),
        ontology_object_code: r.try_get("ontology_object_code").ok().flatten(),
        dict_mapping_json: parse_json_col(r, "dict_mapping_json"),
        rls_policy_key: r.try_get("rls_policy_key").ok().flatten(),
        synonyms_json: parse_json_col(r, "synonyms_json"),
        description: r.try_get("description").ok().flatten(),
        status: r.try_get("status").unwrap_or_else(|_| "ACTIVE".to_string()),
        create_by: r.try_get("create_by").ok().flatten(),
        update_by: r.try_get("update_by").ok().flatten(),
        create_time: fmt_dt(r, "create_time"),
        update_time: fmt_dt(r, "update_time"),
    }
}

fn map_metric_row(r: &sqlx::mysql::MySqlRow) -> SemMetric {
    SemMetric {
        id: r.try_get("id").ok(),
        code: r.try_get("code").unwrap_or_default(),
        name: r.try_get("name").unwrap_or_default(),
        metric_type: r.try_get("metric_type").unwrap_or_else(|_| "ATOMIC".to_string()),
        model_id: r.try_get("model_id").ok().flatten(),
        agg_type: r.try_get("agg_type").ok().flatten(),
        agg_expr: r.try_get("agg_expr").unwrap_or_default(),
        filter_expr: r.try_get("filter_expr").ok().flatten(),
        ref_metric_codes_json: parse_json_col(r, "ref_metric_codes_json"),
        allowed_dim_codes_json: parse_json_col(r, "allowed_dim_codes_json"),
        time_dim_code: r.try_get("time_dim_code").ok().flatten(),
        unit: r.try_get("unit").ok().flatten(),
        precision_scale: r.try_get("precision_scale").unwrap_or(2),
        formula_desc: r.try_get("formula_desc").ok().flatten(),
        drilldown_columns_json: parse_json_col(r, "drilldown_columns_json"),
        synonyms_json: parse_json_col(r, "synonyms_json"),
        approval_status: r.try_get("approval_status").unwrap_or_else(|_| "DRAFT".to_string()),
        version: r.try_get("version").unwrap_or(1),
        approved_by: r.try_get("approved_by").ok().flatten(),
        approved_at: fmt_dt(r, "approved_at"),
        create_by: r.try_get("create_by").ok().flatten(),
        update_by: r.try_get("update_by").ok().flatten(),
        create_time: fmt_dt(r, "create_time"),
        update_time: fmt_dt(r, "update_time"),
    }
}

fn map_relation_row(r: &sqlx::mysql::MySqlRow) -> SemRelation {
    SemRelation {
        id: r.try_get("id").ok(),
        code: r.try_get("code").unwrap_or_default(),
        left_model_id: r.try_get("left_model_id").unwrap_or_default(),
        right_model_id: r.try_get("right_model_id").unwrap_or_default(),
        join_type: r.try_get("join_type").unwrap_or_else(|_| "LEFT".to_string()),
        cardinality: r.try_get("cardinality").ok().flatten(),
        join_keys_json: parse_json_col(r, "join_keys_json"),
        ontology_link_code: r.try_get("ontology_link_code").ok().flatten(),
        source_type: r.try_get("source_type").unwrap_or_else(|_| "MANUAL".to_string()),
        status: r.try_get("status").unwrap_or_else(|_| "DISABLED".to_string()),
        create_by: r.try_get("create_by").ok().flatten(),
        update_by: r.try_get("update_by").ok().flatten(),
        create_time: fmt_dt(r, "create_time"),
        update_time: fmt_dt(r, "update_time"),
    }
}

fn map_qa_row(r: &sqlx::mysql::MySqlRow) -> SemGoldenQa {
    SemGoldenQa {
        id: r.try_get("id").ok(),
        question: r.try_get("question").unwrap_or_default(),
        normalized_question: r.try_get("normalized_question").ok().flatten(),
        route_type: r.try_get("route_type").unwrap_or_else(|_| "SEMANTIC".to_string()),
        expected_mql_json: parse_json_col(r, "expected_mql_json"),
        expected_sql: r.try_get("expected_sql").ok().flatten(),
        target_model_codes_json: parse_json_col(r, "target_model_codes_json"),
        target_dataset_id: r.try_get("target_dataset_id").ok().flatten(),
        tags_json: parse_json_col(r, "tags_json"),
        verified_by: r.try_get("verified_by").ok().flatten(),
        verified_at: fmt_dt(r, "verified_at"),
        hit_count: r.try_get("hit_count").unwrap_or(0),
        is_regression_case: r.try_get("is_regression_case").unwrap_or(1),
        status: r.try_get("status").unwrap_or_else(|_| "ACTIVE".to_string()),
        create_by: r.try_get("create_by").ok().flatten(),
        update_by: r.try_get("update_by").ok().flatten(),
        create_time: fmt_dt(r, "create_time"),
        update_time: fmt_dt(r, "update_time"),
    }
}

// ======================== SemanticService ========================

#[derive(Clone)]
pub struct SemanticService {
    db: MySqlPool,
    dataset: Arc<DatasetService>,
}

impl SemanticService {
    pub fn new(db: MySqlPool, dataset: Arc<DatasetService>) -> Self {
        Self { db, dataset }
    }

    // ---------- Models (7) ----------

    pub async fn list_models(&self, req: ModelQueryReq) -> Result<Vec<SemModel>, GatewayError> {
        let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
            "SELECT id, code, name, description, dataset_id, ontology_object_code, primary_key_col, \
                    default_time_col, default_filter_sql, approval_status, version, approved_by, \
                    approved_at, create_by, update_by, create_time, update_time \
             FROM sem_model WHERE deleted = 0",
        );
        if let Some(status) = req.approval_status.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            qb.push(" AND approval_status = ").push_bind(status.to_uppercase());
        }
        if let Some(like) = sql_like_contains(req.keyword.as_deref()) {
            qb.push(" AND (code LIKE ")
                .push_bind(like.clone())
                .push(" ESCAPE '\\\\' OR name LIKE ")
                .push_bind(like)
                .push(" ESCAPE '\\\\')");
        }
        qb.push(" ORDER BY update_time DESC, id DESC");
        let rows = qb
            .build()
            .fetch_all(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("查询语义模型失败: {}", e)))?;
        Ok(rows.iter().map(map_model_row).collect())
    }

    pub async fn get_model(&self, id: i64) -> Result<SemModel, GatewayError> {
        let row = sqlx::query(
            "SELECT id, code, name, description, dataset_id, ontology_object_code, primary_key_col, \
                    default_time_col, default_filter_sql, approval_status, version, approved_by, \
                    approved_at, create_by, update_by, create_time, update_time \
             FROM sem_model WHERE id = ? AND deleted = 0 LIMIT 1",
        )
        .bind(id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询语义模型详情失败: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound("语义模型不存在".to_string()))?;
        Ok(map_model_row(&row))
    }

    pub async fn init_from_dataset(
        &self,
        req: InitFromDatasetReq,
        operator: &str,
    ) -> Result<InitFromDatasetResp, GatewayError> {
        let table = self.dataset.get_table_entity(req.dataset_id).await?;
        let fields = self.dataset.list_fields(req.dataset_id).await?;
        let pk_col = fields
            .iter()
            .find(|f| f.is_primary == Some(1))
            .or_else(|| fields.first())
            .map(|f| {
                f.origin_name
                    .as_deref()
                    .filter(|s| !s.trim().is_empty())
                    .unwrap_or_else(|| f.name.as_deref().unwrap_or("col"))
                    .to_string()
            })
            .unwrap_or_else(|| "id".to_string());
        let time_col = fields
            .iter()
            .find(|f| {
                f.field_type
                    .as_deref()
                    .map(|t| t.to_uppercase().contains("DATE") || t.to_uppercase().contains("TIME"))
                    .unwrap_or(false)
            })
            .map(|f| {
                f.origin_name
                    .as_deref()
                    .filter(|s| !s.trim().is_empty())
                    .unwrap_or_else(|| f.name.as_deref().unwrap_or("col"))
                    .to_string()
            });

        let model_code = req
            .model_code
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(ToString::to_string)
            .unwrap_or_else(|| format!("sem_ds_{}", req.dataset_id));
        let model_name = req
            .model_name
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(ToString::to_string)
            .unwrap_or(table.name);

        let model = self
            .create_model(
                SemModel {
                    id: None,
                    code: model_code,
                    name: model_name,
                    description: Some(format!("由数据集 {} 自动初始化", req.dataset_id)),
                    dataset_id: req.dataset_id,
                    ontology_object_code: req.ontology_object_code,
                    primary_key_col: pk_col,
                    default_time_col: time_col,
                    default_filter_sql: None,
                    approval_status: "DRAFT".to_string(),
                    version: 1,
                    approved_by: None,
                    approved_at: None,
                    create_by: Some(operator.to_string()),
                    update_by: Some(operator.to_string()),
                    create_time: None,
                    update_time: None,
                },
                operator,
            )
            .await?;

        let model_id = model.id.unwrap_or_default();
        let mut dims = Vec::new();
        for f in fields.iter().take(24) {
            let col = f
                .origin_name
                .as_deref()
                .filter(|s| !s.trim().is_empty())
                .unwrap_or_else(|| f.name.as_deref().unwrap_or("col"));
            let ftype = f.field_type.as_deref().unwrap_or("STRING").to_uppercase();
            let dim_type = if ftype.contains("DATE") || ftype.contains("TIME") {
                "TIME"
            } else if f.is_primary == Some(1) {
                "ENTITY_ID"
            } else {
                "CATEGORICAL"
            };
            if let Ok(dim) = self
                .create_dimension(
                    SemDimension {
                        id: None,
                        model_id,
                        code: col.to_string(),
                        name: f.name.clone().unwrap_or_else(|| col.to_string()),
                        dim_type: dim_type.to_string(),
                        expr: col.to_string(),
                        data_type: if ftype.contains("INT") {
                            "BIGINT".to_string()
                        } else if ftype.contains("DATE") || ftype.contains("TIME") {
                            "DATETIME".to_string()
                        } else {
                            "STRING".to_string()
                        },
                        is_common: 0,
                        conformed_key: None,
                        ontology_object_code: None,
                        dict_mapping_json: None,
                        rls_policy_key: None,
                        synonyms_json: None,
                        description: None,
                        status: "ACTIVE".to_string(),
                        create_by: Some(operator.to_string()),
                        update_by: Some(operator.to_string()),
                        create_time: None,
                        update_time: None,
                    },
                    operator,
                )
                .await
            {
                dims.push(dim);
            }
        }
        Ok(InitFromDatasetResp {
            model,
            dimensions: dims,
        })
    }

    pub async fn create_model(&self, model: SemModel, operator: &str) -> Result<SemModel, GatewayError> {
        let code = validate_code(&model.code, "模型编码")?;
        if model.name.trim().is_empty() {
            return Err(GatewayError::BadRequest("模型名称不能为空".to_string()));
        }
        let exists: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM sem_model WHERE code = ? AND deleted = 0")
            .bind(&code)
            .fetch_one(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("校验模型编码失败: {}", e)))?;
        if exists > 0 {
            return Err(GatewayError::Conflict(format!("模型编码已存在: {}", code)));
        }
        let id = next_snowflake_like_id();
        sqlx::query(
            "INSERT INTO sem_model (id, code, name, description, dataset_id, ontology_object_code, \
             primary_key_col, default_time_col, default_filter_sql, approval_status, version, \
             create_by, update_by, create_time, update_time, deleted) \
             VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'DRAFT', 1, ?, ?, NOW(), NOW(), 0)",
        )
        .bind(id)
        .bind(&code)
        .bind(model.name.trim())
        .bind(model.description.as_deref())
        .bind(model.dataset_id)
        .bind(model.ontology_object_code.as_deref())
        .bind(model.primary_key_col.trim())
        .bind(model.default_time_col.as_deref())
        .bind(model.default_filter_sql.as_deref())
        .bind(operator)
        .bind(operator)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("创建语义模型失败: {}", e)))?;
        self.get_model(id).await
    }

    pub async fn update_model(&self, model: SemModel, operator: &str) -> Result<SemModel, GatewayError> {
        let id = model.id.ok_or_else(|| GatewayError::BadRequest("id 不能为空".to_string()))?;
        let _ = self.get_model(id).await?;
        let code = validate_code(&model.code, "模型编码")?;
        sqlx::query(
            "UPDATE sem_model SET code = ?, name = ?, description = ?, dataset_id = ?, \
             ontology_object_code = ?, primary_key_col = ?, default_time_col = ?, \
             default_filter_sql = ?, update_by = ?, update_time = NOW() \
             WHERE id = ? AND deleted = 0",
        )
        .bind(&code)
        .bind(model.name.trim())
        .bind(model.description.as_deref())
        .bind(model.dataset_id)
        .bind(model.ontology_object_code.as_deref())
        .bind(model.primary_key_col.trim())
        .bind(model.default_time_col.as_deref())
        .bind(model.default_filter_sql.as_deref())
        .bind(operator)
        .bind(id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("更新语义模型失败: {}", e)))?;
        self.get_model(id).await
    }

    pub async fn approve_model(&self, req: ApprovalReq, operator: &str) -> Result<SemModel, GatewayError> {
        let cur = self.get_model(req.id).await?;
        let next = validate_approval_transition(&cur.approval_status, &req.target_status)?;
        let next_ver = if next == "PUBLISHED" { cur.version + 1 } else { cur.version };
        sqlx::query(
            "UPDATE sem_model SET approval_status = ?, version = ?, approved_by = ?, \
             approved_at = NOW(), update_by = ?, update_time = NOW() \
             WHERE id = ? AND deleted = 0",
        )
        .bind(&next)
        .bind(next_ver)
        .bind(operator)
        .bind(operator)
        .bind(req.id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("审批语义模型失败: {}", e)))?;
        self.get_model(req.id).await
    }

    pub async fn delete_model(&self, id: i64, operator: &str) -> Result<(), GatewayError> {
        let res = sqlx::query(
            "UPDATE sem_model SET deleted = 1, update_by = ?, update_time = NOW() WHERE id = ? AND deleted = 0",
        )
        .bind(operator)
        .bind(id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("删除语义模型失败: {}", e)))?;
        if res.rows_affected() == 0 {
            return Err(GatewayError::NotFound("语义模型不存在".to_string()));
        }
        Ok(())
    }

    // ---------- Dimensions (4) ----------

    pub async fn list_dimensions(&self, req: DimensionQueryReq) -> Result<Vec<SemDimension>, GatewayError> {
        let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
            "SELECT id, model_id, code, name, dim_type, expr, data_type, is_common, conformed_key, \
                    ontology_object_code, dict_mapping_json, rls_policy_key, synonyms_json, \
                    description, status, create_by, update_by, create_time, update_time \
             FROM sem_dimension WHERE deleted = 0",
        );
        if let Some(mid) = req.model_id {
            qb.push(" AND model_id = ").push_bind(mid);
        }
        if let Some(st) = req.status.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            qb.push(" AND status = ").push_bind(st.to_uppercase());
        }
        if let Some(like) = sql_like_contains(req.keyword.as_deref()) {
            qb.push(" AND (code LIKE ")
                .push_bind(like.clone())
                .push(" ESCAPE '\\\\' OR name LIKE ")
                .push_bind(like)
                .push(" ESCAPE '\\\\')");
        }
        qb.push(" ORDER BY id ASC");
        let rows = qb
            .build()
            .fetch_all(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("查询语义维度失败: {}", e)))?;
        Ok(rows.iter().map(map_dim_row).collect())
    }

    pub async fn get_dimension(&self, id: i64) -> Result<SemDimension, GatewayError> {
        let row = sqlx::query(
            "SELECT id, model_id, code, name, dim_type, expr, data_type, is_common, conformed_key, \
                    ontology_object_code, dict_mapping_json, rls_policy_key, synonyms_json, \
                    description, status, create_by, update_by, create_time, update_time \
             FROM sem_dimension WHERE id = ? AND deleted = 0 LIMIT 1",
        )
        .bind(id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询维度详情失败: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound("语义维度不存在".to_string()))?;
        Ok(map_dim_row(&row))
    }

    pub async fn create_dimension(&self, dim: SemDimension, operator: &str) -> Result<SemDimension, GatewayError> {
        let code = validate_code(&dim.code, "维度编码")?;
        if dim.expr.trim().is_empty() {
            return Err(GatewayError::BadRequest("维度表达式不能为空".to_string()));
        }
        let id = next_snowflake_like_id();
        sqlx::query(
            "INSERT INTO sem_dimension (id, model_id, code, name, dim_type, expr, data_type, is_common, \
             conformed_key, ontology_object_code, dict_mapping_json, rls_policy_key, synonyms_json, \
             description, status, create_by, update_by, create_time, update_time, deleted) \
             VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NOW(), NOW(), 0)",
        )
        .bind(id)
        .bind(dim.model_id)
        .bind(&code)
        .bind(dim.name.trim())
        .bind(dim.dim_type.trim().to_uppercase())
        .bind(dim.expr.trim())
        .bind(dim.data_type.trim().to_uppercase())
        .bind(dim.is_common)
        .bind(dim.conformed_key.as_deref())
        .bind(dim.ontology_object_code.as_deref())
        .bind(json_to_str(&dim.dict_mapping_json))
        .bind(dim.rls_policy_key.as_deref())
        .bind(json_to_str(&dim.synonyms_json))
        .bind(dim.description.as_deref())
        .bind(dim.status.trim().to_uppercase())
        .bind(operator)
        .bind(operator)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("创建语义维度失败: {}", e)))?;
        self.get_dimension(id).await
    }

    pub async fn update_dimension(&self, dim: SemDimension, operator: &str) -> Result<SemDimension, GatewayError> {
        let id = dim.id.ok_or_else(|| GatewayError::BadRequest("id 不能为空".to_string()))?;
        let _ = self.get_dimension(id).await?;
        let code = validate_code(&dim.code, "维度编码")?;
        sqlx::query(
            "UPDATE sem_dimension SET model_id = ?, code = ?, name = ?, dim_type = ?, expr = ?, \
             data_type = ?, is_common = ?, conformed_key = ?, ontology_object_code = ?, \
             dict_mapping_json = ?, rls_policy_key = ?, synonyms_json = ?, description = ?, \
             status = ?, update_by = ?, update_time = NOW() WHERE id = ? AND deleted = 0",
        )
        .bind(dim.model_id)
        .bind(&code)
        .bind(dim.name.trim())
        .bind(dim.dim_type.trim().to_uppercase())
        .bind(dim.expr.trim())
        .bind(dim.data_type.trim().to_uppercase())
        .bind(dim.is_common)
        .bind(dim.conformed_key.as_deref())
        .bind(dim.ontology_object_code.as_deref())
        .bind(json_to_str(&dim.dict_mapping_json))
        .bind(dim.rls_policy_key.as_deref())
        .bind(json_to_str(&dim.synonyms_json))
        .bind(dim.description.as_deref())
        .bind(dim.status.trim().to_uppercase())
        .bind(operator)
        .bind(id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("更新语义维度失败: {}", e)))?;
        self.get_dimension(id).await
    }

    pub async fn delete_dimension(&self, id: i64, operator: &str) -> Result<(), GatewayError> {
        let res = sqlx::query(
            "UPDATE sem_dimension SET deleted = 1, update_by = ?, update_time = NOW() WHERE id = ? AND deleted = 0",
        )
        .bind(operator)
        .bind(id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("删除语义维度失败: {}", e)))?;
        if res.rows_affected() == 0 {
            return Err(GatewayError::NotFound("语义维度不存在".to_string()));
        }
        Ok(())
    }

    // ---------- Metrics (6) ----------

    pub async fn list_metrics(&self, req: MetricQueryReq) -> Result<Vec<SemMetric>, GatewayError> {
        let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
            "SELECT id, code, name, metric_type, model_id, agg_type, agg_expr, filter_expr, \
                    ref_metric_codes_json, allowed_dim_codes_json, time_dim_code, unit, \
                    precision_scale, formula_desc, drilldown_columns_json, synonyms_json, \
                    approval_status, version, approved_by, approved_at, create_by, update_by, \
                    create_time, update_time \
             FROM sem_metric WHERE deleted = 0",
        );
        if let Some(mid) = req.model_id {
            qb.push(" AND model_id = ").push_bind(mid);
        }
        if let Some(st) = req.approval_status.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            qb.push(" AND approval_status = ").push_bind(st.to_uppercase());
        }
        if let Some(like) = sql_like_contains(req.keyword.as_deref()) {
            qb.push(" AND (code LIKE ")
                .push_bind(like.clone())
                .push(" ESCAPE '\\\\' OR name LIKE ")
                .push_bind(like)
                .push(" ESCAPE '\\\\')");
        }
        qb.push(" ORDER BY update_time DESC, id DESC");
        let rows = qb
            .build()
            .fetch_all(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("查询语义指标失败: {}", e)))?;
        Ok(rows.iter().map(map_metric_row).collect())
    }

    pub async fn get_metric(&self, id: i64) -> Result<SemMetric, GatewayError> {
        let row = sqlx::query(
            "SELECT id, code, name, metric_type, model_id, agg_type, agg_expr, filter_expr, \
                    ref_metric_codes_json, allowed_dim_codes_json, time_dim_code, unit, \
                    precision_scale, formula_desc, drilldown_columns_json, synonyms_json, \
                    approval_status, version, approved_by, approved_at, create_by, update_by, \
                    create_time, update_time \
             FROM sem_metric WHERE id = ? AND deleted = 0 LIMIT 1",
        )
        .bind(id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询语义指标详情失败: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound("语义指标不存在".to_string()))?;
        Ok(map_metric_row(&row))
    }

    pub async fn create_metric(&self, metric: SemMetric, operator: &str) -> Result<SemMetric, GatewayError> {
        let code = validate_code(&metric.code, "指标编码")?;
        if metric.agg_expr.trim().is_empty() {
            return Err(GatewayError::BadRequest("指标聚合表达式不能为空".to_string()));
        }
        let mtype = metric.metric_type.trim().to_uppercase();
        if mtype != "RATIO" && metric.model_id.is_none() {
            return Err(GatewayError::BadRequest("ATOMIC/DERIVED 指标必须绑定 modelId".to_string()));
        }
        let exists: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM sem_metric WHERE code = ? AND deleted = 0")
            .bind(&code)
            .fetch_one(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("校验指标编码失败: {}", e)))?;
        if exists > 0 {
            return Err(GatewayError::Conflict(format!("指标编码已存在: {}", code)));
        }
        let id = next_snowflake_like_id();
        sqlx::query(
            "INSERT INTO sem_metric (id, code, name, metric_type, model_id, agg_type, agg_expr, \
             filter_expr, ref_metric_codes_json, allowed_dim_codes_json, time_dim_code, unit, \
             precision_scale, formula_desc, drilldown_columns_json, synonyms_json, \
             approval_status, version, create_by, update_by, create_time, update_time, deleted) \
             VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'DRAFT', 1, ?, ?, NOW(), NOW(), 0)",
        )
        .bind(id)
        .bind(&code)
        .bind(metric.name.trim())
        .bind(&mtype)
        .bind(metric.model_id)
        .bind(metric.agg_type.as_deref())
        .bind(metric.agg_expr.trim())
        .bind(metric.filter_expr.as_deref())
        .bind(json_to_str(&metric.ref_metric_codes_json))
        .bind(json_to_str(&metric.allowed_dim_codes_json))
        .bind(metric.time_dim_code.as_deref())
        .bind(metric.unit.as_deref())
        .bind(metric.precision_scale)
        .bind(metric.formula_desc.as_deref())
        .bind(json_to_str(&metric.drilldown_columns_json))
        .bind(json_to_str(&metric.synonyms_json))
        .bind(operator)
        .bind(operator)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("创建语义指标失败: {}", e)))?;
        self.get_metric(id).await
    }

    pub async fn update_metric(&self, metric: SemMetric, operator: &str) -> Result<SemMetric, GatewayError> {
        let id = metric.id.ok_or_else(|| GatewayError::BadRequest("id 不能为空".to_string()))?;
        let _ = self.get_metric(id).await?;
        let code = validate_code(&metric.code, "指标编码")?;
        sqlx::query(
            "UPDATE sem_metric SET code = ?, name = ?, metric_type = ?, model_id = ?, agg_type = ?, \
             agg_expr = ?, filter_expr = ?, ref_metric_codes_json = ?, allowed_dim_codes_json = ?, \
             time_dim_code = ?, unit = ?, precision_scale = ?, formula_desc = ?, \
             drilldown_columns_json = ?, synonyms_json = ?, update_by = ?, update_time = NOW() \
             WHERE id = ? AND deleted = 0",
        )
        .bind(&code)
        .bind(metric.name.trim())
        .bind(metric.metric_type.trim().to_uppercase())
        .bind(metric.model_id)
        .bind(metric.agg_type.as_deref())
        .bind(metric.agg_expr.trim())
        .bind(metric.filter_expr.as_deref())
        .bind(json_to_str(&metric.ref_metric_codes_json))
        .bind(json_to_str(&metric.allowed_dim_codes_json))
        .bind(metric.time_dim_code.as_deref())
        .bind(metric.unit.as_deref())
        .bind(metric.precision_scale)
        .bind(metric.formula_desc.as_deref())
        .bind(json_to_str(&metric.drilldown_columns_json))
        .bind(json_to_str(&metric.synonyms_json))
        .bind(operator)
        .bind(id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("更新语义指标失败: {}", e)))?;
        self.get_metric(id).await
    }

    pub async fn approve_metric(&self, req: ApprovalReq, operator: &str) -> Result<SemMetric, GatewayError> {
        let cur = self.get_metric(req.id).await?;
        let next = validate_approval_transition(&cur.approval_status, &req.target_status)?;
        let next_ver = if next == "PUBLISHED" { cur.version + 1 } else { cur.version };
        sqlx::query(
            "UPDATE sem_metric SET approval_status = ?, version = ?, approved_by = ?, \
             approved_at = NOW(), update_by = ?, update_time = NOW() \
             WHERE id = ? AND deleted = 0",
        )
        .bind(&next)
        .bind(next_ver)
        .bind(operator)
        .bind(operator)
        .bind(req.id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("审批语义指标失败: {}", e)))?;
        self.get_metric(req.id).await
    }

    pub async fn delete_metric(&self, id: i64, operator: &str) -> Result<(), GatewayError> {
        let res = sqlx::query(
            "UPDATE sem_metric SET deleted = 1, update_by = ?, update_time = NOW() WHERE id = ? AND deleted = 0",
        )
        .bind(operator)
        .bind(id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("删除语义指标失败: {}", e)))?;
        if res.rows_affected() == 0 {
            return Err(GatewayError::NotFound("语义指标不存在".to_string()));
        }
        Ok(())
    }

    // ---------- Relations (6) ----------

    pub async fn list_relations(&self, req: RelationQueryReq) -> Result<Vec<SemRelation>, GatewayError> {
        let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
            "SELECT id, code, left_model_id, right_model_id, join_type, cardinality, join_keys_json, \
                    ontology_link_code, source_type, status, create_by, update_by, create_time, update_time \
             FROM sem_relation WHERE deleted = 0",
        );
        if let Some(mid) = req.model_id {
            qb.push(" AND (left_model_id = ")
                .push_bind(mid)
                .push(" OR right_model_id = ")
                .push_bind(mid)
                .push(")");
        }
        if let Some(st) = req.status.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            qb.push(" AND status = ").push_bind(st.to_uppercase());
        }
        qb.push(" ORDER BY update_time DESC, id DESC");
        let rows = qb
            .build()
            .fetch_all(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("查询语义关联关系失败: {}", e)))?;
        Ok(rows.iter().map(map_relation_row).collect())
    }

    pub async fn get_relation(&self, id: i64) -> Result<SemRelation, GatewayError> {
        let row = sqlx::query(
            "SELECT id, code, left_model_id, right_model_id, join_type, cardinality, join_keys_json, \
                    ontology_link_code, source_type, status, create_by, update_by, create_time, update_time \
             FROM sem_relation WHERE id = ? AND deleted = 0 LIMIT 1",
        )
        .bind(id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询关联关系详情失败: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound("语义关联关系不存在".to_string()))?;
        Ok(map_relation_row(&row))
    }

    pub async fn create_relation(&self, rel: SemRelation, operator: &str) -> Result<SemRelation, GatewayError> {
        let code = validate_code(&rel.code, "关系编码")?;
        if rel.left_model_id == rel.right_model_id {
            return Err(GatewayError::BadRequest("左右模型不能相同".to_string()));
        }
        let id = next_snowflake_like_id();
        sqlx::query(
            "INSERT INTO sem_relation (id, code, left_model_id, right_model_id, join_type, cardinality, \
             join_keys_json, ontology_link_code, source_type, status, create_by, update_by, \
             create_time, update_time, deleted) \
             VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'DISABLED', ?, ?, NOW(), NOW(), 0)",
        )
        .bind(id)
        .bind(&code)
        .bind(rel.left_model_id)
        .bind(rel.right_model_id)
        .bind(rel.join_type.trim().to_uppercase())
        .bind(rel.cardinality.as_deref())
        .bind(json_to_str(&rel.join_keys_json))
        .bind(rel.ontology_link_code.as_deref())
        .bind(rel.source_type.trim().to_uppercase())
        .bind(operator)
        .bind(operator)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("创建语义关联关系失败: {}", e)))?;
        self.get_relation(id).await
    }

    pub async fn update_relation(&self, rel: SemRelation, operator: &str) -> Result<SemRelation, GatewayError> {
        let id = rel.id.ok_or_else(|| GatewayError::BadRequest("id 不能为空".to_string()))?;
        let _ = self.get_relation(id).await?;
        let code = validate_code(&rel.code, "关系编码")?;
        sqlx::query(
            "UPDATE sem_relation SET code = ?, left_model_id = ?, right_model_id = ?, join_type = ?, \
             cardinality = ?, join_keys_json = ?, ontology_link_code = ?, update_by = ?, update_time = NOW() \
             WHERE id = ? AND deleted = 0",
        )
        .bind(&code)
        .bind(rel.left_model_id)
        .bind(rel.right_model_id)
        .bind(rel.join_type.trim().to_uppercase())
        .bind(rel.cardinality.as_deref())
        .bind(json_to_str(&rel.join_keys_json))
        .bind(rel.ontology_link_code.as_deref())
        .bind(operator)
        .bind(id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("更新语义关联关系失败: {}", e)))?;
        self.get_relation(id).await
    }

    pub async fn update_relation_status(&self, req: RelationStatusReq, operator: &str) -> Result<SemRelation, GatewayError> {
        let status = req.status.trim().to_uppercase();
        if status != "ACTIVE" && status != "DISABLED" {
            return Err(GatewayError::BadRequest("status 仅支持 ACTIVE/DISABLED".to_string()));
        }
        let cur = self.get_relation(req.id).await?;
        if status == "ACTIVE" {
            let has_card = cur.cardinality.as_deref().is_some_and(|c| !c.trim().is_empty());
            let has_keys = cur
                .join_keys_json
                .as_ref()
                .and_then(|v| v.as_array())
                .is_some_and(|a| !a.is_empty());
            if !has_card || !has_keys {
                return Err(GatewayError::BadRequest(
                    "启用关联关系前必须配置 cardinality 与 joinKeysJson".to_string(),
                ));
            }
        }
        sqlx::query(
            "UPDATE sem_relation SET status = ?, update_by = ?, update_time = NOW() WHERE id = ? AND deleted = 0",
        )
        .bind(&status)
        .bind(operator)
        .bind(req.id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("切换关联关系状态失败: {}", e)))?;
        self.get_relation(req.id).await
    }

    pub async fn import_relations_from_ontology(&self, operator: &str) -> Result<OntologyRelationImportResult, GatewayError> {
        let models = self.list_models(ModelQueryReq::default()).await?;
        let mut by_obj: HashMap<String, i64> = HashMap::new();
        for m in models {
            if let (Some(obj), Some(id)) = (m.ontology_object_code, m.id) {
                if !obj.trim().is_empty() {
                    by_obj.insert(obj.trim().to_string(), id);
                }
            }
        }
        if by_obj.is_empty() {
            return Ok(OntologyRelationImportResult {
                imported: 0,
                skipped: 0,
                codes: Vec::new(),
            });
        }
        // 只读查询同库 ont_relation（若无此表则安全降级为空）
        let rows = match sqlx::query(
            "SELECT code, source_class_code, target_class_code FROM ont_relation WHERE deleted = 0",
        )
        .fetch_all(&self.db)
        .await
        {
            Ok(r) => r,
            Err(_) => {
                return Ok(OntologyRelationImportResult {
                    imported: 0,
                    skipped: 0,
                    codes: Vec::new(),
                })
            }
        };

        let mut imported = 0usize;
        let mut skipped = 0usize;
        let mut codes = Vec::new();
        for r in rows {
            let link_code: String = r.try_get("code").unwrap_or_default();
            let src: String = r.try_get("source_class_code").unwrap_or_default();
            let dst: String = r.try_get("target_class_code").unwrap_or_default();
            let (Some(&left_id), Some(&right_id)) = (by_obj.get(&src), by_obj.get(&dst)) else {
                skipped += 1;
                continue;
            };
            if left_id == right_id {
                skipped += 1;
                continue;
            }
            let rel_code = format!("ont_{}", link_code);
            let exists: i64 = sqlx::query_scalar(
                "SELECT COUNT(*) FROM sem_relation WHERE code = ? AND deleted = 0",
            )
            .bind(&rel_code)
            .fetch_one(&self.db)
            .await
            .unwrap_or(1);
            if exists > 0 {
                skipped += 1;
                continue;
            }
            let _ = self
                .create_relation(
                    SemRelation {
                        id: None,
                        code: rel_code.clone(),
                        left_model_id: left_id,
                        right_model_id: right_id,
                        join_type: "LEFT".to_string(),
                        cardinality: None,
                        join_keys_json: None,
                        ontology_link_code: Some(link_code),
                        source_type: "ONTOLOGY_SYNC".to_string(),
                        status: "DISABLED".to_string(),
                        create_by: None,
                        update_by: None,
                        create_time: None,
                        update_time: None,
                    },
                    operator,
                )
                .await;
            imported += 1;
            codes.push(rel_code);
        }
        Ok(OntologyRelationImportResult {
            imported,
            skipped,
            codes,
        })
    }

    pub async fn delete_relation(&self, id: i64, operator: &str) -> Result<(), GatewayError> {
        let res = sqlx::query(
            "UPDATE sem_relation SET deleted = 1, update_by = ?, update_time = NOW() WHERE id = ? AND deleted = 0",
        )
        .bind(operator)
        .bind(id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("删除语义关联关系失败: {}", e)))?;
        if res.rows_affected() == 0 {
            return Err(GatewayError::NotFound("语义关联关系不存在".to_string()));
        }
        Ok(())
    }

    // ---------- Golden QA (4) ----------

    pub async fn list_golden_qas(&self, req: GoldenQaQueryReq) -> Result<Vec<SemGoldenQa>, GatewayError> {
        let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
            "SELECT id, question, normalized_question, route_type, expected_mql_json, expected_sql, \
                    target_model_codes_json, target_dataset_id, tags_json, verified_by, verified_at, \
                    hit_count, is_regression_case, status, create_by, update_by, create_time, update_time \
             FROM sem_golden_qa WHERE deleted = 0",
        );
        if let Some(rt) = req.route_type.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            qb.push(" AND route_type = ").push_bind(rt.to_uppercase());
        }
        if let Some(st) = req.status.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            qb.push(" AND status = ").push_bind(st.to_uppercase());
        }
        if let Some(like) = sql_like_contains(req.keyword.as_deref()) {
            qb.push(" AND (question LIKE ")
                .push_bind(like.clone())
                .push(" ESCAPE '\\\\' OR normalized_question LIKE ")
                .push_bind(like)
                .push(" ESCAPE '\\\\')");
        }
        qb.push(" ORDER BY update_time DESC, id DESC");
        let rows = qb
            .build()
            .fetch_all(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("查询标准问答对失败: {}", e)))?;
        Ok(rows.iter().map(map_qa_row).collect())
    }

    pub async fn get_golden_qa(&self, id: i64) -> Result<SemGoldenQa, GatewayError> {
        let row = sqlx::query(
            "SELECT id, question, normalized_question, route_type, expected_mql_json, expected_sql, \
                    target_model_codes_json, target_dataset_id, tags_json, verified_by, verified_at, \
                    hit_count, is_regression_case, status, create_by, update_by, create_time, update_time \
             FROM sem_golden_qa WHERE id = ? AND deleted = 0 LIMIT 1",
        )
        .bind(id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询标准问答对详情失败: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound("标准问答对不存在".to_string()))?;
        Ok(map_qa_row(&row))
    }

    pub async fn create_golden_qa(&self, qa: SemGoldenQa, operator: &str) -> Result<SemGoldenQa, GatewayError> {
        if qa.question.trim().is_empty() {
            return Err(GatewayError::BadRequest("标准问题不能为空".to_string()));
        }
        let id = next_snowflake_like_id();
        sqlx::query(
            "INSERT INTO sem_golden_qa (id, question, normalized_question, route_type, expected_mql_json, \
             expected_sql, target_model_codes_json, target_dataset_id, tags_json, verified_by, verified_at, \
             hit_count, is_regression_case, status, create_by, update_by, create_time, update_time, deleted) \
             VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NOW(), 0, ?, ?, ?, ?, NOW(), NOW(), 0)",
        )
        .bind(id)
        .bind(qa.question.trim())
        .bind(qa.normalized_question.as_deref())
        .bind(qa.route_type.trim().to_uppercase())
        .bind(json_to_str(&qa.expected_mql_json))
        .bind(qa.expected_sql.as_deref())
        .bind(json_to_str(&qa.target_model_codes_json))
        .bind(qa.target_dataset_id)
        .bind(json_to_str(&qa.tags_json))
        .bind(operator)
        .bind(qa.is_regression_case)
        .bind(qa.status.trim().to_uppercase())
        .bind(operator)
        .bind(operator)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("创建标准问答对失败: {}", e)))?;
        self.get_golden_qa(id).await
    }

    pub async fn update_golden_qa(&self, qa: SemGoldenQa, operator: &str) -> Result<SemGoldenQa, GatewayError> {
        let id = qa.id.ok_or_else(|| GatewayError::BadRequest("id 不能为空".to_string()))?;
        let _ = self.get_golden_qa(id).await?;
        sqlx::query(
            "UPDATE sem_golden_qa SET question = ?, normalized_question = ?, route_type = ?, \
             expected_mql_json = ?, expected_sql = ?, target_model_codes_json = ?, target_dataset_id = ?, \
             tags_json = ?, is_regression_case = ?, status = ?, update_by = ?, update_time = NOW() \
             WHERE id = ? AND deleted = 0",
        )
        .bind(qa.question.trim())
        .bind(qa.normalized_question.as_deref())
        .bind(qa.route_type.trim().to_uppercase())
        .bind(json_to_str(&qa.expected_mql_json))
        .bind(qa.expected_sql.as_deref())
        .bind(json_to_str(&qa.target_model_codes_json))
        .bind(qa.target_dataset_id)
        .bind(json_to_str(&qa.tags_json))
        .bind(qa.is_regression_case)
        .bind(qa.status.trim().to_uppercase())
        .bind(operator)
        .bind(id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("更新标准问答对失败: {}", e)))?;
        self.get_golden_qa(id).await
    }

    pub async fn delete_golden_qa(&self, id: i64, operator: &str) -> Result<(), GatewayError> {
        let res = sqlx::query(
            "UPDATE sem_golden_qa SET deleted = 1, update_by = ?, update_time = NOW() WHERE id = ? AND deleted = 0",
        )
        .bind(operator)
        .bind(id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("删除标准问答对失败: {}", e)))?;
        if res.rows_affected() == 0 {
            return Err(GatewayError::NotFound("标准问答对不存在".to_string()));
        }
        Ok(())
    }

    // ---------- Semantic Query Engine (MQL / Ask / Drilldown / SyncReplay) ----------

    pub async fn execute_mql(
        &self,
        mql: MqlQuery,
        _user_id: i64,
        _trace_id: Option<String>,
    ) -> Result<QueryResponse, GatewayError> {
        if mql.metrics.is_empty() {
            return Err(GatewayError::BadRequest("MQL 至少需要指定一个指标".to_string()));
        }
        let metrics = self
            .list_metrics(MetricQueryReq {
                model_id: None,
                keyword: None,
                approval_status: Some("PUBLISHED".to_string()),
            })
            .await?;
        let metric_map: HashMap<String, SemMetric> =
            metrics.into_iter().map(|m| (m.code.clone(), m)).collect();

        let first_metric = metric_map
            .get(&mql.metrics[0].code)
            .ok_or_else(|| GatewayError::BadRequest(format!("指标未发布或不存在: {}", mql.metrics[0].code)))?;
        let model_id = first_metric
            .model_id
            .ok_or_else(|| GatewayError::BadRequest("跨模型复合指标需指定基础模型".to_string()))?;
        let model = self.get_model(model_id).await?;
        let dims = self
            .list_dimensions(DimensionQueryReq {
                model_id: Some(model_id),
                keyword: None,
                status: Some("ACTIVE".to_string()),
            })
            .await?;
        let dim_map: HashMap<String, SemDimension> =
            dims.into_iter().map(|d| (d.code.clone(), d)).collect();

        let (_, _, from_expr) = self.dataset.resolve_dataset_source(model.dataset_id).await?;
        let sql = compile_mql_sql(&mql, &model, &metric_map, &dim_map, &from_expr)?;
        BiSqlValidator::validate(&sql)?;

        let result = self.dataset.execute_dataset_sql(model.dataset_id, Some(&sql), 5000).await?;
        Ok(QueryResponse {
            dataset_id: model.dataset_id,
            columns: result.columns,
            total: result.rows.len() as i64,
            data: result.rows,
            sql: Some(sql),
            explain_plan: None,
            summary_text: Some(format!("语义层 MQL 确定性执行成功（模型: {}）", model.name)),
        })
    }

    pub async fn ask_semantic(
        &self,
        question: Option<String>,
        user_id: i64,
        trace_id: Option<String>,
    ) -> Result<Value, GatewayError> {
        let q = question.unwrap_or_default();
        let trimmed = q.trim();
        if trimmed.is_empty() {
            return Ok(json!({ "querySource": "DATASET", "total": 0, "columns": [], "data": [] }));
        }
        // 1. 优先命中已校验的标准问答对（Golden QA）
        let qas = self
            .list_golden_qas(GoldenQaQueryReq {
                route_type: Some("SEMANTIC".to_string()),
                status: Some("ACTIVE".to_string()),
                keyword: None,
            })
            .await?;
        for qa in qas {
            if qa.question.trim() == trimmed
                || qa.normalized_question.as_deref().map(str::trim) == Some(trimmed)
            {
                if let Some(mql_val) = qa.expected_mql_json {
                    if let Ok(mql) = serde_json::from_value::<MqlQuery>(mql_val) {
                        if let Some(qa_id) = qa.id {
                            let _ = sqlx::query("UPDATE sem_golden_qa SET hit_count = hit_count + 1 WHERE id = ?")
                                .bind(qa_id)
                                .execute(&self.db)
                                .await;
                        }
                        let resp = self.execute_mql(mql, user_id, trace_id).await?;
                        let mut val = serde_json::to_value(resp).unwrap_or_else(|_| json!({}));
                        if let Some(obj) = val.as_object_mut() {
                            obj.insert("querySource".to_string(), json!("SEMANTIC"));
                        }
                        return Ok(val);
                    }
                }
            }
        }
        // 2. 未命中则优雅降级到 DATASET 路径
        Ok(json!({
            "querySource": "DATASET",
            "datasetId": 0,
            "columns": [],
            "data": [],
            "total": 0,
            "summaryText": "未匹配到确定性语义指标，已回退至 DATASET 问数路径"
        }))
    }

    pub async fn drilldown(&self, req: DrilldownRequest) -> Result<QueryResponse, GatewayError> {
        let metric_code = req
            .metric_code
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .ok_or_else(|| GatewayError::BadRequest("metricCode 不能为空".to_string()))?;
        let metrics = self
            .list_metrics(MetricQueryReq {
                model_id: None,
                keyword: None,
                approval_status: Some("PUBLISHED".to_string()),
            })
            .await?;
        let metric = metrics
            .into_iter()
            .find(|m| m.code == metric_code)
            .ok_or_else(|| GatewayError::NotFound(format!("未找到已发布指标: {}", metric_code)))?;
        let model_id = metric
            .model_id
            .ok_or_else(|| GatewayError::BadRequest("该指标未绑定底层模型，不支持下钻".to_string()))?;
        let model = self.get_model(model_id).await?;
        let dims = self
            .list_dimensions(DimensionQueryReq {
                model_id: Some(model_id),
                keyword: None,
                status: Some("ACTIVE".to_string()),
            })
            .await?;
        let dim_map: HashMap<String, SemDimension> =
            dims.into_iter().map(|d| (d.code.clone(), d)).collect();

        let (_, _, from_expr) = self.dataset.resolve_dataset_source(model.dataset_id).await?;
        let cols_sql = match metric.drilldown_columns_json.as_ref().and_then(|v| v.as_array()) {
            Some(arr) if !arr.is_empty() => {
                let mut cols = Vec::new();
                for c in arr {
                    if let Some(s) = c.as_str() {
                        cols.push(sanitize_ident(s, "下钻列名")?);
                    }
                }
                if cols.is_empty() { "*".to_string() } else { cols.join(", ") }
            }
            _ => "*".to_string(),
        };
        let mut where_parts = Vec::new();
        if let Some(df) = model.default_filter_sql.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            where_parts.push(format!("({})", df));
        }
        if let Some(mf) = metric.filter_expr.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            where_parts.push(format!("({})", mf));
        }
        for f in &req.filters {
            if let Some(dim) = dim_map.get(&f.dim_code) {
                where_parts.push(build_filter_clause(&dim.expr, &f.op, f.value.as_ref())?);
            }
        }
        if let Some(tr) = &req.time_range {
            if let Some(col) = tr
                .dim_code
                .as_deref()
                .and_then(|c| dim_map.get(c).map(|d| d.expr.as_str()))
                .or(model.default_time_col.as_deref())
            {
                if let Some(start) = tr.start.as_deref().filter(|s| !s.trim().is_empty()) {
                    where_parts.push(format!("{} >= {}", col, quote_sql_literal(&json!(start))));
                }
                if let Some(end) = tr.end.as_deref().filter(|s| !s.trim().is_empty()) {
                    where_parts.push(format!("{} <= {}", col, quote_sql_literal(&json!(end))));
                }
            }
        }
        let limit = req.limit.unwrap_or(100).clamp(1, 1000);
        let where_sql = if where_parts.is_empty() {
            String::new()
        } else {
            format!(" WHERE {}", where_parts.join(" AND "))
        };
        let sql = format!("SELECT {} FROM {}{} LIMIT {}", cols_sql, from_expr, where_sql, limit);
        BiSqlValidator::validate(&sql)?;
        let result = self.dataset.execute_dataset_sql(model.dataset_id, Some(&sql), 5000).await?;
        Ok(QueryResponse {
            dataset_id: model.dataset_id,
            columns: result.columns,
            total: result.rows.len() as i64,
            data: result.rows,
            sql: Some(sql),
            explain_plan: None,
            summary_text: Some(format!("指标 {} 明细下钻完成", metric.name)),
        })
    }

    pub async fn replay_pending_sync(&self) -> Result<i32, GatewayError> {
        Ok(0)
    }
}

// ======================== Deterministic MQL Compiler ========================

pub fn compile_mql_sql(
    mql: &MqlQuery,
    model: &SemModel,
    metric_map: &HashMap<String, SemMetric>,
    dim_map: &HashMap<String, SemDimension>,
    from_expr: &str,
) -> Result<String, GatewayError> {
    if mql.metrics.is_empty() {
        return Err(GatewayError::BadRequest("MQL 指标列表不能为空".to_string()));
    }
    let mut select_items = Vec::new();
    let mut group_items = Vec::new();

    for dref in &mql.dimensions {
        let dim = dim_map
            .get(&dref.code)
            .ok_or_else(|| GatewayError::BadRequest(format!("未知或已禁用维度: {}", dref.code)))?;
        let alias = sanitize_ident(&dim.code, "维度别名")?;
        select_items.push(format!("{} AS {}", dim.expr.trim(), alias));
        group_items.push(dim.expr.trim().to_string());
    }

    for mref in &mql.metrics {
        let metric = metric_map
            .get(&mref.code)
            .ok_or_else(|| GatewayError::BadRequest(format!("未知或未发布指标: {}", mref.code)))?;
        let alias_raw = mref.alias.as_deref().unwrap_or(&metric.code);
        let alias = sanitize_ident(alias_raw, "指标别名")?;
        let expr = build_metric_agg_expr(metric);
        select_items.push(format!("{} AS {}", expr, alias));
    }

    let mut where_parts = Vec::new();
    if let Some(df) = model.default_filter_sql.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
        where_parts.push(format!("({})", df));
    }
    for f in &mql.filters {
        let dim = dim_map
            .get(&f.dim_code)
            .ok_or_else(|| GatewayError::BadRequest(format!("过滤维度不存在: {}", f.dim_code)))?;
        where_parts.push(build_filter_clause(&dim.expr, &f.op, f.value.as_ref())?);
    }
    if let Some(tr) = &mql.time_range {
        let time_col = tr
            .dim_code
            .as_deref()
            .and_then(|c| dim_map.get(c).map(|d| d.expr.as_str()))
            .or(model.default_time_col.as_deref());
        if let Some(col) = time_col {
            if let Some(start) = tr.start.as_deref().filter(|s| !s.trim().is_empty()) {
                where_parts.push(format!("{} >= {}", col, quote_sql_literal(&json!(start))));
            }
            if let Some(end) = tr.end.as_deref().filter(|s| !s.trim().is_empty()) {
                where_parts.push(format!("{} <= {}", col, quote_sql_literal(&json!(end))));
            }
        }
    }

    let mut sql = format!("SELECT {} FROM {}", select_items.join(", "), from_expr);
    if !where_parts.is_empty() {
        sql.push_str(" WHERE ");
        sql.push_str(&where_parts.join(" AND "));
    }
    if !group_items.is_empty() {
        sql.push_str(" GROUP BY ");
        sql.push_str(&group_items.join(", "));
    }
    if !mql.having.is_empty() {
        let mut hv = Vec::new();
        for h in &mql.having {
            let alias = sanitize_ident(&h.metric_code, "HAVING 指标")?;
            hv.push(build_filter_clause(&alias, &h.op, h.value.as_ref())?);
        }
        sql.push_str(" HAVING ");
        sql.push_str(&hv.join(" AND "));
    }
    if !mql.sort.is_empty() {
        let mut ord = Vec::new();
        for s in &mql.sort {
            let col = sanitize_ident(&s.field, "排序字段")?;
            let dir = if s.direction.as_deref().is_some_and(|d| d.eq_ignore_ascii_case("DESC")) {
                "DESC"
            } else {
                "ASC"
            };
            ord.push(format!("{} {}", col, dir));
        }
        sql.push_str(" ORDER BY ");
        sql.push_str(&ord.join(", "));
    }
    let limit = mql.limit.unwrap_or(100).clamp(1, 5000);
    sql.push_str(&format!(" LIMIT {}", limit));
    Ok(sql)
}

fn build_metric_agg_expr(metric: &SemMetric) -> String {
    let raw_expr = metric.agg_expr.trim();
    let wrapped = match metric.filter_expr.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
        Some(f) => format!("CASE WHEN {} THEN {} END", f, raw_expr),
        None => raw_expr.to_string(),
    };
    match metric.agg_type.as_deref().unwrap_or("CUSTOM").to_uppercase().as_str() {
        "SUM" => format!("SUM({})", wrapped),
        "COUNT" => format!("COUNT({})", wrapped),
        "COUNT_DISTINCT" => format!("COUNT(DISTINCT {})", wrapped),
        "AVG" => format!("AVG({})", wrapped),
        "MAX" => format!("MAX({})", wrapped),
        "MIN" => format!("MIN({})", wrapped),
        _ => raw_expr.to_string(),
    }
}

fn build_filter_clause(col: &str, op: &str, value: Option<&Value>) -> Result<String, GatewayError> {
    let op_u = op.trim().to_uppercase();
    match op_u.as_str() {
        "IS_NULL" | "IS NULL" => Ok(format!("{} IS NULL", col)),
        "IS_NOT_NULL" | "IS NOT NULL" => Ok(format!("{} IS NOT NULL", col)),
        "EQ" | "=" => {
            let v = value.ok_or_else(|| GatewayError::BadRequest("过滤值不能为空".to_string()))?;
            Ok(format!("{} = {}", col, quote_sql_literal(v)))
        }
        "NE" | "!=" | "<>" => {
            let v = value.ok_or_else(|| GatewayError::BadRequest("过滤值不能为空".to_string()))?;
            Ok(format!("{} <> {}", col, quote_sql_literal(v)))
        }
        "GT" | ">" | "GTE" | ">=" | "LT" | "<" | "LTE" | "<=" => {
            let sym = match op_u.as_str() {
                "GT" | ">" => ">",
                "GTE" | ">=" => ">=",
                "LT" | "<" => "<",
                _ => "<=",
            };
            let v = value.ok_or_else(|| GatewayError::BadRequest("过滤值不能为空".to_string()))?;
            Ok(format!("{} {} {}", col, sym, quote_sql_literal(v)))
        }
        "IN" => {
            let arr = value
                .and_then(|v| v.as_array())
                .filter(|a| !a.is_empty())
                .ok_or_else(|| GatewayError::BadRequest("IN 过滤需要非空数组".to_string()))?;
            let list = arr.iter().map(quote_sql_literal).collect::<Vec<_>>().join(", ");
            Ok(format!("{} IN ({})", col, list))
        }
        "LIKE" | "CONTAINS" => {
            let s = value
                .and_then(|v| v.as_str())
                .ok_or_else(|| GatewayError::BadRequest("LIKE 过滤需要字符串".to_string()))?;
            let escaped = gateway_kernel::sql_like_escape(s);
            Ok(format!(
                "{} LIKE {} ESCAPE '\\\\'",
                col,
                quote_sql_literal(&json!(format!("%{}%", escaped)))
            ))
        }
        _ => Err(GatewayError::BadRequest(format!("不支持的过滤操作符: {}", op))),
    }
}

pub fn verify_internal_semantic_headers(
    state: &DataWarehouseState,
    headers: &HeaderMap,
) -> Result<i64, GatewayError> {
    let expected = state.internal_auth.internal_token.trim();
    if !expected.is_empty() {
        let got = headers
            .get("x-internal-token")
            .and_then(|v| v.to_str().ok())
            .map(str::trim)
            .unwrap_or("");
        if !gateway_kernel::constant_time_eq(expected.as_bytes(), got.as_bytes()) {
            return Err(GatewayError::Unauthorized("缺少或无效的内部服务令牌".to_string()));
        }
    }
    SemanticAccessGuard::resolve_user_id(headers)
        .ok_or_else(|| GatewayError::Unauthorized("缺少或无效的内部身份签名".to_string()))
}

#[cfg(test)]
mod tests {
    use super::*;
    use axum::http::HeaderValue;

    #[test]
    fn approval_state_machine_enforces_valid_transitions() {
        assert_eq!(validate_approval_transition("DRAFT", "PUBLISHED").unwrap(), "PUBLISHED");
        assert_eq!(validate_approval_transition("PUBLISHED", "OFFLINE").unwrap(), "OFFLINE");
        assert!(validate_approval_transition("DRAFT", "OFFLINE").is_err());
        assert!(validate_approval_transition("PUBLISHED", "REJECTED").is_err());
    }

    #[test]
    fn semantic_access_guard_is_fail_closed() {
        let mut h = HeaderMap::new();
        assert!(SemanticAccessGuard::assure_manage_access(&h).is_err());
        h.insert("x-user-id", HeaderValue::from_static("42"));
        // 缺少管理权限或 SUPER_ADMIN 时必须拒绝
        assert!(SemanticAccessGuard::assure_manage_access(&h).is_err());
        h.insert("x-acl-roles", HeaderValue::from_static("warehouse:semantic:manage"));
        assert!(SemanticAccessGuard::assure_manage_access(&h).is_ok());
    }

    #[test]
    fn mql_compiler_produces_valid_readonly_sql() {
        let model = SemModel {
            id: Some(1),
            code: "orders".into(),
            name: "订单模型".into(),
            description: None,
            dataset_id: 10,
            ontology_object_code: None,
            primary_key_col: "id".into(),
            default_time_col: Some("created_at".into()),
            default_filter_sql: Some("is_test = 0".into()),
            approval_status: "PUBLISHED".into(),
            version: 1,
            approved_by: None,
            approved_at: None,
            create_by: None,
            update_by: None,
            create_time: None,
            update_time: None,
        };
        let mut metrics = HashMap::new();
        metrics.insert(
            "gmv".to_string(),
            SemMetric {
                id: Some(100),
                code: "gmv".into(),
                name: "成交额".into(),
                metric_type: "ATOMIC".into(),
                model_id: Some(1),
                agg_type: Some("SUM".into()),
                agg_expr: "amount".into(),
                filter_expr: Some("status = 'PAID'".into()),
                ref_metric_codes_json: None,
                allowed_dim_codes_json: None,
                time_dim_code: None,
                unit: Some("元".into()),
                precision_scale: 2,
                formula_desc: None,
                drilldown_columns_json: None,
                synonyms_json: None,
                approval_status: "PUBLISHED".into(),
                version: 1,
                approved_by: None,
                approved_at: None,
                create_by: None,
                update_by: None,
                create_time: None,
                update_time: None,
            },
        );
        let mut dims = HashMap::new();
        dims.insert(
            "region".to_string(),
            SemDimension {
                id: Some(200),
                model_id: 1,
                code: "region".into(),
                name: "区域".into(),
                dim_type: "CATEGORICAL".into(),
                expr: "region_code".into(),
                data_type: "STRING".into(),
                is_common: 0,
                conformed_key: None,
                ontology_object_code: None,
                dict_mapping_json: None,
                rls_policy_key: None,
                synonyms_json: None,
                description: None,
                status: "ACTIVE".into(),
                create_by: None,
                update_by: None,
                create_time: None,
                update_time: None,
            },
        );
        let mql = MqlQuery {
            version: Some("1.0".into()),
            metrics: vec![MqlMetricRef { code: "gmv".into(), alias: None }],
            dimensions: vec![MqlDimensionRef { code: "region".into() }],
            time_range: Some(MqlTimeRange {
                dim_code: None,
                start: Some("2026-01-01".into()),
                end: Some("2026-12-31".into()),
                granularity: None,
            }),
            filters: vec![MqlFilterItem {
                dim_code: "region".into(),
                op: "EQ".into(),
                value: Some(json!("CN")),
            }],
            having: vec![],
            sort: vec![MqlSortItem { field: "gmv".into(), direction: Some("DESC".into()) }],
            limit: Some(50),
        };
        let sql = compile_mql_sql(&mql, &model, &metrics, &dims, "dw_orders").unwrap();
        assert!(sql.contains("SUM(CASE WHEN status = 'PAID' THEN amount END) AS `gmv`"));
        assert!(sql.contains("GROUP BY region_code"));
        assert!(sql.contains("LIMIT 50"));
        assert!(BiSqlValidator::validate(&sql).is_ok());
    }
}
