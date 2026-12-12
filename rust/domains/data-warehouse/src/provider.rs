//! 动态数据源连接池管理（MySQL / Doris / MariaDB / StarRocks）、API 数据源抓取、
//! 以及 Excel（`.xlsx`）解析与导出工具。

use crate::config::DataWarehouseDomainConfig;
use crate::models::{CheckResult, FieldInfo, QueryResult, TableInfo};
use crate::sql_guard::BiSqlValidator;
use calamine::{Data, Reader, Xlsx};
use gateway_kernel::GatewayError;
use moka::future::Cache;
use reqwest::header::{HeaderMap, HeaderName, HeaderValue};
use rust_xlsxwriter::{Format, Workbook};
use serde_json::{json, Map, Value};
use sha2::{Digest, Sha256};
use sqlx::mysql::{MySqlConnectOptions, MySqlPoolOptions, MySqlRow};
use sqlx::{Column, MySqlPool, Row, TypeInfo, ValueRef};
use std::collections::{HashMap, HashSet};
use std::io::Cursor;
use std::str::FromStr;
use std::sync::Arc;
use std::time::Duration;

#[derive(Clone)]
pub struct DatasourceProvider {
    pools: Cache<String, MySqlPool>,
    doris_pool: Option<MySqlPool>,
    http: reqwest::Client,
    cfg: Arc<DataWarehouseDomainConfig>,
}

impl DatasourceProvider {
    pub fn new(cfg: Arc<DataWarehouseDomainConfig>, doris_pool: Option<MySqlPool>) -> Self {
        let http = admin_infra::build_http_client(cfg.api_timeout_seconds.max(5));
        let pools = Cache::builder()
            .max_capacity(64)
            .time_to_idle(Duration::from_secs(600))
            .async_eviction_listener(|_k: Arc<String>, pool: MySqlPool, _cause| {
                Box::pin(async move {
                    pool.close().await;
                })
            })
            .build();
        Self {
            pools,
            doris_pool,
            http,
            cfg,
        }
    }

    pub fn doris_pool(&self) -> Option<&MySqlPool> {
        self.doris_pool.as_ref()
    }

    pub fn http_client(&self) -> &reqwest::Client {
        &self.http
    }

    /// 根据数据源类型与解密后的 JSON 配置获取或创建动态 MySQL 协议连接池。
    pub async fn get_pool(
        &self,
        ds_type: &str,
        decrypted_config_json: &str,
    ) -> Result<MySqlPool, GatewayError> {
        let cfg_val: Value = serde_json::from_str(decrypted_config_json)
            .map_err(|e| GatewayError::BadRequest(format!("数据源配置 JSON 格式非法: {}", e)))?;

        if ds_type.eq_ignore_ascii_case("doris")
            && cfg_val.get("host").and_then(Value::as_str).unwrap_or("").is_empty()
        {
            if let Some(p) = &self.doris_pool {
                return Ok(p.clone());
            }
        }

        let raw_host = json_str(&cfg_val, &["host", "hostname", "ip"])
            .ok_or_else(|| GatewayError::BadRequest("数据源配置缺少 host".to_string()))?;
        let raw_port = json_u16(&cfg_val, &["port"]).unwrap_or(if ds_type.eq_ignore_ascii_case("doris") {
            9030
        } else {
            3306
        });
        let (host, port) = resolve_local_docker_endpoint(&raw_host, raw_port);
        let database = json_str(&cfg_val, &["dataBase", "database", "db", "schema"]).unwrap_or_default();
        let username = json_str(&cfg_val, &["username", "user"]).unwrap_or_else(|| "root".to_string());
        let password = json_str(&cfg_val, &["password", "pass"]).unwrap_or_default();

        let pw_hash: String = Sha256::digest(password.as_bytes())
            .iter()
            .take(8)
            .map(|b| format!("{:02x}", b))
            .collect();
        let cache_key = format!(
            "{}://{}:{}@{}:{}/{}",
            ds_type.to_ascii_lowercase(),
            username,
            pw_hash,
            host,
            port,
            database
        );
        if let Some(existing) = self.pools.get(&cache_key).await {
            return Ok(existing);
        }

        let mut opts = MySqlConnectOptions::new()
            .host(&host)
            .port(port)
            .username(&username)
            .password(&password)
            .pipes_as_concat(false)
            .no_engine_substitution(false);
        if !database.is_empty() {
            opts = opts.database(&database);
        }

        let is_doris = ds_type.eq_ignore_ascii_case("doris");
        let pool = MySqlPoolOptions::new()
            .max_connections(if is_doris { 16 } else { 5 })
            .test_before_acquire(!is_doris)
            .acquire_timeout(Duration::from_secs(self.cfg.query_timeout_seconds.clamp(5, 30)))
            .connect_with(opts)
            .await
            .map_err(|e| GatewayError::BadRequest(format!("数据源连接失败: {}", e)))?;

        self.pools.insert(cache_key, pool.clone()).await;
        Ok(pool)
    }

    pub async fn check_connection(
        &self,
        ds_type: &str,
        decrypted_config_json: &str,
    ) -> CheckResult {
        if ds_type.eq_ignore_ascii_case("api") {
            return match self.fetch_api_data(decrypted_config_json, Some(1)).await {
                Ok((cols, rows)) => CheckResult {
                    success: true,
                    message: format!("API 连接成功，识别 {} 列，采样 {} 行", cols.len(), rows.len()),
                    version: Some("HTTP/JSON".to_string()),
                },
                Err(e) => CheckResult {
                    success: false,
                    message: e.to_string(),
                    version: None,
                },
            };
        }
        if ds_type.eq_ignore_ascii_case("excel") {
            return CheckResult {
                success: true,
                message: "Excel 数据源校验通过".to_string(),
                version: Some("XLSX".to_string()),
            };
        }

        match self.get_pool(ds_type, decrypted_config_json).await {
            Ok(pool) => match sqlx::raw_sql("SELECT VERSION()").fetch_one(&pool).await {
                Ok(row) => CheckResult {
                    success: true,
                    message: "连接成功".to_string(),
                    version: col_text(&row, 0),
                },
                Err(e) => CheckResult {
                    success: false,
                    message: format!("连接探活失败: {}", e),
                    version: None,
                },
            },
            Err(e) => CheckResult {
                success: false,
                message: e.to_string(),
                version: None,
            },
        }
    }

    pub async fn list_tables(
        &self,
        ds_type: &str,
        decrypted_config_json: &str,
    ) -> Result<Vec<TableInfo>, GatewayError> {
        if ds_type.eq_ignore_ascii_case("api") {
            let cfg_val: Value = serde_json::from_str(decrypted_config_json).unwrap_or(Value::Null);
            let mut out = Vec::new();
            if let Some(arr) = cfg_val.get("apiList").and_then(Value::as_array) {
                for (i, item) in arr.iter().enumerate() {
                    let name = json_str(item, &["name", "tableName", "id"])
                        .unwrap_or_else(|| format!("api_table_{}", i + 1));
                    let comment = json_str(item, &["description", "url"]);
                    out.push(TableInfo { name, comment });
                }
            } else {
                let name = json_str(&cfg_val, &["tableName", "name"]).unwrap_or_else(|| "api_data".to_string());
                let comment = json_str(&cfg_val, &["url"]);
                out.push(TableInfo { name, comment });
            }
            return Ok(out);
        }
        if ds_type.eq_ignore_ascii_case("excel") {
            let cfg_val: Value = serde_json::from_str(decrypted_config_json).unwrap_or(Value::Null);
            let name = json_str(&cfg_val, &["dorisTable", "tableName", "name"])
                .unwrap_or_else(|| "excel_sheet".to_string());
            return Ok(vec![TableInfo {
                name,
                comment: json_str(&cfg_val, &["fileName"]),
            }]);
        }

        let pool = self.get_pool(ds_type, decrypted_config_json).await?;
        let cfg_val: Value = serde_json::from_str(decrypted_config_json).unwrap_or(Value::Null);
        let db_name = json_str(&cfg_val, &["dataBase", "database", "db", "schema"]);

        let rows = if ds_type.eq_ignore_ascii_case("doris") {
            let sql = if let Some(db) = db_name.filter(|s| !s.is_empty()) {
                let safe_db = BiSqlValidator::require_safe_ident(&db)?;
                format!(
                    "SELECT TABLE_NAME, TABLE_COMMENT FROM information_schema.TABLES WHERE TABLE_SCHEMA = '{}' ORDER BY TABLE_NAME",
                    safe_db
                )
            } else {
                "SELECT TABLE_NAME, TABLE_COMMENT FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() ORDER BY TABLE_NAME".to_string()
            };
            sqlx::raw_sql(&sql).fetch_all(&pool).await
        } else if let Some(db) = db_name.filter(|s| !s.is_empty()) {
            sqlx::query(
                "SELECT TABLE_NAME, TABLE_COMMENT FROM information_schema.TABLES WHERE TABLE_SCHEMA = ? ORDER BY TABLE_NAME",
            )
            .bind(db)
            .fetch_all(&pool)
            .await
        } else {
            sqlx::query(
                "SELECT TABLE_NAME, TABLE_COMMENT FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() ORDER BY TABLE_NAME",
            )
            .fetch_all(&pool)
            .await
        }
        .map_err(|e| GatewayError::Internal(format!("查询表列表失败: {}", e)))?;

        Ok(rows
            .into_iter()
            .map(|r| {
                let name = col_text(&r, 0).unwrap_or_default();
                let comment = col_text(&r, 1);
                TableInfo { name, comment }
            })
            .collect())
    }

    pub async fn list_table_fields(
        &self,
        ds_type: &str,
        decrypted_config_json: &str,
        table_name: &str,
    ) -> Result<Vec<FieldInfo>, GatewayError> {
        if ds_type.eq_ignore_ascii_case("api") {
            let (cols, rows) = self
                .fetch_api_data_for_table(decrypted_config_json, Some(table_name), Some(5))
                .await?;
            let first = rows.first();
            return Ok(cols
                .into_iter()
                .map(|c| {
                    let inferred = first
                        .and_then(|r| r.get(&c))
                        .map(infer_json_sql_type)
                        .unwrap_or("VARCHAR");
                    FieldInfo {
                        name: c,
                        field_type: inferred.to_string(),
                        comment: None,
                        primary_key: false,
                    }
                })
                .collect());
        }

        let pool = self.get_pool(ds_type, decrypted_config_json).await?;
        let safe_table = BiSqlValidator::require_safe_ident(table_name)?;
        let cfg_val: Value = serde_json::from_str(decrypted_config_json).unwrap_or(Value::Null);
        let db_name = json_str(&cfg_val, &["dataBase", "database", "db", "schema"]);

        let rows = if ds_type.eq_ignore_ascii_case("doris") {
            let sql = if let Some(db) = db_name.filter(|s| !s.is_empty()) {
                let safe_db = BiSqlValidator::require_safe_ident(&db)?;
                format!(
                    "SELECT COLUMN_NAME, DATA_TYPE, COLUMN_COMMENT, COLUMN_KEY \
                     FROM information_schema.COLUMNS \
                     WHERE TABLE_SCHEMA = '{}' AND TABLE_NAME = '{}' \
                     ORDER BY ORDINAL_POSITION",
                    safe_db, safe_table
                )
            } else {
                format!(
                    "SELECT COLUMN_NAME, DATA_TYPE, COLUMN_COMMENT, COLUMN_KEY \
                     FROM information_schema.COLUMNS \
                     WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = '{}' \
                     ORDER BY ORDINAL_POSITION",
                    safe_table
                )
            };
            sqlx::raw_sql(&sql).fetch_all(&pool).await
        } else if let Some(db) = db_name.filter(|s| !s.is_empty()) {
            sqlx::query(
                "SELECT COLUMN_NAME, DATA_TYPE, COLUMN_COMMENT, COLUMN_KEY \
                 FROM information_schema.COLUMNS \
                 WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ? \
                 ORDER BY ORDINAL_POSITION",
            )
            .bind(db)
            .bind(&safe_table)
            .fetch_all(&pool)
            .await
        } else {
            sqlx::query(
                "SELECT COLUMN_NAME, DATA_TYPE, COLUMN_COMMENT, COLUMN_KEY \
                 FROM information_schema.COLUMNS \
                 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? \
                 ORDER BY ORDINAL_POSITION",
            )
            .bind(&safe_table)
            .fetch_all(&pool)
            .await
        }
        .map_err(|e| GatewayError::Internal(format!("查询表字段失败: {}", e)))?;

        Ok(rows
            .into_iter()
            .map(|r| {
                let name = col_text(&r, 0).unwrap_or_default();
                let field_type = col_text(&r, 1).unwrap_or_else(|| "VARCHAR".to_string());
                let comment = col_text(&r, 2);
                let key = col_text(&r, 3).unwrap_or_default();
                FieldInfo {
                    name,
                    field_type: field_type.to_ascii_uppercase(),
                    comment,
                    primary_key: key.eq_ignore_ascii_case("PRI"),
                }
            })
            .collect())
    }

    pub async fn execute_select(
        &self,
        pool: &MySqlPool,
        sql: &str,
        default_limit: Option<i32>,
    ) -> Result<QueryResult, GatewayError> {
        BiSqlValidator::validate(sql)?;
        let final_sql = if let Some(lim) = default_limit {
            if !BiSqlValidator::has_outer_limit(sql) {
                format!("{} LIMIT {}", sql.trim().trim_end_matches(';'), lim.max(1))
            } else {
                sql.trim().trim_end_matches(';').to_string()
            }
        } else {
            sql.trim().trim_end_matches(';').to_string()
        };

        let timeout = Duration::from_secs(self.cfg.query_timeout_seconds.max(5));
        let rows = tokio::time::timeout(timeout, sqlx::raw_sql(&final_sql).fetch_all(pool))
            .await
            .map_err(|_| GatewayError::Internal("SQL 查询超时".to_string()))?
            .map_err(|e| GatewayError::BadRequest(format!("SQL 执行失败: {}", e)))?;

        Ok(rows_to_query_result(&rows, Some(final_sql)))
    }

    pub async fn execute_explain(
        &self,
        pool: &MySqlPool,
        sql: &str,
    ) -> Result<Vec<HashMap<String, Value>>, GatewayError> {
        BiSqlValidator::validate(sql)?;
        let explain_sql = format!("EXPLAIN {}", sql.trim().trim_end_matches(';'));
        let rows = sqlx::raw_sql(&explain_sql)
            .fetch_all(pool)
            .await
            .map_err(|e| GatewayError::BadRequest(format!("EXPLAIN 执行失败: {}", e)))?;
        Ok(rows_to_query_result(&rows, None).rows)
    }

    pub async fn fetch_api_data(
        &self,
        decrypted_config_json: &str,
        limit: Option<usize>,
    ) -> Result<(Vec<String>, Vec<HashMap<String, Value>>), GatewayError> {
        self.fetch_api_data_for_table(decrypted_config_json, None, limit)
            .await
    }

    pub async fn fetch_api_data_for_table(
        &self,
        decrypted_config_json: &str,
        table_name: Option<&str>,
        limit: Option<usize>,
    ) -> Result<(Vec<String>, Vec<HashMap<String, Value>>), GatewayError> {
        let cfg_val: Value = serde_json::from_str(decrypted_config_json)
            .map_err(|e| GatewayError::BadRequest(format!("API 数据源配置 JSON 非法: {}", e)))?;

        let target = if let Some(arr) = cfg_val.get("apiList").and_then(Value::as_array) {
            if let Some(tname) = table_name.map(str::trim).filter(|s| !s.is_empty()) {
                arr.iter()
                    .enumerate()
                    .find(|(i, item)| {
                        let item_name = json_str(item, &["name", "tableName", "id"])
                            .unwrap_or_else(|| format!("api_table_{}", i + 1));
                        item_name == tname
                    })
                    .map(|(_, item)| item)
                    .ok_or_else(|| {
                        GatewayError::NotFound(format!("API 数据源未找到表: {}", tname))
                    })?
            } else if let Some(first) = arr.first() {
                first
            } else {
                &cfg_val
            }
        } else {
            &cfg_val
        };

        self.fetch_api_target(target, limit).await
    }

    pub async fn fetch_api_target(
        &self,
        target: &Value,
        limit: Option<usize>,
    ) -> Result<(Vec<String>, Vec<HashMap<String, Value>>), GatewayError> {

        let url = json_str(target, &["url", "apiUrl"])
            .ok_or_else(|| GatewayError::BadRequest("API 数据源缺少 url".to_string()))?;
        validate_api_url(&url)?;
        let method = json_str(target, &["method"]).unwrap_or_else(|| "GET".to_string()).to_ascii_uppercase();

        let mut headers = HeaderMap::new();
        if let Some(h_arr) = target.get("headers").and_then(Value::as_array) {
            for item in h_arr {
                if let (Some(k), Some(v)) = (json_str(item, &["name", "key"]), json_str(item, &["value"])) {
                    if let (Ok(hn), Ok(hv)) = (HeaderName::from_str(&k), HeaderValue::from_str(&v)) {
                        headers.insert(hn, hv);
                    }
                }
            }
        } else if let Some(h_obj) = target.get("headers").and_then(Value::as_object) {
            for (k, v) in h_obj {
                if let Some(vs) = v.as_str() {
                    if let (Ok(hn), Ok(hv)) = (HeaderName::from_str(k), HeaderValue::from_str(vs)) {
                        headers.insert(hn, hv);
                    }
                }
            }
        }

        let req = match method.as_str() {
            "POST" => {
                let mut b = self.http.post(&url).headers(headers);
                if let Some(body) = target.get("body") {
                    if let Some(s) = body.as_str() {
                        b = b.header("Content-Type", "application/json").body(s.to_string());
                    } else if !body.is_null() {
                        b = b.json(body);
                    }
                }
                b
            }
            _ => self.http.get(&url).headers(headers),
        };

        let resp = req
            .send()
            .await
            .map_err(|e| GatewayError::BadRequest(format!("API 请求失败: {}", e)))?;
        if !resp.status().is_success() {
            return Err(GatewayError::BadRequest(format!(
                "API 返回非成功状态码: {}",
                resp.status()
            )));
        }
        let payload: Value = resp
            .json()
            .await
            .map_err(|e| GatewayError::BadRequest(format!("API 响应非合法 JSON: {}", e)))?;

        let data_path = json_str(target, &["dataPath", "jsonPath"]);
        let extracted = extract_by_path(&payload, data_path.as_deref());
        let records = match extracted {
            Value::Array(arr) => arr,
            Value::Object(map) => {
                if let Some(Value::Array(arr)) = map.get("data").or_else(|| map.get("records")).or_else(|| map.get("list")) {
                    arr.clone()
                } else {
                    vec![Value::Object(map)]
                }
            }
            other => vec![json!({ "value": other })],
        };

        let max_rows = limit.unwrap_or(records.len()).min(records.len());
        let mut col_set: HashSet<String> = HashSet::new();
        let mut cols: Vec<String> = Vec::new();
        let mut out_rows = Vec::with_capacity(max_rows);

        for item in records.into_iter().take(max_rows) {
            let mut row = HashMap::new();
            match item {
                Value::Object(map) => {
                    for (k, v) in map {
                        if col_set.insert(k.clone()) {
                            cols.push(k.clone());
                        }
                        row.insert(k, v);
                    }
                }
                v => {
                    if col_set.insert("value".to_string()) {
                        cols.push("value".to_string());
                    }
                    row.insert("value".to_string(), v);
                }
            }
            out_rows.push(row);
        }

        Ok((cols, out_rows))
    }
}

pub fn rows_to_query_result(rows: &[MySqlRow], sql: Option<String>) -> QueryResult {
    let fields: Vec<FieldInfo> = rows
        .first()
        .map(|r| {
            r.columns()
                .iter()
                .map(|c| FieldInfo {
                    name: c.name().to_string(),
                    field_type: c.type_info().name().to_ascii_uppercase(),
                    comment: None,
                    primary_key: false,
                })
                .collect()
        })
        .unwrap_or_default();
    let columns: Vec<String> = fields.iter().map(|f| f.name.clone()).collect();

    let mut out_rows = Vec::with_capacity(rows.len());
    for row in rows {
        let mut map = HashMap::with_capacity(columns.len());
        for (idx, col) in row.columns().iter().enumerate() {
            let val = extract_mysql_cell(row, idx, col.type_info().name());
            map.insert(col.name().to_string(), val);
        }
        out_rows.push(map);
    }

    let total = out_rows.len() as i64;
    QueryResult {
        columns,
        fields,
        rows: out_rows,
        total,
        sql,
    }
}

pub fn extract_mysql_cell(row: &MySqlRow, idx: usize, type_name: &str) -> Value {
    if let Ok(raw) = row.try_get_raw(idx) {
        if raw.is_null() {
            return Value::Null;
        }
    }
    let upper = type_name.to_ascii_uppercase();
    if upper.contains("DECIMAL") || upper.contains("NUMERIC") {
        if let Ok(s) = row.try_get::<String, _>(idx) {
            return Value::String(s);
        }
        if let Ok(b) = row.try_get::<Vec<u8>, _>(idx) {
            let txt = String::from_utf8_lossy(&b).trim().to_string();
            if !txt.is_empty() {
                return Value::String(txt);
            }
        }
        if let Ok(v) = row.try_get::<f64, _>(idx) {
            return json!(v);
        }
    }
    if upper.contains("INT") && !upper.contains("UNSIGNED") {
        if let Ok(v) = row.try_get::<i64, _>(idx) {
            return json!(v);
        }
    }
    if upper.contains("INT") && upper.contains("UNSIGNED") {
        if let Ok(v) = row.try_get::<u64, _>(idx) {
            return json!(v);
        }
    }
    if upper.contains("DOUBLE") || upper.contains("FLOAT") {
        if let Ok(v) = row.try_get::<f64, _>(idx) {
            return json!(v);
        }
    }
    if upper.contains("BOOL") || upper == "BIT" {
        if let Ok(v) = row.try_get::<bool, _>(idx) {
            return json!(v);
        }
    }
    if upper.contains("DATETIME") || upper.contains("TIMESTAMP") {
        if let Ok(v) = row.try_get::<chrono::NaiveDateTime, _>(idx) {
            return json!(v.format("%Y-%m-%d %H:%M:%S").to_string());
        }
    }
    if upper == "DATE" {
        if let Ok(v) = row.try_get::<chrono::NaiveDate, _>(idx) {
            return json!(v.format("%Y-%m-%d").to_string());
        }
    }
    if upper == "JSON" {
        if let Ok(v) = row.try_get::<Value, _>(idx) {
            return v;
        }
    }
    if let Ok(s) = row.try_get::<String, _>(idx) {
        return Value::String(s);
    }
    if let Ok(v) = row.try_get::<i64, _>(idx) {
        return json!(v);
    }
    if let Ok(v) = row.try_get::<f64, _>(idx) {
        return json!(v);
    }
    if let Ok(b) = row.try_get::<Vec<u8>, _>(idx) {
        return Value::String(String::from_utf8_lossy(&b).to_string());
    }
    Value::Null
}

pub fn parse_excel_xlsx(bytes: &[u8]) -> Result<(Vec<String>, Vec<Vec<String>>), GatewayError> {
    let cursor = Cursor::new(bytes);
    let mut wb: Xlsx<_> = Xlsx::new(cursor)
        .map_err(|e| GatewayError::BadRequest(format!("Excel 文件解析失败（仅支持 .xlsx）: {}", e)))?;
    let sheet_name = wb
        .sheet_names()
        .first()
        .cloned()
        .ok_or_else(|| GatewayError::BadRequest("Excel 工作簿为空".to_string()))?;
    let range = wb
        .worksheet_range(&sheet_name)
        .map_err(|e| GatewayError::BadRequest(format!("读取工作表失败: {}", e)))?;

    let mut iter = range.rows();
    let header_row = iter
        .next()
        .ok_or_else(|| GatewayError::BadRequest("Excel 缺少表头行".to_string()))?;
    let headers: Vec<String> = header_row
        .iter()
        .enumerate()
        .map(|(i, c)| {
            let s = cell_to_string(c);
            if s.trim().is_empty() {
                format!("col_{}", i + 1)
            } else {
                s.trim().to_string()
            }
        })
        .collect();

    let mut data_rows = Vec::new();
    for row in iter {
        let vals: Vec<String> = (0..headers.len())
            .map(|i| row.get(i).map(cell_to_string).unwrap_or_default())
            .collect();
        if vals.iter().all(|v| v.trim().is_empty()) {
            continue;
        }
        data_rows.push(vals);
    }
    Ok((headers, data_rows))
}

fn cell_to_string(cell: &Data) -> String {
    match cell {
        Data::Empty => String::new(),
        Data::String(s) => s.clone(),
        Data::Float(f) => {
            if f.fract() == 0.0 {
                format!("{}", *f as i64)
            } else {
                f.to_string()
            }
        }
        Data::Int(i) => i.to_string(),
        Data::Bool(b) => b.to_string(),
        Data::DateTime(dt) => dt.to_string(),
        Data::DateTimeIso(s) => s.clone(),
        Data::DurationIso(s) => s.clone(),
        Data::Error(e) => format!("{:?}", e),
    }
}

pub fn build_excel_bytes(
    sheet_name: &str,
    columns: &[String],
    rows: &[HashMap<String, Value>],
) -> Result<Vec<u8>, GatewayError> {
    let mut wb = Workbook::new();
    let sheet = wb.add_worksheet();
    let _ = sheet.set_name(sheet_name);
    let bold = Format::new().set_bold();

    for (c, col_name) in columns.iter().enumerate() {
        sheet
            .write_string_with_format(0, c as u16, col_name, &bold)
            .map_err(|e| GatewayError::Internal(format!("写入 Excel 表头失败: {}", e)))?;
    }
    for (r, row) in rows.iter().enumerate() {
        for (c, col_name) in columns.iter().enumerate() {
            let text = match row.get(col_name) {
                None | Some(Value::Null) => String::new(),
                Some(Value::String(s)) => s.clone(),
                Some(v) => v.to_string(),
            };
            sheet
                .write_string((r + 1) as u32, c as u16, &text)
                .map_err(|e| GatewayError::Internal(format!("写入 Excel 数据失败: {}", e)))?;
        }
    }

    wb.save_to_buffer()
        .map_err(|e| GatewayError::Internal(format!("生成 Excel 字节流失败: {}", e)))
}

pub fn build_import_template_bytes() -> Result<Vec<u8>, GatewayError> {
    let cols = vec![
        "order_id".to_string(),
        "customer_name".to_string(),
        "amount".to_string(),
        "order_date".to_string(),
    ];
    let mut sample = HashMap::new();
    sample.insert("order_id".to_string(), json!("ORD-10001"));
    sample.insert("customer_name".to_string(), json!("示例客户"));
    sample.insert("amount".to_string(), json!(1280.5));
    sample.insert("order_date".to_string(), json!("2026-01-01"));
    build_excel_bytes("template", &cols, &[sample])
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

fn json_u16(val: &Value, keys: &[&str]) -> Option<u16> {
    for k in keys {
        if let Some(v) = val.get(*k) {
            if let Some(n) = v.as_u64() {
                return u16::try_from(n).ok();
            }
            if let Some(s) = v.as_str() {
                if let Ok(n) = s.trim().parse::<u16>() {
                    return Some(n);
                }
            }
        }
    }
    None
}

fn extract_by_path(root: &Value, path: Option<&str>) -> Value {
    let Some(p) = path.map(str::trim).filter(|s| !s.is_empty()) else {
        return root.clone();
    };
    let clean = p.trim_start_matches('$').trim_start_matches('.');
    let mut cur = root;
    for seg in clean.split('.').filter(|s| !s.is_empty()) {
        if let Some(next) = cur.get(seg) {
            cur = next;
        } else {
            return Value::Array(vec![]);
        }
    }
    cur.clone()
}

fn infer_json_sql_type(v: &Value) -> &'static str {
    match v {
        Value::Number(n) if n.is_i64() || n.is_u64() => "BIGINT",
        Value::Number(_) => "DOUBLE",
        Value::Bool(_) => "BOOLEAN",
        Value::Object(_) | Value::Array(_) => "JSON",
        _ => "VARCHAR",
    }
}

/// 合并更新配置 JSON：若新配置中的敏感字段值为 `******`，则保留旧密文中的原值。
pub fn merge_masked_secrets(old_decrypted: &str, new_raw: &str) -> String {
    let Ok(old_v) = serde_json::from_str::<Value>(old_decrypted) else {
        return new_raw.to_string();
    };
    let Ok(mut new_v) = serde_json::from_str::<Value>(new_raw) else {
        return new_raw.to_string();
    };
    merge_value_recursive(&old_v, &mut new_v);
    serde_json::to_string(&new_v).unwrap_or_else(|_| new_raw.to_string())
}

fn merge_value_recursive(old: &Value, new: &mut Value) {
    if let (Value::Object(old_map), Value::Object(new_map)) = (old, new) {
        for (k, nv) in new_map.iter_mut() {
            if let Some(ov) = old_map.get(k) {
                match nv {
                    Value::String(s) if !s.is_empty() && s.chars().all(|c| c == '*') => {
                        *nv = ov.clone();
                    }
                    Value::Object(_) => merge_value_recursive(ov, nv),
                    _ => {}
                }
            }
        }
    }
}

pub fn config_value_to_string(v: &Value) -> String {
    match v {
        Value::String(s) => s.clone(),
        other => serde_json::to_string(other).unwrap_or_else(|_| "{}".to_string()),
    }
}

pub fn sanitize_doris_column_name(raw: &str, idx: usize) -> String {
    let cleaned: String = raw
        .chars()
        .map(|c| if c.is_ascii_alphanumeric() || c == '_' { c } else { '_' })
        .collect();
    let trimmed = cleaned.trim_matches('_');
    if trimmed.is_empty() || trimmed.chars().next().map(|c| c.is_ascii_digit()).unwrap_or(false) {
        format!("col_{}", idx + 1)
    } else {
        trimmed.to_ascii_lowercase()
    }
}

pub fn make_json_map(pairs: &[(&str, Value)]) -> Value {
    let mut m = Map::new();
    for (k, v) in pairs {
        m.insert((*k).to_string(), v.clone());
    }
    Value::Object(m)
}

pub fn validate_outbound_host(host: &str) -> Result<(), GatewayError> {
    let trimmed = host.trim().trim_matches(|c| c == '[' || c == ']');
    if trimmed.is_empty() {
        return Err(GatewayError::BadRequest("目标主机不能为空".to_string()));
    }
    let low = trimmed.to_ascii_lowercase();
    if low == "0.0.0.0"
        || low == "::"
        || low == "169.254.169.254"
        || low.starts_with("169.254.")
        || low.starts_with("fe80:")
        || low == "metadata.google.internal"
    {
        return Err(GatewayError::BadRequest(format!(
            "禁止连接云元数据或链路本地地址: {}",
            host
        )));
    }
    Ok(())
}

pub fn validate_api_url(url: &str) -> Result<(), GatewayError> {
    let parsed = reqwest::Url::parse(url)
        .map_err(|e| GatewayError::BadRequest(format!("API URL 格式非法: {}", e)))?;
    match parsed.scheme() {
        "http" | "https" => {}
        other => {
            return Err(GatewayError::BadRequest(format!(
                "API 数据源仅允许 http/https 协议，拒绝: {}",
                other
            )));
        }
    }
    let host = parsed
        .host_str()
        .ok_or_else(|| GatewayError::BadRequest("API URL 缺少主机名".to_string()))?;
    validate_outbound_host(host)
}

fn col_text(r: &MySqlRow, idx: usize) -> Option<String> {
    if let Ok(Some(s)) = r.try_get::<Option<String>, _>(idx) {
        return Some(s);
    }
    if let Ok(Some(bytes)) = r.try_get::<Option<Vec<u8>>, _>(idx) {
        return Some(String::from_utf8_lossy(&bytes).into_owned());
    }
    None
}

fn parse_mysql_url_host_port(url: &str) -> Option<(String, u16)> {
    let after_at = url.split('@').nth(1)?;
    let host_port = after_at.split('/').next()?;
    let (h, p) = host_port.rsplit_once(':')?;
    let port = p.parse::<u16>().ok()?;
    let host = h.trim().trim_matches(|c| c == '[' || c == ']').to_string();
    if host.is_empty() {
        return None;
    }
    Some((host, port))
}

fn resolve_local_docker_endpoint(host: &str, port: u16) -> (String, u16) {
    let low = host.trim().to_ascii_lowercase();
    if low == "mysql" && port == 3306 {
        for var in ["DW_DATABASE_URL", "DATABASE_URL"] {
            if let Ok(url) = std::env::var(var) {
                if let Some((eh, ep)) = parse_mysql_url_host_port(&url) {
                    if eh == "127.0.0.1" || eh.eq_ignore_ascii_case("localhost") {
                        return (eh, ep);
                    }
                }
            }
        }
    } else if low == "doris-fe" && port == 9030 {
        if let Ok(url) = std::env::var("DORIS_URL") {
            if let Some((eh, ep)) = parse_mysql_url_host_port(&url) {
                if eh == "127.0.0.1" || eh.eq_ignore_ascii_case("localhost") {
                    return (eh, ep);
                }
            }
        }
    }
    (host.to_string(), port)
}
