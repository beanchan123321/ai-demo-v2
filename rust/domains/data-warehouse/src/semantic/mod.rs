//! V10 双轨语义层（Semantic Layer）：5 张元数据表 CRUD（27 路由）+ 确定性 MQL 编译器、
//! 双路问数路由、明细下钻与 fail-closed 权限守卫（6 路由）。

use crate::config::DataWarehouseDomainConfig;
use crate::dataset_service::DatasetService;
use crate::query_service::QueryAndIntelService;
use admin_infra::{build_http_client, InternalAuthConfig};
use gateway_kernel::{HEADER_GATEWAY_VERIFIED, HEADER_INTERNAL_TOKEN};
use std::time::Instant;
use tracing::warn;
use crate::models::QueryResponse;
use crate::sql_guard::BiSqlValidator;
use axum::http::HeaderMap;
use chrono::NaiveDateTime;
use gateway_kernel::{sql_like_contains, GatewayError};
use serde_json::{json, Value};
use sqlx::{MySql, MySqlPool, QueryBuilder, Row};
use std::collections::{HashMap, HashSet};
use std::sync::Arc;

pub const SEMANTIC_MANAGE_PERM: &str = "warehouse:semantic:manage";
const SUPER_ADMIN_ROLE: &str = "SUPER_ADMIN";

pub mod compiler;
pub mod models;

pub use compiler::{
    compile_mql_sql, compile_mql_sql_with_rls, verify_internal_semantic_headers,
};
pub use models::*;

use compiler::{build_filter_clause, build_relation_on_clause, resolve_primary_model_id};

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
    admin_infra::next_snowflake_id()
}

fn fmt_dt(row: &sqlx::mysql::MySqlRow, col: &str) -> Option<String> {
    admin_infra::fmt_dt_opt(row.try_get::<Option<NaiveDateTime>, _>(col).ok().flatten())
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

pub(crate) fn sanitize_ident(ident: &str, label: &str) -> Result<String, GatewayError> {
    let t = ident.trim();
    if t.is_empty() || !t.chars().all(|c| c.is_ascii_alphanumeric() || c == '_') {
        return Err(GatewayError::BadRequest(format!("非法{}: {}", label, ident)));
    }
    Ok(format!("`{}`", t))
}

pub(crate) fn quote_sql_literal(v: &Value) -> String {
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
    query_intel: Arc<QueryAndIntelService>,
    cfg: Arc<DataWarehouseDomainConfig>,
    internal_auth: Arc<InternalAuthConfig>,
    http: reqwest::Client,
}

impl SemanticService {
    pub fn new(
        db: MySqlPool,
        dataset: Arc<DatasetService>,
        query_intel: Arc<QueryAndIntelService>,
        cfg: Arc<DataWarehouseDomainConfig>,
        internal_auth: Arc<InternalAuthConfig>,
    ) -> Self {
        let http = build_http_client(cfg.api_timeout_seconds.max(10));
        Self {
            db,
            dataset,
            query_intel,
            cfg,
            internal_auth,
            http,
        }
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
        // 通过 ontology-hub 内部 API 拉取本体关系，彻底消除跨库直查 ont_relation
        let url = format!(
            "{}/api/ontology/relations",
            self.cfg.ontology_base_url.trim_end_matches('/')
        );
        let ont_items: Vec<Value> = match self
            .http
            .get(&url)
            .header(HEADER_GATEWAY_VERIFIED, "1")
            .header(HEADER_INTERNAL_TOKEN, &self.internal_auth.internal_token)
            .send()
            .await
        {
            Ok(resp) if resp.status().is_success() => {
                let body: Value = resp.json().await.unwrap_or_else(|_| json!({}));
                body.get("data")
                    .and_then(|d| d.as_array().cloned().or_else(|| d.get("records").and_then(|r| r.as_array()).cloned()))
                    .unwrap_or_default()
            }
            Ok(resp) => {
                warn!(status = %resp.status(), "调用 ontology-hub 拉取关系返回非 200，跳过本次同步");
                Vec::new()
            }
            Err(e) => {
                warn!(error = %e, "调用 ontology-hub 拉取关系失败，跳过本次同步");
                Vec::new()
            }
        };

        let mut imported = 0usize;
        let mut skipped = 0usize;
        let mut codes = Vec::new();
        for item in ont_items {
            let link_code = item
                .get("code")
                .and_then(Value::as_str)
                .unwrap_or_default()
                .to_string();
            let src = item
                .get("sourceClassCode")
                .or_else(|| item.get("source_class_code"))
                .and_then(Value::as_str)
                .unwrap_or_default()
                .to_string();
            let dst = item
                .get("targetClassCode")
                .or_else(|| item.get("target_class_code"))
                .and_then(Value::as_str)
                .unwrap_or_default()
                .to_string();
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
        user_id: i64,
        trace_id: Option<String>,
    ) -> Result<QueryResponse, GatewayError> {
        if mql.metrics.is_empty() {
            return Err(GatewayError::BadRequest("MQL 至少需要指定一个指标".to_string()));
        }
        let started = Instant::now();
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

        let model_id = resolve_primary_model_id(first_metric, &metric_map)
            .ok_or_else(|| GatewayError::BadRequest("跨模型复合指标需指定基础模型".to_string()))?;
        let model = self.get_model(model_id).await?;

        let all_dims = self
            .list_dimensions(DimensionQueryReq {
                model_id: None,
                keyword: None,
                status: Some("ACTIVE".to_string()),
            })
            .await?;
        let mut dim_map: HashMap<String, SemDimension> = HashMap::new();
        for d in all_dims {
            if d.model_id == model_id || !dim_map.contains_key(&d.code) {
                dim_map.insert(d.code.clone(), d);
            }
        }

        let (_, _, base_from) = self.dataset.resolve_dataset_source(model.dataset_id).await?;
        let mut needed_related_models: Vec<i64> = Vec::new();
        for dref in &mql.dimensions {
            if let Some(dim) = dim_map.get(&dref.code) {
                if dim.model_id != model_id && !needed_related_models.contains(&dim.model_id) {
                    needed_related_models.push(dim.model_id);
                }
            }
        }
        for f in &mql.filters {
            if let Some(dim) = dim_map.get(&f.dim_code) {
                if dim.model_id != model_id && !needed_related_models.contains(&dim.model_id) {
                    needed_related_models.push(dim.model_id);
                }
            }
        }

        let mut from_with_joins = base_from.clone();
        if !needed_related_models.is_empty() {
            let rels = self
                .list_relations(RelationQueryReq {
                    model_id: Some(model_id),
                    status: Some("ACTIVE".to_string()),
                })
                .await
                .unwrap_or_default();
            for target_mid in needed_related_models {
                if let Some(rel) = rels.iter().find(|r| {
                    (r.left_model_id == model_id && r.right_model_id == target_mid)
                        || (r.right_model_id == model_id && r.left_model_id == target_mid)
                }) {
                    if let Ok(target_model) = self.get_model(target_mid).await {
                        if let Ok((_, _, target_from)) =
                            self.dataset.resolve_dataset_source(target_model.dataset_id).await
                        {
                            let join_kw = match rel.join_type.to_uppercase().as_str() {
                                "INNER" | "INNER JOIN" => "INNER JOIN",
                                "RIGHT" | "RIGHT JOIN" => "RIGHT JOIN",
                                _ => "LEFT JOIN",
                            };
                            if let Some(on_sql) = build_relation_on_clause(
                                rel,
                                model_id,
                                &base_from,
                                &target_from,
                            ) {
                                from_with_joins.push_str(&format!(
                                    " {} {} ON {}",
                                    join_kw, target_from, on_sql
                                ));
                            }
                        }
                    }
                }
            }
        }

        let mut rls_clauses: Vec<String> = Vec::new();
        let model_rls_dims: Vec<&SemDimension> = dim_map
            .values()
            .filter(|d| {
                d.model_id == model_id
                    && d.rls_policy_key
                        .as_deref()
                        .map(str::trim)
                        .is_some_and(|k| !k.is_empty())
            })
            .collect();
        if !model_rls_dims.is_empty() && user_id > 0 {
            let uctx = self.query_intel.user_context(user_id).await.ok();
            let is_admin = uctx
                .as_ref()
                .and_then(|c| c.role_codes.as_ref())
                .map(|roles| {
                    roles.iter().any(|r| {
                        r.eq_ignore_ascii_case("ROLE_ADMIN")
                            || r.eq_ignore_ascii_case("ADMIN")
                            || r.eq_ignore_ascii_case("SUPER_ADMIN")
                    })
                })
                .unwrap_or(false);
            if !is_admin {
                for dim in model_rls_dims {
                    let key = dim
                        .rls_policy_key
                        .as_deref()
                        .unwrap_or("")
                        .trim()
                        .to_ascii_uppercase();
                    if key.contains("DEPT") {
                        let depts = uctx
                            .as_ref()
                            .and_then(|c| c.dept_ids.as_ref())
                            .cloned()
                            .unwrap_or_default();
                        if depts.is_empty() {
                            rls_clauses.push("1 = 0".to_string());
                        } else {
                            let list = depts
                                .iter()
                                .map(i64::to_string)
                                .collect::<Vec<_>>()
                                .join(", ");
                            rls_clauses.push(format!("{} IN ({})", dim.expr.trim(), list));
                        }
                    } else if key.contains("USER") || key.contains("OWNER") {
                        rls_clauses.push(format!("{} = {}", dim.expr.trim(), user_id));
                    }
                }
            }
        }

        let sql = compile_mql_sql_with_rls(
            &mql,
            &model,
            &metric_map,
            &dim_map,
            &from_with_joins,
            &rls_clauses,
        )?;
        BiSqlValidator::validate(&sql)?;

        let result = self
            .dataset
            .execute_dataset_sql(model.dataset_id, Some(&sql), 5000)
            .await?;

        let elapsed_ms = started.elapsed().as_millis() as i64;
        let _ = sqlx::query(
            "INSERT INTO sem_query_audit (id, trace_id, user_id, model_id, compiled_sql, row_count, elapsed_ms, create_time)              VALUES (?, ?, ?, ?, ?, ?, ?, NOW())",
        )
        .bind(next_snowflake_like_id())
        .bind(trace_id.as_deref().unwrap_or(""))
        .bind(user_id)
        .bind(model_id)
        .bind(&sql)
        .bind(result.rows.len() as i64)
        .bind(elapsed_ms)
        .execute(&self.db)
        .await;

        Ok(QueryResponse {
            dataset_id: model.dataset_id,
            columns: result.columns,
            total: result.rows.len() as i64,
            data: result.rows,
            sql: Some(sql),
            explain_plan: None,
            summary_text: Some(format!(
                "语义层 MQL 确定性执行成功（模型: {}，耗时 {}ms）",
                model.name, elapsed_ms
            )),
            entity_resolution: None,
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
                            let _ = sqlx::query(
                                "UPDATE sem_golden_qa SET hit_count = hit_count + 1 WHERE id = ?",
                            )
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

        // 2. 未命中 Golden QA 时，携带已发布指标与维度目录调用 LLM 生成结构化 MQL 并执行
        let published_metrics = self
            .list_metrics(MetricQueryReq {
                model_id: None,
                keyword: None,
                approval_status: Some("PUBLISHED".to_string()),
            })
            .await
            .unwrap_or_default();
        let active_dims = self
            .list_dimensions(DimensionQueryReq {
                model_id: None,
                keyword: None,
                status: Some("ACTIVE".to_string()),
            })
            .await
            .unwrap_or_default();

        if !published_metrics.is_empty() && !self.cfg.ai_gateway_base_url.trim().is_empty() {
            let metric_catalog: Vec<Value> = published_metrics
                .iter()
                .take(40)
                .map(|m| json!({ "code": m.code, "name": m.name, "type": m.metric_type }))
                .collect();
            let dim_catalog: Vec<Value> = active_dims
                .iter()
                .take(60)
                .map(|d| json!({ "code": d.code, "name": d.name, "modelId": d.model_id }))
                .collect();
            let prompt = format!(
                r#"将用户自然语言问题转换为 MQL JSON（仅返回合法 JSON，不要解释）。格式：{{"metrics":[{{"code":"..."}}],"dimensions":[{{"code":"..."}}],"filters":[],"sort":[],"limit":100}}。若无法匹配任何指标，返回 {{"metrics":[]}}。可选指标：{}；可选维度：{}；用户问题：{}"#,
                serde_json::to_string(&metric_catalog).unwrap_or_default(),
                serde_json::to_string(&dim_catalog).unwrap_or_default(),
                trimmed
            );
            let url = format!(
                "{}/v1/chat/completions",
                self.cfg.ai_gateway_base_url.trim_end_matches('/')
            );
            if let Ok(resp) = self
                .http
                .post(&url)
                .header(HEADER_GATEWAY_VERIFIED, "1")
                .header(HEADER_INTERNAL_TOKEN, &self.internal_auth.internal_token)
                .json(&json!({
                    "model": "default",
                    "temperature": 0.0,
                    "messages": [
                        { "role": "system", "content": "你是企业级语义层 MQL 编译器，仅输出合法 JSON。" },
                        { "role": "user", "content": prompt }
                    ]
                }))
                .send()
                .await
            {
                if resp.status().is_success() {
                    if let Ok(body) = resp.json::<Value>().await {
                        if let Some(content) = body
                            .pointer("/choices/0/message/content")
                            .and_then(Value::as_str)
                        {
                            let cleaned = content
                                .trim()
                                .trim_start_matches("```json")
                                .trim_start_matches("```")
                                .trim_end_matches("```")
                                .trim();
                            if let Ok(mql) = serde_json::from_str::<MqlQuery>(cleaned) {
                                if !mql.metrics.is_empty() {
                                    if let Ok(exec_resp) =
                                        self.execute_mql(mql, user_id, trace_id.clone()).await
                                    {
                                        let mut val =
                                            serde_json::to_value(exec_resp).unwrap_or_else(|_| json!({}));
                                        if let Some(obj) = val.as_object_mut() {
                                            obj.insert("querySource".to_string(), json!("SEMANTIC_LLM"));
                                        }
                                        return Ok(val);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. 若未命中语义指标，按关键词匹配最优语义模型绑定数据集并自动降级至 ai_query
        if let Ok(models) = self
            .list_models(ModelQueryReq {
                approval_status: Some("PUBLISHED".to_string()),
                keyword: None,
            })
            .await
        {
            if let Some(matched_model) = models.iter().find(|m| {
                trimmed.contains(&m.name)
                    || trimmed
                        .to_ascii_lowercase()
                        .contains(&m.code.to_ascii_lowercase())
            }).or_else(|| models.first()) {
                if let Ok(fallback_req) = serde_json::from_value::<crate::models::QueryRequest>(json!({
                    "datasetId": matched_model.dataset_id,
                    "limit": 100
                })) {
                    if let Ok(fallback_resp) = self.query_intel.ai_query(fallback_req).await {
                        let mut val = serde_json::to_value(fallback_resp).unwrap_or_else(|_| json!({}));
                        if let Some(obj) = val.as_object_mut() {
                            obj.insert("querySource".to_string(), json!("DATASET_FALLBACK"));
                        }
                        return Ok(val);
                    }
                }
            }
        }

        Ok(json!({
            "querySource": "DATASET",
            "datasetId": 0,
            "columns": [],
            "data": [],
            "total": 0,
            "summaryText": "未匹配到确定性语义指标，且暂无可用降级数据集"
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
            entity_resolution: None,
        })
    }

    /// 重放 `sem_sync_outbox` 中待同步记录到 `ontology-hub`，更新状态或递增重试次数并返回实际成功条数。
    pub async fn replay_pending_sync(&self) -> Result<i32, GatewayError> {
        let rows = match sqlx::query(
            "SELECT id, entity_type, entity_id, payload_json              FROM sem_sync_outbox              WHERE status IN ('PENDING', 'FAILED') AND retry_count < 5              ORDER BY id ASC LIMIT 100",
        )
        .fetch_all(&self.db)
        .await
        {
            Ok(r) => r,
            Err(_) => return Ok(0),
        };
        if rows.is_empty() {
            return Ok(0);
        }

        let url = format!(
            "{}/api/ontology/sync/semantic",
            self.cfg.ontology_base_url.trim_end_matches('/')
        );
        let mut replayed = 0i32;
        for r in rows {
            let id: i64 = r.try_get("id").unwrap_or_default();
            let entity_type: String = r.try_get("entity_type").unwrap_or_default();
            let entity_id: i64 = r.try_get("entity_id").unwrap_or_default();
            let payload = parse_json_col(&r, "payload_json").unwrap_or_else(|| json!({}));

            let ok = self
                .http
                .post(&url)
                .header(HEADER_GATEWAY_VERIFIED, "1")
                .header(HEADER_INTERNAL_TOKEN, &self.internal_auth.internal_token)
                .json(&json!({
                    "outboxId": id,
                    "entityType": entity_type,
                    "entityId": entity_id,
                    "payload": payload,
                }))
                .send()
                .await
                .map(|resp| resp.status().is_success())
                .unwrap_or(false);

            if ok {
                let _ = sqlx::query(
                    "UPDATE sem_sync_outbox SET status = 'SYNCED', update_time = NOW() WHERE id = ?",
                )
                .bind(id)
                .execute(&self.db)
                .await;
                replayed += 1;
            } else {
                let _ = sqlx::query(
                    "UPDATE sem_sync_outbox SET status = 'FAILED', retry_count = retry_count + 1, update_time = NOW() WHERE id = ?",
                )
                .bind(id)
                .execute(&self.db)
                .await;
            }
        }
        Ok(replayed)
    }
}
