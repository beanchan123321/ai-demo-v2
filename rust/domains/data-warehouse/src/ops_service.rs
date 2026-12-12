//! 数仓运维与对外服务：物化表刷新、发布 API + 开放查询、SeaTunnel 作业管理与数据同步任务/CDC 批量重启
//! （对应 Java `MaterializedTableController` [7] + `PublishedApiController` [6] + `OpenApiController` [2]
//!   + `SeaTunnelJobController` [4] + `SyncTaskController` [10]）。

use crate::cdc_sync::CdcAndStreamSyncEngine;
use crate::config::DataWarehouseDomainConfig;
use crate::crypto::{DatasourceConfigCipher, PublishedApiTokenCodec};
use crate::dataset_service::DatasetService;
use crate::models::{
    DwMaterializedTable, DwPublishedApi, DwSeaTunnelJob, DwSyncRestartBatch, DwSyncTask,
    OpenApiQuery, PublishedApiRequest, SimplePageQuery, SyncTaskRequest,
};
use crate::provider::DatasourceProvider;
use crate::sql_guard::BiSqlValidator;
use admin_infra::{next_snowflake_id, PageResult};
use gateway_kernel::GatewayError;
use serde_json::{json, Value};
use sqlx::{MySql, MySqlPool, QueryBuilder};
use std::sync::Arc;
use uuid::Uuid;

#[derive(Clone)]
pub struct OpsService {
    db: MySqlPool,
    dataset_service: Arc<DatasetService>,
    provider: Arc<DatasourceProvider>,
    cipher: Arc<DatasourceConfigCipher>,
    cfg: Arc<DataWarehouseDomainConfig>,
    sync_engine: Arc<CdcAndStreamSyncEngine>,
    mt_refresh_lock: Arc<tokio::sync::Mutex<()>>,
}

impl OpsService {
    pub fn new(
        db: MySqlPool,
        dataset_service: Arc<DatasetService>,
        provider: Arc<DatasourceProvider>,
        cipher: Arc<DatasourceConfigCipher>,
        cfg: Arc<DataWarehouseDomainConfig>,
        sync_engine: Arc<CdcAndStreamSyncEngine>,
    ) -> Self {
        Self {
            db,
            dataset_service,
            provider,
            cipher,
            cfg,
            sync_engine,
            mt_refresh_lock: Arc::new(tokio::sync::Mutex::new(())),
        }
    }

    // ======================== MaterializedTableController (7 routes) ========================

    pub async fn mt_list(&self) -> Result<Vec<DwMaterializedTable>, GatewayError> {
        sqlx::query_as::<_, DwMaterializedTable>(
            "SELECT * FROM dw_materialized_table ORDER BY sort_order ASC, id ASC",
        )
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询物化表配置失败: {}", e)))
    }

    pub async fn mt_detail(&self, id: i64) -> Result<DwMaterializedTable, GatewayError> {
        sqlx::query_as::<_, DwMaterializedTable>("SELECT * FROM dw_materialized_table WHERE id = ?")
            .bind(id)
            .fetch_optional(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("查询物化表详情失败: {}", e)))?
            .ok_or_else(|| GatewayError::NotFound(format!("物化表配置不存在: {}", id)))
    }

    pub async fn mt_add(&self, req: DwMaterializedTable) -> Result<i64, GatewayError> {
        if req.table_name.trim().is_empty() || req.refresh_sql.trim().is_empty() {
            return Err(GatewayError::BadRequest("表名与刷新 SQL 不能为空".to_string()));
        }
        let exists: i64 = sqlx::query_scalar(
            "SELECT COUNT(*) FROM dw_materialized_table WHERE table_name = ?",
        )
        .bind(req.table_name.trim())
        .fetch_one(&self.db)
        .await
        .unwrap_or(0);
        if exists > 0 {
            return Err(GatewayError::BadRequest(format!(
                "物化表配置已存在：{}",
                req.table_name.trim()
            )));
        }
        let id = req.id.unwrap_or_else(next_snowflake_id);
        sqlx::query(
            "INSERT INTO dw_materialized_table (id, table_name, description, refresh_sql, sort_order, enabled, refresh_interval) \
             VALUES (?, ?, ?, ?, ?, ?, ?)",
        )
        .bind(id)
        .bind(req.table_name.trim())
        .bind(req.description.as_deref())
        .bind(req.refresh_sql.trim())
        .bind(req.sort_order.unwrap_or(0))
        .bind(req.enabled.unwrap_or(1))
        .bind(req.refresh_interval.unwrap_or(300))
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("新增物化表配置失败: {}", e)))?;

        Ok(id)
    }

    pub async fn mt_update(
        &self,
        req: DwMaterializedTable,
    ) -> Result<DwMaterializedTable, GatewayError> {
        let id = req
            .id
            .ok_or_else(|| GatewayError::BadRequest("更新物化表必须提供 id".to_string()))?;
        sqlx::query(
            "UPDATE dw_materialized_table \
             SET table_name = ?, description = ?, refresh_sql = ?, sort_order = COALESCE(?, sort_order), \
                 enabled = COALESCE(?, enabled), refresh_interval = COALESCE(?, refresh_interval), update_time = NOW() \
             WHERE id = ?",
        )
        .bind(req.table_name.trim())
        .bind(req.description.as_deref())
        .bind(req.refresh_sql.trim())
        .bind(req.sort_order)
        .bind(req.enabled)
        .bind(req.refresh_interval)
        .bind(id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("更新物化表配置失败: {}", e)))?;

        self.mt_detail(id).await
    }

    pub async fn mt_delete(&self, id: i64) -> Result<(), GatewayError> {
        sqlx::query("DELETE FROM dw_materialized_table WHERE id = ?")
            .bind(id)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("删除物化表配置失败: {}", e)))?;
        Ok(())
    }

    pub async fn mt_refresh_one(&self, table_name: &str) -> Result<String, GatewayError> {
        if !self.cfg.materialized_refresh_enabled {
            return Err(GatewayError::BadRequest("物化表刷新开关未开启".to_string()));
        }
        let row: DwMaterializedTable = sqlx::query_as(
            "SELECT * FROM dw_materialized_table WHERE table_name = ? LIMIT 1",
        )
        .bind(table_name.trim())
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询物化表配置失败: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound(format!("未找到物化表配置: {}", table_name)))?;

        let doris = self
            .provider
            .doris_pool()
            .cloned()
            .ok_or_else(|| GatewayError::Internal("未配置 Doris 连接池，无法执行物化表刷新".to_string()))?;

        Self::execute_mt_refresh(&doris, &row).await?;
        Ok(format!("物化表刷新成功: {}", row.table_name))
    }

    async fn execute_mt_refresh(
        doris: &sqlx::MySqlPool,
        row: &DwMaterializedTable,
    ) -> Result<(), GatewayError> {
        let quoted_tbl = BiSqlValidator::quote_ident(&row.table_name)?;
        let rsql = row.refresh_sql.trim().trim_end_matches(';').to_string();
        let upper = rsql.to_ascii_uppercase();
        if upper.starts_with("SELECT ") || upper.starts_with("WITH ") {
            BiSqlValidator::validate(&rsql)?;
            let truncate_sql = format!("TRUNCATE TABLE {}", quoted_tbl);
            sqlx::raw_sql(&truncate_sql)
                .execute(doris)
                .await
                .map_err(|e| {
                    tracing::warn!(table = %row.table_name, error = %e, "物化表 TRUNCATE 失败");
                    GatewayError::Internal(format!("物化表清空失败 ({}): {}", row.table_name, e))
                })?;
            let insert_sql = format!("INSERT INTO {} {}", quoted_tbl, rsql);
            sqlx::raw_sql(&insert_sql)
                .execute(doris)
                .await
                .map_err(|e| {
                    tracing::warn!(table = %row.table_name, error = %e, "物化表 INSERT SELECT 失败");
                    GatewayError::Internal(format!("物化表刷新失败 ({}): {}", row.table_name, e))
                })?;
        } else {
            let select_idx = upper.find("SELECT ").or_else(|| upper.find("WITH "));
            let Some(idx) = select_idx else {
                return Err(GatewayError::BadRequest(
                    "物化表刷新 SQL 必须为 SELECT 或 INSERT INTO ... SELECT 语句".to_string(),
                ));
            };
            BiSqlValidator::validate(&rsql[idx..])?;
            let truncate_sql = format!("TRUNCATE TABLE {}", quoted_tbl);
            sqlx::raw_sql(&truncate_sql)
                .execute(doris)
                .await
                .map_err(|e| {
                    tracing::warn!(table = %row.table_name, error = %e, "物化表 TRUNCATE 失败");
                    GatewayError::Internal(format!("物化表清空失败 ({}): {}", row.table_name, e))
                })?;
            sqlx::raw_sql(&rsql)
                .execute(doris)
                .await
                .map_err(|e| {
                    tracing::warn!(table = %row.table_name, error = %e, "物化表刷新 SQL 执行失败");
                    GatewayError::Internal(format!("物化表刷新失败 ({}): {}", row.table_name, e))
                })?;
        }
        Ok(())
    }

    pub async fn mt_refresh_all(&self) -> Result<Value, GatewayError> {
        if !self.cfg.materialized_refresh_enabled {
            return Err(GatewayError::BadRequest("物化表刷新开关未开启".to_string()));
        }
        let rows: Vec<DwMaterializedTable> = sqlx::query_as(
            "SELECT * FROM dw_materialized_table WHERE COALESCE(enabled, 1) = 1 ORDER BY sort_order ASC, id ASC",
        )
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询启用的物化表失败: {}", e)))?;

        let doris = self
            .provider
            .doris_pool()
            .cloned()
            .ok_or_else(|| GatewayError::Internal("未配置 Doris 连接池，无法执行物化表刷新".to_string()))?;

        let guard = self
            .mt_refresh_lock
            .clone()
            .try_lock_owned()
            .map_err(|_| GatewayError::BadRequest("已有全量物化表刷新任务正在执行，请稍后再试".to_string()))?;

        let mut submitted = serde_json::Map::new();
        for row in &rows {
            submitted.insert(row.table_name.clone(), Value::String("SUBMITTED".to_string()));
        }
        tokio::spawn(async move {
            let _lock = guard;
            for row in rows {
                if let Err(e) = Self::execute_mt_refresh(&doris, &row).await {
                    tracing::warn!(table = %row.table_name, error = %e, "全量物化表异步刷新单表失败");
                }
            }
        });
        Ok(Value::Object(submitted))
    }

    // ======================== PublishedApiController (6) + OpenApiController (2) ========================

    pub async fn publish_api(
        &self,
        req: PublishedApiRequest,
        operator: Option<&str>,
    ) -> Result<DwPublishedApi, GatewayError> {
        if req.name.trim().is_empty() {
            return Err(GatewayError::BadRequest("发布 API 名称不能为空".to_string()));
        }
        let id = next_snowflake_id();
        let api_code = format!("api_{}", &Uuid::new_v4().simple().to_string()[..12]);
        let plain_token = PublishedApiTokenCodec::new_token();
        let salt = PublishedApiTokenCodec::new_salt();
        let hash = PublishedApiTokenCodec::hash(&salt, &plain_token);

        sqlx::query(
            "INSERT INTO dw_published_api (id, name, dataset_id, api_code, token, token_hash, token_salt, description, status, create_by, deleted) \
             VALUES (?, ?, ?, ?, '', ?, ?, ?, ?, ?, 0)",
        )
        .bind(id)
        .bind(req.name.trim())
        .bind(req.dataset_id)
        .bind(&api_code)
        .bind(&hash)
        .bind(&salt)
        .bind(req.description.as_deref())
        .bind(req.status.unwrap_or(1))
        .bind(operator)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("发布 API 失败: {}", e)))?;

        let mut rec = self.get_published_api(id).await?;
        // 仅在首次创建时一次性返回明文 token
        rec.token = plain_token;
        Ok(rec)
    }

    pub async fn get_published_api(&self, id: i64) -> Result<DwPublishedApi, GatewayError> {
        sqlx::query_as::<_, DwPublishedApi>(
            "SELECT * FROM dw_published_api WHERE id = ? AND COALESCE(deleted, 0) = 0",
        )
        .bind(id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询发布 API 失败: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound(format!("发布 API 不存在: {}", id)))
    }

    pub async fn published_by_dataset(&self, dataset_id: i64) -> Result<Option<DwPublishedApi>, GatewayError> {
        let mut row: Option<DwPublishedApi> = sqlx::query_as(
            "SELECT * FROM dw_published_api WHERE dataset_id = ? AND COALESCE(deleted, 0) = 0 ORDER BY create_time DESC LIMIT 1",
        )
        .bind(dataset_id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询数据集发布 API 失败: {}", e)))?;
        if let Some(ref mut r) = row {
            r.token = "******".to_string();
        }
        Ok(row)
    }

    pub async fn update_published_api(
        &self,
        req: PublishedApiRequest,
    ) -> Result<DwPublishedApi, GatewayError> {
        let id = req
            .id
            .ok_or_else(|| GatewayError::BadRequest("更新发布 API 必须提供 id".to_string()))?;
        sqlx::query(
            "UPDATE dw_published_api \
             SET name = ?, description = COALESCE(?, description), status = COALESCE(?, status), update_time = NOW() \
             WHERE id = ? AND COALESCE(deleted, 0) = 0",
        )
        .bind(req.name.trim())
        .bind(req.description.as_deref())
        .bind(req.status)
        .bind(id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("更新发布 API 失败: {}", e)))?;

        let mut rec = self.get_published_api(id).await?;
        rec.token = "******".to_string();
        Ok(rec)
    }

    pub async fn refresh_published_token(&self, id: i64) -> Result<DwPublishedApi, GatewayError> {
        let _ = self.get_published_api(id).await?;
        let plain_token = PublishedApiTokenCodec::new_token();
        let salt = PublishedApiTokenCodec::new_salt();
        let hash = PublishedApiTokenCodec::hash(&salt, &plain_token);

        sqlx::query(
            "UPDATE dw_published_api SET token = '', token_hash = ?, token_salt = ?, update_time = NOW() WHERE id = ?",
        )
        .bind(&hash)
        .bind(&salt)
        .bind(id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("刷新 API Token 失败: {}", e)))?;

        let mut rec = self.get_published_api(id).await?;
        rec.token = plain_token;
        Ok(rec)
    }

    pub async fn delete_published_api(&self, id: i64) -> Result<(), GatewayError> {
        sqlx::query("UPDATE dw_published_api SET deleted = 1, update_time = NOW() WHERE id = ?")
            .bind(id)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("删除发布 API 失败: {}", e)))?;
        Ok(())
    }

    pub async fn open_query(
        &self,
        code: &str,
        presented_token: &str,
        q: &OpenApiQuery,
    ) -> Result<crate::models::QueryResult, GatewayError> {
        let rec: DwPublishedApi = sqlx::query_as(
            "SELECT * FROM dw_published_api WHERE api_code = ? AND COALESCE(deleted, 0) = 0 LIMIT 1",
        )
        .bind(code.trim())
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询开放 API 失败: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound("开放 API 不存在".to_string()))?;

        if rec.status != 1 {
            return Err(GatewayError::Forbidden("该开放 API 已停用".to_string()));
        }

        let valid = match (rec.token_salt.as_deref(), rec.token_hash.as_deref()) {
            (Some(s), Some(h)) if !s.is_empty() && !h.is_empty() => {
                PublishedApiTokenCodec::verify(s, h, presented_token)
            }
            _ => {
                let stored = self
                    .cipher
                    .decrypt_value(&rec.token)
                    .unwrap_or_else(|_| rec.token.clone());
                PublishedApiTokenCodec::verify_plain(&stored, presented_token)
            }
        };
        if !valid {
            return Err(GatewayError::Unauthorized("API Token 无效".to_string()));
        }

        let page_num = q.page_num.unwrap_or(1).max(1);
        let page_size = q.page_size.unwrap_or(100).clamp(1, 2000);
        let offset = (page_num - 1) * page_size;

        let (_table, pool, from_expr) = self
            .dataset_service
            .resolve_dataset_source(rec.dataset_id)
            .await?;
        let sql = format!("SELECT * FROM {} LIMIT {} OFFSET {}", from_expr, page_size, offset);
        let res = self.provider.execute_select(&pool, &sql, None).await?;

        Ok(res)
    }

    // ======================== SeaTunnelJobController (4 routes) ========================

    pub async fn seatunnel_list_jobs(
        &self,
        q: SimplePageQuery,
    ) -> Result<PageResult<DwSeaTunnelJob>, GatewayError> {
        let bounds = gateway_kernel::PageBounds::new(
            q.page_num.map(|v| i64::try_from(v).unwrap_or(i64::MAX)),
            q.page_size.map(|v| i64::try_from(v).unwrap_or(i64::MAX)),
            10,
            200,
        );
        let (page_num, page_size, offset) = (bounds.page, bounds.size, bounds.offset);

        let mut count_qb = QueryBuilder::<MySql>::new("SELECT COUNT(*) FROM dw_seatunnel_job WHERE 1=1");
        if let Some(st) = q.status.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            count_qb.push(" AND status = ").push_bind(st);
        }
        if let Some(kw) = q.keyword.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            let like = format!("%{}%", gateway_kernel::sql_like_escape(kw));
            count_qb
                .push(" AND (job_name LIKE ")
                .push_bind(like.clone())
                .push(" ESCAPE '\\\\' OR job_id LIKE ")
                .push_bind(like)
                .push(" ESCAPE '\\\\')");
        }
        let total: i64 = count_qb
            .build_query_scalar()
            .fetch_one(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("统计 SeaTunnel 作业失败: {}", e)))?;

        let mut qb = QueryBuilder::<MySql>::new("SELECT * FROM dw_seatunnel_job WHERE 1=1");
        if let Some(st) = q.status.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            qb.push(" AND status = ").push_bind(st);
        }
        if let Some(kw) = q.keyword.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            let like = format!("%{}%", gateway_kernel::sql_like_escape(kw));
            qb.push(" AND (job_name LIKE ")
                .push_bind(like.clone())
                .push(" ESCAPE '\\\\' OR job_id LIKE ")
                .push_bind(like)
                .push(" ESCAPE '\\\\')");
        }
        qb.push(" ORDER BY create_time DESC, id DESC LIMIT ")
            .push_bind(page_size)
            .push(" OFFSET ")
            .push_bind(offset);

        let rows: Vec<DwSeaTunnelJob> = qb
            .build_query_as()
            .fetch_all(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("查询 SeaTunnel 作业分页失败: {}", e)))?;

        Ok(PageResult::of(rows, total, page_num, page_size))
    }

    pub async fn seatunnel_job_detail(&self, job_id: &str) -> Result<Value, GatewayError> {
        let jid = job_id.trim();
        let local: Option<DwSeaTunnelJob> = sqlx::query_as(
            "SELECT * FROM dw_seatunnel_job WHERE job_id = ? LIMIT 1",
        )
        .bind(jid)
        .fetch_optional(&self.db)
        .await
        .unwrap_or(None);

        // 对新引擎 dw_rl_{taskId} 作业透明路由到 Debezium + Routine Load 巡检
        if let Some(tid) = jid.strip_prefix("dw_rl_").and_then(|s| s.parse::<i64>().ok()) {
            let remote = if let Ok(task) = self.sync_detail(tid).await {
                self.sync_engine.poll_cdc_job_status(&task).await.ok()
            } else {
                None
            };
            return Ok(json!({
                "jobId": jid,
                "local": local,
                "remote": remote,
            }));
        }

        let url = format!(
            "{}/hazelcast/rest/maps/job-info/{}",
            self.cfg.seatunnel.rest_url.trim_end_matches('/'),
            jid
        );
        let remote = match self.provider.http_client().get(&url).send().await {
            Ok(resp) if resp.status().is_success() => resp.json::<Value>().await.ok(),
            _ => None,
        };

        Ok(json!({
            "jobId": jid,
            "local": local,
            "remote": remote,
        }))
    }

    pub async fn seatunnel_stop_job(&self, job_id: &str) -> Result<Value, GatewayError> {
        let jid = job_id.trim();
        if let Some(tid) = jid.strip_prefix("dw_rl_").and_then(|s| s.parse::<i64>().ok()) {
            if let Ok(task) = self.sync_detail(tid).await {
                self.sync_engine.stop_cdc(&task).await?;
                return Ok(json!({ "jobId": jid, "stopped": true, "remoteAck": true }));
            }
        }

        let url = format!(
            "{}/hazelcast/rest/maps/stop-job",
            self.cfg.seatunnel.rest_url.trim_end_matches('/')
        );
        let remote_ok = self
            .provider
            .http_client()
            .post(&url)
            .json(&json!({ "jobId": jid, "isStopWithSavePoint": false }))
            .send()
            .await
            .map(|r| r.status().is_success())
            .unwrap_or(false);

        let _ = sqlx::query(
            "UPDATE dw_seatunnel_job SET status = 'CANCELED', end_time = NOW(), update_time = NOW() WHERE job_id = ?",
        )
        .bind(jid)
        .execute(&self.db)
        .await;

        Ok(json!({
            "jobId": jid,
            "stopped": true,
            "remoteAck": remote_ok,
        }))
    }

    pub async fn seatunnel_restart_job(&self, job_id: &str) -> Result<Value, GatewayError> {
        let jid = job_id.trim();
        if let Some(tid) = jid.strip_prefix("dw_rl_").and_then(|s| s.parse::<i64>().ok()) {
            if let Ok(task) = self.sync_detail(tid).await {
                let _ = self.sync_engine.stop_cdc(&task).await;
                self.sync_engine.resume_cdc(&task).await?;
                return Ok(json!({ "jobId": jid, "restarted": true, "status": "RUNNING" }));
            }
        }

        let _ = self.seatunnel_stop_job(jid).await;
        let _ = sqlx::query(
            "UPDATE dw_seatunnel_job SET status = 'RUNNING', start_time = NOW(), update_time = NOW() WHERE job_id = ?",
        )
        .bind(jid)
        .execute(&self.db)
        .await;

        Ok(json!({
            "jobId": jid,
            "restarted": true,
            "status": "RUNNING",
        }))
    }

    // ======================== SyncTaskController (10 routes) ========================

    pub async fn sync_list(&self, q: SimplePageQuery) -> Result<PageResult<DwSyncTask>, GatewayError> {
        let bounds = gateway_kernel::PageBounds::new(
            q.page_num.map(|v| i64::try_from(v).unwrap_or(i64::MAX)),
            q.page_size.map(|v| i64::try_from(v).unwrap_or(i64::MAX)),
            20,
            200,
        );
        let (page_num, page_size, offset) = (bounds.page, bounds.size, bounds.offset);

        let mut count_qb = QueryBuilder::<MySql>::new(
            "SELECT COUNT(*) FROM dw_sync_task WHERE COALESCE(deleted, 0) = 0",
        );
        if let Some(st) = q.status.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            count_qb.push(" AND status = ").push_bind(st);
        }
        if let Some(kw) = q.keyword.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            let like = format!("%{}%", gateway_kernel::sql_like_escape(kw));
            count_qb
                .push(" AND (name LIKE ")
                .push_bind(like.clone())
                .push(" OR source_table LIKE ")
                .push_bind(like.clone())
                .push(" OR target_table LIKE ")
                .push_bind(like)
                .push(")");
        }
        let total: i64 = count_qb
            .build_query_scalar()
            .fetch_one(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("统计同步任务失败: {}", e)))?;

        let mut qb = QueryBuilder::<MySql>::new(
            "SELECT * FROM dw_sync_task WHERE COALESCE(deleted, 0) = 0",
        );
        if let Some(st) = q.status.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            qb.push(" AND status = ").push_bind(st);
        }
        if let Some(kw) = q.keyword.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            let like = format!("%{}%", gateway_kernel::sql_like_escape(kw));
            qb.push(" AND (name LIKE ")
                .push_bind(like.clone())
                .push(" OR source_table LIKE ")
                .push_bind(like.clone())
                .push(" OR target_table LIKE ")
                .push_bind(like)
                .push(")");
        }
        qb.push(" ORDER BY create_time DESC, id DESC LIMIT ")
            .push_bind(page_size)
            .push(" OFFSET ")
            .push_bind(offset);

        let rows: Vec<DwSyncTask> = qb
            .build_query_as()
            .fetch_all(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("查询同步任务分页失败: {}", e)))?;

        Ok(PageResult::of(rows, total, page_num, page_size))
    }

    pub async fn sync_detail(&self, id: i64) -> Result<DwSyncTask, GatewayError> {
        sqlx::query_as::<_, DwSyncTask>(
            "SELECT * FROM dw_sync_task WHERE id = ? AND COALESCE(deleted, 0) = 0",
        )
        .bind(id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询同步任务详情失败: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound(format!("同步任务不存在: {}", id)))
    }

    pub async fn sync_create(
        &self,
        req: SyncTaskRequest,
        operator_id: Option<i64>,
    ) -> Result<i64, GatewayError> {
        if req.name.trim().is_empty() {
            return Err(GatewayError::BadRequest("同步任务名称不能为空".to_string()));
        }
        let id = next_snowflake_id();
        sqlx::query(
            "INSERT INTO dw_sync_task \
             (id, name, source_datasource_id, source_table, target_table, sync_mode, cron_expression, status, incremental_column, exclude_columns, create_by, deleted) \
             VALUES (?, ?, ?, ?, ?, ?, ?, 'IDLE', ?, ?, ?, 0)",
        )
        .bind(id)
        .bind(req.name.trim())
        .bind(req.source_datasource_id)
        .bind(req.source_table.trim())
        .bind(req.target_table.trim())
        .bind(req.sync_mode.as_deref().unwrap_or("FULL"))
        .bind(req.cron_expression.as_deref())
        .bind(req.incremental_column.as_deref())
        .bind(req.exclude_columns.as_deref())
        .bind(operator_id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("创建同步任务失败: {}", e)))?;

        Ok(id)
    }

    pub async fn sync_update(&self, req: SyncTaskRequest) -> Result<DwSyncTask, GatewayError> {
        let id = req
            .id
            .ok_or_else(|| GatewayError::BadRequest("更新同步任务必须提供 id".to_string()))?;
        sqlx::query(
            "UPDATE dw_sync_task \
             SET name = ?, source_datasource_id = ?, source_table = ?, target_table = ?, \
                 sync_mode = COALESCE(?, sync_mode), cron_expression = ?, \
                 incremental_column = ?, exclude_columns = ?, update_time = NOW() \
             WHERE id = ? AND COALESCE(deleted, 0) = 0",
        )
        .bind(req.name.trim())
        .bind(req.source_datasource_id)
        .bind(req.source_table.trim())
        .bind(req.target_table.trim())
        .bind(req.sync_mode.as_deref())
        .bind(req.cron_expression.as_deref())
        .bind(req.incremental_column.as_deref())
        .bind(req.exclude_columns.as_deref())
        .bind(id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("更新同步任务失败: {}", e)))?;

        self.sync_detail(id).await
    }

    pub async fn sync_start(&self, id: i64) -> Result<DwSyncTask, GatewayError> {
        let task = self.sync_detail(id).await?;
        let is_cdc = task
            .sync_mode
            .as_deref()
            .map(|m| m.eq_ignore_ascii_case("CDC"))
            .unwrap_or(false);

        if is_cdc {
            let rl_name = self.sync_engine.start_cdc(&task).await?;
            sqlx::query(
                "UPDATE dw_sync_task \
                 SET status = 'RUNNING', seatunnel_job_id = ?, last_sync_time = NOW(), error_message = NULL, update_time = NOW() \
                 WHERE id = ?",
            )
            .bind(&rl_name)
            .bind(task.id)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("更新 CDC 任务状态失败: {}", e)))?;
        } else {
            let batch_job_id = format!("sl_{}", next_snowflake_id());
            sqlx::query(
                "UPDATE dw_sync_task \
                 SET status = 'RUNNING', seatunnel_job_id = ?, last_sync_time = NOW(), error_message = NULL, update_time = NOW() \
                 WHERE id = ?",
            )
            .bind(&batch_job_id)
            .bind(task.id)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("启动批同步任务失败: {}", e)))?;

            let engine = self.sync_engine.clone();
            let db = self.db.clone();
            let tid = task.id;
            tokio::spawn(async move {
                if let Err(e) = engine.run_batch_sync(tid).await {
                    let _ = sqlx::query(
                        "UPDATE dw_sync_task SET status = 'FAILED', error_message = ?, update_time = NOW() WHERE id = ?",
                    )
                    .bind(e.to_string())
                    .bind(tid)
                    .execute(&db)
                    .await;
                }
            });
        }

        self.sync_detail(id).await
    }

    pub async fn sync_stop(&self, id: i64) -> Result<DwSyncTask, GatewayError> {
        let task = self.sync_detail(id).await?;
        let is_cdc = task
            .sync_mode
            .as_deref()
            .map(|m| m.eq_ignore_ascii_case("CDC"))
            .unwrap_or(false);
        if is_cdc {
            let _ = self.sync_engine.stop_cdc(&task).await;
        } else if let Some(jid) = task.seatunnel_job_id.as_deref().filter(|s| !s.trim().is_empty()) {
            let _ = self.seatunnel_stop_job(jid).await;
        }
        sqlx::query(
            "UPDATE dw_sync_task SET status = 'STOPPED', update_time = NOW() WHERE id = ?",
        )
        .bind(id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("停止同步任务失败: {}", e)))?;
        self.sync_detail(id).await
    }

    pub async fn sync_delete(&self, id: i64) -> Result<(), GatewayError> {
        sqlx::query("UPDATE dw_sync_task SET deleted = 1, update_time = NOW() WHERE id = ?")
            .bind(id)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("删除同步任务失败: {}", e)))?;
        Ok(())
    }

    pub async fn sync_status(&self, id: i64) -> Result<Value, GatewayError> {
        let task = self.sync_detail(id).await?;
        Ok(json!({
            "id": task.id,
            "name": task.name,
            "status": task.status.unwrap_or_else(|| "IDLE".to_string()),
            "seatunnelJobId": task.seatunnel_job_id,
            "lastSyncTime": task.last_sync_time,
            "syncCount": task.sync_count.unwrap_or(0),
            "errorMessage": task.error_message,
        }))
    }

    pub async fn sync_restart_all_cdc(&self) -> Result<DwSyncRestartBatch, GatewayError> {
        if !self.cfg.cdc_control_enabled {
            return Err(GatewayError::BadRequest("CDC 批量控制开关未开启".to_string()));
        }
        let tasks: Vec<DwSyncTask> = sqlx::query_as(
            "SELECT * FROM dw_sync_task WHERE COALESCE(deleted, 0) = 0 AND UPPER(COALESCE(sync_mode, '')) = 'CDC'",
        )
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询 CDC 同步任务失败: {}", e)))?;

        let batch_id = Uuid::new_v4().simple().to_string();
        let total = tasks.len() as i32;
        sqlx::query(
            "INSERT INTO dw_sync_restart_batch (batch_id, status, total, processed, started, failed, submitted_at) \
             VALUES (?, 'RUNNING', ?, 0, 0, 0, NOW())",
        )
        .bind(&batch_id)
        .bind(total)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("创建 CDC 重启批次失败: {}", e)))?;

        let svc = self.clone();
        let bid = batch_id.clone();
        tokio::spawn(async move {
            let mut processed = 0i32;
            let mut started = 0i32;
            let mut failed = 0i32;
            let mut errors: Vec<String> = Vec::new();
            for t in tasks {
                let _ = sqlx::query(
                    "UPDATE dw_sync_restart_batch SET active_task_id = ?, active_table = ? WHERE batch_id = ?",
                )
                .bind(t.id)
                .bind(&t.target_table)
                .bind(&bid)
                .execute(&svc.db)
                .await;

                let _ = svc.sync_stop(t.id).await;
                match svc.sync_start(t.id).await {
                    Ok(_) => started += 1,
                    Err(e) => {
                        failed += 1;
                        errors.push(format!("task {}: {}", t.id, e));
                    }
                }
                processed += 1;
                let _ = sqlx::query(
                    "UPDATE dw_sync_restart_batch SET processed = ?, started = ?, failed = ? WHERE batch_id = ?",
                )
                .bind(processed)
                .bind(started)
                .bind(failed)
                .bind(&bid)
                .execute(&svc.db)
                .await;
            }
            let final_status = if failed == 0 { "COMPLETED" } else { "COMPLETED_WITH_ERRORS" };
            let err_json = if errors.is_empty() {
                None
            } else {
                serde_json::to_string(&errors).ok()
            };
            let _ = sqlx::query(
                "UPDATE dw_sync_restart_batch \
                 SET status = ?, active_task_id = NULL, active_table = NULL, errors = ?, finished_at = NOW() \
                 WHERE batch_id = ?",
            )
            .bind(final_status)
            .bind(err_json.as_deref())
            .bind(&bid)
            .execute(&svc.db)
            .await;
        });

        self.sync_restart_all_cdc_status(&batch_id).await
    }

    pub async fn sync_restart_all_cdc_status(
        &self,
        batch_id: &str,
    ) -> Result<DwSyncRestartBatch, GatewayError> {
        sqlx::query_as::<_, DwSyncRestartBatch>(
            "SELECT * FROM dw_sync_restart_batch WHERE batch_id = ?",
        )
        .bind(batch_id.trim())
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询 CDC 批次状态失败: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound(format!("CDC 重启批次不存在: {}", batch_id)))
    }
}
