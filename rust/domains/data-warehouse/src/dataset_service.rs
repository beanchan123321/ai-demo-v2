//! 数据集分组、数据集管理、字段管理、计算字段、预览/导出与语义角色声明服务
//! （对应 Java `DatasetGroupController` [4] + `DatasetController` [16] + `DatasetFieldSemanticRoleController` [1]）。

use crate::config::DataWarehouseDomainConfig;
use crate::datasource_service::DatasourceService;
use crate::models::{
    DatasetCalcFieldRequest, DatasetFieldBatchEditRequest, DatasetFieldCopyRequest,
    DatasetFieldSemanticRoleRequest, DatasetFieldVO, DatasetGroupRequest, DatasetGroupVO,
    DatasetPageQuery, DatasetPreviewRequest, DatasetTableRequest, DatasetTableVO, DwDatasetField,
    DwDatasetFieldMeta, DwDatasetGroup, DwDatasetTable, QueryResult,
};
use crate::provider::{build_excel_bytes, config_value_to_string, DatasourceProvider};
use crate::sql_guard::{BiSqlValidator, SemanticRoleResolver, SqlParamInjector};
use admin_infra::{next_snowflake_id, InternalAuthConfig, PageResult};
use gateway_kernel::GatewayError;
use serde_json::{json, Value};
use sqlx::{MySql, MySqlPool, QueryBuilder};
use std::collections::HashMap;
use std::sync::Arc;

#[derive(Clone)]
pub struct DatasetService {
    db: MySqlPool,
    ds_service: Arc<DatasourceService>,
    provider: Arc<DatasourceProvider>,
    cfg: Arc<DataWarehouseDomainConfig>,
    internal_auth: Arc<InternalAuthConfig>,
}

impl DatasetService {
    pub fn new(
        db: MySqlPool,
        ds_service: Arc<DatasourceService>,
        provider: Arc<DatasourceProvider>,
        cfg: Arc<DataWarehouseDomainConfig>,
        internal_auth: Arc<InternalAuthConfig>,
    ) -> Self {
        Self {
            db,
            ds_service,
            provider,
            cfg,
            internal_auth,
        }
    }

    // ======================== Dataset Group (4 routes) ========================

    pub async fn group_tree(&self) -> Result<Vec<DatasetGroupVO>, GatewayError> {
        let rows: Vec<DwDatasetGroup> =
            sqlx::query_as("SELECT * FROM dw_dataset_group ORDER BY level ASC, id ASC")
                .fetch_all(&self.db)
                .await
                .map_err(|e| GatewayError::Internal(format!("查询数据集分组失败: {}", e)))?;

        let mut by_pid: HashMap<i64, Vec<DwDatasetGroup>> = HashMap::new();
        for row in rows {
            by_pid.entry(row.pid.unwrap_or(0)).or_default().push(row);
        }
        Ok(build_group_tree(0, &by_pid))
    }

    pub async fn save_group(
        &self,
        req: DatasetGroupRequest,
        operator_id: Option<i64>,
    ) -> Result<DwDatasetGroup, GatewayError> {
        if req.name.trim().is_empty() {
            return Err(GatewayError::BadRequest("分组名称不能为空".to_string()));
        }
        let id = next_snowflake_id();
        let pid = req.pid.unwrap_or(0);
        let level = req.level.unwrap_or(if pid == 0 { 0 } else { 1 });
        let gtype = req.group_type.unwrap_or_else(|| "folder".to_string());

        sqlx::query(
            "INSERT INTO dw_dataset_group (id, name, pid, level, type, create_by) VALUES (?, ?, ?, ?, ?, ?)",
        )
        .bind(id)
        .bind(req.name.trim())
        .bind(pid)
        .bind(level)
        .bind(&gtype)
        .bind(operator_id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("新增数据集分组失败: {}", e)))?;

        sqlx::query_as::<_, DwDatasetGroup>("SELECT * FROM dw_dataset_group WHERE id = ?")
            .bind(id)
            .fetch_one(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("回查分组失败: {}", e)))
    }

    pub async fn update_group(&self, req: DatasetGroupRequest) -> Result<DwDatasetGroup, GatewayError> {
        let id = req
            .id
            .ok_or_else(|| GatewayError::BadRequest("更新分组必须提供 id".to_string()))?;
        sqlx::query(
            "UPDATE dw_dataset_group SET name = ?, pid = COALESCE(?, pid), level = COALESCE(?, level), update_time = NOW() WHERE id = ?",
        )
        .bind(req.name.trim())
        .bind(req.pid)
        .bind(req.level)
        .bind(id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("更新数据集分组失败: {}", e)))?;

        sqlx::query_as::<_, DwDatasetGroup>("SELECT * FROM dw_dataset_group WHERE id = ?")
            .bind(id)
            .fetch_optional(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("回查分组失败: {}", e)))?
            .ok_or_else(|| GatewayError::NotFound(format!("数据集分组不存在: {}", id)))
    }

    pub async fn delete_group(&self, id: i64) -> Result<(), GatewayError> {
        let child_cnt: i64 =
            sqlx::query_scalar("SELECT COUNT(*) FROM dw_dataset_group WHERE pid = ?")
                .bind(id)
                .fetch_one(&self.db)
                .await
                .unwrap_or(0);
        if child_cnt > 0 {
            return Err(GatewayError::BadRequest("该分组下存在子分组，请先删除子分组".to_string()));
        }
        let ds_cnt: i64 = sqlx::query_scalar(
            "SELECT COUNT(*) FROM dw_dataset_table WHERE group_id = ? AND COALESCE(deleted, 0) = 0",
        )
        .bind(id)
        .fetch_one(&self.db)
        .await
        .unwrap_or(0);
        if ds_cnt > 0 {
            return Err(GatewayError::BadRequest("该分组下存在数据集，无法删除".to_string()));
        }

        sqlx::query("DELETE FROM dw_dataset_group WHERE id = ?")
            .bind(id)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("删除数据集分组失败: {}", e)))?;
        Ok(())
    }

    // ======================== Dataset Table (16 routes) ========================

    pub async fn get_table_entity(&self, id: i64) -> Result<DwDatasetTable, GatewayError> {
        sqlx::query_as::<_, DwDatasetTable>(
            "SELECT * FROM dw_dataset_table WHERE id = ? AND COALESCE(deleted, 0) = 0",
        )
        .bind(id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询数据集失败: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound(format!("数据集不存在: {}", id)))
    }

    pub async fn list(&self, q: DatasetPageQuery) -> Result<PageResult<DatasetTableVO>, GatewayError> {
        let bounds = gateway_kernel::PageBounds::new(
            q.page_num.map(|v| i64::try_from(v).unwrap_or(i64::MAX)),
            q.page_size.map(|v| i64::try_from(v).unwrap_or(i64::MAX)),
            20,
            200,
        );
        let (page_num, page_size, offset) = (bounds.page, bounds.size, bounds.offset);

        let mut count_qb = QueryBuilder::<MySql>::new(
            "SELECT COUNT(*) FROM dw_dataset_table WHERE COALESCE(deleted, 0) = 0",
        );
        if let Some(gid) = q.group_id {
            count_qb.push(" AND group_id = ").push_bind(gid);
        }
        if let Some(kw) = q.keyword.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            let like = format!("%{}%", gateway_kernel::sql_like_escape(kw));
            count_qb.push(" AND name LIKE ").push_bind(like).push(" ESCAPE '\\\\'");
        }
        let total: i64 = count_qb
            .build_query_scalar()
            .fetch_one(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("统计数据集失败: {}", e)))?;

        let mut qb = QueryBuilder::<MySql>::new(
            "SELECT * FROM dw_dataset_table WHERE COALESCE(deleted, 0) = 0",
        );
        if let Some(gid) = q.group_id {
            qb.push(" AND group_id = ").push_bind(gid);
        }
        if let Some(kw) = q.keyword.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            let like = format!("%{}%", gateway_kernel::sql_like_escape(kw));
            qb.push(" AND name LIKE ").push_bind(like).push(" ESCAPE '\\\\'");
        }
        qb.push(" ORDER BY create_time DESC, id DESC LIMIT ")
            .push_bind(page_size)
            .push(" OFFSET ")
            .push_bind(offset);

        let rows: Vec<DwDatasetTable> = qb
            .build_query_as()
            .fetch_all(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("查询数据集分页失败: {}", e)))?;

        let mut vos: Vec<DatasetTableVO> = rows.into_iter().map(table_to_vo).collect();
        self.attach_datasource_names(&mut vos).await;
        Ok(PageResult::of(vos, total, page_num, page_size))
    }

    pub async fn detail(&self, id: i64) -> Result<Value, GatewayError> {
        let table = self.get_table_entity(id).await?;
        let fields = self.list_fields(id).await?;
        let mut vo = table_to_vo(table);
        self.attach_datasource_names(std::slice::from_mut(&mut vo)).await;
        let mut val = serde_json::to_value(vo).unwrap_or(json!({}));
        if let Value::Object(ref mut m) = val {
            m.insert("fields".to_string(), serde_json::to_value(fields).unwrap_or(json!([])));
        }
        Ok(val)
    }

    pub async fn list_by_group(&self, group_id: i64) -> Result<Vec<DatasetTableVO>, GatewayError> {
        let rows: Vec<DwDatasetTable> = sqlx::query_as(
            "SELECT * FROM dw_dataset_table WHERE group_id = ? AND COALESCE(deleted, 0) = 0 ORDER BY create_time DESC",
        )
        .bind(group_id)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("按分组查询数据集失败: {}", e)))?;
        let mut vos: Vec<DatasetTableVO> = rows.into_iter().map(table_to_vo).collect();
        self.attach_datasource_names(&mut vos).await;
        Ok(vos)
    }

    pub async fn save(
        &self,
        req: DatasetTableRequest,
        operator: Option<&str>,
    ) -> Result<DatasetTableVO, GatewayError> {
        if req.name.trim().is_empty() {
            return Err(GatewayError::BadRequest("数据集名称不能为空".to_string()));
        }
        let id = next_snowflake_id();
        let table_type = req.table_type.unwrap_or_else(|| "db".to_string());
        let info_str = req.info.as_ref().map(config_value_to_string);

        if table_type.eq_ignore_ascii_case("sql") {
            if let Some(sql) = extract_sql_from_info(info_str.as_deref()) {
                BiSqlValidator::validate(&sql)?;
            }
        }

        sqlx::query(
            "INSERT INTO dw_dataset_table (id, name, group_id, datasource_id, type, info, doris_sync, doris_table, deleted, create_by) \
             VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0, ?)",
        )
        .bind(id)
        .bind(req.name.trim())
        .bind(req.group_id)
        .bind(req.datasource_id)
        .bind(&table_type)
        .bind(info_str.as_deref())
        .bind(req.doris_sync.unwrap_or(0))
        .bind(req.doris_table.as_deref())
        .bind(operator)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("保存数据集失败: {}", e)))?;

        // 尝试自动拉取物理表字段并初始化 dw_dataset_field
        if let (Some(ds_id), Some(table_name)) = (
            req.datasource_id,
            extract_table_name_from_info(info_str.as_deref()),
        ) {
            if let Ok(fields) = self.ds_service.table_fields(ds_id, &table_name).await {
                for (idx, f) in fields.into_iter().enumerate() {
                    let fid = next_snowflake_id();
                    let (group_type, de_type) = infer_group_and_de_type(&f.field_type, f.primary_key);
                    let _ = sqlx::query(
                        "INSERT INTO dw_dataset_field (id, table_id, origin_name, name, group_type, type, de_type, checked, column_index, ext_field, is_primary) \
                         VALUES (?, ?, ?, ?, ?, ?, ?, 1, ?, 0, ?)",
                    )
                    .bind(fid)
                    .bind(id)
                    .bind(&f.name)
                    .bind(f.comment.as_deref().filter(|s| !s.trim().is_empty()).unwrap_or(&f.name))
                    .bind(group_type)
                    .bind(&f.field_type)
                    .bind(de_type)
                    .bind(idx as i32)
                    .bind(if f.primary_key { 1i8 } else { 0i8 })
                    .execute(&self.db)
                    .await;
                }
            }
        }

        let entity = self.get_table_entity(id).await?;
        Ok(table_to_vo(entity))
    }

    pub async fn update(&self, req: DatasetTableRequest) -> Result<DatasetTableVO, GatewayError> {
        let id = req
            .id
            .ok_or_else(|| GatewayError::BadRequest("更新数据集必须提供 id".to_string()))?;
        let info_str = req.info.as_ref().map(config_value_to_string);
        if req.table_type.as_deref().map(|t| t.eq_ignore_ascii_case("sql")).unwrap_or(false) {
            if let Some(sql) = extract_sql_from_info(info_str.as_deref()) {
                BiSqlValidator::validate(&sql)?;
            }
        }

        sqlx::query(
            "UPDATE dw_dataset_table \
             SET name = ?, group_id = COALESCE(?, group_id), datasource_id = COALESCE(?, datasource_id), \
                 type = COALESCE(?, type), info = COALESCE(?, info), \
                 doris_sync = COALESCE(?, doris_sync), doris_table = COALESCE(?, doris_table), \
                 update_time = NOW() \
             WHERE id = ? AND COALESCE(deleted, 0) = 0",
        )
        .bind(req.name.trim())
        .bind(req.group_id)
        .bind(req.datasource_id)
        .bind(req.table_type.as_deref())
        .bind(info_str.as_deref())
        .bind(req.doris_sync)
        .bind(req.doris_table.as_deref())
        .bind(id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("更新数据集失败: {}", e)))?;

        let entity = self.get_table_entity(id).await?;
        Ok(table_to_vo(entity))
    }

    pub async fn delete(&self, id: i64) -> Result<(), GatewayError> {
        sqlx::query("UPDATE dw_dataset_table SET deleted = 1, update_time = NOW() WHERE id = ?")
            .bind(id)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("删除数据集失败: {}", e)))?;
        Ok(())
    }

    pub async fn refs(&self, dataset_id: i64) -> Result<Value, GatewayError> {
        let published_count: i64 = sqlx::query_scalar(
            "SELECT COUNT(*) FROM dw_published_api WHERE dataset_id = ? AND COALESCE(deleted, 0) = 0",
        )
        .bind(dataset_id)
        .fetch_one(&self.db)
        .await
        .unwrap_or(0);

        let mut bi_refs = Value::Array(vec![]);
        let bi_url = format!(
            "{}/internal/bi/dataset-refs?datasetId={}",
            self.cfg.bi_base_url.trim_end_matches('/'),
            dataset_id
        );
        let mut bi_req = self.provider.http_client().get(&bi_url);
        if !self.internal_auth.internal_token.trim().is_empty() {
            bi_req = bi_req.header("X-Internal-Token", self.internal_auth.internal_token.trim());
        }
        if let Ok(resp) = bi_req.send().await {
            if let Ok(v) = resp.json::<Value>().await {
                if let Some(d) = v.get("data") {
                    bi_refs = d.clone();
                }
            }
        }

        let mut monitor_refs = Value::Array(vec![]);
        let mon_url = format!(
            "{}/internal/monitor/dataset-refs?datasetId={}",
            self.cfg.monitor_base_url.trim_end_matches('/'),
            dataset_id
        );
        let mut mon_req = self.provider.http_client().get(&mon_url);
        if !self.internal_auth.internal_token.trim().is_empty() {
            mon_req = mon_req.header("X-Internal-Token", self.internal_auth.internal_token.trim());
        }
        if let Ok(resp) = mon_req.send().await {
            if let Ok(v) = resp.json::<Value>().await {
                if let Some(d) = v.get("data") {
                    monitor_refs = d.clone();
                }
            }
        }

        Ok(json!({
            "datasetId": dataset_id,
            "publishedApiCount": published_count,
            "biRefs": bi_refs,
            "monitorRefs": monitor_refs,
        }))
    }

    pub async fn list_fields(&self, table_id: i64) -> Result<Vec<DatasetFieldVO>, GatewayError> {
        let fields: Vec<DwDatasetField> = sqlx::query_as(
            "SELECT * FROM dw_dataset_field WHERE table_id = ? ORDER BY column_index ASC, id ASC",
        )
        .bind(table_id)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询数据集字段失败: {}", e)))?;

        let metas: Vec<DwDatasetFieldMeta> =
            sqlx::query_as("SELECT * FROM dw_dataset_field_meta WHERE dataset_id = ?")
                .bind(table_id)
                .fetch_all(&self.db)
                .await
                .unwrap_or_default();
        let meta_map: HashMap<String, DwDatasetFieldMeta> = metas
            .into_iter()
            .map(|m| (m.field_name.to_ascii_lowercase(), m))
            .collect();

        Ok(fields
            .into_iter()
            .map(|f| {
                let col_key = f
                    .origin_name
                    .as_deref()
                    .or(f.name.as_deref())
                    .unwrap_or("")
                    .to_string();
                let mut vo = DatasetFieldVO {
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
                let meta = meta_map.get(&col_key.to_ascii_lowercase());
                vo.semantic_role = Some(SemanticRoleResolver::resolve_role(&col_key, Some(&vo), meta));
                vo.role_source = Some(SemanticRoleResolver::resolve_role_source(meta).to_string());
                vo
            })
            .collect())
    }

    pub async fn copy_field(&self, req: DatasetFieldCopyRequest) -> Result<DatasetFieldVO, GatewayError> {
        let orig: DwDatasetField = sqlx::query_as(
            "SELECT * FROM dw_dataset_field WHERE id = ? AND table_id = ?",
        )
        .bind(req.field_id)
        .bind(req.table_id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询源字段失败: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound(format!("字段不存在: {}", req.field_id)))?;

        let new_id = next_snowflake_id();
        let new_name = format!("{}_copy", orig.name.as_deref().unwrap_or("field"));
        sqlx::query(
            "INSERT INTO dw_dataset_field (id, table_id, origin_name, name, group_type, type, de_type, checked, column_index, ext_field, is_primary, field_length) \
             VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?)",
        )
        .bind(new_id)
        .bind(orig.table_id)
        .bind(orig.origin_name.as_deref())
        .bind(&new_name)
        .bind(orig.group_type.as_deref())
        .bind(orig.field_type.as_deref())
        .bind(orig.de_type.as_deref())
        .bind(orig.checked.unwrap_or(1))
        .bind(orig.column_index.unwrap_or(0) + 1)
        .bind(1i8)
        .bind(orig.field_length)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("复制字段失败: {}", e)))?;

        let fields = self.list_fields(req.table_id).await?;
        fields
            .into_iter()
            .find(|f| f.id == new_id)
            .ok_or_else(|| GatewayError::Internal("复制后回查字段失败".to_string()))
    }

    pub async fn validate_calc_field(&self, req: DatasetCalcFieldRequest) -> Result<Value, GatewayError> {
        BiSqlValidator::validate_calc_expression(&req.origin_name)?;
        Ok(json!({ "valid": true, "message": "表达式校验通过" }))
    }

    pub async fn save_calc_field(&self, req: DatasetCalcFieldRequest) -> Result<DatasetFieldVO, GatewayError> {
        BiSqlValidator::validate_calc_expression(&req.origin_name)?;
        let gtype = req.group_type.unwrap_or_else(|| "q".to_string());
        let ftype = req.field_type.unwrap_or_else(|| "DOUBLE".to_string());
        let de_type = if gtype.eq_ignore_ascii_case("q") { "3" } else { "0" };

        let fid = if let Some(id) = req.id {
            sqlx::query(
                "UPDATE dw_dataset_field SET name = ?, origin_name = ?, group_type = ?, type = ?, de_type = ? \
                 WHERE id = ? AND table_id = ?",
            )
            .bind(req.name.trim())
            .bind(req.origin_name.trim())
            .bind(&gtype)
            .bind(&ftype)
            .bind(de_type)
            .bind(id)
            .bind(req.table_id)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("更新计算字段失败: {}", e)))?;
            id
        } else {
            let new_id = next_snowflake_id();
            sqlx::query(
                "INSERT INTO dw_dataset_field (id, table_id, origin_name, name, group_type, type, de_type, checked, column_index, ext_field, is_primary) \
                 VALUES (?, ?, ?, ?, ?, ?, ?, 1, 999, 2, 0)",
            )
            .bind(new_id)
            .bind(req.table_id)
            .bind(req.origin_name.trim())
            .bind(req.name.trim())
            .bind(&gtype)
            .bind(&ftype)
            .bind(de_type)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("新增计算字段失败: {}", e)))?;
            new_id
        };

        let fields = self.list_fields(req.table_id).await?;
        fields
            .into_iter()
            .find(|f| f.id == fid)
            .ok_or_else(|| GatewayError::Internal("保存计算字段后回查失败".to_string()))
    }

    pub async fn batch_edit_fields(&self, req: DatasetFieldBatchEditRequest) -> Result<(), GatewayError> {
        let mut tx = self
            .db
            .begin()
            .await
            .map_err(|e| GatewayError::Internal(format!("开启字段批量更新事务失败: {}", e)))?;
        for item in req.fields {
            sqlx::query(
                "UPDATE dw_dataset_field \
                 SET name = COALESCE(?, name), \
                     group_type = COALESCE(?, group_type), \
                     checked = COALESCE(?, checked), \
                     is_primary = COALESCE(?, is_primary), \
                     field_length = COALESCE(?, field_length) \
                 WHERE id = ? AND table_id = ?",
            )
            .bind(item.name.as_deref())
            .bind(item.group_type.as_deref())
            .bind(item.checked)
            .bind(item.is_primary)
            .bind(item.field_length)
            .bind(item.id)
            .bind(req.table_id)
            .execute(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("批量更新字段失败: {}", e)))?;
        }
        tx.commit()
            .await
            .map_err(|e| GatewayError::Internal(format!("提交字段批量更新事务失败: {}", e)))?;
        Ok(())
    }

    pub async fn delete_field(&self, id: i64) -> Result<(), GatewayError> {
        sqlx::query("DELETE FROM dw_dataset_field WHERE id = ?")
            .bind(id)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("删除字段失败: {}", e)))?;
        Ok(())
    }

    pub async fn declare_semantic_roles(
        &self,
        req: DatasetFieldSemanticRoleRequest,
    ) -> Result<Value, GatewayError> {
        let existing_fields = self.list_fields(req.table_id).await?;
        let mut canonical: HashMap<String, String> = HashMap::new();
        for f in existing_fields {
            let orig = f.origin_name.as_deref().or(f.name.as_deref()).unwrap_or("").trim().to_string();
            if !orig.is_empty() {
                canonical.insert(orig.to_ascii_lowercase(), orig.clone());
            }
            if let Some(disp) = f.name.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
                canonical.entry(disp.to_ascii_lowercase()).or_insert_with(|| orig.clone());
            }
        }

        // 先全量校验，再统一落库（保证原子性）
        let mut planned: Vec<(String, Option<String>)> = Vec::with_capacity(req.roles.len());
        for decl in &req.roles {
            let fname = decl.field_name.trim();
            if fname.is_empty() {
                continue;
            }
            let actual_name = if canonical.is_empty() {
                fname.to_string()
            } else {
                canonical
                    .get(&fname.to_ascii_lowercase())
                    .cloned()
                    .ok_or_else(|| GatewayError::BadRequest(format!("字段不属于该数据集: {}", fname)))?
            };
            let normalized = match decl.semantic_role.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
                Some(raw) => {
                    let valid = SemanticRoleResolver::normalize_declared(Some(raw)).ok_or_else(|| {
                        GatewayError::BadRequest(format!("不支持的语义角色: {}", raw))
                    })?;
                    Some(valid.to_string())
                }
                None => None,
            };
            planned.push((actual_name, normalized));
        }

        let mut tx = self
            .db
            .begin()
            .await
            .map_err(|e| GatewayError::Internal(format!("开启语义角色声明事务失败: {}", e)))?;
        let mut out_roles = Vec::with_capacity(planned.len());
        for (actual_name, normalized) in planned {
            let existing_id: Option<i64> = sqlx::query_scalar(
                "SELECT id FROM dw_dataset_field_meta WHERE dataset_id = ? AND field_name = ? LIMIT 1",
            )
            .bind(req.table_id)
            .bind(&actual_name)
            .fetch_optional(&mut *tx)
            .await
            .unwrap_or(None);

            if let Some(mid) = existing_id {
                sqlx::query(
                    "UPDATE dw_dataset_field_meta SET semantic_role = ?, update_time = NOW() WHERE id = ?",
                )
                .bind(normalized.as_deref())
                .bind(mid)
                .execute(&mut *tx)
                .await
                .map_err(|e| GatewayError::Internal(format!("更新字段语义角色失败: {}", e)))?;
            } else {
                let mid = next_snowflake_id();
                sqlx::query(
                    "INSERT INTO dw_dataset_field_meta (id, dataset_id, field_name, semantic_role) VALUES (?, ?, ?, ?)",
                )
                .bind(mid)
                .bind(req.table_id)
                .bind(&actual_name)
                .bind(normalized.as_deref())
                .execute(&mut *tx)
                .await
                .map_err(|e| GatewayError::Internal(format!("写入字段语义角色失败: {}", e)))?;
            }
            out_roles.push(json!({
                "fieldName": actual_name,
                "semanticRole": normalized,
                "roleSource": if normalized.is_some() { "DECLARED" } else { "INFERRED" },
            }));
        }
        tx.commit()
            .await
            .map_err(|e| GatewayError::Internal(format!("提交语义角色声明事务失败: {}", e)))?;
        Ok(json!({
            "datasetId": req.table_id.to_string(),
            "updated": out_roles.len(),
            "roles": out_roles,
        }))
    }

    pub async fn preview(&self, req: DatasetPreviewRequest) -> Result<QueryResult, GatewayError> {
        self.preview_with_user(req, None, None).await
    }

    pub async fn preview_with_user(
        &self,
        req: DatasetPreviewRequest,
        user_id: Option<i64>,
        username: Option<&str>,
    ) -> Result<QueryResult, GatewayError> {
        let limit = req.limit.or(req.page_size).unwrap_or(100).clamp(1, 1000);
        if let Some(table_id) = req.id.or(req.table_id) {
            let mut res = self
                .execute_dataset_sql_with_params(
                    table_id,
                    None,
                    limit,
                    req.params.as_ref(),
                    user_id,
                    username,
                )
                .await?;
            let ds_fields = self.list_fields(table_id).await.unwrap_or_default();
            if !ds_fields.is_empty() {
                let mut comment_map: HashMap<String, (Option<String>, Option<String>)> = HashMap::new();
                for f in &ds_fields {
                    if let Some(orig) = f.origin_name.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
                        comment_map.insert(orig.to_string(), (f.name.clone(), f.field_type.clone()));
                    }
                }
                if res.fields.is_empty() {
                    res.fields = ds_fields
                        .iter()
                        .filter_map(|f| {
                            let orig = f.origin_name.as_deref().map(str::trim).filter(|s| !s.is_empty())?;
                            Some(crate::models::FieldInfo {
                                name: orig.to_string(),
                                field_type: f.field_type.clone().unwrap_or_else(|| "STRING".to_string()),
                                comment: f.name.clone(),
                                primary_key: f.is_primary.unwrap_or(0) == 1,
                            })
                        })
                        .collect();
                    res.columns = res.fields.iter().map(|f| f.name.clone()).collect();
                } else {
                    for f in &mut res.fields {
                        if let Some((disp, _)) = comment_map.get(&f.name) {
                            if f.comment.is_none() {
                                f.comment = disp.clone();
                            }
                        }
                    }
                }
            }
            return Ok(res);
        }
        let ds_id = req
            .datasource_id
            .ok_or_else(|| GatewayError::BadRequest("预览必须提供 id/tableId 或 datasourceId".to_string()))?;
        let (ds, dec_cfg) = self.ds_service.get_decrypted_config(ds_id).await?;
        let info_str = req.info.as_ref().map(config_value_to_string);
        let eff_table_name = req
            .table_name
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(ToString::to_string)
            .or_else(|| extract_table_name_from_info(info_str.as_deref()));
        let eff_sql = req
            .sql
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(ToString::to_string)
            .or_else(|| extract_sql_from_info(info_str.as_deref()));
        if ds.ds_type.eq_ignore_ascii_case("api") {
            let (cols, rows) = self
                .provider
                .fetch_api_data_for_table(&dec_cfg, eff_table_name.as_deref(), Some(limit as usize))
                .await?;
            let total = rows.len() as i64;
            let fields = cols
                .iter()
                .map(|c| crate::models::FieldInfo {
                    name: c.clone(),
                    field_type: "STRING".to_string(),
                    comment: None,
                    primary_key: false,
                })
                .collect();
            return Ok(QueryResult {
                columns: cols,
                fields,
                rows,
                total,
                sql: None,
            });
        }
        let sql = if let Some(s) = eff_sql {
            SqlParamInjector::inject(&s, req.params.as_ref(), user_id, username)?
        } else if let Some(t) = eff_table_name.as_deref() {
            format!("SELECT * FROM {}", BiSqlValidator::quote_ident(t)?)
        } else {
            return Err(GatewayError::BadRequest("预览缺少 sql 或 tableName".to_string()));
        };
        let pool = self.provider.get_pool(&ds.ds_type, &dec_cfg).await?;
        let mut res = self.provider.execute_select(&pool, &sql, Some(limit)).await?;
        if res.fields.is_empty() {
            if let Some(t) = eff_table_name.as_deref() {
                if let Ok(tbl_fields) = self.provider.list_table_fields(&ds.ds_type, &dec_cfg, t).await {
                    res.columns = tbl_fields.iter().map(|f| f.name.clone()).collect();
                    res.fields = tbl_fields;
                }
            }
        }
        Ok(res)
    }

    pub async fn export_excel(&self, req: DatasetPreviewRequest) -> Result<(String, Vec<u8>), GatewayError> {
        let mut export_req = req;
        if export_req.limit.is_none() {
            export_req.limit = Some(5000);
        }
        let res = self.preview(export_req).await?;
        let cols = res.columns;
        let rows = res.rows;
        let bytes = tokio::task::spawn_blocking(move || build_excel_bytes("dataset_export", &cols, &rows))
            .await
            .map_err(|e| GatewayError::Internal(format!("Excel 导出任务异常: {}", e)))??;
        Ok(("dataset_export.xlsx".to_string(), bytes))
    }

    /// 将数据集全量同步至 Doris：在 Doris 自动建表（DUPLICATE KEY）并分批写入源表数据，最后回写同步元数据。
    pub async fn sync_to_doris(&self, dataset_id: i64) -> Result<Value, GatewayError> {
        let table = self.get_table_entity(dataset_id).await?;
        let fields = self.list_fields(dataset_id).await?;
        let doris_table = table
            .doris_table
            .clone()
            .filter(|s| !s.trim().is_empty())
            .unwrap_or_else(|| format!("ds_{}", dataset_id));
        let quoted_doris_tbl = BiSqlValidator::quote_ident(&doris_table)?;

        let Some(doris_pool) = self.provider.doris_pool().cloned() else {
            return Ok(json!({
                "datasetId": dataset_id,
                "dorisSync": table.doris_sync.unwrap_or(0),
                "dorisTable": doris_table,
                "dorisConnected": false,
                "ddlExecuted": false,
                "syncedRows": 0,
                "status": "DORIS_UNCONFIGURED",
            }));
        };

        // 1. 生成并执行 Doris 建表 DDL
        let mut col_defs: Vec<(String, String)> = Vec::new();
        for f in &fields {
            let raw_name = f
                .origin_name
                .as_deref()
                .or(f.name.as_deref())
                .unwrap_or("")
                .trim();
            if raw_name.is_empty() {
                continue;
            }
            let qname = BiSqlValidator::quote_ident(raw_name)?;
            let raw_type = f
                .field_type
                .as_deref()
                .unwrap_or("STRING")
                .trim()
                .to_ascii_uppercase();
            let base_type = raw_type.split('(').next().unwrap_or(&raw_type).trim();
            let dtype = match base_type {
                "TINYINT" | "SMALLINT" | "MEDIUMINT" | "INT" | "INTEGER" | "BIGINT" | "LONG" => {
                    "BIGINT"
                }
                "DOUBLE" | "FLOAT" | "DECIMAL" | "NUMERIC" | "NUMBER" => "DOUBLE",
                "DATE" => "DATE",
                "DATETIME" | "TIMESTAMP" => "DATETIME",
                "BOOLEAN" | "BOOL" => "BOOLEAN",
                _ => "VARCHAR(1024)",
            };
            col_defs.push((raw_name.to_string(), format!("{} {}", qname, dtype)));
        }
        if col_defs.is_empty() {
            return Err(GatewayError::BadRequest("数据集字段为空，无法同步至 Doris".to_string()));
        }

        let first_col_quoted = BiSqlValidator::quote_ident(&col_defs[0].0)?;
        let cols_ddl = col_defs
            .iter()
            .map(|(_, d)| d.as_str())
            .collect::<Vec<_>>()
            .join(", ");
        let create_ddl = format!(
            r#"CREATE TABLE IF NOT EXISTS {} ({}) DUPLICATE KEY({}) DISTRIBUTED BY HASH({}) BUCKETS 4 PROPERTIES ("replication_num" = "1")"#,
            quoted_doris_tbl, cols_ddl, first_col_quoted, first_col_quoted
        );
        sqlx::query(&create_ddl)
            .execute(&doris_pool)
            .await
            .map_err(|e| GatewayError::Internal(format!("Doris 自动建表失败: {}", e)))?;

        // 2. 从源数据集读取数据并分批写入 Doris
        let preview_res = self
            .execute_dataset_sql(dataset_id, None, 10_000)
            .await?;
        let col_names: Vec<String> = col_defs.iter().map(|(n, _)| n.clone()).collect();
        let quoted_col_list = col_names
            .iter()
            .map(|c| BiSqlValidator::quote_ident(c))
            .collect::<Result<Vec<_>, _>>()?
            .join(", ");

        let mut synced_rows = 0usize;
        let chunk_size = self.cfg.cdc_engine.batch_chunk_size.clamp(50, 500);
        for chunk in preview_res.rows.chunks(chunk_size) {
            if chunk.is_empty() {
                continue;
            }
            let mut qb = sqlx::QueryBuilder::<sqlx::MySql>::new(format!(
                "INSERT INTO {} ({}) ",
                quoted_doris_tbl, quoted_col_list
            ));
            qb.push_values(chunk, |mut b, row| {
                for col in &col_names {
                    let val = row.get(col).unwrap_or(&Value::Null);
                    match val {
                        Value::Null => {
                            b.push_bind(Option::<String>::None);
                        }
                        Value::Bool(v) => {
                            b.push_bind(*v);
                        }
                        Value::Number(n) => {
                            if let Some(i) = n.as_i64() {
                                b.push_bind(i);
                            } else if let Some(f) = n.as_f64() {
                                b.push_bind(f);
                            } else {
                                b.push_bind(n.to_string());
                            }
                        }
                        Value::String(s) => {
                            b.push_bind(s.clone());
                        }
                        other => {
                            b.push_bind(other.to_string());
                        }
                    }
                }
            });
            qb.build()
                .execute(&doris_pool)
                .await
                .map_err(|e| GatewayError::Internal(format!("写入 Doris 批次失败: {}", e)))?;
            synced_rows += chunk.len();
        }

        // 3. 更新同步标记
        sqlx::query(
            "UPDATE dw_dataset_table SET doris_sync = 1, doris_table = ?, update_time = NOW() WHERE id = ?",
        )
        .bind(&doris_table)
        .bind(dataset_id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("更新 Doris 同步标记失败: {}", e)))?;

        Ok(json!({
            "datasetId": dataset_id,
            "dorisSync": 1,
            "dorisTable": doris_table,
            "dorisConnected": true,
            "ddlExecuted": true,
            "syncedRows": synced_rows,
            "status": "SYNCED",
        }))
    }

    /// 核心工具方法：解析数据集底层物理表/SQL 并在对应数据源（或 Doris 同步表）执行查询。
    pub async fn resolve_dataset_source(
        &self,
        dataset_id: i64,
    ) -> Result<(DwDatasetTable, MySqlPool, String), GatewayError> {
        self.resolve_dataset_source_with_params(dataset_id, None, None, None)
            .await
    }

    pub async fn resolve_dataset_source_with_params(
        &self,
        dataset_id: i64,
        params: Option<&HashMap<String, String>>,
        user_id: Option<i64>,
        username: Option<&str>,
    ) -> Result<(DwDatasetTable, MySqlPool, String), GatewayError> {
        let table = self.get_table_entity(dataset_id).await?;
        if table.doris_sync == Some(1) {
            if let (Some(doris_tbl), Some(doris_pool)) = (
                table.doris_table.as_deref().filter(|s| !s.trim().is_empty()),
                self.provider.doris_pool(),
            ) {
                let from_expr = BiSqlValidator::quote_ident(doris_tbl)?;
                return Ok((table, doris_pool.clone(), from_expr));
            }
        }
        let ds_id = table
            .datasource_id
            .ok_or_else(|| GatewayError::BadRequest(format!("数据集 {} 未绑定数据源", dataset_id)))?;
        let (ds, dec_cfg) = self.ds_service.get_decrypted_config(ds_id).await?;
        let pool = self.provider.get_pool(&ds.ds_type, &dec_cfg).await?;

        let from_expr = if table.table_type.eq_ignore_ascii_case("sql") {
            let raw_inner = extract_sql_from_info(table.info.as_deref())
                .ok_or_else(|| GatewayError::BadRequest("SQL 数据集未配置查询语句".to_string()))?;
            let inner = SqlParamInjector::inject(&raw_inner, params, user_id, username)?;
            BiSqlValidator::validate(&inner)?;
            format!("({}) AS _ds_sub", inner.trim().trim_end_matches(';'))
        } else {
            let tbl = extract_table_name_from_info(table.info.as_deref())
                .or_else(|| table.doris_table.clone())
                .ok_or_else(|| GatewayError::BadRequest("数据集未配置目标表名".to_string()))?;
            BiSqlValidator::quote_ident(&tbl)?
        };
        Ok((table, pool, from_expr))
    }

    pub async fn execute_dataset_sql(
        &self,
        dataset_id: i64,
        custom_sql: Option<&str>,
        limit: i32,
    ) -> Result<QueryResult, GatewayError> {
        self.execute_dataset_sql_with_params(dataset_id, custom_sql, limit, None, None, None)
            .await
    }

    pub async fn execute_dataset_sql_with_params(
        &self,
        dataset_id: i64,
        custom_sql: Option<&str>,
        limit: i32,
        params: Option<&HashMap<String, String>>,
        user_id: Option<i64>,
        username: Option<&str>,
    ) -> Result<QueryResult, GatewayError> {
        let (_table, pool, from_expr) = self
            .resolve_dataset_source_with_params(dataset_id, params, user_id, username)
            .await?;
        let sql = match custom_sql {
            Some(s) => SqlParamInjector::inject(s, params, user_id, username)?,
            None => format!("SELECT * FROM {}", from_expr),
        };
        self.provider.execute_select(&pool, &sql, Some(limit)).await
    }
}

fn build_group_tree(pid: i64, by_pid: &HashMap<i64, Vec<DwDatasetGroup>>) -> Vec<DatasetGroupVO> {
    by_pid
        .get(&pid)
        .cloned()
        .unwrap_or_default()
        .into_iter()
        .map(|g| DatasetGroupVO {
            id: g.id,
            name: g.name,
            pid: g.pid.unwrap_or(0),
            level: g.level.unwrap_or(0),
            group_type: g.group_type.unwrap_or_else(|| "folder".to_string()),
            children: build_group_tree(g.id, by_pid),
        })
        .collect()
}

impl DatasetService {
    async fn attach_datasource_names(&self, vos: &mut [DatasetTableVO]) {
        if vos.is_empty() {
            return;
        }
        if let Ok(rows) = sqlx::query_as::<_, (i64, String)>(
            "SELECT id, name FROM dw_datasource WHERE COALESCE(deleted, 0) = 0",
        )
        .fetch_all(&self.db)
        .await
        {
            let map: HashMap<i64, String> = rows.into_iter().collect();
            for vo in vos {
                if let Some(ds_id) = vo.datasource_id {
                    vo.datasource_name = map.get(&ds_id).cloned();
                }
            }
        }
    }
}

pub fn table_to_vo(t: DwDatasetTable) -> DatasetTableVO {
    DatasetTableVO {
        id: t.id,
        name: t.name,
        group_id: t.group_id,
        datasource_id: t.datasource_id,
        datasource_name: None,
        table_type: t.table_type,
        info: t.info,
        doris_sync: t.doris_sync.unwrap_or(0),
        doris_table: t.doris_table,
        create_by: t.create_by,
        create_time: t.create_time,
        update_time: t.update_time,
    }
}

fn extract_table_name_from_info(info: Option<&str>) -> Option<String> {
    let raw = info?.trim();
    if raw.is_empty() {
        return None;
    }
    let val: Value = serde_json::from_str(raw).ok()?;
    for key in ["table", "tableName", "physicalTable"] {
        if let Some(s) = val.get(key).and_then(Value::as_str) {
            let t = s.trim();
            if !t.is_empty() {
                return Some(t.to_string());
            }
        }
    }
    None
}

fn extract_sql_from_info(info: Option<&str>) -> Option<String> {
    let raw = info?.trim();
    if raw.is_empty() {
        return None;
    }
    let val: Value = serde_json::from_str(raw).ok()?;
    for key in ["sql", "customSql"] {
        if let Some(s) = val.get(key).and_then(Value::as_str) {
            let t = s.trim();
            if !t.is_empty() {
                return Some(t.to_string());
            }
        }
    }
    None
}

fn infer_group_and_de_type(sql_type: &str, is_pk: bool) -> (&'static str, &'static str) {
    let up = sql_type.to_ascii_uppercase();
    if up.contains("DATE") || up.contains("TIME") {
        return ("d", "1");
    }
    if up.contains("INT") || up.contains("LONG") {
        return (if is_pk { "d" } else { "q" }, "2");
    }
    if up.contains("DECIMAL") || up.contains("FLOAT") || up.contains("DOUBLE") || up.contains("NUMERIC") {
        return ("q", "3");
    }
    ("d", "0")
}
