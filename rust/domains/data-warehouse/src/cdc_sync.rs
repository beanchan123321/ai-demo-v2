//! Debezium + Redpanda + Doris Routine Load (CDC) 与 `data-core` 直连 Doris HTTP Stream Load (Full/Incremental) 引擎。

use crate::config::DataWarehouseDomainConfig;
use crate::crypto::DatasourceConfigCipher;
use crate::datasource_service::DatasourceService;
use crate::models::{DwSyncTask, FieldInfo};
use crate::provider::{extract_mysql_cell, validate_outbound_host, DatasourceProvider};
use crate::sql_guard::BiSqlValidator;
use admin_infra::next_snowflake_id;
use base64::engine::general_purpose::STANDARD as B64;
use base64::Engine;
use futures_util::TryStreamExt;
use gateway_kernel::GatewayError;
use std::sync::LazyLock;
use regex::Regex;
use reqwest::header::{AUTHORIZATION, HeaderMap, HeaderValue};
use serde_json::{json, Map, Value};
use sqlx::{Column, MySqlPool, Row, TypeInfo};
use std::collections::HashSet;
use std::sync::Arc;
use std::time::Duration;

static ADD_COL_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r"(?i)ALTER\s+TABLE\s+[`\x22\[]?([A-Za-z0-9_$.]+)[`\x22\]]?\s+ADD\s+(?:COLUMN\s+)?[`\x22\[]?([A-Za-z0-9_$]+)[`\x22\]]?\s+([A-Za-z0-9_(),\s]+)").unwrap()
});
static DROP_COL_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r"(?i)ALTER\s+TABLE\s+[`\x22\[]?([A-Za-z0-9_$.]+)[`\x22\]]?\s+DROP\s+(?:COLUMN\s+)?[`\x22\[]?([A-Za-z0-9_$]+)[`\x22\]]?").unwrap()
});

#[derive(Clone)]
pub struct CdcAndStreamSyncEngine {
    db: MySqlPool,
    ds_service: Arc<DatasourceService>,
    provider: Arc<DatasourceProvider>,
    cipher: Arc<DatasourceConfigCipher>,
    cfg: Arc<DataWarehouseDomainConfig>,
    connect_http: reqwest::Client,
    poll_http: reqwest::Client,
    stream_load_http: reqwest::Client,
}

impl CdcAndStreamSyncEngine {
    pub fn new(
        db: MySqlPool,
        ds_service: Arc<DatasourceService>,
        provider: Arc<DatasourceProvider>,
        cipher: Arc<DatasourceConfigCipher>,
        cfg: Arc<DataWarehouseDomainConfig>,
    ) -> Self {
        let connect_http = reqwest::Client::builder()
            .connect_timeout(Duration::from_secs(10))
            .timeout(Duration::from_secs(120))
            .build()
            .unwrap_or_else(|_| reqwest::Client::new());
        let poll_http = reqwest::Client::builder()
            .connect_timeout(Duration::from_secs(5))
            .timeout(Duration::from_secs(15))
            .build()
            .unwrap_or_else(|_| reqwest::Client::new());
        // Doris FE -> BE 307 跳转时禁用自动重定向，手动透传 Authorization: Basic
        let stream_load_http = reqwest::Client::builder()
            .connect_timeout(Duration::from_secs(10))
            .timeout(Duration::from_secs(300))
            .redirect(reqwest::redirect::Policy::none())
            .build()
            .unwrap_or_else(|_| reqwest::Client::new());

        Self {
            db,
            ds_service,
            provider,
            cipher,
            cfg,
            connect_http,
            poll_http,
            stream_load_http,
        }
    }

    pub fn connector_name(task_id: i64) -> String {
        format!("dw_cdc_conn_{}", task_id)
    }

    pub fn routine_load_name(task_id: i64) -> String {
        format!("dw_rl_{}", task_id)
    }

    pub fn parse_exclude_columns(raw: Option<&str>) -> Vec<String> {
        let Some(s) = raw else { return vec![] };
        let mut seen = HashSet::new();
        let mut out = Vec::new();
        for part in s.split(',') {
            let t = part.trim().trim_matches('`');
            if !t.is_empty() && seen.insert(t.to_ascii_lowercase()) {
                out.push(t.to_string());
            }
        }
        out
    }

    // ======================== 1. CDC: Debezium + Redpanda + Routine Load ========================

    pub async fn start_cdc(&self, task: &DwSyncTask) -> Result<String, GatewayError> {
        let (ds, dec_cfg) = self.ds_service.get_decrypted_config(task.source_datasource_id).await?;
        let cfg_val: Value = serde_json::from_str(&dec_cfg)
            .map_err(|e| GatewayError::BadRequest(format!("数据源配置 JSON 非法: {}", e)))?;

        if let Some(host) = json_str(&cfg_val, &["host", "hostname", "ip"]) {
            validate_outbound_host(&host)?;
        }

        let excluded = Self::parse_exclude_columns(task.exclude_columns.as_deref());
        let fields = self
            .ds_service
            .table_fields(task.source_datasource_id, &task.source_table)
            .await
            .unwrap_or_default();
        let filtered_fields: Vec<FieldInfo> = fields
            .into_iter()
            .filter(|f| !excluded.iter().any(|ex| ex.eq_ignore_ascii_case(&f.name)))
            .collect();

        // 1) 目标 Doris 表不存在时自动建 Unique Key 表
        if let Some(doris) = self.provider.doris_pool() {
            if !filtered_fields.is_empty() {
                self.ensure_doris_unique_table(doris, &task.target_table, &filtered_fields)
                    .await?;
            }
        }

        // 2) 下发 Debezium Connector 到 Kafka Connect REST
        let conn_name = Self::connector_name(task.id);
        let topic_prefix = format!("{}_{}", self.cfg.cdc_engine.topic_prefix, task.id);
        let debezium_cfg = build_debezium_connector_config(
            task,
            &ds.ds_type,
            &cfg_val,
            &topic_prefix,
            &self.cfg.cdc_engine.kafka_bootstrap_servers,
            &excluded,
        )?;

        let conn_url = format!(
            "{}/connectors/{}/config",
            self.cfg.cdc_engine.debezium_connect_url.trim_end_matches('/'),
            conn_name
        );
        let resp = self
            .connect_http
            .put(&conn_url)
            .json(&debezium_cfg)
            .send()
            .await
            .map_err(|e| GatewayError::Internal(format!("下发 Debezium Connector 失败: {}", e)))?;
        if !resp.status().is_success() {
            let status = resp.status();
            let err_txt = resp.text().await.unwrap_or_default();
            return Err(GatewayError::Internal(format!(
                "Debezium Connect 返回异常 {}: {}",
                status, err_txt
            )));
        }

        // 3) 在 Doris 创建或恢复 Routine Load 消费 Redpanda Topic
        let db_name = json_str(&cfg_val, &["dataBase", "database", "db", "schema"]).unwrap_or_default();
        let topic_name = format_debezium_topic(&topic_prefix, &ds.ds_type, &db_name, &task.source_table);
        let rl_name = Self::routine_load_name(task.id);

        if let Some(doris) = self.provider.doris_pool() {
            let col_names: Vec<String> = filtered_fields.iter().map(|f| f.name.clone()).collect();
            let create_rl_sql = build_routine_load_sql(
                &self.cfg.doris.database,
                &rl_name,
                &task.target_table,
                &topic_name,
                &self.cfg.cdc_engine.kafka_bootstrap_servers,
                &col_names,
            )?;
            if let Err(e) = sqlx::query(&create_rl_sql).execute(doris).await {
                let msg = e.to_string();
                if msg.contains("already exists") || msg.contains("Duplicate") {
                    let resume_sql = format!(
                        "RESUME ROUTINE LOAD FOR `{}`.`{}`",
                        self.cfg.doris.database, rl_name
                    );
                    sqlx::query(&resume_sql).execute(doris).await.map_err(|re| {
                        GatewayError::Internal(format!("恢复 Doris Routine Load 失败: {}", re))
                    })?;
                } else {
                    return Err(GatewayError::Internal(format!(
                        "创建 Doris Routine Load 失败: {}",
                        msg
                    )));
                }
            }
        }

        // 4) 脱敏后留痕到 dw_seatunnel_job（复用现有作业监控视图与表结构）
        let masked_cfg = self.cipher.mask_json(&debezium_cfg.to_string());
        let _ = sqlx::query(
            "INSERT INTO dw_seatunnel_job (id, job_id, job_name, job_type, status, start_time, config) \
             VALUES (?, ?, ?, 'DEBEZIUM_RL', 'RUNNING', NOW(), ?) \
             ON DUPLICATE KEY UPDATE status = 'RUNNING', start_time = NOW(), config = VALUES(config), update_time = NOW()",
        )
        .bind(next_snowflake_id())
        .bind(&rl_name)
        .bind(&task.name)
        .bind(&masked_cfg)
        .execute(&self.db)
        .await;

        Ok(rl_name)
    }

    pub async fn stop_cdc(&self, task: &DwSyncTask) -> Result<(), GatewayError> {
        let conn_name = Self::connector_name(task.id);
        let rl_name = task
            .seatunnel_job_id
            .clone()
            .filter(|s| !s.trim().is_empty())
            .unwrap_or_else(|| Self::routine_load_name(task.id));

        // 1) 暂停 Debezium Connector
        let pause_url = format!(
            "{}/connectors/{}/pause",
            self.cfg.cdc_engine.debezium_connect_url.trim_end_matches('/'),
            conn_name
        );
        let _ = self.poll_http.put(&pause_url).send().await;

        // 2) 暂停 Doris Routine Load
        if let Some(doris) = self.provider.doris_pool() {
            let pause_sql = format!(
                "PAUSE ROUTINE LOAD FOR `{}`.`{}`",
                self.cfg.doris.database, rl_name
            );
            let _ = sqlx::query(&pause_sql).execute(doris).await;
        }

        let _ = sqlx::query(
            "UPDATE dw_seatunnel_job SET status = 'CANCELED', end_time = NOW(), update_time = NOW() WHERE job_id = ?",
        )
        .bind(&rl_name)
        .execute(&self.db)
        .await;

        Ok(())
    }


    pub async fn resume_cdc(&self, task: &DwSyncTask) -> Result<(), GatewayError> {
        let conn_name = Self::connector_name(task.id);
        let rl_name = task
            .seatunnel_job_id
            .clone()
            .filter(|s| !s.trim().is_empty())
            .unwrap_or_else(|| Self::routine_load_name(task.id));

        let resume_url = format!(
            "{}/connectors/{}/resume",
            self.cfg.cdc_engine.debezium_connect_url.trim_end_matches('/'),
            conn_name
        );
        let _ = self.poll_http.put(&resume_url).send().await;

        if let Some(doris) = self.provider.doris_pool() {
            let sql = format!("RESUME ROUTINE LOAD FOR `{}`.`{}`", self.cfg.doris.database, rl_name);
            let _ = sqlx::query(&sql).execute(doris).await;
        }
        let _ = sqlx::query(
            "UPDATE dw_seatunnel_job SET status = 'RUNNING', start_time = NOW(), update_time = NOW() WHERE job_id = ?",
        )
        .bind(&rl_name)
        .execute(&self.db)
        .await;
        Ok(())
    }

    pub async fn poll_cdc_job_status(&self, task: &DwSyncTask) -> Result<Value, GatewayError> {
        let conn_name = Self::connector_name(task.id);
        let rl_name = task
            .seatunnel_job_id
            .clone()
            .filter(|s| !s.trim().is_empty())
            .unwrap_or_else(|| Self::routine_load_name(task.id));

        let status_url = format!(
            "{}/connectors/{}/status",
            self.cfg.cdc_engine.debezium_connect_url.trim_end_matches('/'),
            conn_name
        );
        let debezium_status = match self.poll_http.get(&status_url).send().await {
            Ok(r) if r.status().is_success() => r.json::<Value>().await.ok(),
            _ => None,
        };

        let mut rl_state: Option<String> = None;
        let mut loaded_rows: Option<i64> = None;
        if let Some(doris) = self.provider.doris_pool() {
            let show_sql = format!(
                "SHOW ROUTINE LOAD FOR `{}`.`{}`",
                self.cfg.doris.database, rl_name
            );
            if let Ok(Some(row)) = sqlx::query(&show_sql).fetch_optional(doris).await {
                rl_state = row.try_get::<String, _>("State").ok();
                if let Ok(stat_str) = row.try_get::<String, _>("Statistic") {
                    if let Ok(stat_json) = serde_json::from_str::<Value>(&stat_str) {
                        loaded_rows = stat_json.get("loadedRows").and_then(Value::as_i64);
                    }
                }
            }
        }

        if let Some(cnt) = loaded_rows {
            let _ = sqlx::query(
                "UPDATE dw_sync_task SET sync_count = ?, last_sync_time = NOW(), update_time = NOW() WHERE id = ?",
            )
            .bind(cnt)
            .bind(task.id)
            .execute(&self.db)
            .await;
            let _ = sqlx::query(
                "UPDATE dw_seatunnel_job SET write_row_count = ?, status = COALESCE(?, status), update_time = NOW() WHERE job_id = ?",
            )
            .bind(cnt)
            .bind(rl_state.as_deref())
            .bind(&rl_name)
            .execute(&self.db)
            .await;
        }

        Ok(json!({
            "engine": "DEBEZIUM_ROUTINE_LOAD",
            "connector": conn_name,
            "routineLoad": rl_name,
            "debezium": debezium_status,
            "routineLoadState": rl_state,
            "loadedRows": loaded_rows,
        }))
    }

    // ======================== 2. Full / Incremental: 直连 Doris Stream Load ========================

    pub async fn run_batch_sync(&self, task_id: i64) -> Result<i64, GatewayError> {
        let task: DwSyncTask = sqlx::query_as(
            "SELECT * FROM dw_sync_task WHERE id = ? AND COALESCE(deleted, 0) = 0",
        )
        .bind(task_id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询同步任务失败: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound(format!("同步任务不存在: {}", task_id)))?;

        let (ds, dec_cfg) = self.ds_service.get_decrypted_config(task.source_datasource_id).await?;
        let src_pool = self.provider.get_pool(&ds.ds_type, &dec_cfg).await?;
        let doris = self
            .provider
            .doris_pool()
            .ok_or_else(|| GatewayError::Internal("未配置 Doris 连接池，无法执行 Stream Load".to_string()))?;

        let excluded = Self::parse_exclude_columns(task.exclude_columns.as_deref());
        let fields = self
            .ds_service
            .table_fields(task.source_datasource_id, &task.source_table)
            .await?;
        let select_fields: Vec<FieldInfo> = fields
            .into_iter()
            .filter(|f| !excluded.iter().any(|ex| ex.eq_ignore_ascii_case(&f.name)))
            .collect();
        if select_fields.is_empty() {
            return Err(GatewayError::BadRequest("过滤 excludeColumns 后无可用同步列".to_string()));
        }

        self.ensure_doris_unique_table(doris, &task.target_table, &select_fields)
            .await?;

        let col_list = select_fields
            .iter()
            .map(|f| BiSqlValidator::quote_ident(&f.name))
            .collect::<Result<Vec<_>, _>>()?
            .join(", ");
        let safe_src_table = BiSqlValidator::quote_ident(&task.source_table)?;

        let is_incremental = task
            .sync_mode
            .as_deref()
            .map(|m| m.eq_ignore_ascii_case("INCREMENTAL"))
            .unwrap_or(false);

        let mut sql = format!("SELECT {} FROM {}", col_list, safe_src_table);
        let inc_col = task
            .incremental_column
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty());
        let mut bind_wm: Option<String> = None;

        if is_incremental {
            if let Some(ic) = inc_col {
                let qic = BiSqlValidator::quote_ident(ic)?;
                if let Some(wm) = task.last_watermark.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
                    sql.push_str(&format!(" WHERE {} > ?", qic));
                    bind_wm = Some(wm.to_string());
                }
                sql.push_str(&format!(" ORDER BY {} ASC", qic));
            }
        }

        let mut query = sqlx::query(&sql);
        if let Some(ref wm) = bind_wm {
            query = query.bind(wm);
        }
        let mut stream = query.fetch(&src_pool);
        let chunk_size = self.cfg.cdc_engine.batch_chunk_size.max(100);
        let mut total_written: i64 = 0;
        let mut max_watermark = task.last_watermark.clone();
        let ts = chrono::Utc::now().timestamp_millis();
        let mut batch_idx: usize = 0;
        let mut buffered_rows: usize = 0;
        let mut ndjson = String::with_capacity(chunk_size * 128);

        while let Some(row) = stream
            .try_next()
            .await
            .map_err(|e| GatewayError::Internal(format!("流式读取源表数据失败: {}", e)))?
        {
            let mut obj = Map::new();
            for (i, col) in row.columns().iter().enumerate() {
                let cname = col.name();
                let val = extract_mysql_cell(&row, i, col.type_info().name());
                if let Some(ic) = inc_col {
                    if cname.eq_ignore_ascii_case(ic) && !val.is_null() {
                        let s = match &val {
                            Value::String(sv) => sv.clone(),
                            other => other.to_string(),
                        };
                        max_watermark = Some(s);
                    }
                }
                obj.insert(cname.to_string(), val);
            }
            ndjson.push_str(&serde_json::to_string(&Value::Object(obj)).unwrap_or_default());
            ndjson.push('\n');
            buffered_rows += 1;

            if buffered_rows >= chunk_size {
                let label = format!("dw_batch_{}_{}_{}", task.id, ts, batch_idx);
                let payload = std::mem::take(&mut ndjson);
                self.stream_load_ndjson(&task.target_table, &label, payload)
                    .await?;
                total_written += buffered_rows as i64;
                buffered_rows = 0;
                batch_idx += 1;
                ndjson = String::with_capacity(chunk_size * 128);
            }
        }
        if buffered_rows > 0 {
            let label = format!("dw_batch_{}_{}_{}", task.id, ts, batch_idx);
            self.stream_load_ndjson(&task.target_table, &label, ndjson)
                .await?;
            total_written += buffered_rows as i64;
        }

        let _ = sqlx::query(
            "UPDATE dw_sync_task \
             SET status = 'SUCCESS', sync_count = COALESCE(sync_count, 0) + ?, \
                 last_watermark = COALESCE(?, last_watermark), last_sync_time = NOW(), \
                 error_message = NULL, update_time = NOW() \
             WHERE id = ?",
        )
        .bind(total_written)
        .bind(max_watermark.as_deref())
        .bind(task.id)
        .execute(&self.db)
        .await;

        Ok(total_written)
    }

    pub async fn stream_load_ndjson(
        &self,
        target_table: &str,
        label: &str,
        ndjson: String,
    ) -> Result<Value, GatewayError> {
        let safe_tbl = BiSqlValidator::require_safe_ident(target_table)?;
        let url = format!(
            "{}/api/{}/{}/_stream_load",
            self.cfg.doris.fe_http_url.trim_end_matches('/'),
            self.cfg.doris.database,
            safe_tbl
        );
        let auth_raw = format!("{}:{}", self.cfg.doris.username, self.cfg.doris.password);
        let auth_hdr = format!("Basic {}", B64.encode(auth_raw.as_bytes()));

        let mut headers = HeaderMap::new();
        headers.insert(
            AUTHORIZATION,
            HeaderValue::from_str(&auth_hdr)
                .map_err(|_| GatewayError::Internal("Doris Basic Auth 头构造失败".to_string()))?,
        );
        headers.insert("Expect", HeaderValue::from_static("100-continue"));
        headers.insert("format", HeaderValue::from_static("json"));
        headers.insert("read_json_by_line", HeaderValue::from_static("true"));
        headers.insert(
            "label",
            HeaderValue::from_str(label)
                .map_err(|_| GatewayError::Internal("Stream Load label 非法".to_string()))?,
        );

        let mut resp = self
            .stream_load_http
            .put(&url)
            .headers(headers.clone())
            .body(ndjson.clone())
            .send()
            .await
            .map_err(|e| GatewayError::Internal(format!("Doris Stream Load 请求失败: {}", e)))?;

        // Doris FE (:8030) 返回 307/308 跳转至 BE (:8040)，需手动携带 Authorization 头重放 PUT
        if resp.status() == reqwest::StatusCode::TEMPORARY_REDIRECT
            || resp.status() == reqwest::StatusCode::PERMANENT_REDIRECT
        {
            if let Some(loc) = resp.headers().get(reqwest::header::LOCATION).and_then(|v| v.to_str().ok()) {
                let target_url = loc.to_string();
                resp = self
                    .stream_load_http
                    .put(&target_url)
                    .headers(headers)
                    .body(ndjson)
                    .send()
                    .await
                    .map_err(|e| GatewayError::Internal(format!("Doris BE Stream Load 重定向写入失败: {}", e)))?;
            }
        }

        let status = resp.status();
        let body: Value = resp
            .json()
            .await
            .map_err(|e| GatewayError::Internal(format!("Doris Stream Load 响应非 JSON: {}", e)))?;

        let doris_status = body.get("Status").and_then(Value::as_str).unwrap_or("");
        if !status.is_success() || (!doris_status.eq_ignore_ascii_case("Success") && !doris_status.eq_ignore_ascii_case("Publish Timeout")) {
            return Err(GatewayError::Internal(format!(
                "Doris Stream Load 写入失败 ({}): {}",
                status, body
            )));
        }
        Ok(body)
    }

    async fn ensure_doris_unique_table(
        &self,
        doris: &MySqlPool,
        target_table: &str,
        fields: &[FieldInfo],
    ) -> Result<(), GatewayError> {
        let safe_tbl = BiSqlValidator::require_safe_ident(target_table)?;
        let safe_db = BiSqlValidator::require_safe_ident(&self.cfg.doris.database)?;
        let pk_cols: Vec<String> = fields
            .iter()
            .filter(|f| f.primary_key)
            .map(|f| f.name.clone())
            .collect();
        let key_cols = if pk_cols.is_empty() {
            vec![fields[0].name.clone()]
        } else {
            pk_cols
        };

        let mut col_defs = Vec::with_capacity(fields.len());
        // Unique Key 列必须排在前面
        let mut ordered = Vec::with_capacity(fields.len());
        for f in fields {
            if key_cols.iter().any(|k| k == &f.name) {
                ordered.push(f);
            }
        }
        for f in fields {
            if !key_cols.iter().any(|k| k == &f.name) {
                ordered.push(f);
            }
        }
        for f in ordered {
            let q = BiSqlValidator::quote_ident(&f.name)?;
            let dt = map_to_doris_type(&f.field_type);
            let not_null = if key_cols.iter().any(|k| k == &f.name) {
                " NOT NULL"
            } else {
                " NULL"
            };
            col_defs.push(format!("{} {}{}", q, dt, not_null));
        }

        let quoted_keys = key_cols
            .iter()
            .map(|k| BiSqlValidator::quote_ident(k))
            .collect::<Result<Vec<_>, _>>()?
            .join(", ");

        let ddl = format!(
            "CREATE TABLE IF NOT EXISTS `{}`.`{}` ({}) ENGINE=OLAP UNIQUE KEY({}) DISTRIBUTED BY HASH({}) BUCKETS AUTO PROPERTIES(\"replication_num\"=\"1\", \"enable_unique_key_merge_on_write\"=\"true\")",
            safe_db,
            safe_tbl,
            col_defs.join(", "),
            quoted_keys,
            BiSqlValidator::quote_ident(&key_cols[0])?
        );
        sqlx::query(&ddl)
            .execute(doris)
            .await
            .map_err(|e| GatewayError::Internal(format!("Doris 自动建表失败: {}", e)))?;
        Ok(())
    }
}

// ======================== 纯函数构建器与 DDL 演进解析 ========================

pub fn build_debezium_connector_config(
    task: &DwSyncTask,
    ds_type: &str,
    src_cfg: &Value,
    topic_prefix: &str,
    kafka_brokers: &str,
    excluded_cols: &[String],
) -> Result<Value, GatewayError> {
    let host = json_str(src_cfg, &["host", "hostname", "ip"])
        .ok_or_else(|| GatewayError::BadRequest("源数据源缺少 host".to_string()))?;
    let database = json_str(src_cfg, &["dataBase", "database", "db", "schema"])
        .ok_or_else(|| GatewayError::BadRequest("源数据源缺少 database".to_string()))?;
    let user = json_str(src_cfg, &["username", "user"])
        .ok_or_else(|| GatewayError::BadRequest("源数据源缺少 username".to_string()))?;
    let password = json_str(src_cfg, &["password", "pass"]).unwrap_or_default();

    let lower_type = ds_type.trim().to_ascii_lowercase();
    let mut cfg = Map::new();

    match lower_type.as_str() {
        "postgresql" | "opengauss" => {
            let default_port = 5432;
            let port = src_cfg.get("port").and_then(Value::as_u64).unwrap_or(default_port);
            let conn_cls = if lower_type == "opengauss" {
                "io.debezium.connector.opengauss.OpengaussConnector"
            } else {
                "io.debezium.connector.postgresql.PostgresConnector"
            };
            cfg.insert("connector.class".into(), json!(conn_cls));
            cfg.insert("plugin.name".into(), json!("pgoutput"));
            cfg.insert("database.hostname".into(), json!(host));
            cfg.insert("database.port".into(), json!(port.to_string()));
            cfg.insert("database.user".into(), json!(user));
            cfg.insert("database.password".into(), json!(password));
            cfg.insert("database.dbname".into(), json!(database));
            cfg.insert("topic.prefix".into(), json!(topic_prefix));
            cfg.insert("table.include.list".into(), json!(format!("public.{}", task.source_table)));
            cfg.insert("slot.name".into(), json!(format!("dw_slot_{}", task.id)));
        }
        _ => {
            let port = src_cfg.get("port").and_then(Value::as_u64).unwrap_or(3306);
            let server_id = 100_000 + (task.id.unsigned_abs() % 800_000);
            cfg.insert("connector.class".into(), json!("io.debezium.connector.mysql.MySqlConnector"));
            cfg.insert("database.hostname".into(), json!(host));
            cfg.insert("database.port".into(), json!(port.to_string()));
            cfg.insert("database.user".into(), json!(user));
            cfg.insert("database.password".into(), json!(password));
            cfg.insert("database.server.id".into(), json!(server_id.to_string()));
            cfg.insert("topic.prefix".into(), json!(topic_prefix));
            cfg.insert("database.include.list".into(), json!(database));
            cfg.insert("table.include.list".into(), json!(format!("{}.{}", database, task.source_table)));
            cfg.insert("schema.history.internal.kafka.bootstrap.servers".into(), json!(kafka_brokers));
            cfg.insert(
                "schema.history.internal.kafka.topic".into(),
                json!(format!("schema-changes.{}", topic_prefix)),
            );
        }
    }

    // 保留操作类型 __op（用于 Doris Routine Load 识别 DELETE）
    let mut transforms = vec!["unwrap".to_string()];
    cfg.insert(
        "transforms.unwrap.type".into(),
        json!("io.debezium.transforms.ExtractNewRecordState"),
    );
    cfg.insert("transforms.unwrap.drop.tombstones".into(), json!("true"));
    cfg.insert("transforms.unwrap.delete.handling.mode".into(), json!("rewrite"));
    cfg.insert("transforms.unwrap.add.fields".into(), json!("op"));
    cfg.insert("transforms.unwrap.add.fields.prefix".into(), json!("__"));

    if !excluded_cols.is_empty() {
        transforms.push("dropCols".to_string());
        cfg.insert(
            "transforms.dropCols.type".into(),
            json!("org.apache.kafka.connect.transforms.ReplaceField$Value"),
        );
        cfg.insert("transforms.dropCols.exclude".into(), json!(excluded_cols.join(",")));
    }

    cfg.insert("transforms".into(), json!(transforms.join(",")));
    cfg.insert("key.converter".into(), json!("org.apache.kafka.connect.json.JsonConverter"));
    cfg.insert("value.converter".into(), json!("org.apache.kafka.connect.json.JsonConverter"));
    cfg.insert("key.converter.schemas.enable".into(), json!("false"));
    cfg.insert("value.converter.schemas.enable".into(), json!("false"));
    cfg.insert("decimal.handling.mode".into(), json!("string"));

    Ok(Value::Object(cfg))
}

pub fn build_routine_load_sql(
    doris_db: &str,
    job_name: &str,
    target_table: &str,
    topic: &str,
    kafka_brokers: &str,
    columns: &[String],
) -> Result<String, GatewayError> {
    let safe_db = BiSqlValidator::require_safe_ident(doris_db)?;
    let safe_job = BiSqlValidator::require_safe_ident(job_name)?;
    let safe_tbl = BiSqlValidator::require_safe_ident(target_table)?;

    let mut col_clause = if columns.is_empty() {
        String::new()
    } else {
        let mut quoted = columns
            .iter()
            .map(|c| BiSqlValidator::quote_ident(c))
            .collect::<Result<Vec<_>, _>>()?;
        quoted.push("`__op`".to_string());
        format!("COLUMNS({})", quoted.join(", "))
    };
    if !col_clause.is_empty() {
        col_clause.push_str(", ");
    }

    Ok(format!(
        "CREATE ROUTINE LOAD `{}`.`{}` ON `{}` \
         WITH MERGE \
         {}DELETE ON `__op` = 'd' \
         PROPERTIES (\"desired_concurrent_number\"=\"1\", \"format\"=\"json\", \"strict_mode\"=\"false\", \"max_batch_interval\"=\"10\") \
         FROM KAFKA (\"kafka_broker_list\"=\"{}\", \"kafka_topic\"=\"{}\", \"property.group.id\"=\"cg_{}\", \"property.auto.offset.reset\"=\"earliest\")",
        safe_db,
        safe_job,
        safe_tbl,
        col_clause,
        kafka_brokers.replace('"', ""),
        topic.replace('"', ""),
        safe_job
    ))
}

/// 解析 Debezium Schema Change DDL（ADD / DROP COLUMN）为 Doris `ALTER TABLE` 语句。
pub fn translate_ddl_for_doris(
    doris_db: &str,
    target_table: &str,
    ddl_sql: &str,
    excluded_cols: &[String],
) -> Result<Option<String>, GatewayError> {
    let safe_db = BiSqlValidator::require_safe_ident(doris_db)?;
    let safe_tbl = BiSqlValidator::require_safe_ident(target_table)?;

    if let Some(cap) = ADD_COL_RE.captures(ddl_sql) {
        let col = cap[2].trim();
        if excluded_cols.iter().any(|ex| ex.eq_ignore_ascii_case(col)) {
            return Ok(None);
        }
        let qcol = BiSqlValidator::quote_ident(col)?;
        let doris_type = map_to_doris_type(cap[3].trim());
        return Ok(Some(format!(
            "ALTER TABLE `{}`.`{}` ADD COLUMN {} {} NULL",
            safe_db, safe_tbl, qcol, doris_type
        )));
    }

    if let Some(cap) = DROP_COL_RE.captures(ddl_sql) {
        let col = cap[2].trim();
        if excluded_cols.iter().any(|ex| ex.eq_ignore_ascii_case(col)) {
            return Ok(None);
        }
        let qcol = BiSqlValidator::quote_ident(col)?;
        return Ok(Some(format!(
            "ALTER TABLE `{}`.`{}` DROP COLUMN {}",
            safe_db, safe_tbl, qcol
        )));
    }

    Ok(None)
}

pub fn map_to_doris_type(raw_type: &str) -> &'static str {
    let up = raw_type.trim().split(|c: char| c == '(' || c.is_whitespace()).next().unwrap_or("").to_ascii_uppercase();
    match up.as_str() {
        "TINYINT" | "SMALLINT" | "MEDIUMINT" | "INT" | "INTEGER" | "INT4" => "INT",
        "BIGINT" | "INT8" | "LONG" => "BIGINT",
        "FLOAT" | "REAL" | "FLOAT4" => "FLOAT",
        "DOUBLE" | "FLOAT8" => "DOUBLE",
        "DECIMAL" | "NUMERIC" | "NUMBER" => "DECIMAL(20, 4)",
        "BOOLEAN" | "BOOL" | "BIT" => "BOOLEAN",
        "DATE" => "DATE",
        "DATETIME" | "TIMESTAMP" | "TIMESTAMPTZ" => "DATETIME",
        "TEXT" | "LONGTEXT" | "MEDIUMTEXT" | "JSON" | "JSONB" => "STRING",
        _ => "VARCHAR(65533)",
    }
}

fn format_debezium_topic(prefix: &str, ds_type: &str, db: &str, table: &str) -> String {
    if ds_type.eq_ignore_ascii_case("postgresql") || ds_type.eq_ignore_ascii_case("opengauss") {
        format!("{}.public.{}", prefix, table)
    } else {
        format!("{}.{}.{}", prefix, db, table)
    }
}


fn json_str(val: &Value, keys: &[&str]) -> Option<String> {
    for k in keys {
        if let Some(s) = val.get(*k).and_then(Value::as_str) {
            let t = s.trim();
            if !t.is_empty() {
                return Some(t.to_string());
            }
        }
    }
    None
}

/// 后台 CDC 状态巡检任务（在 `data-core` 启动后由 Tokio 托管，支持优雅停机退出）。
pub async fn run_cdc_monitor_loop(
    engine: Arc<CdcAndStreamSyncEngine>,
    db: MySqlPool,
    poll_secs: u64,
    mut shutdown: tokio::sync::watch::Receiver<bool>,
) {
    let mut ticker = tokio::time::interval(Duration::from_secs(poll_secs.max(10)));
    loop {
        tokio::select! {
            _ = ticker.tick() => {
                let tasks: Vec<DwSyncTask> = sqlx::query_as(
                    "SELECT * FROM dw_sync_task WHERE COALESCE(deleted, 0) = 0 AND UPPER(COALESCE(sync_mode, '')) = 'CDC' AND UPPER(COALESCE(status, '')) = 'RUNNING'",
                )
                .fetch_all(&db)
                .await
                .unwrap_or_default();

                for task in tasks {
                    let _ = engine.poll_cdc_job_status(&task).await;
                }
            }
            _ = shutdown.changed() => {
                if *shutdown.borrow() {
                    tracing::info!("CDC monitor loop received shutdown signal, exiting cleanly");
                    break;
                }
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn debezium_config_includes_delete_rewrite_and_exclude_columns_smt() {
        let task = DwSyncTask {
            id: 42,
            name: "orders_cdc".to_string(),
            source_datasource_id: 10,
            source_table: "orders".to_string(),
            target_table: "ods_orders".to_string(),
            sync_mode: Some("CDC".to_string()),
            cron_expression: None,
            seatunnel_job_id: None,
            status: Some("IDLE".to_string()),
            last_sync_time: None,
            sync_count: None,
            error_message: None,
            incremental_column: None,
            last_watermark: None,
            exclude_columns: Some("secret_note, raw_payload".to_string()),
            create_by: None,
            create_time: None,
            update_time: None,
            deleted: Some(0),
        };
        let src = json!({
            "host": "10.0.0.12",
            "port": 3306,
            "database": "shop",
            "username": "cdc_user",
            "password": "pw"
        });
        let excluded = CdcAndStreamSyncEngine::parse_exclude_columns(task.exclude_columns.as_deref());
        let cfg = build_debezium_connector_config(&task, "mysql", &src, "dw_cdc_42", "redpanda:9092", &excluded).unwrap();
        assert_eq!(cfg["transforms"], "unwrap,dropCols");
        assert_eq!(cfg["transforms.unwrap.delete.handling.mode"], "rewrite");
        assert_eq!(cfg["transforms.dropCols.exclude"], "secret_note,raw_payload");
    }

    #[test]
    fn routine_load_sql_enables_delete_sign_merge() {
        let sql = build_routine_load_sql(
            "datahub",
            "dw_rl_42",
            "ods_orders",
            "dw_cdc_42.shop.orders",
            "redpanda:9092",
            &["id".to_string(), "amount".to_string()],
        )
        .unwrap();
        assert!(sql.contains("WITH MERGE"));
        assert!(sql.contains("DELETE ON `__op` = 'd'"));
        assert!(sql.contains("COLUMNS(`id`, `amount`, `__op`)"));
    }

    #[test]
    fn ddl_translator_handles_add_drop_and_respects_exclude_columns() {
        let excluded = vec!["secret_note".to_string()];
        let add_ok = translate_ddl_for_doris(
            "datahub",
            "ods_orders",
            "ALTER TABLE orders ADD COLUMN vip_level INT NOT NULL",
            &excluded,
        )
        .unwrap();
        assert_eq!(
            add_ok.as_deref(),
            Some("ALTER TABLE `datahub`.`ods_orders` ADD COLUMN `vip_level` INT NULL")
        );

        let add_excluded = translate_ddl_for_doris(
            "datahub",
            "ods_orders",
            "ALTER TABLE orders ADD COLUMN secret_note TEXT",
            &excluded,
        )
        .unwrap();
        assert!(add_excluded.is_none());

        let drop_ok = translate_ddl_for_doris(
            "datahub",
            "ods_orders",
            "ALTER TABLE orders DROP COLUMN legacy_flag",
            &excluded,
        )
        .unwrap();
        assert_eq!(
            drop_ok.as_deref(),
            Some("ALTER TABLE `datahub`.`ods_orders` DROP COLUMN `legacy_flag`")
        );
    }
}
