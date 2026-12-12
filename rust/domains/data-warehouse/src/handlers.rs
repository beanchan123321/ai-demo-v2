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
        .route("/api/warehouse/sync/source-columns", post(sync_source_columns))
        // 12. InternalOntologyController (5) + InternalEntityQueryController (1)
        .route("/internal/ontology/table-columns", post(internal_table_columns))
        .route("/internal/ontology/dataset-intelligence", post(internal_dataset_intelligence))
        .route("/internal/ontology/dataset-catalog", post(internal_dataset_catalog))
        .route("/internal/ontology/preview-objects", post(internal_preview_objects))
        .route("/internal/ontology/cancel-query", post(internal_cancel_query))
        .route("/internal/ontology/entity-query", post(internal_entity_query))
        // 13. InternalDatasetFieldMetaController (1)
        .route("/internal/dataset-field-meta/semantic-roles", post(internal_semantic_roles))
        // 14. SemanticMetaController (27)
        .route("/api/warehouse/semantic/models/list", post(sem_list_models))
        .route("/api/warehouse/semantic/models/detail", post(sem_get_model))
        .route("/api/warehouse/semantic/models/init-from-dataset", post(sem_init_from_dataset))
        .route("/api/warehouse/semantic/models/create", post(sem_create_model))
        .route("/api/warehouse/semantic/models/update", post(sem_update_model))
        .route("/api/warehouse/semantic/models/approve", post(sem_approve_model))
        .route("/api/warehouse/semantic/models/delete", post(sem_delete_model))
        .route("/api/warehouse/semantic/dimensions/list", post(sem_list_dimensions))
        .route("/api/warehouse/semantic/dimensions/create", post(sem_create_dimension))
        .route("/api/warehouse/semantic/dimensions/update", post(sem_update_dimension))
        .route("/api/warehouse/semantic/dimensions/delete", post(sem_delete_dimension))
        .route("/api/warehouse/semantic/metrics/list", post(sem_list_metrics))
        .route("/api/warehouse/semantic/metrics/detail", post(sem_get_metric))
        .route("/api/warehouse/semantic/metrics/create", post(sem_create_metric))
        .route("/api/warehouse/semantic/metrics/update", post(sem_update_metric))
        .route("/api/warehouse/semantic/metrics/approve", post(sem_approve_metric))
        .route("/api/warehouse/semantic/metrics/delete", post(sem_delete_metric))
        .route("/api/warehouse/semantic/relations/list", post(sem_list_relations))
        .route("/api/warehouse/semantic/relations/create", post(sem_create_relation))
        .route("/api/warehouse/semantic/relations/update", post(sem_update_relation))
        .route("/api/warehouse/semantic/relations/status", post(sem_update_relation_status))
        .route("/api/warehouse/semantic/relations/import-from-ontology", post(sem_import_relations_from_ontology))
        .route("/api/warehouse/semantic/relations/delete", post(sem_delete_relation))
        .route("/api/warehouse/semantic/golden-qa/list", post(sem_list_golden_qas))
        .route("/api/warehouse/semantic/golden-qa/create", post(sem_create_golden_qa))
        .route("/api/warehouse/semantic/golden-qa/update", post(sem_update_golden_qa))
        .route("/api/warehouse/semantic/golden-qa/delete", post(sem_delete_golden_qa))
        // 15. SemanticQueryController (6)
        .route("/api/warehouse/semantic/query/mql", post(sem_execute_mql))
        .route("/api/warehouse/semantic/query/ask", post(sem_ask_semantic))
        .route("/api/warehouse/semantic/query/drilldown", post(sem_drilldown))
        .route("/api/warehouse/semantic/query/sync-replay", post(sem_replay_pending_sync))
        .route("/internal/warehouse/semantic/mql", post(sem_internal_execute_mql))
        .route("/internal/warehouse/semantic/drilldown", post(sem_internal_drilldown))
        // 16. EntityGraphController (26)
        .merge(crate::entity::entity_router())
        .with_state(state)
}

use admin_infra::header_str;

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
    headers: HeaderMap,
    Json(req): Json<DatasetPreviewRequest>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let uid = admin_infra::extract_user_id_opt(&headers);
    let op = operator_name(&headers);
    let res = st
        .dataset
        .preview_with_user(req, uid, op.as_deref())
        .await?;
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
    headers: HeaderMap,
    Json(so): Json<UserIdSo>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let auth_hdr = admin_infra::header_str(&headers, "authorization");
    let internal_ok = if st.internal_auth.enabled && !st.internal_auth.internal_token.trim().is_empty()
    {
        admin_infra::header_str(&headers, "x-internal-token")
            .map(|t| {
                gateway_kernel::constant_time_eq(
                    t.as_bytes(),
                    st.internal_auth.internal_token.trim().as_bytes(),
                )
            })
            .unwrap_or(false)
    } else {
        true
    };

    let jwt_claims = if let Some(ref auth) = auth_hdr {
        match st.query_intel.decode_bi_dataset_context_jwt(Some(auth)) {
            Ok(c) => Some(c),
            Err(e) if !internal_ok => return Err(e),
            Err(_) => None,
        }
    } else {
        None
    };

    if !internal_ok && jwt_claims.is_none() {
        return Err(GatewayError::Unauthorized(
            "缺少有效的内部认证或 BI_DATASET_CONTEXT 令牌".to_string(),
        ));
    }

    let header_uid = admin_infra::extract_user_id_opt(&headers);
    let effective_uid = if so.user_id > 0 {
        if let Some(huid) = header_uid {
            if huid != so.user_id {
                return Err(GatewayError::Forbidden(
                    "X-User-Id 与请求 userId 不匹配".to_string(),
                ));
            }
        }
        if let Some(ref c) = jwt_claims {
            if c.user_id != so.user_id {
                return Err(GatewayError::Forbidden(
                    "上下文令牌 userId 与请求不匹配".to_string(),
                ));
            }
        }
        so.user_id
    } else if let Some(ref c) = jwt_claims {
        c.user_id
    } else if let Some(huid) = header_uid.filter(|&id| id > 0) {
        huid
    } else {
        return Err(GatewayError::Unauthorized("缺少有效用户身份".to_string()));
    };

    let ctx = st.query_intel.user_context(effective_uid).await?;
    Ok(Json(ApiResponse::ok(serde_json::to_value(ctx).unwrap_or(Value::Null))))
}

async fn chart_data(
    State(st): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(req): Json<ChartDataRequest>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    if let Some(ref ctx) = req.user_context {
        let auth_hdr = admin_infra::header_str(&headers, "authorization");
        st.query_intel
            .verify_bi_dataset_context_jwt(auth_hdr.as_deref(), ctx)?;
    }
    let uid = admin_infra::extract_user_id_opt(&headers);
    let op = operator_name(&headers);
    let vo = st
        .query_intel
        .get_chart_data_with_caller(req, uid, op.as_deref())
        .await?;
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
    let canonical_map = st.resolver.canonical_values_for_dataset(so.id, 200).await?;
    let mut items: Vec<Value> = Vec::with_capacity(rows.len());
    for row in rows {
        let mut v = serde_json::to_value(&row).unwrap_or(Value::Null);
        if let Some(obj) = v.as_object_mut() {
            let key = row
                .origin_name
                .as_deref()
                .or(row.name.as_deref())
                .map(|s| s.trim().to_ascii_lowercase());
            if let Some((entity_type, canonical_values)) =
                key.as_deref().and_then(|k| canonical_map.get(k))
            {
                obj.insert("entityType".to_string(), serde_json::json!(entity_type));
                obj.insert(
                    "canonicalValues".to_string(),
                    serde_json::json!(canonical_values),
                );
                if let Ok(enum_json) = serde_json::to_string(canonical_values) {
                    obj.insert("enumValues".to_string(), Value::String(enum_json));
                }
            }
        }
        items.push(v);
    }
    Ok(Json(ApiResponse::ok(Value::Array(items))))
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
    let rows = st.query_intel.get_schema(so.dataset_id).await?;
    let canonical_map = st
        .resolver
        .canonical_values_for_dataset(so.dataset_id, 200)
        .await?;
    let mut seen: std::collections::HashSet<String> = std::collections::HashSet::new();
    let mut items: Vec<Value> = Vec::with_capacity(rows.len() + canonical_map.len());
    for row in rows {
        let key = row.field_name.trim().to_ascii_lowercase();
        seen.insert(key.clone());
        let mut v = serde_json::to_value(&row).unwrap_or(Value::Null);
        if let Some(obj) = v.as_object_mut() {
            if let Some((entity_type, canonical_values)) = canonical_map.get(&key) {
                obj.insert("entityType".to_string(), serde_json::json!(entity_type));
                obj.insert(
                    "canonicalValues".to_string(),
                    serde_json::json!(canonical_values),
                );
                if let Ok(enum_json) = serde_json::to_string(canonical_values) {
                    obj.insert("enumValues".to_string(), Value::String(enum_json));
                }
            }
        }
        items.push(v);
    }
    let mut extra_keys: Vec<&String> = canonical_map.keys().filter(|k| !seen.contains(*k)).collect();
    extra_keys.sort();
    for key in extra_keys {
        if let Some((entity_type, canonical_values)) = canonical_map.get(key) {
            let enum_json = serde_json::to_string(canonical_values).unwrap_or_else(|_| "[]".to_string());
            items.push(serde_json::json!({
                "datasetId": so.dataset_id,
                "fieldName": key,
                "entityType": entity_type,
                "canonicalValues": canonical_values,
                "enumValues": enum_json,
            }));
        }
    }
    Ok(Json(ApiResponse::ok(Value::Array(items))))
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


// ======================== 补充 3 个独立路由处理器 ========================

#[derive(Debug, serde::Deserialize)]
#[serde(rename_all = "camelCase")]
struct SourceColumnsQuerySo {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    datasource_id: i64,
    table_name: String,
    target_table: Option<String>,
}

async fn sync_source_columns(
    State(state): State<DataWarehouseState>,
    Json(req): Json<SourceColumnsQuerySo>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    if req.table_name.trim().is_empty() {
        return Err(GatewayError::BadRequest("源表名不能为空".to_string()));
    }
    let fields = state
        .datasource
        .table_fields(req.datasource_id, req.table_name.trim())
        .await?;
    let target_exists = if let Some(tt) = req.target_table.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
        sqlx::query_scalar::<_, i64>(
            "SELECT COUNT(*) FROM information_schema.tables WHERE table_name = ? LIMIT 1",
        )
        .bind(tt)
        .fetch_one(&state.db)
        .await
        .map(|c| c > 0)
        .unwrap_or(false)
    } else {
        false
    };
    let columns: Vec<Value> = fields
        .into_iter()
        .map(|f| {
            let lower = f.name.to_lowercase();
            let (sensitivity, suggest_exclude) = if lower.contains("password")
                || lower.contains("passwd")
                || lower.contains("secret")
                || lower.contains("token")
            {
                ("SECRET", true)
            } else if lower.contains("phone")
                || lower.contains("mobile")
                || lower.contains("id_card")
                || lower.contains("email")
            {
                ("PII", false)
            } else {
                ("NORMAL", false)
            };
            serde_json::json!({
                "columnName": f.name,
                "dataType": f.field_type,
                "comment": f.comment,
                "nullable": !f.primary_key,
                "primaryKey": f.primary_key,
                "sensitivityLevel": sensitivity,
                "suggestExclude": suggest_exclude,
            })
        })
        .collect();
    Ok(Json(ApiResponse::ok(serde_json::json!({
        "targetTableExists": target_exists,
        "columns": columns,
    }))))
}

async fn internal_cancel_query(
    State(state): State<DataWarehouseState>,
    headers: HeaderMap,
    body: Option<Json<Value>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    verify_internal(&state, &headers)?;
    let trace_id = body
        .as_ref()
        .and_then(|b| b.get("traceId").or_else(|| b.get("queryId")).or_else(|| b.get("sessionId")))
        .and_then(Value::as_str)
        .unwrap_or("")
        .trim()
        .to_string();
    let cancelled = if trace_id.is_empty() {
        0
    } else {
        state.query_intel.cancel_queries(&trace_id).await
    };
    Ok(Json(ApiResponse::ok(serde_json::json!({
        "traceId": trace_id,
        "cancelledStatements": cancelled,
    }))))
}

#[derive(Debug, serde::Deserialize)]
#[serde(rename_all = "camelCase")]
struct EntityRowScope {
    field: Option<String>,
    values: Option<Vec<String>>,
    #[serde(default)]
    include_null: bool,
}

#[derive(Debug, serde::Deserialize)]
#[serde(rename_all = "camelCase")]
struct EntityQueryReq {
    dataset_or_table: String,
    pk_field: String,
    entity_ids: Vec<String>,
    fields: Option<Vec<String>>,
    row_scope: Option<EntityRowScope>,
    top_n: Option<usize>,
}

async fn internal_entity_query(
    State(state): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(req): Json<EntityQueryReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    verify_internal(&state, &headers)?;
    let raw_ds = req.dataset_or_table.trim();
    let dataset_id: i64 = raw_ds
        .strip_prefix("ds:")
        .unwrap_or(raw_ds)
        .trim()
        .parse()
        .map_err(|_| GatewayError::BadRequest(format!("非法 datasetOrTable: {}", raw_ds)))?;
    let pk = req.pk_field.trim();
    if pk.is_empty() || !pk.chars().all(|c| c.is_ascii_alphanumeric() || c == '_') {
        return Err(GatewayError::BadRequest(format!("非法主键列: {}", pk)));
    }
    if req.entity_ids.is_empty() || req.entity_ids.len() > 20_000 {
        return Err(GatewayError::BadRequest("entityIds 需在 1..=20000 之间".to_string()));
    }
    let mut dedup: Vec<String> = Vec::new();
    let mut seen = std::collections::HashSet::new();
    for id in req.entity_ids {
        let t = id.trim().to_string();
        if !t.is_empty() && seen.insert(t.clone()) {
            dedup.push(t);
        }
    }
    let requested_ids = dedup.len();
    let select_cols = match req.fields {
        Some(ref cols) if !cols.is_empty() => {
            let mut safe = Vec::new();
            for c in cols {
                let ct = c.trim();
                if !ct.is_empty() && ct.chars().all(|ch| ch.is_ascii_alphanumeric() || ch == '_') {
                    safe.push(format!("`{}`", ct));
                }
            }
            if safe.is_empty() { "*".to_string() } else { safe.join(", ") }
        }
        _ => "*".to_string(),
    };
    let (_, _, from_expr) = state.dataset.resolve_dataset_source(dataset_id).await?;
    let mut all_rows: Vec<std::collections::HashMap<String, Value>> = Vec::new();
    let mut batches = 0usize;
    let scope_clause = if let Some(ref sc) = req.row_scope {
        if let Some(ref f) = sc.field.as_deref().map(str::trim).filter(|s| !s.is_empty() && s.chars().all(|ch| ch.is_ascii_alphanumeric() || ch == '_')) {
            let vals = sc.values.clone().unwrap_or_default();
            if vals.is_empty() {
                if sc.include_null { Some(format!("`{}` IS NULL", f)) } else { Some("1 = 0".to_string()) }
            } else {
                let lit = vals
                    .iter()
                    .map(|v| format!("'{}'", v.replace('\\', "\\\\").replace('\'', "''")))
                    .collect::<Vec<_>>()
                    .join(", ");
                if sc.include_null {
                    Some(format!("(`{}` IN ({}) OR `{}` IS NULL)", f, lit, f))
                } else {
                    Some(format!("`{}` IN ({})", f, lit))
                }
            }
        } else {
            None
        }
    } else {
        None
    };

    for chunk in dedup.chunks(500) {
        batches += 1;
        let in_list = chunk
            .iter()
            .map(|v| format!("'{}'", v.replace('\\', "\\\\").replace('\'', "''")))
            .collect::<Vec<_>>()
            .join(", ");
        let mut sql = format!("SELECT {} FROM {} WHERE `{}` IN ({})", select_cols, from_expr, pk, in_list);
        if let Some(ref sc) = scope_clause {
            sql.push_str(" AND ");
            sql.push_str(sc);
        }
        crate::sql_guard::BiSqlValidator::validate(&sql)?;
        let res = state.dataset.execute_dataset_sql(dataset_id, Some(&sql), 5000).await?;
        all_rows.extend(res.rows);
    }

    let mut matched_set = std::collections::HashSet::new();
    for r in &all_rows {
        if let Some(v) = r.get(pk) {
            let s = match v {
                Value::String(s) => s.clone(),
                other => other.to_string(),
            };
            matched_set.insert(s);
        }
    }
    let matched_ids = matched_set.len();
    let missing_ids = requested_ids.saturating_sub(matched_ids);
    let top_n = req.top_n.unwrap_or(5).clamp(1, 50);
    let top_rows = all_rows.iter().take(top_n).cloned().collect::<Vec<_>>();
    Ok(Json(ApiResponse::ok(serde_json::json!({
        "rows": all_rows,
        "totalRows": all_rows.len(),
        "requestedIds": requested_ids,
        "matchedIds": matched_ids,
        "missingIds": missing_ids,
        "batches": batches,
        "topRows": top_rows,
        "parameterized": false,
        "dataSyncedAt": chrono::Utc::now().to_rfc3339(),
    }))))
}

// ======================== V10 语义层 33 个路由处理器 ========================

async fn sem_list_models(
    State(state): State<DataWarehouseState>,
    req: Option<Json<crate::semantic::ModelQueryReq>>,
) -> Result<Json<ApiResponse<Vec<crate::semantic::SemModel>>>, GatewayError> {
    let data = state.semantic.list_models(req.map(|j| j.0).unwrap_or_default()).await?;
    Ok(Json(ApiResponse::ok(data)))
}

async fn sem_get_model(
    State(state): State<DataWarehouseState>,
    Json(req): Json<crate::semantic::SemIdReq>,
) -> Result<Json<ApiResponse<crate::semantic::SemModel>>, GatewayError> {
    Ok(Json(ApiResponse::ok(state.semantic.get_model(req.id).await?)))
}

async fn sem_init_from_dataset(
    State(state): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(req): Json<crate::semantic::InitFromDatasetReq>,
) -> Result<Json<ApiResponse<crate::semantic::InitFromDatasetResp>>, GatewayError> {
    let op = crate::semantic::SemanticAccessGuard::assure_manage_access(&headers)?;
    Ok(Json(ApiResponse::ok(state.semantic.init_from_dataset(req, &op).await?)))
}

async fn sem_create_model(
    State(state): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(model): Json<crate::semantic::SemModel>,
) -> Result<Json<ApiResponse<crate::semantic::SemModel>>, GatewayError> {
    let op = crate::semantic::SemanticAccessGuard::assure_manage_access(&headers)?;
    Ok(Json(ApiResponse::ok(state.semantic.create_model(model, &op).await?)))
}

async fn sem_update_model(
    State(state): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(model): Json<crate::semantic::SemModel>,
) -> Result<Json<ApiResponse<crate::semantic::SemModel>>, GatewayError> {
    let op = crate::semantic::SemanticAccessGuard::assure_manage_access(&headers)?;
    Ok(Json(ApiResponse::ok(state.semantic.update_model(model, &op).await?)))
}

async fn sem_approve_model(
    State(state): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(req): Json<crate::semantic::ApprovalReq>,
) -> Result<Json<ApiResponse<crate::semantic::SemModel>>, GatewayError> {
    let op = crate::semantic::SemanticAccessGuard::assure_manage_access(&headers)?;
    Ok(Json(ApiResponse::ok(state.semantic.approve_model(req, &op).await?)))
}

async fn sem_delete_model(
    State(state): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(req): Json<crate::semantic::SemIdReq>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let op = crate::semantic::SemanticAccessGuard::assure_manage_access(&headers)?;
    state.semantic.delete_model(req.id, &op).await?;
    Ok(Json(ApiResponse::ok(())))
}

async fn sem_list_dimensions(
    State(state): State<DataWarehouseState>,
    req: Option<Json<crate::semantic::DimensionQueryReq>>,
) -> Result<Json<ApiResponse<Vec<crate::semantic::SemDimension>>>, GatewayError> {
    let data = state.semantic.list_dimensions(req.map(|j| j.0).unwrap_or_default()).await?;
    Ok(Json(ApiResponse::ok(data)))
}

async fn sem_create_dimension(
    State(state): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(dim): Json<crate::semantic::SemDimension>,
) -> Result<Json<ApiResponse<crate::semantic::SemDimension>>, GatewayError> {
    let op = crate::semantic::SemanticAccessGuard::assure_manage_access(&headers)?;
    Ok(Json(ApiResponse::ok(state.semantic.create_dimension(dim, &op).await?)))
}

async fn sem_update_dimension(
    State(state): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(dim): Json<crate::semantic::SemDimension>,
) -> Result<Json<ApiResponse<crate::semantic::SemDimension>>, GatewayError> {
    let op = crate::semantic::SemanticAccessGuard::assure_manage_access(&headers)?;
    Ok(Json(ApiResponse::ok(state.semantic.update_dimension(dim, &op).await?)))
}

async fn sem_delete_dimension(
    State(state): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(req): Json<crate::semantic::SemIdReq>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let op = crate::semantic::SemanticAccessGuard::assure_manage_access(&headers)?;
    state.semantic.delete_dimension(req.id, &op).await?;
    Ok(Json(ApiResponse::ok(())))
}

async fn sem_list_metrics(
    State(state): State<DataWarehouseState>,
    req: Option<Json<crate::semantic::MetricQueryReq>>,
) -> Result<Json<ApiResponse<Vec<crate::semantic::SemMetric>>>, GatewayError> {
    let data = state.semantic.list_metrics(req.map(|j| j.0).unwrap_or_default()).await?;
    Ok(Json(ApiResponse::ok(data)))
}

async fn sem_get_metric(
    State(state): State<DataWarehouseState>,
    Json(req): Json<crate::semantic::SemIdReq>,
) -> Result<Json<ApiResponse<crate::semantic::SemMetric>>, GatewayError> {
    Ok(Json(ApiResponse::ok(state.semantic.get_metric(req.id).await?)))
}

async fn sem_create_metric(
    State(state): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(metric): Json<crate::semantic::SemMetric>,
) -> Result<Json<ApiResponse<crate::semantic::SemMetric>>, GatewayError> {
    let op = crate::semantic::SemanticAccessGuard::assure_manage_access(&headers)?;
    Ok(Json(ApiResponse::ok(state.semantic.create_metric(metric, &op).await?)))
}

async fn sem_update_metric(
    State(state): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(metric): Json<crate::semantic::SemMetric>,
) -> Result<Json<ApiResponse<crate::semantic::SemMetric>>, GatewayError> {
    let op = crate::semantic::SemanticAccessGuard::assure_manage_access(&headers)?;
    Ok(Json(ApiResponse::ok(state.semantic.update_metric(metric, &op).await?)))
}

async fn sem_approve_metric(
    State(state): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(req): Json<crate::semantic::ApprovalReq>,
) -> Result<Json<ApiResponse<crate::semantic::SemMetric>>, GatewayError> {
    let op = crate::semantic::SemanticAccessGuard::assure_manage_access(&headers)?;
    Ok(Json(ApiResponse::ok(state.semantic.approve_metric(req, &op).await?)))
}

async fn sem_delete_metric(
    State(state): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(req): Json<crate::semantic::SemIdReq>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let op = crate::semantic::SemanticAccessGuard::assure_manage_access(&headers)?;
    state.semantic.delete_metric(req.id, &op).await?;
    Ok(Json(ApiResponse::ok(())))
}

async fn sem_list_relations(
    State(state): State<DataWarehouseState>,
    req: Option<Json<crate::semantic::RelationQueryReq>>,
) -> Result<Json<ApiResponse<Vec<crate::semantic::SemRelation>>>, GatewayError> {
    let data = state.semantic.list_relations(req.map(|j| j.0).unwrap_or_default()).await?;
    Ok(Json(ApiResponse::ok(data)))
}

async fn sem_create_relation(
    State(state): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(rel): Json<crate::semantic::SemRelation>,
) -> Result<Json<ApiResponse<crate::semantic::SemRelation>>, GatewayError> {
    let op = crate::semantic::SemanticAccessGuard::assure_manage_access(&headers)?;
    Ok(Json(ApiResponse::ok(state.semantic.create_relation(rel, &op).await?)))
}

async fn sem_update_relation(
    State(state): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(rel): Json<crate::semantic::SemRelation>,
) -> Result<Json<ApiResponse<crate::semantic::SemRelation>>, GatewayError> {
    let op = crate::semantic::SemanticAccessGuard::assure_manage_access(&headers)?;
    Ok(Json(ApiResponse::ok(state.semantic.update_relation(rel, &op).await?)))
}

async fn sem_update_relation_status(
    State(state): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(req): Json<crate::semantic::RelationStatusReq>,
) -> Result<Json<ApiResponse<crate::semantic::SemRelation>>, GatewayError> {
    let op = crate::semantic::SemanticAccessGuard::assure_manage_access(&headers)?;
    Ok(Json(ApiResponse::ok(state.semantic.update_relation_status(req, &op).await?)))
}

async fn sem_import_relations_from_ontology(
    State(state): State<DataWarehouseState>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<crate::semantic::OntologyRelationImportResult>>, GatewayError> {
    let op = crate::semantic::SemanticAccessGuard::assure_manage_access(&headers)?;
    Ok(Json(ApiResponse::ok(state.semantic.import_relations_from_ontology(&op).await?)))
}

async fn sem_delete_relation(
    State(state): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(req): Json<crate::semantic::SemIdReq>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let op = crate::semantic::SemanticAccessGuard::assure_manage_access(&headers)?;
    state.semantic.delete_relation(req.id, &op).await?;
    Ok(Json(ApiResponse::ok(())))
}

async fn sem_list_golden_qas(
    State(state): State<DataWarehouseState>,
    req: Option<Json<crate::semantic::GoldenQaQueryReq>>,
) -> Result<Json<ApiResponse<Vec<crate::semantic::SemGoldenQa>>>, GatewayError> {
    let data = state.semantic.list_golden_qas(req.map(|j| j.0).unwrap_or_default()).await?;
    Ok(Json(ApiResponse::ok(data)))
}

async fn sem_create_golden_qa(
    State(state): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(qa): Json<crate::semantic::SemGoldenQa>,
) -> Result<Json<ApiResponse<crate::semantic::SemGoldenQa>>, GatewayError> {
    let op = crate::semantic::SemanticAccessGuard::assure_manage_access(&headers)?;
    Ok(Json(ApiResponse::ok(state.semantic.create_golden_qa(qa, &op).await?)))
}

async fn sem_update_golden_qa(
    State(state): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(qa): Json<crate::semantic::SemGoldenQa>,
) -> Result<Json<ApiResponse<crate::semantic::SemGoldenQa>>, GatewayError> {
    let op = crate::semantic::SemanticAccessGuard::assure_manage_access(&headers)?;
    Ok(Json(ApiResponse::ok(state.semantic.update_golden_qa(qa, &op).await?)))
}

async fn sem_delete_golden_qa(
    State(state): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(req): Json<crate::semantic::SemIdReq>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let op = crate::semantic::SemanticAccessGuard::assure_manage_access(&headers)?;
    state.semantic.delete_golden_qa(req.id, &op).await?;
    Ok(Json(ApiResponse::ok(())))
}

async fn sem_execute_mql(
    State(state): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(req): Json<crate::semantic::MqlExecuteReq>,
) -> Result<Json<ApiResponse<crate::models::QueryResponse>>, GatewayError> {
    let uid = crate::semantic::SemanticAccessGuard::require_authenticated_user(&headers)?;
    let trace_id = req.trace_id.or_else(|| header_str(&headers, "x-trace-id"));
    let mql = req.mql.ok_or_else(|| GatewayError::BadRequest("mql 不能为空".to_string()))?;
    Ok(Json(ApiResponse::ok(state.semantic.execute_mql(mql, uid, trace_id).await?)))
}

async fn sem_ask_semantic(
    State(state): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(req): Json<crate::semantic::AskSemanticReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let uid = crate::semantic::SemanticAccessGuard::require_authenticated_user(&headers)?;
    let trace_id = req.trace_id.or_else(|| header_str(&headers, "x-trace-id"));
    Ok(Json(ApiResponse::ok(state.semantic.ask_semantic(req.question, uid, trace_id).await?)))
}

async fn sem_drilldown(
    State(state): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(mut req): Json<crate::semantic::DrilldownRequest>,
) -> Result<Json<ApiResponse<crate::models::QueryResponse>>, GatewayError> {
    let uid = crate::semantic::SemanticAccessGuard::require_authenticated_user(&headers)?;
    req.user_id = Some(uid);
    if req.trace_id.is_none() {
        req.trace_id = header_str(&headers, "x-trace-id");
    }
    Ok(Json(ApiResponse::ok(state.semantic.drilldown(req).await?)))
}

async fn sem_replay_pending_sync(
    State(state): State<DataWarehouseState>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<i32>>, GatewayError> {
    let _op = crate::semantic::SemanticAccessGuard::assure_manage_access(&headers)?;
    Ok(Json(ApiResponse::ok(state.semantic.replay_pending_sync().await?)))
}

async fn sem_internal_execute_mql(
    State(state): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(req): Json<crate::semantic::MqlExecuteReq>,
) -> Result<Json<ApiResponse<crate::models::QueryResponse>>, GatewayError> {
    let op_id = crate::semantic::verify_internal_semantic_headers(&state, &headers)?;
    let uid = req.user_id.unwrap_or(op_id);
    let trace_id = req.trace_id.or_else(|| header_str(&headers, "x-trace-id"));
    let mql = req.mql.ok_or_else(|| GatewayError::BadRequest("mql 不能为空".to_string()))?;
    Ok(Json(ApiResponse::ok(state.semantic.execute_mql(mql, uid, trace_id).await?)))
}

async fn sem_internal_drilldown(
    State(state): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(mut req): Json<crate::semantic::DrilldownRequest>,
) -> Result<Json<ApiResponse<crate::models::QueryResponse>>, GatewayError> {
    let op_id = crate::semantic::verify_internal_semantic_headers(&state, &headers)?;
    if req.user_id.is_none() {
        req.user_id = Some(op_id);
    }
    if req.trace_id.is_none() {
        req.trace_id = header_str(&headers, "x-trace-id");
    }
    Ok(Json(ApiResponse::ok(state.semantic.drilldown(req).await?)))
}
