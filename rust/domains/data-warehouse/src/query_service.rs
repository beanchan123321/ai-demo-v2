//! AI 结构化查询、BI 图表数据、数据智能元数据（Digest/Schema/Recommend）与本体内部契约服务
//! （对应 Java `AiDataQueryController` [10] + `ChartDataController` [2] + `InternalOntologyController` [4]）。

use crate::config::DataWarehouseDomainConfig;
use crate::dataset_service::DatasetService;
use crate::entity::resolver::build_entity_projected_from;
use crate::entity::{
    build_filter_clause_with_entity, parse_custom_filter, sql_literal, DatasetEntityMap,
    EntityResolutionFieldInfo, EntityResolutionInfo, EntityResolver, ParsedCustomFilter,
};
use crate::models::{
    ChartDataRequest, ChartDataVO, DatasetUserContext, DwDatasetDigest, DwDatasetFieldMeta,
    DwDatasetRecommend, QueryRequest, QueryResponse,
};
use crate::provider::DatasourceProvider;
use crate::sql_guard::{BiSqlValidator, SemanticRoleResolver, SqlParamInjector};
use admin_infra::{build_http_client, next_snowflake_id, InternalAuthConfig, InternalUserContext};
use gateway_kernel::{GatewayError, HEADER_GATEWAY_VERIFIED, HEADER_INTERNAL_TOKEN};
use jsonwebtoken::{decode, Algorithm, DecodingKey, Validation};
use moka::future::Cache;
use serde_json::{json, Value};
use sqlx::{MySql, MySqlPool, QueryBuilder};
use std::collections::{HashMap, HashSet};
use std::sync::Arc;
use std::time::Duration;
use tokio::sync::RwLock;
use tracing::warn;

#[derive(Debug, serde::Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct BiDatasetContextClaims {
    pub user_id: i64,
    #[serde(default)]
    pub username: Option<String>,
    #[serde(default)]
    pub context_type: Option<String>,
}

#[derive(Clone)]
pub struct ActiveQueryEntry {
    pub pool: MySqlPool,
    pub connection_id: Option<u64>,
}

#[derive(Clone)]
pub struct QueryAndIntelService {
    db: MySqlPool,
    dataset_service: Arc<DatasetService>,
    provider: Arc<DatasourceProvider>,
    resolver: Arc<EntityResolver>,
    cfg: Arc<DataWarehouseDomainConfig>,
    internal_auth: Arc<InternalAuthConfig>,
    http: reqwest::Client,
    user_ctx_cache: Cache<i64, DatasetUserContext>,
    active_queries: Arc<RwLock<HashMap<String, Vec<ActiveQueryEntry>>>>,
}

impl QueryAndIntelService {
    pub fn new(
        db: MySqlPool,
        dataset_service: Arc<DatasetService>,
        provider: Arc<DatasourceProvider>,
        resolver: Arc<EntityResolver>,
        cfg: Arc<DataWarehouseDomainConfig>,
        internal_auth: Arc<InternalAuthConfig>,
    ) -> Self {
        let http = build_http_client(cfg.api_timeout_seconds.max(10));
        let user_ctx_cache = Cache::builder()
            .max_capacity(4_096)
            .time_to_live(Duration::from_secs(60))
            .build();
        Self {
            db,
            dataset_service,
            provider,
            resolver,
            cfg,
            internal_auth,
            http,
            user_ctx_cache,
            active_queries: Arc::new(RwLock::new(HashMap::new())),
        }
    }

    pub async fn register_active_query(&self, key: &str, entry: ActiveQueryEntry) {
        let mut guard = self.active_queries.write().await;
        guard.entry(key.to_string()).or_default().push(entry);
    }

    pub async fn unregister_active_query(&self, key: &str) {
        let mut guard = self.active_queries.write().await;
        guard.remove(key);
    }

    /// 取消指定 queryId / sessionId 下的活跃数据库查询（执行 `KILL QUERY <conn_id>`）。
    pub async fn cancel_queries(&self, key: &str) -> usize {
        let entries = {
            let mut guard = self.active_queries.write().await;
            guard.remove(key).unwrap_or_default()
        };
        let mut cancelled = 0usize;
        for entry in entries {
            if let Some(conn_id) = entry.connection_id {
                let kill_sql = format!("KILL QUERY {}", conn_id);
                if sqlx::query(&kill_sql).execute(&entry.pool).await.is_ok() {
                    cancelled += 1;
                }
            }
        }
        cancelled
    }

    // ======================== ChartDataController (2 routes) ========================

    fn resolve_jwt_secret(&self) -> Result<String, GatewayError> {
        let cfg_sec = self.cfg.jwt_secret.trim();
        if !cfg_sec.is_empty() {
            return Ok(cfg_sec.to_string());
        }
        if let Ok(env_sec) = std::env::var("JWT_SECRET") {
            let trimmed = env_sec.trim();
            if !trimmed.is_empty() {
                return Ok(trimmed.to_string());
            }
        }
        Err(GatewayError::Unauthorized(
            "未配置 JWT 密钥，无法校验上下文令牌".to_string(),
        ))
    }

    pub fn decode_bi_dataset_context_jwt(
        &self,
        auth_header: Option<&str>,
    ) -> Result<BiDatasetContextClaims, GatewayError> {
        let raw = auth_header
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .ok_or_else(|| GatewayError::Unauthorized("缺少上下文认证令牌".to_string()))?;
        let token = raw
            .strip_prefix("Bearer ")
            .or_else(|| raw.strip_prefix("bearer "))
            .unwrap_or(raw)
            .trim();
        if token.is_empty() {
            return Err(GatewayError::Unauthorized("上下文认证令牌为空".to_string()));
        }
        let secret = self.resolve_jwt_secret()?;
        let data = decode::<BiDatasetContextClaims>(
            token,
            &DecodingKey::from_secret(secret.as_bytes()),
            &Validation::new(Algorithm::HS256),
        )
        .map_err(|e| GatewayError::Unauthorized(format!("上下文令牌校验失败: {}", e)))?;
        if data.claims.context_type.as_deref() != Some("BI_DATASET_CONTEXT") {
            return Err(GatewayError::Forbidden(
                "令牌 contextType 非法，期望 BI_DATASET_CONTEXT".to_string(),
            ));
        }
        Ok(data.claims)
    }

    pub fn verify_bi_dataset_context_jwt(
        &self,
        auth_header: Option<&str>,
        ctx: &DatasetUserContext,
    ) -> Result<(), GatewayError> {
        let claims = self.decode_bi_dataset_context_jwt(auth_header)?;
        if let Some(uid) = ctx.user_id {
            if uid != claims.user_id {
                return Err(GatewayError::Forbidden(
                    "userContext 与令牌用户不匹配".to_string(),
                ));
            }
        }
        Ok(())
    }

    /// 通过 `admin-system` 内部组织上下文接口解析真实用户名、可见部门与角色列表（带 60s 本地缓存与安全降级）。
    pub async fn user_context(&self, user_id: i64) -> Result<DatasetUserContext, GatewayError> {
        if user_id <= 0 {
            return Ok(DatasetUserContext {
                user_id: Some(user_id),
                username: None,
                dept_ids: Some(vec![]),
                role_codes: Some(vec![]),
            });
        }
        if let Some(cached) = self.user_ctx_cache.get(&user_id).await {
            return Ok(cached);
        }

        let url = format!(
            "{}/internal/org/user-context",
            self.cfg.admin_base_url.trim_end_matches('/')
        );
        let resp = self
            .http
            .post(&url)
            .header(HEADER_GATEWAY_VERIFIED, "1")
            .header(HEADER_INTERNAL_TOKEN, &self.internal_auth.internal_token)
            .json(&json!({ "userId": user_id }))
            .send()
            .await;

        let ctx = match resp {
            Ok(r) if r.status().is_success() => {
                let body: Value = r.json().await.unwrap_or_else(|_| json!({}));
                let data = body.get("data").cloned().unwrap_or(Value::Null);
                if let Ok(internal_ctx) = serde_json::from_value::<InternalUserContext>(data) {
                    DatasetUserContext {
                        user_id: Some(internal_ctx.user_id),
                        username: internal_ctx.username,
                        dept_ids: Some(internal_ctx.dept_ids),
                        role_codes: Some(internal_ctx.role_codes),
                    }
                } else {
                    DatasetUserContext {
                        user_id: Some(user_id),
                        username: None,
                        dept_ids: Some(vec![]),
                        role_codes: Some(vec![]),
                    }
                }
            }
            Ok(r) => {
                warn!(user_id, status = %r.status(), "查询 admin-system 用户上下文返回非 200，使用空上下文降级");
                DatasetUserContext {
                    user_id: Some(user_id),
                    username: None,
                    dept_ids: Some(vec![]),
                    role_codes: Some(vec![]),
                }
            }
            Err(e) => {
                warn!(user_id, error = %e, "调用 admin-system 用户上下文失败，使用空上下文降级");
                DatasetUserContext {
                    user_id: Some(user_id),
                    username: None,
                    dept_ids: Some(vec![]),
                    role_codes: Some(vec![]),
                }
            }
        };

        self.user_ctx_cache.insert(user_id, ctx.clone()).await;
        Ok(ctx)
    }

    pub async fn get_chart_data(&self, req: ChartDataRequest) -> Result<ChartDataVO, GatewayError> {
        self.get_chart_data_with_caller(req, None, None).await
    }

    pub async fn get_chart_data_with_caller(
        &self,
        req: ChartDataRequest,
        caller_user_id: Option<i64>,
        caller_username: Option<&str>,
    ) -> Result<ChartDataVO, GatewayError> {
        let table_id = req
            .table_id
            .ok_or_else(|| GatewayError::BadRequest("图表查询缺少 tableId".to_string()))?;
        let eff_uid = req
            .user_context
            .as_ref()
            .and_then(|c| c.user_id)
            .or(caller_user_id);
        let eff_uname = req
            .user_context
            .as_ref()
            .and_then(|c| c.username.as_deref())
            .or(caller_username);
        let (_table, pool, from_expr) = self
            .dataset_service
            .resolve_dataset_source_with_params(table_id, req.params.as_ref(), eff_uid, eff_uname)
            .await?;

        let resolve_enabled = req.entity_resolve.unwrap_or(true);
        let entity_map_arc = if resolve_enabled {
            Some(self.resolver.load_dataset_map(table_id).await?)
        } else {
            None
        };
        let active_map = entity_map_arc
            .as_deref()
            .filter(|m| !m.is_empty());

        let default_cnt = self.cfg.chart_default_result_count.max(1);
        let max_cnt = self.cfg.chart_max_result_count.max(default_cnt);
        let (sql, entity_resolution) = build_chart_data_sql(
            &from_expr,
            &req,
            eff_uid,
            eff_uname,
            active_map,
            self.resolver.max_inline_aliases(),
            default_cnt,
            max_cnt,
        )?;

        let res = self.provider.execute_select(&pool, &sql, None).await?;
        Ok(ChartDataVO {
            columns: res.columns,
            data: res.rows,
            total: res.total,
            sql: res.sql,
            entity_resolution,
        })
    }

    // ======================== AiDataQueryController (10 routes) ========================

    pub async fn ai_query(&self, req: QueryRequest) -> Result<QueryResponse, GatewayError> {
        let (_table, pool, from_expr) = self
            .dataset_service
            .resolve_dataset_source(req.dataset_id)
            .await?;

        let resolve_enabled = req.entity_resolve.unwrap_or(true);
        let entity_map_arc = if resolve_enabled {
            Some(self.resolver.load_dataset_map(req.dataset_id).await?)
        } else {
            None
        };
        let active_map = entity_map_arc
            .as_deref()
            .filter(|m| !m.is_empty());

        let (sql, entity_resolution) = build_ai_query_sql(
            &from_expr,
            &req,
            active_map,
            self.resolver.max_inline_aliases(),
        )?;

        let explain_plan = if req.explain {
            Some(self.provider.execute_explain(&pool, &sql).await?)
        } else {
            None
        };

        let res = self.provider.execute_select(&pool, &sql, None).await?;
        let summary_text = if req.summary {
            Some(format_ai_query_summary(
                req.dataset_id,
                res.total,
                &res.columns,
                entity_resolution.as_ref(),
            ))
        } else {
            None
        };

        Ok(QueryResponse {
            dataset_id: req.dataset_id,
            columns: res.columns,
            data: res.rows,
            total: res.total,
            sql: res.sql,
            explain_plan,
            summary_text,
            entity_resolution,
        })
    }

    pub async fn list_ai_datasets(
        &self,
        keyword: Option<String>,
        page_num: Option<u64>,
        page_size: Option<u64>,
    ) -> Result<admin_infra::PageResult<crate::models::DatasetTableVO>, GatewayError> {
        self.dataset_service
            .list(crate::models::DatasetPageQuery {
                group_id: None,
                keyword,
                page_num: Some(page_num.unwrap_or(1).max(1)),
                page_size: Some(page_size.unwrap_or(100).clamp(1, 200)),
            })
            .await
    }

    pub async fn get_digest(&self, dataset_id: i64) -> Result<Option<DwDatasetDigest>, GatewayError> {
        sqlx::query_as::<_, DwDatasetDigest>(
            "SELECT * FROM dw_dataset_digest WHERE dataset_id = ? LIMIT 1",
        )
        .bind(dataset_id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询数据集摘要失败: {}", e)))
    }

    pub async fn save_digest(&self, body: Value) -> Result<DwDatasetDigest, GatewayError> {
        let dataset_id = body
            .get("datasetId")
            .and_then(Value::as_i64)
            .ok_or_else(|| GatewayError::BadRequest("缺少 datasetId".to_string()))?;
        let summary = body
            .get("summary")
            .and_then(Value::as_str)
            .unwrap_or("")
            .trim()
            .to_string();
        let row_count_estimate = body.get("rowCountEstimate").and_then(Value::as_i64);
        let time_range = body.get("timeRange").and_then(Value::as_str);
        let update_frequency = body.get("updateFrequency").and_then(Value::as_str);
        let data_domain = body.get("dataDomain").and_then(Value::as_str);

        if let Some(existing) = self.get_digest(dataset_id).await? {
            sqlx::query(
                "UPDATE dw_dataset_digest \
                 SET summary = ?, row_count_estimate = ?, time_range = ?, update_frequency = ?, data_domain = ?, update_time = NOW() \
                 WHERE id = ?",
            )
            .bind(&summary)
            .bind(row_count_estimate)
            .bind(time_range)
            .bind(update_frequency)
            .bind(data_domain)
            .bind(existing.id)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("更新数据集摘要失败: {}", e)))?;
        } else {
            let id = next_snowflake_id();
            sqlx::query(
                "INSERT INTO dw_dataset_digest (id, dataset_id, summary, row_count_estimate, time_range, update_frequency, data_domain) \
                 VALUES (?, ?, ?, ?, ?, ?, ?)",
            )
            .bind(id)
            .bind(dataset_id)
            .bind(&summary)
            .bind(row_count_estimate)
            .bind(time_range)
            .bind(update_frequency)
            .bind(data_domain)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("新增数据集摘要失败: {}", e)))?;
        }

        self.get_digest(dataset_id)
            .await?
            .ok_or_else(|| GatewayError::Internal("保存摘要后回查失败".to_string()))
    }

    pub async fn get_schema(&self, dataset_id: i64) -> Result<Vec<DwDatasetFieldMeta>, GatewayError> {
        sqlx::query_as::<_, DwDatasetFieldMeta>(
            "SELECT * FROM dw_dataset_field_meta WHERE dataset_id = ? ORDER BY id ASC",
        )
        .bind(dataset_id)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询数据集 Schema 元数据失败: {}", e)))
    }

    pub async fn save_schema(&self, body: Value) -> Result<Vec<DwDatasetFieldMeta>, GatewayError> {
        let (default_ds_id, items) = match body {
            Value::Array(arr) => (None, arr),
            Value::Object(ref map) => {
                let did = map.get("datasetId").and_then(Value::as_i64);
                let arr = map
                    .get("fields")
                    .or_else(|| map.get("items"))
                    .and_then(Value::as_array)
                    .cloned()
                    .unwrap_or_default();
                (did, arr)
            }
            _ => return Err(GatewayError::BadRequest("非法请求体".to_string())),
        };
        let mut last_ds_id = default_ds_id;
        let mut tx = self
            .db
            .begin()
            .await
            .map_err(|e| GatewayError::Internal(format!("开启字段元数据事务失败: {}", e)))?;

        for item in items {
            let dataset_id = item
                .get("datasetId")
                .and_then(Value::as_i64)
                .or(default_ds_id)
                .ok_or_else(|| GatewayError::BadRequest("缺少 datasetId".to_string()))?;
            last_ds_id = Some(dataset_id);
            let Some(field_name) = item.get("fieldName").and_then(Value::as_str).map(str::trim) else {
                continue;
            };
            if field_name.is_empty() {
                continue;
            }
            let display_name = item.get("displayName").and_then(Value::as_str);
            let alias = item.get("alias").and_then(Value::as_str);
            let enum_values = item.get("enumValues").map(|v| {
                if let Some(s) = v.as_str() {
                    s.to_string()
                } else {
                    v.to_string()
                }
            });
            let is_sensitive = item.get("isSensitive").and_then(Value::as_i64).map(|x| x as i8);
            let is_indexed = item.get("isIndexed").and_then(Value::as_i64).map(|x| x as i8);
            let description = item.get("description").and_then(Value::as_str);
            let semantic_role = item
                .get("semanticRole")
                .and_then(Value::as_str)
                .and_then(|r| SemanticRoleResolver::normalize_declared(Some(r)));

            let existing_id: Option<i64> = sqlx::query_scalar(
                "SELECT id FROM dw_dataset_field_meta WHERE dataset_id = ? AND field_name = ? LIMIT 1",
            )
            .bind(dataset_id)
            .bind(field_name)
            .fetch_optional(&mut *tx)
            .await
            .unwrap_or(None);

            if let Some(mid) = existing_id {
                sqlx::query(
                    "UPDATE dw_dataset_field_meta \
                     SET display_name = COALESCE(?, display_name), alias = COALESCE(?, alias), \
                         enum_values = COALESCE(?, enum_values), is_sensitive = COALESCE(?, is_sensitive), \
                         is_indexed = COALESCE(?, is_indexed), description = COALESCE(?, description), \
                         semantic_role = COALESCE(?, semantic_role), update_time = NOW() \
                     WHERE id = ?",
                )
                .bind(display_name)
                .bind(alias)
                .bind(enum_values.as_deref())
                .bind(is_sensitive)
                .bind(is_indexed)
                .bind(description)
                .bind(semantic_role)
                .bind(mid)
                .execute(&mut *tx)
                .await
                .map_err(|e| GatewayError::Internal(format!("更新字段元数据失败: {}", e)))?;
            } else {
                let mid = next_snowflake_id();
                sqlx::query(
                    "INSERT INTO dw_dataset_field_meta \
                     (id, dataset_id, field_name, display_name, alias, enum_values, is_sensitive, is_indexed, description, semantic_role) \
                     VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                )
                .bind(mid)
                .bind(dataset_id)
                .bind(field_name)
                .bind(display_name)
                .bind(alias)
                .bind(enum_values.as_deref())
                .bind(is_sensitive.unwrap_or(0))
                .bind(is_indexed.unwrap_or(0))
                .bind(description)
                .bind(semantic_role)
                .execute(&mut *tx)
                .await
                .map_err(|e| GatewayError::Internal(format!("写入字段元数据失败: {}", e)))?;
            }
        }
        tx.commit()
            .await
            .map_err(|e| GatewayError::Internal(format!("提交字段元数据事务失败: {}", e)))?;
        match last_ds_id {
            Some(id) => self.get_schema(id).await,
            None => Ok(vec![]),
        }
    }

    pub async fn get_recommend(
        &self,
        dataset_id: i64,
    ) -> Result<Option<DwDatasetRecommend>, GatewayError> {
        sqlx::query_as::<_, DwDatasetRecommend>(
            "SELECT * FROM dw_dataset_recommend WHERE dataset_id = ? LIMIT 1",
        )
        .bind(dataset_id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询数据集推荐配置失败: {}", e)))
    }

    pub async fn save_recommend(&self, body: Value) -> Result<DwDatasetRecommend, GatewayError> {
        let dataset_id = body
            .get("datasetId")
            .and_then(Value::as_i64)
            .ok_or_else(|| GatewayError::BadRequest("缺少 datasetId".to_string()))?;
        let rf = json_field_as_text(&body, "recommendedFilters");
        let rd = json_field_as_text(&body, "recommendedDimensions");
        let rm = json_field_as_text(&body, "recommendedMetrics");
        let rt = body
            .get("recommendedTimeField")
            .and_then(Value::as_str)
            .map(ToString::to_string);
        let sq = json_field_as_text(&body, "sampleQueries");

        if let Some(existing) = self.get_recommend(dataset_id).await? {
            sqlx::query(
                "UPDATE dw_dataset_recommend \
                 SET recommended_filters = ?, recommended_dimensions = ?, recommended_metrics = ?, \
                     recommended_time_field = ?, sample_queries = ?, update_time = NOW() \
                 WHERE id = ?",
            )
            .bind(rf.as_deref())
            .bind(rd.as_deref())
            .bind(rm.as_deref())
            .bind(rt.as_deref())
            .bind(sq.as_deref())
            .bind(existing.id)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("更新推荐配置失败: {}", e)))?;
        } else {
            let id = next_snowflake_id();
            sqlx::query(
                "INSERT INTO dw_dataset_recommend \
                 (id, dataset_id, recommended_filters, recommended_dimensions, recommended_metrics, recommended_time_field, sample_queries) \
                 VALUES (?, ?, ?, ?, ?, ?, ?)",
            )
            .bind(id)
            .bind(dataset_id)
            .bind(rf.as_deref())
            .bind(rd.as_deref())
            .bind(rm.as_deref())
            .bind(rt.as_deref())
            .bind(sq.as_deref())
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("新增推荐配置失败: {}", e)))?;
        }

        self.get_recommend(dataset_id)
            .await?
            .ok_or_else(|| GatewayError::Internal("保存推荐配置后回查失败".to_string()))
    }

    pub async fn generate_config(&self, dataset_id: i64) -> Result<Value, GatewayError> {
        let table = self.dataset_service.get_table_entity(dataset_id).await?;
        let fields = self.dataset_service.list_fields(dataset_id).await?;

        let mut dims = Vec::new();
        let mut metrics = Vec::new();
        let mut time_field: Option<String> = None;

        for f in &fields {
            let col = f
                .origin_name
                .as_deref()
                .or(f.name.as_deref())
                .unwrap_or("")
                .to_string();
            let role = f.semantic_role.as_deref().unwrap_or("DIMENSION");
            match role {
                "TIME" => {
                    if time_field.is_none() {
                        time_field = Some(col);
                    }
                }
                "METRIC" => metrics.push(col),
                _ => dims.push(col),
            }
        }

        let default_summary = format!(
            "数据集「{}」共 {} 个字段（维度 {}、指标 {}）",
            table.name,
            fields.len(),
            dims.len(),
            metrics.len()
        );
        let mut final_summary = default_summary;
        let mut rec_dims: Vec<String> = dims.iter().take(6).cloned().collect();
        let mut rec_metrics: Vec<String> = metrics.iter().take(6).cloned().collect();
        let mut rec_time = time_field.clone();
        let mut llm_enriched = false;

        if !self.cfg.ai_gateway_base_url.trim().is_empty() {
            let prompt = format!(
                r#"请根据数据集元数据生成业务摘要与推荐分析字段，仅返回 JSON 对象 {{"summary": string, "recommendedDimensions": string[], "recommendedMetrics": string[], "recommendedTimeField": string|null}}。数据集名称: {}，维度字段: {:?}，指标字段: {:?}，时间字段: {:?}"#,
                table.name, dims, metrics, time_field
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
                    "temperature": 0.1,
                    "messages": [
                        { "role": "system", "content": "你是企业级数仓建模助手，严格输出合法 JSON。" },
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
                            .and_then(|v| v.as_str())
                        {
                            let cleaned = content
                                .trim()
                                .trim_start_matches("```json")
                                .trim_start_matches("```")
                                .trim_end_matches("```")
                                .trim();
                            if let Ok(parsed) = serde_json::from_str::<Value>(cleaned) {
                                if let Some(s) = parsed.get("summary").and_then(|v| v.as_str()).filter(|s| !s.trim().is_empty()) {
                                    final_summary = s.trim().to_string();
                                    llm_enriched = true;
                                }
                                if let Some(arr) = parsed.get("recommendedDimensions").and_then(|v| v.as_array()) {
                                    let v: Vec<String> = arr.iter().filter_map(|x| x.as_str().map(str::to_string)).collect();
                                    if !v.is_empty() {
                                        rec_dims = v;
                                    }
                                }
                                if let Some(arr) = parsed.get("recommendedMetrics").and_then(|v| v.as_array()) {
                                    let v: Vec<String> = arr.iter().filter_map(|x| x.as_str().map(str::to_string)).collect();
                                    if !v.is_empty() {
                                        rec_metrics = v;
                                    }
                                }
                                if let Some(t) = parsed.get("recommendedTimeField").and_then(|v| v.as_str()).filter(|s| !s.trim().is_empty()) {
                                    rec_time = Some(t.to_string());
                                }
                            }
                        }
                    }
                }
            }
        }

        let digest = self
            .save_digest(json!({
                "datasetId": dataset_id,
                "summary": final_summary,
            }))
            .await?;
        let recommend = self
            .save_recommend(json!({
                "datasetId": dataset_id,
                "recommendedDimensions": rec_dims,
                "recommendedMetrics": rec_metrics,
                "recommendedTimeField": rec_time,
            }))
            .await?;

        Ok(json!({
            "datasetId": dataset_id,
            "digest": digest,
            "recommend": recommend,
            "fieldCount": fields.len(),
            "llmEnriched": llm_enriched,
        }))
    }

    // ======================== InternalOntologyController (4 routes) ========================

    pub async fn ontology_table_columns(&self, dataset_or_table: &str) -> Result<Vec<Value>, GatewayError> {
        if let Some(ds_id) = parse_ds_id(dataset_or_table) {
            let fields = self.dataset_service.list_fields(ds_id).await?;
            return Ok(fields
                .into_iter()
                .map(|f| {
                    let col = f.origin_name.clone().or(f.name.clone()).unwrap_or_default();
                    json!({
                        "columnName": col,
                        "dataType": f.field_type.unwrap_or_else(|| "VARCHAR".to_string()),
                        "comment": f.name,
                        "isPrimary": f.is_primary.unwrap_or(0) == 1,
                        "semanticRole": f.semantic_role,
                        "roleSource": f.role_source,
                    })
                })
                .collect());
        }

        // 物理表名回退：尝试从 Doris 默认库读取列元信息
        if let Some(doris) = self.provider.doris_pool() {
            let safe = BiSqlValidator::require_safe_ident(dataset_or_table)?;
            let rows = sqlx::query(
                "SELECT COLUMN_NAME, DATA_TYPE, COLUMN_COMMENT, COLUMN_KEY \
                 FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? \
                 ORDER BY ORDINAL_POSITION",
            )
            .bind(&safe)
            .fetch_all(doris)
            .await
            .unwrap_or_default();
            use sqlx::Row;
            return Ok(rows
                .into_iter()
                .map(|r| {
                    let col: String = r.try_get(0).unwrap_or_default();
                    let dt: String = r.try_get(1).unwrap_or_else(|_| "VARCHAR".to_string());
                    let cmt: Option<String> = r.try_get(2).ok();
                    let key: String = r.try_get(3).unwrap_or_default();
                    json!({
                        "columnName": col,
                        "dataType": dt.to_ascii_uppercase(),
                        "comment": cmt,
                        "isPrimary": key.eq_ignore_ascii_case("PRI"),
                    })
                })
                .collect());
        }
        Ok(vec![])
    }

    pub async fn ontology_dataset_intelligence(&self, body: Value) -> Result<Value, GatewayError> {
        let dataset_id = extract_optional_dataset_id(&body)
            .ok_or_else(|| GatewayError::BadRequest("缺少 datasetOrTable 或 datasetId".to_string()))?;
        let digest = self.get_digest(dataset_id).await?;
        let recommend = self.get_recommend(dataset_id).await?;
        let field_metas = self.get_schema(dataset_id).await?;

        Ok(json!({
            "datasetId": dataset_id,
            "digest": digest,
            "recommend": recommend,
            "fieldMetas": field_metas,
        }))
    }

    pub async fn ontology_dataset_catalog(&self, body: Value) -> Result<Value, GatewayError> {
        let page_num = body.get("pageNum").and_then(Value::as_u64).unwrap_or(1).max(1);
        let page_size = body
            .get("pageSize")
            .and_then(Value::as_u64)
            .unwrap_or(20)
            .clamp(1, 200);
        let include_fields = body
            .get("includeFields")
            .and_then(Value::as_bool)
            .unwrap_or(true);
        let field_priority = body
            .get("fieldPriority")
            .and_then(Value::as_str)
            .unwrap_or("ALL")
            .to_string();
        let keyword = body
            .get("keyword")
            .and_then(Value::as_str)
            .map(str::trim)
            .filter(|s| !s.is_empty());

        let single_id = extract_optional_dataset_id(&body);
        let (total_count, records) = if let Some(ds_id) = single_id {
            let entity = self.dataset_service.get_table_entity(ds_id).await?;
            (1i64, vec![crate::dataset_service::table_to_vo(entity)])
        } else {
            let page = self
                .dataset_service
                .list(crate::models::DatasetPageQuery {
                    group_id: body.get("groupId").and_then(Value::as_i64),
                    keyword: keyword.map(ToString::to_string),
                    page_num: Some(page_num),
                    page_size: Some(page_size),
                })
                .await?;
            (page.total, page.records)
        };

        // 批量预加载摘要、字段与语义角色元数据，消除 1+3N 查询
        let ids: Vec<i64> = records.iter().map(|r| r.id).collect();
        let mut digest_map: HashMap<i64, DwDatasetDigest> = HashMap::new();
        let mut fields_map: HashMap<i64, Vec<crate::models::DwDatasetField>> = HashMap::new();
        let mut meta_map: HashMap<(i64, String), DwDatasetFieldMeta> = HashMap::new();

        if !ids.is_empty() {
            let mut dq = QueryBuilder::<MySql>::new("SELECT * FROM dw_dataset_digest WHERE dataset_id IN (");
            {
                let mut sep = dq.separated(", ");
                for id in &ids {
                    sep.push_bind(*id);
                }
            }
            dq.push(")");
            if let Ok(rows) = dq.build_query_as::<DwDatasetDigest>().fetch_all(&self.db).await {
                for d in rows {
                    digest_map.insert(d.dataset_id, d);
                }
            }

            if include_fields {
                let mut fq = QueryBuilder::<MySql>::new("SELECT * FROM dw_dataset_field WHERE table_id IN (");
                {
                    let mut sep = fq.separated(", ");
                    for id in &ids {
                        sep.push_bind(*id);
                    }
                }
                fq.push(") ORDER BY column_index ASC, id ASC");
                if let Ok(rows) = fq.build_query_as::<crate::models::DwDatasetField>().fetch_all(&self.db).await {
                    for f in rows {
                        fields_map.entry(f.table_id).or_default().push(f);
                    }
                }

                let mut mq = QueryBuilder::<MySql>::new("SELECT * FROM dw_dataset_field_meta WHERE dataset_id IN (");
                {
                    let mut sep = mq.separated(", ");
                    for id in &ids {
                        sep.push_bind(*id);
                    }
                }
                mq.push(")");
                if let Ok(rows) = mq.build_query_as::<DwDatasetFieldMeta>().fetch_all(&self.db).await {
                    for m in rows {
                        meta_map.insert((m.dataset_id, m.field_name.to_ascii_lowercase()), m);
                    }
                }
            }
        }

        let mut datasets = Vec::with_capacity(records.len());
        for ds in records {
            let digest = digest_map.get(&ds.id);
            let mut item = json!({
                "datasetId": ds.id,
                "datasetOrTable": format!("ds:{}", ds.id),
                "name": ds.name,
                "type": ds.table_type,
                "dorisSync": ds.doris_sync,
                "dorisTable": ds.doris_table,
                "summary": digest.map(|d| d.summary.as_str()),
                "dataDomain": digest.and_then(|d| d.data_domain.as_deref()),
            });
            if include_fields {
                let mapped: Vec<Value> = fields_map
                    .remove(&ds.id)
                    .unwrap_or_default()
                    .into_iter()
                    .map(|f| {
                        let col = f.origin_name.clone().or(f.name.clone()).unwrap_or_default();
                        let vo = crate::models::DatasetFieldVO {
                            id: f.id,
                            table_id: f.table_id,
                            origin_name: f.origin_name,
                            name: f.name,
                            group_type: f.group_type,
                            field_type: f.field_type,
                            de_type: f.de_type,
                            checked: f.checked,
                            column_index: f.column_index,
                            ext_field: f.ext_field,
                            is_primary: f.is_primary,
                            field_length: f.field_length,
                            semantic_role: None,
                            role_source: None,
                        };
                        let meta = meta_map.get(&(ds.id, col.to_ascii_lowercase()));
                        let sem_type = SemanticRoleResolver::resolve_semantic_type(&col, Some(&vo), meta);
                        let sem_role = SemanticRoleResolver::resolve_role(&col, Some(&vo), meta);
                        let role_src = SemanticRoleResolver::resolve_role_source(meta);
                        json!({
                            "fieldName": col,
                            "displayName": vo.name,
                            "dataType": vo.field_type,
                            "semanticType": sem_type,
                            "semanticRole": sem_role,
                            "roleSource": role_src,
                            "isPrimary": vo.is_primary.unwrap_or(0) == 1,
                        })
                    })
                    .collect();
                if let Value::Object(ref mut m) = item {
                    m.insert("fields".to_string(), Value::Array(mapped));
                }
            }
            datasets.push(item);
        }

        Ok(json!({
            "total": total_count,
            "pageNum": page_num,
            "pageSize": page_size,
            "includeFields": include_fields,
            "fieldPriority": field_priority,
            "datasets": datasets,
        }))
    }

    pub async fn ontology_preview_objects(&self, body: Value) -> Result<Value, GatewayError> {
        let target = body
            .get("datasetOrTable")
            .and_then(Value::as_str)
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .ok_or_else(|| GatewayError::BadRequest("缺少 datasetOrTable".to_string()))?;
        let limit = body
            .get("limit")
            .and_then(Value::as_i64)
            .unwrap_or(20)
            .clamp(1, 200) as i32;

        let res = if let Some(ds_id) = parse_ds_id(target) {
            let (_table, pool, from_expr) = self.dataset_service.resolve_dataset_source(ds_id).await?;
            let mut sql = format!("SELECT * FROM {}", from_expr);
            if let Some(filters) = body.get("filters").and_then(Value::as_object) {
                let mut conds = Vec::new();
                for (k, v) in filters {
                    let qk = BiSqlValidator::quote_ident(k)?;
                    conds.push(format!("{} = {}", qk, sql_literal(v)));
                }
                if !conds.is_empty() {
                    sql.push_str(" WHERE ");
                    sql.push_str(&conds.join(" AND "));
                }
            }
            self.provider.execute_select(&pool, &sql, Some(limit)).await?
        } else if let Some(doris) = self.provider.doris_pool() {
            let qt = BiSqlValidator::quote_ident(target)?;
            let sql = format!("SELECT * FROM {}", qt);
            self.provider.execute_select(doris, &sql, Some(limit)).await?
        } else {
            return Err(GatewayError::BadRequest(format!(
                "无法解析目标表且未配置 Doris 连接: {}",
                target
            )));
        };

        Ok(json!({
            "datasetOrTable": target,
            "columns": res.columns,
            "rows": res.rows,
            "total": res.total,
        }))
    }
}

fn parse_ds_id(dataset_or_table: &str) -> Option<i64> {
    let trimmed = dataset_or_table.trim();
    if let Some(rest) = trimmed.strip_prefix("ds:") {
        rest.trim().parse::<i64>().ok()
    } else {
        trimmed.parse::<i64>().ok()
    }
}

fn extract_axis_fields(v: &Value) -> Vec<String> {
    let mut out = Vec::new();
    let arr_val = match v {
        Value::String(s) => serde_json::from_str::<Value>(s).unwrap_or(Value::Null),
        other => other.clone(),
    };
    if let Value::Array(arr) = arr_val {
        for item in arr {
            if let Some(col) = item
                .get("originName")
                .or_else(|| item.get("field"))
                .or_else(|| item.get("name"))
                .and_then(Value::as_str)
            {
                if !col.trim().is_empty() {
                    out.push(col.trim().to_string());
                }
            } else if let Some(s) = item.as_str() {
                if !s.trim().is_empty() {
                    out.push(s.trim().to_string());
                }
            }
        }
    }
    out
}

fn extract_metric_axes(v: &Value) -> Vec<(String, Option<String>, Option<String>)> {
    let mut out = Vec::new();
    let arr_val = match v {
        Value::String(s) => serde_json::from_str::<Value>(s).unwrap_or(Value::Null),
        other => other.clone(),
    };
    if let Value::Array(arr) = arr_val {
        for item in arr {
            if let Some(col) = item
                .get("originName")
                .or_else(|| item.get("field"))
                .or_else(|| item.get("name"))
                .and_then(Value::as_str)
            {
                if !col.trim().is_empty() {
                    let agg = item
                        .get("summary")
                        .or_else(|| item.get("agg"))
                        .or_else(|| item.get("function"))
                        .and_then(Value::as_str)
                        .map(ToString::to_string);
                    let alias = item
                        .get("alias")
                        .and_then(Value::as_str)
                        .map(ToString::to_string);
                    out.push((col.trim().to_string(), agg, alias));
                }
            }
        }
    }
    out
}

fn normalize_agg_fn(raw: Option<&str>) -> &'static str {
    match raw.map(|s| s.trim().to_ascii_uppercase()).as_deref() {
        Some("SUM") => "SUM",
        Some("AVG") => "AVG",
        Some("MIN") => "MIN",
        Some("MAX") => "MAX",
        Some("COUNT_DISTINCT") | Some("COUNTD") => "COUNT_DISTINCT",
        _ => "COUNT",
    }
}

fn build_entity_resolution_info(
    entity_map: Option<&DatasetEntityMap>,
    applied_fields: &HashSet<String>,
    warnings: Vec<String>,
) -> Option<EntityResolutionInfo> {
    let mut fields: Vec<EntityResolutionFieldInfo> = Vec::new();
    if let Some(emap) = entity_map {
        let mut sorted_keys: Vec<&String> = applied_fields.iter().collect();
        sorted_keys.sort();
        for key in sorted_keys {
            if let Some(fm) = emap.fields.get(key) {
                fields.push(EntityResolutionFieldInfo {
                    field: key.clone(),
                    entity_type: fm.type_name.clone(),
                    alias_count: fm.total_confirmed_aliases(),
                });
            }
        }
    }
    let applied = !fields.is_empty();
    if !applied && warnings.is_empty() {
        None
    } else {
        Some(EntityResolutionInfo {
            applied,
            fields,
            warnings,
        })
    }
}

fn format_ai_query_summary(
    dataset_id: i64,
    total: i64,
    columns: &[String],
    entity_resolution: Option<&EntityResolutionInfo>,
) -> String {
    let mut text = format!(
        "数据集 {} 返回 {} 行、{} 列（{}）",
        dataset_id,
        total,
        columns.len(),
        columns.join(", ")
    );
    if let Some(info) = entity_resolution {
        if info.applied && !info.fields.is_empty() {
            let desc = info
                .fields
                .iter()
                .map(|f| format!("{}({} 个别名)", f.entity_type, f.alias_count))
                .collect::<Vec<_>>()
                .join("、");
            text.push_str(&format!("；已按标准实体合并：{}", desc));
        }
    }
    text
}

#[allow(clippy::too_many_arguments)]
pub(crate) fn build_chart_data_sql(
    from_expr: &str,
    req: &ChartDataRequest,
    eff_uid: Option<i64>,
    eff_uname: Option<&str>,
    entity_map: Option<&DatasetEntityMap>,
    max_inline_aliases: usize,
    default_cnt: i32,
    max_cnt: i32,
) -> Result<(String, Option<EntityResolutionInfo>), GatewayError> {
    let mut select_items: Vec<String> = Vec::new();
    let mut group_items: Vec<String> = Vec::new();
    let mut needed_cols: Vec<String> = Vec::new();

    if let Some(x_val) = &req.x_axis {
        for col in extract_axis_fields(x_val) {
            let q = BiSqlValidator::quote_ident(&col)?;
            select_items.push(q.clone());
            group_items.push(q);
            needed_cols.push(col);
        }
    }
    if let Some(y_val) = &req.y_axis {
        for (col, agg, alias) in extract_metric_axes(y_val) {
            let q = BiSqlValidator::quote_ident(&col)?;
            let safe_agg = normalize_agg_fn(agg.as_deref());
            let expr = if safe_agg == "COUNT_DISTINCT" {
                format!("COUNT(DISTINCT {})", q)
            } else {
                format!("{}({})", safe_agg, q)
            };
            if let Some(al) = alias {
                let qa = BiSqlValidator::quote_ident(&al)?;
                select_items.push(format!("{} AS {}", expr, qa));
            } else {
                select_items.push(format!("{} AS {}", expr, q));
            }
            needed_cols.push(col);
        }
    }

    if select_items.is_empty() {
        select_items.push("*".to_string());
    }

    let mut where_clauses: Vec<String> = Vec::new();
    let mut applied_fields: HashSet<String> = HashSet::new();
    let mut warnings: Vec<String> = Vec::new();

    if let Some(cf) = req
        .custom_filter
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
    {
        match parse_custom_filter(cf)? {
            ParsedCustomFilter::Empty => {}
            ParsedCustomFilter::Structured(specs) => {
                for spec in &specs {
                    if let Some(clause) =
                        build_filter_clause_with_entity(spec, entity_map, &mut applied_fields)?
                    {
                        where_clauses.push(clause);
                    }
                }
            }
            ParsedCustomFilter::LegacySql(raw_sql) => {
                let injected_cf =
                    SqlParamInjector::inject(&raw_sql, req.params.as_ref(), eff_uid, eff_uname)?;
                BiSqlValidator::validate_calc_expression(&injected_cf)?;
                where_clauses.push(injected_cf);
                if entity_map.is_some() {
                    warnings.push("旧版 SQL 片段过滤未做实体展开".to_string());
                }
            }
        }
    }

    let (effective_from, wrapped) = if let Some(emap) = entity_map {
        let (eff_from, projected_applied, proj_warnings, is_wrapped) =
            build_entity_projected_from(
                from_expr,
                &needed_cols,
                &where_clauses,
                emap,
                max_inline_aliases,
            )?;
        applied_fields.extend(projected_applied);
        warnings.extend(proj_warnings);
        (eff_from, is_wrapped)
    } else {
        (from_expr.to_string(), false)
    };

    let mut sql = format!("SELECT {} FROM {}", select_items.join(", "), effective_from);
    if !wrapped && !where_clauses.is_empty() {
        sql.push_str(" WHERE ");
        sql.push_str(&where_clauses.join(" AND "));
    }
    if !group_items.is_empty() && req.y_axis.is_some() {
        sql.push_str(" GROUP BY ");
        sql.push_str(&group_items.join(", "));
    }

    let limit = req.result_count.unwrap_or(default_cnt).clamp(1, max_cnt);
    let offset = req.offset.unwrap_or(0).max(0);
    if offset > 0 {
        sql.push_str(&format!(" LIMIT {} OFFSET {}", limit, offset));
    } else {
        sql.push_str(&format!(" LIMIT {}", limit));
    }

    let entity_resolution = build_entity_resolution_info(entity_map, &applied_fields, warnings);
    Ok((sql, entity_resolution))
}

pub(crate) fn build_ai_query_sql(
    from_expr: &str,
    req: &QueryRequest,
    entity_map: Option<&DatasetEntityMap>,
    max_inline_aliases: usize,
) -> Result<(String, Option<EntityResolutionInfo>), GatewayError> {
    let mut select_parts: Vec<String> = Vec::new();
    let mut group_parts: Vec<String> = Vec::new();
    let mut needed_cols: Vec<String> = Vec::new();
    let mut output_aliases: HashSet<String> = HashSet::new();

    if let Some(groups) = &req.groups {
        for g in groups {
            let qf = BiSqlValidator::quote_ident(&g.field)?;
            let expr = match g
                .time_trunc
                .as_deref()
                .map(|s| s.trim().to_ascii_uppercase())
                .as_deref()
            {
                Some("YEAR") => format!("DATE_FORMAT({}, '%Y')", qf),
                Some("MONTH") => format!("DATE_FORMAT({}, '%Y-%m')", qf),
                Some("DAY") => format!("DATE_FORMAT({}, '%Y-%m-%d')", qf),
                Some("HOUR") => format!("DATE_FORMAT({}, '%Y-%m-%d %H:00:00')", qf),
                _ => qf.clone(),
            };
            select_parts.push(format!("{} AS {}", expr, qf));
            group_parts.push(expr);
            needed_cols.push(g.field.clone());
        }
    }

    if let Some(metrics) = &req.metrics {
        for m in metrics {
            let fn_name = normalize_agg_fn(m.function.as_deref());
            let expr = match m
                .field
                .as_deref()
                .map(str::trim)
                .filter(|s| !s.is_empty() && *s != "*")
            {
                Some(f) => {
                    let qf = BiSqlValidator::quote_ident(f)?;
                    needed_cols.push(f.to_string());
                    if fn_name == "COUNT_DISTINCT" {
                        format!("COUNT(DISTINCT {})", qf)
                    } else {
                        format!("{}({})", fn_name, qf)
                    }
                }
                None => "COUNT(*)".to_string(),
            };
            if let Some(al) = m.alias.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
                output_aliases.insert(al.to_ascii_lowercase());
                let qa = BiSqlValidator::quote_ident(al)?;
                select_parts.push(format!("{} AS {}", expr, qa));
            } else {
                select_parts.push(expr);
            }
        }
    }

    if select_parts.is_empty() {
        if let Some(fields) = &req.fields {
            for f in fields {
                let qf = BiSqlValidator::quote_ident(&f.field)?;
                needed_cols.push(f.field.clone());
                if let Some(al) = f.alias.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
                    output_aliases.insert(al.to_ascii_lowercase());
                    let qa = BiSqlValidator::quote_ident(al)?;
                    select_parts.push(format!("{} AS {}", qf, qa));
                } else {
                    select_parts.push(qf);
                }
            }
        }
    }
    if select_parts.is_empty() {
        select_parts.push("*".to_string());
    }

    let mut where_clauses: Vec<String> = Vec::new();
    let mut applied_fields: HashSet<String> = HashSet::new();
    let mut warnings: Vec<String> = Vec::new();

    if let Some(filters) = &req.filters {
        for f in filters {
            if let Some(c) = build_filter_clause_with_entity(f, entity_map, &mut applied_fields)? {
                where_clauses.push(c);
            }
        }
    }

    if let Some(orders) = &req.orders {
        for o in orders {
            let trimmed = o.field.trim();
            if !trimmed.is_empty() && !output_aliases.contains(&trimmed.to_ascii_lowercase()) {
                needed_cols.push(trimmed.to_string());
            }
        }
    }

        let (effective_from, wrapped) = if let Some(emap) = entity_map {
        let (eff_from, projected_applied, proj_warnings, is_wrapped) =
            build_entity_projected_from(
                from_expr,
                &needed_cols,
                &where_clauses,
                emap,
                max_inline_aliases,
            )?;
        applied_fields.extend(projected_applied);
        warnings.extend(proj_warnings);
        (eff_from, is_wrapped)
    } else {
        (from_expr.to_string(), false)
    };

    let mut sql = format!("SELECT {} FROM {}", select_parts.join(", "), effective_from);

    if !wrapped && !where_clauses.is_empty() {
        sql.push_str(" WHERE ");
        sql.push_str(&where_clauses.join(" AND "));
    }

    if !group_parts.is_empty() {
        sql.push_str(" GROUP BY ");
        sql.push_str(&group_parts.join(", "));
    }

    if let Some(orders) = &req.orders {
        let mut ord_parts = Vec::new();
        for o in orders {
            let qf = BiSqlValidator::quote_ident(&o.field)?;
            let dir = match o
                .direction
                .as_deref()
                .map(|s| s.trim().to_ascii_uppercase())
                .as_deref()
            {
                Some("DESC") => "DESC",
                _ => "ASC",
            };
            ord_parts.push(format!("{} {}", qf, dir));
        }
        if !ord_parts.is_empty() {
            sql.push_str(" ORDER BY ");
            sql.push_str(&ord_parts.join(", "));
        }
    }

    let limit = req.limit.unwrap_or(100).clamp(1, 5000);
    let offset = req.offset.unwrap_or(0).max(0);
    if offset > 0 {
        sql.push_str(&format!(" LIMIT {} OFFSET {}", limit, offset));
    } else {
        sql.push_str(&format!(" LIMIT {}", limit));
    }

    let entity_resolution = build_entity_resolution_info(entity_map, &applied_fields, warnings);
    Ok((sql, entity_resolution))
}

fn json_field_as_text(body: &Value, key: &str) -> Option<String> {
    body.get(key).and_then(|v| {
        if v.is_null() {
            None
        } else if let Some(s) = v.as_str() {
            Some(s.to_string())
        } else {
            Some(v.to_string())
        }
    })
}

pub fn extract_optional_dataset_id(body: &Value) -> Option<i64> {
    if let Some(v) = body.get("datasetOrTable") {
        if let Some(s) = v.as_str() {
            if let Some(id) = parse_ds_id(s) {
                return Some(id);
            }
        } else if let Some(n) = v.as_i64() {
            return Some(n);
        }
    }
    if let Some(v) = body.get("datasetId").or_else(|| body.get("tableId")) {
        if let Some(n) = v.as_i64() {
            return Some(n);
        }
        if let Some(s) = v.as_str() {
            if let Ok(n) = s.trim().parse::<i64>() {
                return Some(n);
            }
        }
    }
    None
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::entity::model::NormalizeRule;
    use crate::entity::FieldEntityMap;
    use crate::models::{AggregateSpec, FilterSpec, GroupBySpec, OrderBySpec};

    fn sample_entity_map() -> DatasetEntityMap {
        let mut alias_to_canonical = HashMap::new();
        alias_to_canonical.insert("国网总部".to_string(), "国家电网有限公司".to_string());
        alias_to_canonical.insert("国家电网中心".to_string(), "国家电网有限公司".to_string());
        alias_to_canonical.insert("国家电网有限公司".to_string(), "国家电网有限公司".to_string());

        let mut canonical_to_aliases = HashMap::new();
        canonical_to_aliases.insert(
            "国家电网有限公司".to_string(),
            vec![
                "国家电网中心".to_string(),
                "国家电网有限公司".to_string(),
                "国网总部".to_string(),
            ],
        );

        let mut normalized_to_canonical = HashMap::new();
        normalized_to_canonical.insert("国网总部".to_string(), "国家电网有限公司".to_string());
        normalized_to_canonical.insert("国家电网中心".to_string(), "国家电网有限公司".to_string());
        normalized_to_canonical.insert("国家电网".to_string(), "国家电网有限公司".to_string());

        let fm = FieldEntityMap {
            type_id: 1,
            type_code: "org".to_string(),
            type_name: "单位".to_string(),
            normalize_rule: NormalizeRule::default(),
            alias_to_canonical,
            canonical_to_aliases,
            normalized_to_canonical,
        };

        let mut fields = HashMap::new();
        fields.insert("party_a".to_string(), fm);
        DatasetEntityMap { fields, version: 1 }
    }

    #[test]
    fn chart_data_sql_projects_case_and_expands_json_custom_filter() {
        let emap = sample_entity_map();
        let req = ChartDataRequest {
            chart_id: None,
            table_id: Some(100),
            chart_type: Some("bar".to_string()),
            x_axis: Some(json!([{ "originName": "party_a" }])),
            y_axis: Some(json!([{ "originName": "amount", "summary": "SUM", "alias": "total_amount" }])),
            custom_filter: Some(
                json!([{ "originName": "party_a", "operator": "=", "value": "国网总部" }]).to_string(),
            ),
            result_count: Some(100),
            offset: Some(0),
            params: None,
            user_context: None,
            entity_resolve: None,
        };

        let (sql, info) = build_chart_data_sql(
            "`dw_contracts`",
            &req,
            None,
            None,
            Some(&emap),
            2000,
            1000,
            10000,
        )
        .expect("build_chart_data_sql should succeed");

        assert_eq!(
            sql,
            "SELECT `party_a`, SUM(`amount`) AS `total_amount` FROM (SELECT CASE `party_a` WHEN '国家电网中心' THEN '国家电网有限公司' WHEN '国网总部' THEN '国家电网有限公司' ELSE `party_a` END AS `party_a`, `amount` FROM `dw_contracts` WHERE `party_a` IN ('国家电网中心', '国家电网有限公司', '国网总部')) AS _ent GROUP BY `party_a` LIMIT 100"
        );
        let info = info.expect("entity_resolution should be Some");
        assert!(info.applied);
        assert!(info.warnings.is_empty());
        assert_eq!(info.fields.len(), 1);
        assert_eq!(info.fields[0].field, "party_a");
        assert_eq!(info.fields[0].entity_type, "单位");
        assert_eq!(info.fields[0].alias_count, 3);
    }

    #[test]
    fn chart_data_sql_disabled_entity_resolve_keeps_raw_sql() {
        let req = ChartDataRequest {
            chart_id: None,
            table_id: Some(100),
            chart_type: Some("bar".to_string()),
            x_axis: Some(json!([{ "originName": "party_a" }])),
            y_axis: Some(json!([{ "originName": "amount", "summary": "SUM" }])),
            custom_filter: Some(
                json!([{ "originName": "party_a", "operator": "=", "value": "国网总部" }]).to_string(),
            ),
            result_count: Some(50),
            offset: None,
            params: None,
            user_context: None,
            entity_resolve: Some(false),
        };

        let (sql, info) = build_chart_data_sql(
            "`dw_contracts`",
            &req,
            None,
            None,
            None,
            2000,
            1000,
            10000,
        )
        .expect("build_chart_data_sql should succeed");

        assert_eq!(
            sql,
            "SELECT `party_a`, SUM(`amount`) AS `amount` FROM `dw_contracts` WHERE `party_a` = '国网总部' GROUP BY `party_a` LIMIT 50"
        );
        assert!(info.is_none());
    }

    #[test]
    fn chart_data_sql_legacy_sql_custom_filter_records_warning() {
        let emap = sample_entity_map();
        let req = ChartDataRequest {
            chart_id: None,
            table_id: Some(100),
            chart_type: Some("bar".to_string()),
            x_axis: Some(json!([{ "originName": "party_a" }])),
            y_axis: Some(json!([{ "originName": "amount", "summary": "SUM" }])),
            custom_filter: Some("amount > 100".to_string()),
            result_count: Some(20),
            offset: None,
            params: None,
            user_context: None,
            entity_resolve: Some(true),
        };

        let (sql, info) = build_chart_data_sql(
            "`dw_contracts`",
            &req,
            None,
            None,
            Some(&emap),
            2000,
            1000,
            10000,
        )
        .expect("legacy sql filter should succeed");

        assert!(sql.contains("WHERE amount > 100) AS _ent"));
        let info = info.expect("entity_resolution should be Some");
        assert!(info.applied);
        assert!(info
            .warnings
            .iter()
            .any(|w| w.contains("旧版 SQL 片段过滤未做实体展开")));
    }

    #[test]
    fn ai_query_sql_projects_case_expands_filter_and_formats_summary() {
        let emap = sample_entity_map();
        let req = QueryRequest {
            dataset_id: 100,
            fields: None,
            filters: Some(vec![FilterSpec {
                field: "party_a".to_string(),
                op: Some("=".to_string()),
                value: Some(json!("国网总部")),
                value2: None,
            }]),
            groups: Some(vec![GroupBySpec {
                field: "party_a".to_string(),
                time_trunc: None,
            }]),
            metrics: Some(vec![
                AggregateSpec {
                    function: Some("SUM".to_string()),
                    field: Some("amount".to_string()),
                    alias: Some("total_amount".to_string()),
                },
                AggregateSpec {
                    function: Some("COUNT_DISTINCT".to_string()),
                    field: Some("party_a".to_string()),
                    alias: Some("unit_cnt".to_string()),
                },
            ]),
            orders: Some(vec![OrderBySpec {
                field: "total_amount".to_string(),
                direction: Some("DESC".to_string()),
            }]),
            offset: None,
            limit: Some(100),
            explain: false,
            profile: false,
            summary: true,
            entity_resolve: Some(true),
        };

        let (sql, info) =
            build_ai_query_sql("`dw_contracts`", &req, Some(&emap), 2000).expect("ai_query sql");

        assert_eq!(
            sql,
            "SELECT `party_a` AS `party_a`, SUM(`amount`) AS `total_amount`, COUNT(DISTINCT `party_a`) AS `unit_cnt` FROM (SELECT CASE `party_a` WHEN '国家电网中心' THEN '国家电网有限公司' WHEN '国网总部' THEN '国家电网有限公司' ELSE `party_a` END AS `party_a`, `amount` FROM `dw_contracts` WHERE `party_a` IN ('国家电网中心', '国家电网有限公司', '国网总部')) AS _ent GROUP BY `party_a` ORDER BY `total_amount` DESC LIMIT 100"
        );
        let summary = format_ai_query_summary(
            100,
            1,
            &["party_a".to_string(), "total_amount".to_string()],
            info.as_ref(),
        );
        assert!(summary.contains("已按标准实体合并：单位(3 个别名)"));
    }

    #[test]
    fn ai_query_sql_includes_non_alias_order_column_in_inner_projection() {
        let emap = sample_entity_map();
        let req = QueryRequest {
            dataset_id: 100,
            fields: None,
            filters: None,
            groups: Some(vec![crate::models::GroupBySpec {
                field: "party_a".to_string(),
                time_trunc: None,
            }]),
            metrics: Some(vec![crate::models::AggregateSpec {
                function: Some("SUM".to_string()),
                field: Some("amount".to_string()),
                alias: Some("total_amount".to_string()),
            }]),
            orders: Some(vec![
                crate::models::OrderBySpec {
                    field: "total_amount".to_string(),
                    direction: Some("DESC".to_string()),
                },
                crate::models::OrderBySpec {
                    field: "sort_no".to_string(),
                    direction: Some("ASC".to_string()),
                },
            ]),
            offset: None,
            limit: Some(10),
            explain: false,
            profile: false,
            summary: false,
            entity_resolve: Some(true),
        };
        let (sql, _) = build_ai_query_sql("`dw_contracts`", &req, Some(&emap), 2000).unwrap();
        assert!(sql.contains("`sort_no` FROM `dw_contracts`) AS _ent"), "missing sort_no: {sql}");
        assert!(!sql.contains("`total_amount` FROM `dw_contracts`"), "metric alias leaked: {sql}");
        assert!(sql.contains("ORDER BY `total_amount` DESC, `sort_no` ASC"), "sql: {sql}");
    }
}
