//! 数据图谱（实体对齐）HTTP 路由处理器（`/api/warehouse/entity/**`，全量 POST + JSON）。

use crate::entity::model::{
    EntityAliasConfirmReq, EntityAliasListReq, EntityAliasReassignReq, EntityAliasRejectReq,
    EntityAliasSaveReq, EntityBindingListReq, EntityBindingSaveReq, EntityChangelogReq,
    EntityGraphReq, EntityIdReq, EntityListReq, EntityMergeReq, EntityResolveReq, EntitySaveReq,
    EntityScanReq, EntityScanStatusReq, EntitySplitReq, EntitySuggestReq, EntityTypeListReq,
    EntityTypeSaveReq,
};
use crate::DataWarehouseState;
use admin_infra::header_str;
use axum::extract::State;
use axum::http::HeaderMap;
use axum::routing::post;
use axum::{Json, Router};
use gateway_kernel::{ApiResponse, GatewayError};
use serde_json::Value;

pub fn entity_router() -> Router<DataWarehouseState> {
    Router::new()
        // 1. Entity Types (4)
        .route("/api/warehouse/entity/type/list", post(type_list))
        .route("/api/warehouse/entity/type/save", post(type_save))
        .route("/api/warehouse/entity/type/update", post(type_update))
        .route("/api/warehouse/entity/type/delete", post(type_delete))
        // 2. Standard Entities (7)
        .route("/api/warehouse/entity/list", post(entity_list))
        .route("/api/warehouse/entity/detail", post(entity_detail))
        .route("/api/warehouse/entity/save", post(entity_save))
        .route("/api/warehouse/entity/update", post(entity_update))
        .route("/api/warehouse/entity/delete", post(entity_delete))
        .route("/api/warehouse/entity/merge", post(entity_merge))
        .route("/api/warehouse/entity/split", post(entity_split))
        // 3. Aliases & Review Queue (6)
        .route("/api/warehouse/entity/alias/list", post(alias_list))
        .route("/api/warehouse/entity/alias/save", post(alias_save))
        .route("/api/warehouse/entity/alias/confirm", post(alias_confirm))
        .route("/api/warehouse/entity/alias/reject", post(alias_reject))
        .route("/api/warehouse/entity/alias/reassign", post(alias_reassign))
        .route("/api/warehouse/entity/alias/delete", post(alias_delete))
        // 4. Field Bindings (3)
        .route("/api/warehouse/entity/binding/list", post(binding_list))
        .route("/api/warehouse/entity/binding/save", post(binding_save))
        .route("/api/warehouse/entity/binding/delete", post(binding_delete))
        // 5. Scan / Suggest / Graph / Resolve / Changelog (6)
        .route("/api/warehouse/entity/scan", post(entity_scan))
        .route("/api/warehouse/entity/scan/status", post(entity_scan_status))
        .route("/api/warehouse/entity/suggest", post(entity_suggest))
        .route("/api/warehouse/entity/graph", post(entity_graph))
        .route("/api/warehouse/entity/resolve", post(entity_resolve))
        .route("/api/warehouse/entity/changelog", post(entity_changelog))
}

fn operator_name(headers: &HeaderMap) -> Option<String> {
    header_str(headers, "x-operator-name")
        .or_else(|| header_str(headers, "x-user-name"))
        .or_else(|| header_str(headers, "x-username"))
        .or_else(|| header_str(headers, "x-user-id"))
}

// ---------- Entity Types ----------

async fn type_list(
    State(st): State<DataWarehouseState>,
    req: Option<Json<EntityTypeListReq>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let data = st
        .entity
        .list_types(req.map(|j| j.0).unwrap_or_default())
        .await?;
    Ok(Json(ApiResponse::ok(
        serde_json::to_value(data).unwrap_or(Value::Null),
    )))
}

async fn type_save(
    State(st): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(req): Json<EntityTypeSaveReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let op = operator_name(&headers);
    let data = st.entity.save_type(req, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(
        serde_json::to_value(data).unwrap_or(Value::Null),
    )))
}

async fn type_update(
    State(st): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(req): Json<EntityTypeSaveReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let op = operator_name(&headers);
    let data = st.entity.update_type(req, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(
        serde_json::to_value(data).unwrap_or(Value::Null),
    )))
}

async fn type_delete(
    State(st): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(req): Json<EntityIdReq>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let op = operator_name(&headers);
    st.entity.delete_type(req.id, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(())))
}

// ---------- Standard Entities ----------

async fn entity_list(
    State(st): State<DataWarehouseState>,
    req: Option<Json<EntityListReq>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let page = st
        .entity
        .list_entities(req.map(|j| j.0).unwrap_or_default())
        .await?;
    Ok(Json(ApiResponse::ok(
        serde_json::to_value(page).unwrap_or(Value::Null),
    )))
}

async fn entity_detail(
    State(st): State<DataWarehouseState>,
    Json(req): Json<EntityIdReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let vo = st.entity.entity_detail(req.id).await?;
    Ok(Json(ApiResponse::ok(
        serde_json::to_value(vo).unwrap_or(Value::Null),
    )))
}

async fn entity_save(
    State(st): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(req): Json<EntitySaveReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let op = operator_name(&headers);
    let data = st.entity.save_entity(req, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(
        serde_json::to_value(data).unwrap_or(Value::Null),
    )))
}

async fn entity_update(
    State(st): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(req): Json<EntitySaveReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let op = operator_name(&headers);
    let data = st.entity.update_entity(req, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(
        serde_json::to_value(data).unwrap_or(Value::Null),
    )))
}

async fn entity_delete(
    State(st): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(req): Json<EntityIdReq>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let op = operator_name(&headers);
    st.entity.delete_entity(req.id, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(())))
}

async fn entity_merge(
    State(st): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(req): Json<EntityMergeReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let op = operator_name(&headers);
    let data = st.entity.merge_entities(req, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(
        serde_json::to_value(data).unwrap_or(Value::Null),
    )))
}

async fn entity_split(
    State(st): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(req): Json<EntitySplitReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let op = operator_name(&headers);
    let data = st.entity.split_entity(req, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(
        serde_json::to_value(data).unwrap_or(Value::Null),
    )))
}

// ---------- Aliases ----------

async fn alias_list(
    State(st): State<DataWarehouseState>,
    req: Option<Json<EntityAliasListReq>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let page = st
        .entity
        .list_aliases(req.map(|j| j.0).unwrap_or_default())
        .await?;
    Ok(Json(ApiResponse::ok(
        serde_json::to_value(page).unwrap_or(Value::Null),
    )))
}

async fn alias_save(
    State(st): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(req): Json<EntityAliasSaveReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let op = operator_name(&headers);
    let data = st.entity.save_alias(req, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(
        serde_json::to_value(data).unwrap_or(Value::Null),
    )))
}

async fn alias_confirm(
    State(st): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(req): Json<EntityAliasConfirmReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let op = operator_name(&headers);
    let data = st.entity.confirm_alias(req, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(
        serde_json::to_value(data).unwrap_or(Value::Null),
    )))
}

async fn alias_reject(
    State(st): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(req): Json<EntityAliasRejectReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let op = operator_name(&headers);
    let data = st.entity.reject_alias(req, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(
        serde_json::to_value(data).unwrap_or(Value::Null),
    )))
}

async fn alias_reassign(
    State(st): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(req): Json<EntityAliasReassignReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let op = operator_name(&headers);
    let data = st.entity.reassign_alias(req, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(
        serde_json::to_value(data).unwrap_or(Value::Null),
    )))
}

async fn alias_delete(
    State(st): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(req): Json<EntityIdReq>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let op = operator_name(&headers);
    st.entity.delete_alias(req.id, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(())))
}

// ---------- Field Bindings ----------

async fn binding_list(
    State(st): State<DataWarehouseState>,
    req: Option<Json<EntityBindingListReq>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let data = st
        .entity
        .list_bindings(req.map(|j| j.0).unwrap_or_default())
        .await?;
    Ok(Json(ApiResponse::ok(
        serde_json::to_value(data).unwrap_or(Value::Null),
    )))
}

async fn binding_save(
    State(st): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(req): Json<EntityBindingSaveReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let op = operator_name(&headers);
    let data = st.entity.save_binding(req, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(
        serde_json::to_value(data).unwrap_or(Value::Null),
    )))
}

async fn binding_delete(
    State(st): State<DataWarehouseState>,
    headers: HeaderMap,
    Json(req): Json<EntityIdReq>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let op = operator_name(&headers);
    st.entity.delete_binding(req.id, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(())))
}

// ---------- Scan / Suggest / Graph / Resolve / Changelog ----------

async fn entity_scan(
    State(st): State<DataWarehouseState>,
    req: Option<Json<EntityScanReq>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let data = st
        .entity
        .start_scan(req.map(|j| j.0).unwrap_or_default())
        .await?;
    Ok(Json(ApiResponse::ok(
        serde_json::to_value(data).unwrap_or(Value::Null),
    )))
}

async fn entity_scan_status(
    State(st): State<DataWarehouseState>,
    Json(req): Json<EntityScanStatusReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let data = st.entity.scan_status(&req.task_id).await?;
    Ok(Json(ApiResponse::ok(
        serde_json::to_value(data).unwrap_or(Value::Null),
    )))
}

async fn entity_suggest(
    State(st): State<DataWarehouseState>,
    Json(req): Json<EntitySuggestReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let data = st.entity.suggest_candidates(req).await?;
    Ok(Json(ApiResponse::ok(
        serde_json::to_value(data).unwrap_or(Value::Null),
    )))
}

async fn entity_graph(
    State(st): State<DataWarehouseState>,
    req: Option<Json<EntityGraphReq>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let data = st
        .entity
        .get_graph(req.map(|j| j.0).unwrap_or_default())
        .await?;
    Ok(Json(ApiResponse::ok(
        serde_json::to_value(data).unwrap_or(Value::Null),
    )))
}

async fn entity_resolve(
    State(st): State<DataWarehouseState>,
    Json(req): Json<EntityResolveReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let data = st.entity.resolve_text(req).await?;
    Ok(Json(ApiResponse::ok(
        serde_json::to_value(data).unwrap_or(Value::Null),
    )))
}

async fn entity_changelog(
    State(st): State<DataWarehouseState>,
    req: Option<Json<EntityChangelogReq>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let data = st
        .entity
        .list_changelog(req.map(|j| j.0).unwrap_or_default())
        .await?;
    Ok(Json(ApiResponse::ok(
        serde_json::to_value(data).unwrap_or(Value::Null),
    )))
}
