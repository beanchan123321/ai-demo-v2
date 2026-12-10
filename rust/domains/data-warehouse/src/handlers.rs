//! `data-warehouse` 全部 13 个 Controller / 84 个 HTTP 路由处理器。

use crate::models::{
    CdcRestartBatchSo, ChartDataRequest, DatasetCalcFieldRequest, DatasetFieldBatchEditRequest,
    DatasetFieldCopyRequest, DatasetFieldSemanticRoleRequest, DatasetGroupRequest, DatasetIdSo,
    DatasetPageQuery, DatasetPreviewRequest, DatasetTableRequest, DatasourceListQuery,
    DatasourceRequest, DatasourceTableFieldSo, DwMaterializedTable, GroupIdSo, IdSo, OpenApiQuery,
    PublishedApiRequest, QueryRequest, SeaTunnelJobIdSo, SimplePageQuery, SyncTaskRequest,
    TableIdSo, TableNameSo, UserIdSo,
};
use crate::DataWarehouseState;
use axum::body::Body;
use axum::extract::{Multipart, Path, Query, State};
use axum::http::{header, HeaderMap, StatusCode};
use axum::response::Response;
use axum::routing::{get, post};
use axum::{Json, Router};
use gateway_kernel::{ApiResponse, GatewayError};
use serde_json::Value;

const XLSX_MIME: &str = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

pub fn data_warehouse_router(state: DataWarehouseState) -> Router {
    Router::new()
        // 1. DatasourceController (17)
        .route("/api/warehouse/datasource/list", get(ds_list))
        .route("/api/warehouse/datasource/base", post(ds_base))
        .route("/api/warehouse/datasource/detail", post(ds_detail))
        .route("/api/warehouse/datasource/copy", post(ds_copy))
        .route("/api/warehouse/datasource/add", post(ds_add))
        .route("/api/warehouse/datasource/update", post(ds_update))
        .route("/api/warehouse/datasource/delete", post(ds_delete))
        .route("/api/warehouse/datasource/api-test-all", post(ds_api_test_all))
        .route("/api/warehouse/datasource/api-structure", post(ds_api_structure))
        .route("/api/warehouse/datasource/api-refresh", post(ds_api_refresh))
        .route("/api/warehouse/datasource/validate", post(ds_validate))
        .route("/api/warehouse/datasource/validate/saved", post(ds_validate_saved))
        .route("/api/warehouse/datasource/tables", post(ds_tables))
        .route("/api/warehouse/datasource/tableFields", post(ds_table_fields))
        .route("/api/warehouse/datasource/import-template", get(ds_import_template))
        .route("/api/warehouse/datasource/import-excel", post(ds_import_excel))
        .route("/api/warehouse/datasource/types", get(ds_types))
        // 2. DatasetGroupController (4)
        .route("/api/warehouse/dataset/group/tree", get(group_tree))
        .route("/api/warehouse/dataset/group/save", post(group_save))
        .route("/api/warehouse/dataset/group/update", post(group_update))
        .route("/api/warehouse/dataset/group/delete", post(group_delete))
        // 3. DatasetController (16)
        .route("/api/warehouse/dataset/list", post(dataset_list))
        .route("/api/warehouse/dataset/detail", post(dataset_detail))
        .route("/api/warehouse/dataset/listByGroup", post(dataset_list_by_group))
        .route("/api/warehouse/dataset/save", post(dataset_save))
        .route("/api/warehouse/dataset/update", post(dataset_update))
        .route("/api/warehouse/dataset/fields/copy", post(dataset_field_copy))
        .route("/api/warehouse/dataset/refs", post(dataset_refs))
        .route("/api/warehouse/dataset/delete", post(dataset_delete))
        .route("/api/warehouse/dataset/preview", post(dataset_preview))
        .route("/api/warehouse/dataset/export", post(dataset_export))
        .route("/api/warehouse/dataset/fields/calc/save", post(dataset_calc_save))
        .route("/api/warehouse/dataset/fields/calc/validate", post(dataset_calc_validate))
        .route("/api/warehouse/dataset/fields", post(dataset_fields))
        .route("/api/warehouse/dataset/fields/batchEdit", post(dataset_fields_batch_edit))
        .route("/api/warehouse/dataset/fields/delete", post(dataset_field_delete))
        .route("/api/warehouse/dataset/syncToDoris", post(dataset_sync_to_doris))
        // 4. DatasetFieldSemanticRoleController (1)
        .route("/api/warehouse/dataset/fields/semanticRoles", post(dataset_semantic_roles))
        // 5. ChartDataController (2)
        .route("/api/warehouse/chart/user-context", post(chart_user_context))
        .route("/api/warehouse/chart/data", post(chart_data))
        // 6. AiDataQueryController (10)
        .route("/api/warehouse/ai/query", post(ai_query))
        .route("/api/warehouse/ai/datasets", get(ai_datasets))
        .route("/api/warehouse/ai/datasets/fields", post(ai_dataset_fields))
        .route("/api/warehouse/ai/digest", post(ai_get_digest))
        .route("/api/warehouse/ai/schema", post(ai_get_schema))
        .route("/api/warehouse/ai/recommend", post(ai_get_recommend))
        .route("/api/warehouse/ai/digest/save", post(ai_save_digest))
        .route("/api/warehouse/ai/schema/save", post(ai_save_schema))
        .route("/api/warehouse/ai/recommend/save", post(ai_save_recommend))
        .route("/api/warehouse/ai/generate-config", post(ai_generate_config))
        // 7. MaterializedTableController (7)
        .route("/api/warehouse/materialized/refresh-all", post(mt_refresh_all))
        .route("/api/warehouse/materialized/refresh", post(mt_refresh))
        .route("/api/warehouse/materialized/config/list", get(mt_list))
        .route("/api/warehouse/materialized/config/detail", post(mt_detail))
        .route("/api/warehouse/materialized/config/add", post(mt_add))
        .route("/api/warehouse/materialized/config/update", post(mt_update))
        .route("/api/warehouse/materialized/config/delete", post(mt_delete))
        // 8. PublishedApiController (6)
        .route("/api/warehouse/publish-api", post(publish_api_create))
        .route("/api/warehouse/publish-api/by-dataset", post(publish_api_by_dataset))
        .route("/api/warehouse/publish-api/update", post(publish_api_update))
        .route("/api/warehouse/publish-api/refresh-token", post(publish_api_refresh_token))
        .route("/api/warehouse/publish-api/delete", post(publish_api_delete))
        .route("/api/warehouse/publish-api/open", get(publish_api_open))
        // 9. OpenApiController (2)
        .route("/api/warehouse/open/open", get(open_api_query))
        .route("/api/warehouse/open/:code", get(open_api_by_code))
        // 10. SeaTunnelJobController (4)
        .route("/api/warehouse/seatunnel/jobs", get(seatunnel_jobs))
        .route("/api/warehouse/seatunnel/jobs/detail", post(seatunnel_job_detail))
        .route("/api/warehouse/seatunnel/jobs/stop", post(seatunnel_job_stop))
        .route("/api/warehouse/seatunnel/jobs/restart", post(seatunnel_job_restart))
        // 11. SyncTaskController (10)
        .route("/api/warehouse/sync/list", get(sync_list))
        .route("/api/warehouse/sync/detail", post(sync_detail))
        .route("/api/warehouse/sync/create", post(sync_create))
        .route("/api/warehouse/sync/update", post(sync_update))
        .route("/api/warehouse/sync/start", post(sync_start))
        .route("/api/warehouse/sync/stop", post(sync_stop))
        .route("/api/warehouse/sync/delete", post(sync_delete))
        .route("/api/warehouse/sync/restart-all-cdc", post(sync_restart_all_cdc))
        .route("/api/warehouse/sync/restart-all-cdc/status", post(sync_restart_all_cdc_status))
        .route("/api/warehouse/sync/status", post(sync_status))
        // 12. InternalOntologyController (4)
        .route("/internal/ontology/table-columns", post(internal_table_columns))
        .route("/internal/ontology/dataset-intelligence", post(internal_dataset_intelligence))
        .route("/internal/ontology/dataset-catalog", post(internal_dataset_catalog))
        .route("/internal/ontology/preview-objects", post(internal_preview_objects))
        // 13. InternalDatasetFieldMetaController (1)
        .route("/internal/dataset-field-meta/semantic-roles", post(internal_semantic_roles))
        .with_state(state)
}

fn header_str(headers: &HeaderMap, name: &str) -> Option<String> {
    headers
        .get(name)
        .and_then(|v| v.to_str().ok())
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(ToString::to_string)
}

fn operator_name(headers: &HeaderMap) -> Option<String> {
    header_str(headers, "x-operator-name")
        .or_else(|| header_str(headers, "x-user-name"))
        .or_else(|| header_str(headers, "x-username"))
        .or_else(|| header_str(headers, "x-user-id"))
}

fn operator_id(headers: &HeaderMap) -> Option<i64> {
    header_str(headers, "x-user-id").and_then(|s| s.parse::<i64>().ok())
}

fn verify_internal(state: &DataWarehouseState, headers: &HeaderMap) -> Result<(), GatewayError> {
    let expected = state.internal_auth.internal_token.trim();
    if expected.is_empty() {
        return Ok(());
    }
    let got = header_str(headers, "x-internal-token")
        .or_else(|| header_str(headers, "x-service-token"))
        .unwrap_or_default();
    if crate::crypto::ct_eq(got.as_bytes(), expected.as_bytes()) {
        Ok(())
    } else {
        Err(GatewayError::Unauthorized("内部服务鉴权令牌无效".to_string()))
    }
}

fn excel_response(filename: &str, bytes: Vec<u8>) -> Result<Response, GatewayError> {
    Response::builder()
        .status(StatusCode::OK)
        .header(header::CONTENT_TYPE, XLSX_MIME)
        .header(
            header::CONTENT_DISPOSITION,
            format!("attachment; filename=\"{}\"", filename),
        )
        .body(Body::from(bytes))
        .map_err(|e| GatewayError::Internal(format!("构造 Excel 响应失败: {}", e)))
}

// ======================== 1. Datasource Handlers ========================

async fn ds_list(
    State(st): State<DataWarehouseState>,
    Query(q): Query<DatasourceListQuery>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let page = st.datasource.list(q).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(page).unwrap_or(Value::Null))))
}

async fn ds_base(
    State(st): State<DataWarehouseState>,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let vo = st.datasource.get_by_id(so.id).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(vo).unwrap_or(Value::Null))))
}

async fn ds_detail(
    State(st): State<DataWarehouseState>,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let vo = st.datasource.detail(so.id).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(vo).unwrap_or(Value::Null))))
}

async fn ds_copy(
    State(st): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<i64>>, GatewayError> {
    let op = operator_name(&headers);
    let new_id = st.datasource.copy(so.id, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(new_id)))
}

async fn ds_add(
    State(st): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(req): Json<DatasourceRequest>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let op = operator_name(&headers);
    let vo = st.datasource.add(req, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(vo).unwrap_or(Value::Null))))
}

async fn ds_update(
    State(st): State<DataWarehouseState>,
    Json(req): Json<DatasourceRequest>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let vo = st.datasource.update(req).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(vo).unwrap_or(Value::Null))))
}

async fn ds_delete(
    State(st): State<DataWarehouseState>,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    st.datasource.delete(so.id).await?;
    Ok(Json(ApiResponse::ok(())))
}

async fn ds_api_test_all(
    State(st): State<DataWarehouseState>,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<Vec<Value>>>, GatewayError> {
    Ok(Json(ApiResponse::ok(st.datasource.api_test_all(so.id).await?)))
}

async fn ds_api_structure(
    State(st): State<DataWarehouseState>,
    Json(body): Json<Value>,
) -> Result<Json<ApiResponse<String>>, GatewayError> {
    let id = body
        .get("id")
        .and_then(|v| v.as_i64().or_else(|| v.as_str().and_then(|s| s.parse::<i64>().ok())))
        .ok_or_else(|| GatewayError::BadRequest("数据源ID不能为空".to_string()))?;
    Ok(Json(ApiResponse::ok(st.datasource.api_structure(id).await?)))
}

async fn ds_api_refresh(
    State(st): State<DataWarehouseState>,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    Ok(Json(ApiResponse::ok(st.datasource.api_refresh(so.id).await?)))
}

async fn ds_validate(
    State(st): State<DataWarehouseState>,
    Json(req): Json<DatasourceRequest>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let res = st.datasource.validate(req).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(res).unwrap_or(Value::Null))))
}

async fn ds_validate_saved(
    State(st): State<DataWarehouseState>,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let res = st.datasource.validate_saved(so.id).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(res).unwrap_or(Value::Null))))
}

async fn ds_tables(
    State(st): State<DataWarehouseState>,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let res = st.datasource.tables(so.id).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(res).unwrap_or(Value::Null))))
}

async fn ds_table_fields(
    State(st): State<DataWarehouseState>,
    Json(so): Json<DatasourceTableFieldSo>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let res = st.datasource.table_fields(so.id, &so.table_name).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(res).unwrap_or(Value::Null))))
}

async fn ds_import_template(State(st): State<DataWarehouseState>) -> Result<Response, GatewayError> {
    let bytes = st.datasource.import_template()?;
    excel_response("datasource_import_template.xlsx", bytes)
}

async fn ds_import_excel(
    State(st): State<DataWarehouseState>,
    headers: HeaderMap,
    mut multipart: Multipart,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let mut name: Option<String> = None;
    let mut group_id: Option<i64> = None;
    let mut file_name = "upload.xlsx".to_string();
    let mut file_bytes: Option<Vec<u8>> = None;

    while let Some(field) = multipart
        .next_field()
        .await
        .map_err(|e| GatewayError::BadRequest(format!("读取上传表单失败: {}", e)))?
    {
        let fname = field.name().unwrap_or("").to_string();
        match fname.as_str() {
            "name" => {
                if let Ok(t) = field.text().await {
                    name = Some(t);
                }
            }
            "groupId" => {
                if let Ok(t) = field.text().await {
                    group_id = t.trim().parse::<i64>().ok();
                }
            }
            "file" => {
                if let Some(orig) = field.file_name() {
                    file_name = orig.to_string();
                }
                let data = field
                    .bytes()
                    .await
                    .map_err(|e| GatewayError::BadRequest(format!("读取上传文件失败: {}", e)))?;
                file_bytes = Some(data.to_vec());
            }
            _ => {}
        }
    }

    let bytes = file_bytes.ok_or_else(|| GatewayError::BadRequest("缺少上传文件 file".to_string()))?;
    let ds_name = name
        .filter(|s| !s.trim().is_empty())
        .unwrap_or_else(|| file_name.trim_end_matches(".xlsx").to_string());
    let op = operator_name(&headers);
    let res = st
        .datasource
        .import_excel(&ds_name, &file_name, &bytes, group_id, op.as_deref())
        .await?;
    Ok(Json(ApiResponse::ok(res)))
}

async fn ds_types(State(st): State<DataWarehouseState>) -> Json<ApiResponse<Vec<&'static str>>> {
    Json(ApiResponse::ok(st.datasource.types()))
}

// ======================== 2. Dataset Group Handlers ========================

async fn group_tree(State(st): State<DataWarehouseState>) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let tree = st.dataset.group_tree().await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(tree).unwrap_or(Value::Null))))
}

async fn group_save(
    State(st): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(req): Json<DatasetGroupRequest>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let g = st.dataset.save_group(req, operator_id(&headers)).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(g).unwrap_or(Value::Null))))
}

async fn group_update(
    State(st): State<DataWarehouseState>,
    Json(req): Json<DatasetGroupRequest>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let g = st.dataset.update_group(req).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(g).unwrap_or(Value::Null))))
}

async fn group_delete(
    State(st): State<DataWarehouseState>,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    st.dataset.delete_group(so.id).await?;
    Ok(Json(ApiResponse::ok(())))
}

// ======================== 3 & 4. Dataset Handlers ========================

async fn dataset_list(
    State(st): State<DataWarehouseState>,
    Json(q): Json<DatasetPageQuery>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let page = st.dataset.list(q).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(page).unwrap_or(Value::Null))))
}

async fn dataset_detail(
    State(st): State<DataWarehouseState>,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    Ok(Json(ApiResponse::ok(st.dataset.detail(so.id).await?)))
}

async fn dataset_list_by_group(
    State(st): State<DataWarehouseState>,
    Json(so): Json<GroupIdSo>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let rows = st.dataset.list_by_group(so.group_id).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(rows).unwrap_or(Value::Null))))
}

async fn dataset_save(
    State(st): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(req): Json<DatasetTableRequest>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let op = operator_name(&headers);
    let vo = st.dataset.save(req, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(vo).unwrap_or(Value::Null))))
}

async fn dataset_update(
    State(st): State<DataWarehouseState>,
    Json(req): Json<DatasetTableRequest>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let vo = st.dataset.update(req).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(vo).unwrap_or(Value::Null))))
}

async fn dataset_field_copy(
    State(st): State<DataWarehouseState>,
    Json(req): Json<DatasetFieldCopyRequest>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let vo = st.dataset.copy_field(req).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(vo).unwrap_or(Value::Null))))
}

async fn dataset_refs(
    State(st): State<DataWarehouseState>,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    Ok(Json(ApiResponse::ok(st.dataset.refs(so.id).await?)))
}

async fn dataset_delete(
    State(st): State<DataWarehouseState>,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    st.dataset.delete(so.id).await?;
    Ok(Json(ApiResponse::ok(())))
}

async fn dataset_preview(
    State(st): State<DataWarehouseState>,
    Json(req): Json<DatasetPreviewRequest>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let res = st.dataset.preview(req).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(res).unwrap_or(Value::Null))))
}

async fn dataset_export(
    State(st): State<DataWarehouseState>,
    Json(req): Json<DatasetPreviewRequest>,
) -> Result<Response, GatewayError> {
    let (fname, bytes) = st.dataset.export_excel(req).await?;
    excel_response(&fname, bytes)
}

async fn dataset_calc_save(
    State(st): State<DataWarehouseState>,
    Json(req): Json<DatasetCalcFieldRequest>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let vo = st.dataset.save_calc_field(req).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(vo).unwrap_or(Value::Null))))
}

async fn dataset_calc_validate(
    State(st): State<DataWarehouseState>,
    Json(req): Json<DatasetCalcFieldRequest>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    Ok(Json(ApiResponse::ok(st.dataset.validate_calc_field(req).await?)))
}

async fn dataset_fields(
    State(st): State<DataWarehouseState>,
    Json(so): Json<TableIdSo>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let rows = st.dataset.list_fields(so.table_id).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(rows).unwrap_or(Value::Null))))
}

async fn dataset_fields_batch_edit(
    State(st): State<DataWarehouseState>,
    Json(req): Json<DatasetFieldBatchEditRequest>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    st.dataset.batch_edit_fields(req).await?;
    Ok(Json(ApiResponse::ok(())))
}

async fn dataset_field_delete(
    State(st): State<DataWarehouseState>,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    st.dataset.delete_field(so.id).await?;
    Ok(Json(ApiResponse::ok(())))
}

async fn dataset_sync_to_doris(
    State(st): State<DataWarehouseState>,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    Ok(Json(ApiResponse::ok(st.dataset.sync_to_doris(so.id).await?)))
}

async fn dataset_semantic_roles(
    State(st): State<DataWarehouseState>,
    Json(req): Json<DatasetFieldSemanticRoleRequest>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    Ok(Json(ApiResponse::ok(st.dataset.declare_semantic_roles(req).await?)))
}

// ======================== 5. ChartData Handlers ========================

async fn chart_user_context(
    State(st): State<DataWarehouseState>,
    Json(so): Json<UserIdSo>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = st.query_intel.user_context(so.user_id).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(ctx).unwrap_or(Value::Null))))
}

async fn chart_data(
    State(st): State<DataWarehouseState>,
    Json(req): Json<ChartDataRequest>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let vo = st.query_intel.get_chart_data(req).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(vo).unwrap_or(Value::Null))))
}

// ======================== 6. AiDataQuery Handlers ========================

async fn ai_query(
    State(st): State<DataWarehouseState>,
    Json(req): Json<QueryRequest>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let resp = st.query_intel.ai_query(req).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(resp).unwrap_or(Value::Null))))
}

async fn ai_datasets(
    State(st): State<DataWarehouseState>,
    Query(q): Query<SimplePageQuery>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let page = st
        .query_intel
        .list_ai_datasets(q.keyword, q.page_num, q.page_size)
        .await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(page).unwrap_or(Value::Null))))
}

async fn ai_dataset_fields(
    State(st): State<DataWarehouseState>,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let rows = st.dataset.list_fields(so.id).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(rows).unwrap_or(Value::Null))))
}

async fn ai_get_digest(
    State(st): State<DataWarehouseState>,
    Json(so): Json<DatasetIdSo>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let d = st.query_intel.get_digest(so.dataset_id).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(d).unwrap_or(Value::Null))))
}

async fn ai_get_schema(
    State(st): State<DataWarehouseState>,
    Json(so): Json<DatasetIdSo>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let s = st.query_intel.get_schema(so.dataset_id).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(s).unwrap_or(Value::Null))))
}

async fn ai_get_recommend(
    State(st): State<DataWarehouseState>,
    Json(so): Json<DatasetIdSo>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let r = st.query_intel.get_recommend(so.dataset_id).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(r).unwrap_or(Value::Null))))
}

async fn ai_save_digest(
    State(st): State<DataWarehouseState>,
    Json(body): Json<Value>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let d = st.query_intel.save_digest(body).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(d).unwrap_or(Value::Null))))
}

async fn ai_save_schema(
    State(st): State<DataWarehouseState>,
    Json(body): Json<Value>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let s = st.query_intel.save_schema(body).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(s).unwrap_or(Value::Null))))
}

async fn ai_save_recommend(
    State(st): State<DataWarehouseState>,
    Json(body): Json<Value>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let r = st.query_intel.save_recommend(body).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(r).unwrap_or(Value::Null))))
}

async fn ai_generate_config(
    State(st): State<DataWarehouseState>,
    Json(so): Json<DatasetIdSo>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    Ok(Json(ApiResponse::ok(st.query_intel.generate_config(so.dataset_id).await?)))
}

// ======================== 7. MaterializedTable Handlers ========================

async fn mt_refresh_all(State(st): State<DataWarehouseState>) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    Ok(Json(ApiResponse::ok(st.ops.mt_refresh_all().await?)))
}

async fn mt_refresh(
    State(st): State<DataWarehouseState>,
    Json(so): Json<TableNameSo>,
) -> Result<Json<ApiResponse<String>>, GatewayError> {
    Ok(Json(ApiResponse::ok(st.ops.mt_refresh_one(&so.table_name).await?)))
}

async fn mt_list(State(st): State<DataWarehouseState>) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let rows = st.ops.mt_list().await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(rows).unwrap_or(Value::Null))))
}

async fn mt_detail(
    State(st): State<DataWarehouseState>,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let row = st.ops.mt_detail(so.id).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(row).unwrap_or(Value::Null))))
}

async fn mt_add(
    State(st): State<DataWarehouseState>,
    Json(req): Json<DwMaterializedTable>,
) -> Result<Json<ApiResponse<i64>>, GatewayError> {
    let id = st.ops.mt_add(req).await?;
    Ok(Json(ApiResponse::ok(id)))
}

async fn mt_update(
    State(st): State<DataWarehouseState>,
    Json(req): Json<DwMaterializedTable>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let row = st.ops.mt_update(req).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(row).unwrap_or(Value::Null))))
}

async fn mt_delete(
    State(st): State<DataWarehouseState>,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    st.ops.mt_delete(so.id).await?;
    Ok(Json(ApiResponse::ok(())))
}

// ======================== 8 & 9. PublishedApi & OpenApi Handlers ========================

async fn publish_api_create(
    State(st): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(req): Json<PublishedApiRequest>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let op = operator_name(&headers);
    let rec = st.ops.publish_api(req, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(rec).unwrap_or(Value::Null))))
}

async fn publish_api_by_dataset(
    State(st): State<DataWarehouseState>,
    Json(so): Json<DatasetIdSo>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let rows = st.ops.published_by_dataset(so.dataset_id).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(rows).unwrap_or(Value::Null))))
}

async fn publish_api_update(
    State(st): State<DataWarehouseState>,
    Json(req): Json<PublishedApiRequest>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let rec = st.ops.update_published_api(req).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(rec).unwrap_or(Value::Null))))
}

async fn publish_api_refresh_token(
    State(st): State<DataWarehouseState>,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let rec = st.ops.refresh_published_token(so.id).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(rec).unwrap_or(Value::Null))))
}

async fn publish_api_delete(
    State(st): State<DataWarehouseState>,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    st.ops.delete_published_api(so.id).await?;
    Ok(Json(ApiResponse::ok(())))
}

fn extract_open_token(headers: &HeaderMap, q: &OpenApiQuery) -> String {
    if let Some(t) = header_str(headers, "x-api-token") {
        return t;
    }
    if let Some(auth) = header_str(headers, "authorization") {
        if let Some(rest) = auth.strip_prefix("Bearer ").or_else(|| auth.strip_prefix("bearer ")) {
            return rest.trim().to_string();
        }
        return auth;
    }
    q.token.clone().unwrap_or_default()
}

async fn publish_api_open(
    State(st): State<DataWarehouseState>,
    headers: HeaderMap,
    Query(q): Query<OpenApiQuery>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let code = q
        .code
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .ok_or_else(|| GatewayError::BadRequest("缺少 code 参数".to_string()))?;
    let tok = extract_open_token(&headers, &q);
    let res = st.ops.open_query(code, &tok, &q).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(res).unwrap_or(Value::Null))))
}

async fn open_api_query(
    State(st): State<DataWarehouseState>,
    headers: HeaderMap,
    Query(q): Query<OpenApiQuery>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let code = q
        .code
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .ok_or_else(|| GatewayError::BadRequest("缺少 code 参数".to_string()))?;
    let tok = extract_open_token(&headers, &q);
    let res = st.ops.open_query(code, &tok, &q).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(res).unwrap_or(Value::Null))))
}

async fn open_api_by_code(
    State(st): State<DataWarehouseState>,
    headers: HeaderMap,
    Path(code): Path<String>,
    Query(q): Query<OpenApiQuery>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let tok = extract_open_token(&headers, &q);
    let res = st.ops.open_query(&code, &tok, &q).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(res).unwrap_or(Value::Null))))
}

// ======================== 10. SeaTunnel Handlers ========================

async fn seatunnel_jobs(
    State(st): State<DataWarehouseState>,
    Query(q): Query<SimplePageQuery>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let page = st.ops.seatunnel_list_jobs(q).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(page).unwrap_or(Value::Null))))
}

async fn seatunnel_job_detail(
    State(st): State<DataWarehouseState>,
    Json(so): Json<SeaTunnelJobIdSo>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    Ok(Json(ApiResponse::ok(st.ops.seatunnel_job_detail(&so.job_id).await?)))
}

async fn seatunnel_job_stop(
    State(st): State<DataWarehouseState>,
    Json(so): Json<SeaTunnelJobIdSo>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    Ok(Json(ApiResponse::ok(st.ops.seatunnel_stop_job(&so.job_id).await?)))
}

async fn seatunnel_job_restart(
    State(st): State<DataWarehouseState>,
    Json(so): Json<SeaTunnelJobIdSo>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    Ok(Json(ApiResponse::ok(st.ops.seatunnel_restart_job(&so.job_id).await?)))
}

// ======================== 11. SyncTask Handlers ========================

async fn sync_list(
    State(st): State<DataWarehouseState>,
    Query(q): Query<SimplePageQuery>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let page = st.ops.sync_list(q).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(page).unwrap_or(Value::Null))))
}

async fn sync_detail(
    State(st): State<DataWarehouseState>,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let row = st.ops.sync_detail(so.id).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(row).unwrap_or(Value::Null))))
}

async fn sync_create(
    State(st): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(req): Json<SyncTaskRequest>,
) -> Result<Json<ApiResponse<i64>>, GatewayError> {
    let id = st.ops.sync_create(req, operator_id(&headers)).await?;
    Ok(Json(ApiResponse::ok(id)))
}

async fn sync_update(
    State(st): State<DataWarehouseState>,
    Json(req): Json<SyncTaskRequest>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let row = st.ops.sync_update(req).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(row).unwrap_or(Value::Null))))
}

async fn sync_start(
    State(st): State<DataWarehouseState>,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let row = st.ops.sync_start(so.id).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(row).unwrap_or(Value::Null))))
}

async fn sync_stop(
    State(st): State<DataWarehouseState>,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let row = st.ops.sync_stop(so.id).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(row).unwrap_or(Value::Null))))
}

async fn sync_delete(
    State(st): State<DataWarehouseState>,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    st.ops.sync_delete(so.id).await?;
    Ok(Json(ApiResponse::ok(())))
}

async fn sync_restart_all_cdc(
    State(st): State<DataWarehouseState>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let batch = st.ops.sync_restart_all_cdc().await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(batch).unwrap_or(Value::Null))))
}

async fn sync_restart_all_cdc_status(
    State(st): State<DataWarehouseState>,
    Json(so): Json<CdcRestartBatchSo>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let batch = st.ops.sync_restart_all_cdc_status(&so.batch_id).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(batch).unwrap_or(Value::Null))))
}

async fn sync_status(
    State(st): State<DataWarehouseState>,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    Ok(Json(ApiResponse::ok(st.ops.sync_status(so.id).await?)))
}

// ======================== 12 & 13. Internal Handlers ========================

async fn internal_table_columns(
    State(st): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(body): Json<Value>,
) -> Result<Json<ApiResponse<Vec<Value>>>, GatewayError> {
    verify_internal(&st, &headers)?;
    let target = body
        .get("datasetOrTable")
        .or_else(|| body.get("tableName"))
        .and_then(Value::as_str)
        .ok_or_else(|| GatewayError::BadRequest("缺少 datasetOrTable".to_string()))?;
    Ok(Json(ApiResponse::ok(st.query_intel.ontology_table_columns(target).await?)))
}

async fn internal_dataset_intelligence(
    State(st): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(body): Json<Value>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    verify_internal(&st, &headers)?;
    Ok(Json(ApiResponse::ok(
        st.query_intel.ontology_dataset_intelligence(body).await?,
    )))
}

async fn internal_dataset_catalog(
    State(st): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(body): Json<Value>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    verify_internal(&st, &headers)?;
    Ok(Json(ApiResponse::ok(st.query_intel.ontology_dataset_catalog(body).await?)))
}

async fn internal_preview_objects(
    State(st): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(body): Json<Value>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    verify_internal(&st, &headers)?;
    Ok(Json(ApiResponse::ok(st.query_intel.ontology_preview_objects(body).await?)))
}

async fn internal_semantic_roles(
    State(st): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(body): Json<Value>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    verify_internal(&st, &headers)?;
    let dataset_id = crate::query_service::extract_optional_dataset_id(&body)
        .ok_or_else(|| GatewayError::BadRequest("datasetId 不能为空".to_string()))?;
    let roles_val = body
        .get("roles")
        .or_else(|| body.get("declarations"))
        .cloned()
        .unwrap_or_else(|| Value::Array(vec![]));
    let roles: Vec<crate::models::SemanticRoleDeclaration> = serde_json::from_value(roles_val)
        .map_err(|e| GatewayError::BadRequest(format!("roles 格式非法: {}", e)))?;
    let req = DatasetFieldSemanticRoleRequest {
        table_id: dataset_id,
        roles,
    };
    Ok(Json(ApiResponse::ok(st.dataset.declare_semantic_roles(req).await?)))
}
