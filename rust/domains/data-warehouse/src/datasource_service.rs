//! 数据源管理服务（对应 Java `DatasourceService` / `DatasourceController` 全部 17 个端点）。

use crate::crypto::DatasourceConfigCipher;
use crate::models::{
    CheckResult, DatasourceListQuery, DatasourceRequest, DatasourceVO, DwDatasource, FieldInfo,
    TableInfo,
};
use crate::provider::{
    build_import_template_bytes, config_value_to_string, merge_masked_secrets, parse_excel_xlsx,
    sanitize_doris_column_name, DatasourceProvider,
};
use admin_infra::{next_snowflake_id, PageResult};
use gateway_kernel::GatewayError;
use serde_json::{json, Value};
use sqlx::{MySql, MySqlPool, QueryBuilder};
use std::sync::Arc;

#[derive(Clone)]
pub struct DatasourceService {
    db: MySqlPool,
    cipher: Arc<DatasourceConfigCipher>,
    provider: Arc<DatasourceProvider>,
}

impl DatasourceService {
    pub fn new(
        db: MySqlPool,
        cipher: Arc<DatasourceConfigCipher>,
        provider: Arc<DatasourceProvider>,
    ) -> Self {
        Self {
            db,
            cipher,
            provider,
        }
    }

    pub fn to_vo(&self, row: DwDatasource) -> DatasourceVO {
        DatasourceVO {
            id: row.id,
            name: row.name,
            description: row.description,
            ds_type: row.ds_type,
            configuration: self.cipher.mask_json(&row.configuration),
            status: row.status.unwrap_or_else(|| "UNKNOWN".to_string()),
            version: row.version,
            create_by: row.create_by,
            create_time: row.create_time,
            update_time: row.update_time,
        }
    }

    pub async fn get_raw_entity(&self, id: i64) -> Result<DwDatasource, GatewayError> {
        sqlx::query_as::<_, DwDatasource>(
            "SELECT * FROM dw_datasource WHERE id = ? AND COALESCE(deleted, 0) = 0",
        )
        .bind(id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询数据源失败: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound(format!("数据源不存在: {}", id)))
    }

    pub async fn get_decrypted_config(&self, id: i64) -> Result<(DwDatasource, String), GatewayError> {
        let entity = self.get_raw_entity(id).await?;
        let dec = self.cipher.decrypt_json(&entity.configuration);
        Ok((entity, dec))
    }

    pub async fn list(&self, q: DatasourceListQuery) -> Result<PageResult<DatasourceVO>, GatewayError> {
        let bounds = gateway_kernel::PageBounds::new(
            q.page_num.map(|v| i64::try_from(v).unwrap_or(i64::MAX)),
            q.page_size.map(|v| i64::try_from(v).unwrap_or(i64::MAX)),
            20,
            200,
        );
        let (page_num, page_size, offset) = (bounds.page, bounds.size, bounds.offset);

        let mut count_qb = QueryBuilder::<MySql>::new(
            "SELECT COUNT(*) FROM dw_datasource WHERE COALESCE(deleted, 0) = 0",
        );
        if let Some(t) = q.ds_type.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            count_qb.push(" AND type = ").push_bind(t);
        }
        if let Some(kw) = q.keyword.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            let like = format!("%{}%", gateway_kernel::sql_like_escape(kw));
            count_qb
                .push(" AND (name LIKE ")
                .push_bind(like.clone())
                .push(" ESCAPE '\\\\' OR description LIKE ")
                .push_bind(like)
                .push(" ESCAPE '\\\\')");
        }
        let total: i64 = count_qb
            .build_query_scalar()
            .fetch_one(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("统计数据源失败: {}", e)))?;

        let mut qb = QueryBuilder::<MySql>::new(
            "SELECT * FROM dw_datasource WHERE COALESCE(deleted, 0) = 0",
        );
        if let Some(t) = q.ds_type.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            qb.push(" AND type = ").push_bind(t);
        }
        if let Some(kw) = q.keyword.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            let like = format!("%{}%", gateway_kernel::sql_like_escape(kw));
            qb.push(" AND (name LIKE ")
                .push_bind(like.clone())
                .push(" ESCAPE '\\\\' OR description LIKE ")
                .push_bind(like)
                .push(" ESCAPE '\\\\')");
        }
        qb.push(" ORDER BY create_time DESC, id DESC LIMIT ")
            .push_bind(page_size)
            .push(" OFFSET ")
            .push_bind(offset);

        let rows: Vec<DwDatasource> = qb
            .build_query_as()
            .fetch_all(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("查询数据源分页失败: {}", e)))?;

        let vos = rows.into_iter().map(|r| self.to_vo(r)).collect();
        Ok(PageResult::of(vos, total, page_num, page_size))
    }

    pub async fn get_by_id(&self, id: i64) -> Result<DatasourceVO, GatewayError> {
        let entity = self.get_raw_entity(id).await?;
        Ok(self.to_vo(entity))
    }

    pub async fn detail(&self, id: i64) -> Result<Value, GatewayError> {
        let ds = self.get_raw_entity(id).await?;
        let ref_rows: Vec<(i64, String, String)> = sqlx::query_as(
            "SELECT id, name, type FROM dw_dataset_table WHERE datasource_id = ? AND COALESCE(deleted, 0) = 0 ORDER BY create_time DESC",
        )
        .bind(id)
        .fetch_all(&self.db)
        .await
        .unwrap_or_default();
        let datasets: Vec<Value> = ref_rows
            .into_iter()
            .map(|(did, name, dtype)| json!({ "id": did.to_string(), "name": name, "type": dtype }))
            .collect();
        Ok(json!({
            "id": ds.id.to_string(),
            "name": ds.name,
            "type": ds.ds_type,
            "description": ds.description,
            "status": ds.status,
            "createTime": ds.create_time.map(|t| t.format("%Y-%m-%d %H:%M:%S").to_string()),
            "datasets": datasets,
        }))
    }

    pub async fn add(&self, req: DatasourceRequest, operator: Option<&str>) -> Result<DatasourceVO, GatewayError> {
        if req.name.trim().is_empty() {
            return Err(GatewayError::BadRequest("数据源名称不能为空".to_string()));
        }
        let id = next_snowflake_id();
        let raw_cfg = config_value_to_string(&req.configuration);
        let enc_cfg = self.cipher.encrypt_json(&raw_cfg);

        sqlx::query(
            "INSERT INTO dw_datasource (id, name, description, type, configuration, status, create_by, deleted) \
             VALUES (?, ?, ?, ?, ?, 'UNKNOWN', ?, 0)",
        )
        .bind(id)
        .bind(req.name.trim())
        .bind(req.description.as_deref())
        .bind(req.ds_type.trim())
        .bind(&enc_cfg)
        .bind(operator)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("新增数据源失败: {}", e)))?;

        self.get_by_id(id).await
    }

    pub async fn update(&self, req: DatasourceRequest) -> Result<DatasourceVO, GatewayError> {
        let id = req
            .id
            .ok_or_else(|| GatewayError::BadRequest("更新数据源必须提供 id".to_string()))?;
        let existing = self.get_raw_entity(id).await?;
        let old_dec = self.cipher.decrypt_json(&existing.configuration);
        let new_raw = config_value_to_string(&req.configuration);
        let merged = merge_masked_secrets(&old_dec, &new_raw);
        let enc_cfg = self.cipher.encrypt_json(&merged);

        sqlx::query(
            "UPDATE dw_datasource SET name = ?, description = ?, type = ?, configuration = ?, update_time = NOW() \
             WHERE id = ? AND COALESCE(deleted, 0) = 0",
        )
        .bind(req.name.trim())
        .bind(req.description.as_deref())
        .bind(req.ds_type.trim())
        .bind(&enc_cfg)
        .bind(id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("更新数据源失败: {}", e)))?;

        self.get_by_id(id).await
    }

    pub async fn copy(&self, id: i64, operator: Option<&str>) -> Result<i64, GatewayError> {
        let existing = self.get_raw_entity(id).await?;
        let new_id = next_snowflake_id();
        let copy_name = format!("{}-副本", existing.name);
        sqlx::query(
            "INSERT INTO dw_datasource (id, name, description, type, configuration, status, version, create_by, deleted) \
             VALUES (?, ?, ?, ?, ?, 'UNKNOWN', ?, ?, 0)",
        )
        .bind(new_id)
        .bind(&copy_name)
        .bind(existing.description.as_deref())
        .bind(&existing.ds_type)
        .bind(&existing.configuration)
        .bind(existing.version.as_deref())
        .bind(operator)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("复制数据源失败: {}", e)))?;

        Ok(new_id)
    }

    pub async fn delete(&self, id: i64) -> Result<(), GatewayError> {
        let used: i64 = sqlx::query_scalar(
            "SELECT COUNT(*) FROM dw_dataset_table WHERE datasource_id = ? AND COALESCE(deleted, 0) = 0",
        )
        .bind(id)
        .fetch_one(&self.db)
        .await
        .unwrap_or(0);
        if used > 0 {
            return Err(GatewayError::BadRequest(format!(
                "该数据源下仍有 {} 个数据集引用，无法删除",
                used
            )));
        }

        sqlx::query("UPDATE dw_datasource SET deleted = 1, update_time = NOW() WHERE id = ?")
            .bind(id)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("删除数据源失败: {}", e)))?;
        Ok(())
    }

    pub async fn validate(&self, req: DatasourceRequest) -> Result<CheckResult, GatewayError> {
        let mut raw_cfg = config_value_to_string(&req.configuration);
        if let Some(id) = req.id {
            if let Ok(existing) = self.get_raw_entity(id).await {
                let old_dec = self.cipher.decrypt_json(&existing.configuration);
                raw_cfg = merge_masked_secrets(&old_dec, &raw_cfg);
            }
        }
        let dec_cfg = self.cipher.decrypt_json(&raw_cfg);
        Ok(self.provider.check_connection(&req.ds_type, &dec_cfg).await)
    }

    pub async fn validate_saved(&self, id: i64) -> Result<CheckResult, GatewayError> {
        let (entity, dec_cfg) = self.get_decrypted_config(id).await?;
        let res = self.provider.check_connection(&entity.ds_type, &dec_cfg).await;
        let status = if res.success { "SUCCESS" } else { "FAILED" };
        let _ = sqlx::query(
            "UPDATE dw_datasource SET status = ?, version = COALESCE(?, version), update_time = NOW() WHERE id = ?",
        )
        .bind(status)
        .bind(res.version.as_deref())
        .bind(id)
        .execute(&self.db)
        .await;
        Ok(res)
    }

    pub async fn tables(&self, id: i64) -> Result<Vec<TableInfo>, GatewayError> {
        let (entity, dec_cfg) = self.get_decrypted_config(id).await?;
        self.provider.list_tables(&entity.ds_type, &dec_cfg).await
    }

    pub async fn table_fields(&self, id: i64, table_name: &str) -> Result<Vec<FieldInfo>, GatewayError> {
        let (entity, dec_cfg) = self.get_decrypted_config(id).await?;
        self.provider
            .list_table_fields(&entity.ds_type, &dec_cfg, table_name)
            .await
    }

    pub async fn api_test_all(&self, id: i64) -> Result<Vec<Value>, GatewayError> {
        let (_entity, dec_cfg) = self.get_decrypted_config(id).await?;
        let cfg_val: Value = serde_json::from_str(&dec_cfg)
            .map_err(|e| GatewayError::BadRequest(format!("API 数据源配置 JSON 非法: {}", e)))?;
        if let Some(arr) = cfg_val
            .get("apiList")
            .and_then(Value::as_array)
            .filter(|a| !a.is_empty())
        {
            let mut results = Vec::with_capacity(arr.len());
            for (idx, item) in arr.iter().enumerate() {
                let name = item
                    .get("name")
                    .or_else(|| item.get("tableName"))
                    .or_else(|| item.get("id"))
                    .and_then(Value::as_str)
                    .map(str::trim)
                    .filter(|s| !s.is_empty())
                    .map(ToString::to_string)
                    .unwrap_or_else(|| format!("api_table_{}", idx + 1));
                let url = item
                    .get("url")
                    .or_else(|| item.get("apiUrl"))
                    .and_then(Value::as_str)
                    .unwrap_or("");
                match self.provider.fetch_api_target(item, Some(20)).await {
                    Ok((cols, rows)) => results.push(json!({
                        "name": name,
                        "url": url,
                        "success": true,
                        "columns": cols,
                        "rowCount": rows.len(),
                        "message": "连接成功",
                    })),
                    Err(e) => results.push(json!({
                        "name": name,
                        "url": url,
                        "success": false,
                        "rowCount": 0,
                        "message": e.to_string(),
                    })),
                }
            }
            return Ok(results);
        }
        match self.provider.fetch_api_data(&dec_cfg, Some(20)).await {
            Ok((cols, rows)) => Ok(vec![json!({
                "success": true,
                "columns": cols,
                "rowCount": rows.len(),
                "message": "连接成功",
            })]),
            Err(e) => Ok(vec![json!({
                "success": false,
                "rowCount": 0,
                "message": e.to_string(),
            })]),
        }
    }

    pub async fn api_structure(&self, id: i64) -> Result<String, GatewayError> {
        let (_entity, dec_cfg) = self.get_decrypted_config(id).await?;
        let (_cols, rows) = self.provider.fetch_api_data(&dec_cfg, Some(5)).await?;
        serde_json::to_string_pretty(&rows)
            .map_err(|e| GatewayError::Internal(format!("序列化 API 结构失败: {}", e)))
    }

    pub async fn api_refresh(&self, id: i64) -> Result<Value, GatewayError> {
        let (entity, dec_cfg) = self.get_decrypted_config(id).await?;
        if !entity.ds_type.eq_ignore_ascii_case("api") {
            return Err(GatewayError::BadRequest("仅 API 类型数据源支持立即刷新".to_string()));
        }
        let (cols, rows) = self.provider.fetch_api_data(&dec_cfg, Some(1000)).await?;
        let _ = sqlx::query(
            "UPDATE dw_datasource SET status = 'SUCCESS', update_time = NOW() WHERE id = ?",
        )
        .bind(id)
        .execute(&self.db)
        .await;
        Ok(json!({
            "datasourceId": id,
            "columns": cols.len(),
            "rows": rows.len(),
            "status": "SUCCESS",
        }))
    }

    pub fn import_template(&self) -> Result<Vec<u8>, GatewayError> {
        build_import_template_bytes()
    }

    pub async fn import_excel(
        &self,
        name: &str,
        file_name: &str,
        bytes: &[u8],
        group_id: Option<i64>,
        operator: Option<&str>,
    ) -> Result<Value, GatewayError> {
        if bytes.len() > 20 * 1024 * 1024 {
            return Err(GatewayError::BadRequest("Excel 文件大小不能超过 20MB".to_string()));
        }
        let bytes_owned = bytes.to_vec();
        let (headers, rows) = tokio::task::spawn_blocking(move || parse_excel_xlsx(&bytes_owned))
            .await
            .map_err(|e| GatewayError::Internal(format!("Excel 解析任务异常: {}", e)))??;
        let ds_id = next_snowflake_id();
        let table_id = next_snowflake_id();
        let doris_table = format!("excel_{}", ds_id);

        let sanitized_cols: Vec<String> = headers
            .iter()
            .enumerate()
            .map(|(i, h)| sanitize_doris_column_name(h, i))
            .collect();

        if sanitized_cols.is_empty() {
            return Err(GatewayError::BadRequest("Excel 表头为空，无法导入".to_string()));
        }

        // 若配置了 Doris 连接池，自动建表并写入数据（失败时直接传播错误，不假置 doris_sync = 1）
        let doris_synced: i8 = if let Some(doris) = self.provider.doris_pool() {
            let col_defs: Vec<String> = sanitized_cols
                .iter()
                .map(|c| format!("`{}` VARCHAR(1024)", c))
                .collect();
            let ddl = format!(
                "CREATE TABLE IF NOT EXISTS `{}` ({}) ENGINE=OLAP DUPLICATE KEY(`{}`) DISTRIBUTED BY HASH(`{}`) BUCKETS 1 PROPERTIES(\"replication_num\"=\"1\")",
                doris_table,
                col_defs.join(", "),
                sanitized_cols[0],
                sanitized_cols[0]
            );
            sqlx::query(&ddl)
                .execute(doris)
                .await
                .map_err(|e| GatewayError::Internal(format!("Doris 创建 Excel 表失败: {}", e)))?;
            if !rows.is_empty() {
                let col_list = sanitized_cols
                    .iter()
                    .map(|c| format!("`{}`", c))
                    .collect::<Vec<_>>()
                    .join(", ");
                for chunk in rows.chunks(200) {
                    let mut qb = QueryBuilder::<MySql>::new(format!(
                        "INSERT INTO `{}` ({}) ",
                        doris_table, col_list
                    ));
                    qb.push_values(chunk, |mut b, row| {
                        for cell in row {
                            b.push_bind(cell);
                        }
                    });
                    qb.build()
                        .execute(doris)
                        .await
                        .map_err(|e| GatewayError::Internal(format!("写入 Doris Excel 数据失败: {}", e)))?;
                }
            }
            1
        } else {
            0
        };

        let cfg = json!({
            "fileName": file_name,
            "dorisTable": doris_table,
            "columns": sanitized_cols,
            "rowCount": rows.len(),
        });
        let mut tx = self
            .db
            .begin()
            .await
            .map_err(|e| GatewayError::Internal(format!("开启事务失败: {}", e)))?;

        sqlx::query(
            "INSERT INTO dw_datasource (id, name, description, type, configuration, status, create_by, deleted) \
             VALUES (?, ?, ?, 'excel', ?, 'SUCCESS', ?, 0)",
        )
        .bind(ds_id)
        .bind(name.trim())
        .bind(format!("Excel 导入: {}", file_name))
        .bind(cfg.to_string())
        .bind(operator)
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("保存 Excel 数据源失败: {}", e)))?;

        let info = json!({ "table": doris_table }).to_string();
        sqlx::query(
            "INSERT INTO dw_dataset_table (id, name, group_id, datasource_id, type, info, doris_sync, doris_table, deleted, create_by) \
             VALUES (?, ?, ?, ?, 'excel', ?, ?, ?, 0, ?)",
        )
        .bind(table_id)
        .bind(name.trim())
        .bind(group_id)
        .bind(ds_id)
        .bind(&info)
        .bind(doris_synced)
        .bind(&doris_table)
        .bind(operator)
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("保存 Excel 数据集失败: {}", e)))?;

        for (idx, (orig, col)) in headers.iter().zip(sanitized_cols.iter()).enumerate() {
            let fid = next_snowflake_id();
            sqlx::query(
                "INSERT INTO dw_dataset_field (id, table_id, origin_name, name, group_type, type, de_type, checked, column_index, ext_field, is_primary) \
                 VALUES (?, ?, ?, ?, 'd', 'VARCHAR', '0', 1, ?, 0, 0)",
            )
            .bind(fid)
            .bind(table_id)
            .bind(col)
            .bind(orig)
            .bind(idx as i32)
            .execute(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("保存 Excel 字段失败: {}", e)))?;
        }
        tx.commit()
            .await
            .map_err(|e| GatewayError::Internal(format!("提交 Excel 导入事务失败: {}", e)))?;

        Ok(json!({
            "datasourceId": ds_id,
            "datasetId": table_id,
            "dorisTable": doris_table,
            "columns": headers,
            "rowCount": rows.len(),
        }))
    }

    pub fn types(&self) -> Vec<&'static str> {
        vec!["mysql", "postgresql", "opengauss", "doris", "api", "excel"]
    }
}
