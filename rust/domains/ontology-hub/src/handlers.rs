//! 本体中心 34 个 HTTP 路由处理器（完整对齐 Java `OntologyHubController` `/api/ontology/*`）。

use crate::auth::{
    extract_tenant_ctx, require_perm, PERM_ACTION_APPROVE, PERM_BINDING_MANAGE, PERM_MODEL_EDIT,
    PERM_SNAPSHOT_PUBLISH,
};
use crate::models::{
    ActionDispatchRequest, ApproveTicketRequest, ClassIdRequest, ClassTreeRequest,
    CreateClassRequest, CreatePropertyRequest, CreateRelationRequest, IdRequest,
    PreviewObjectsRequest, PublishSnapshotRequest, ReverseDraftRequest, SaveActionRequest,
    SaveDataBindingRequest, SaveEntityKeyRuleRequest, SaveKnowledgeBindingRequest, UpdateClassRequest,
    UpdatePropertyRequest,
};
use crate::OntologyHubState;
use axum::extract::{Path, Query, State};
use axum::http::HeaderMap;
use axum::routing::{get, post};
use axum::{Json, Router};
use gateway_kernel::{ApiResponse, GatewayError};
use serde_json::Value;

pub fn build_ontology_router(state: OntologyHubState) -> Router {
    let api = Router::new()
        // Class (6)
        .route("/classes/tree", post(class_tree))
        .route("/classes/catalog", get(class_catalog))
        .route("/classes/detail", post(class_detail))
        .route("/classes/create", post(create_class))
        .route("/classes/update", post(update_class))
        .route("/classes/delete", post(delete_class))
        // Property (4)
        .route("/properties/list", post(list_properties))
        .route("/properties/create", post(create_property))
        .route("/properties/update", post(update_property))
        .route("/properties/delete", post(delete_property))
        // Relation (3)
        .route("/relations/list", post(list_relations))
        .route("/relations/create", post(create_relation))
        .route("/relations/delete", post(delete_relation))
        // Data Binding (3)
        .route("/bindings/data/list", post(list_data_bindings))
        .route("/bindings/data/save", post(save_data_binding))
        .route("/bindings/data/delete", post(delete_data_binding))
        // Entity Key Binding (2)
        .route("/bindings/entity-key/save", post(save_entity_key_rule))
        .route("/classes/:code/entity-binding", get(get_entity_binding))
        // Knowledge Binding (3)
        .route("/bindings/knowledge/list", post(list_knowledge_bindings))
        .route("/bindings/knowledge/save", post(save_knowledge_binding))
        .route("/bindings/knowledge/delete", post(delete_knowledge_binding))
        // Action Binding (4)
        .route("/actions/list", post(list_actions))
        .route("/actions/available", post(list_available_actions))
        .route("/actions/save", post(save_action))
        .route("/actions/delete", post(delete_action))
        // Semantic Engine & Action Execution (5)
        .route("/classes/:code/semantic-context", get(semantic_context))
        .route("/classes/:code/preview-objects", post(preview_objects))
        .route("/actions/:actionCode/dry-run", post(dry_run_action))
        .route("/actions/:actionCode/dispatch", post(dispatch_action))
        .route(
            "/actions/approval/:ticketId/approve",
            post(approve_action_ticket),
        )
        // Governance & Snapshots (6)
        .route("/drift-check", post(drift_check))
        .route("/classes/:code/impact", get(impact_analysis))
        .route("/reverse-draft", post(reverse_draft))
        .route("/snapshots/publish", post(publish_snapshot))
        .route("/snapshots/list", post(list_snapshots))
        .route("/snapshots/:id/rollback", post(rollback_snapshot))
        .with_state(state);

    Router::new().nest("/api/ontology", api)
}

fn ok_json<T: serde::Serialize>(data: T) -> Result<Json<ApiResponse<T>>, GatewayError> {
    Ok(Json(ApiResponse::ok(data)))
}

// ======================== Class Handlers ========================

async fn class_tree(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
    body: Option<Json<ClassTreeRequest>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    let req = body.map(|b| b.0).unwrap_or_default();
    let tree = st.model.class_tree(&ctx, req).await?;
    ok_json(serde_json::to_value(tree).unwrap_or(Value::Null))
}

async fn class_catalog(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    let catalog = st.binding.class_catalog(&ctx).await?;
    ok_json(serde_json::to_value(catalog).unwrap_or(Value::Null))
}

async fn class_detail(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
    Json(req): Json<IdRequest>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    let detail = st.model.class_detail(&ctx, req.id).await?;
    ok_json(serde_json::to_value(detail).unwrap_or(Value::Null))
}

async fn create_class(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
    Json(req): Json<CreateClassRequest>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    require_perm(st.redis.as_ref(), &ctx, PERM_MODEL_EDIT).await?;
    let created = st.model.create_class(&ctx, req).await?;
    ok_json(serde_json::to_value(created).unwrap_or(Value::Null))
}

async fn update_class(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
    Json(req): Json<UpdateClassRequest>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    require_perm(st.redis.as_ref(), &ctx, PERM_MODEL_EDIT).await?;
    let updated = st.model.update_class(&ctx, req).await?;
    ok_json(serde_json::to_value(updated).unwrap_or(Value::Null))
}

async fn delete_class(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
    Json(req): Json<IdRequest>,
) -> Result<Json<ApiResponse<bool>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    require_perm(st.redis.as_ref(), &ctx, PERM_MODEL_EDIT).await?;
    st.model.delete_class(&ctx, req.id).await?;
    ok_json(true)
}

// ======================== Property Handlers ========================

async fn list_properties(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
    Json(req): Json<ClassIdRequest>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    let cid = resolve_optional_class_id(&st, ctx.tenant_id, &req)
        .await?
        .ok_or_else(|| GatewayError::BadRequest("classId 或 classCode 不能为空".to_string()))?;
    let list = st.model.list_properties_by_class(ctx.tenant_id, cid).await?;
    ok_json(serde_json::to_value(list).unwrap_or(Value::Null))
}

async fn create_property(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
    Json(req): Json<CreatePropertyRequest>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    require_perm(st.redis.as_ref(), &ctx, PERM_MODEL_EDIT).await?;
    let created = st.model.create_property(&ctx, req).await?;
    ok_json(serde_json::to_value(created).unwrap_or(Value::Null))
}

async fn update_property(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
    Json(req): Json<UpdatePropertyRequest>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    require_perm(st.redis.as_ref(), &ctx, PERM_MODEL_EDIT).await?;
    let updated = st.model.update_property(&ctx, req).await?;
    ok_json(serde_json::to_value(updated).unwrap_or(Value::Null))
}

async fn delete_property(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
    Json(req): Json<IdRequest>,
) -> Result<Json<ApiResponse<bool>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    require_perm(st.redis.as_ref(), &ctx, PERM_MODEL_EDIT).await?;
    st.model.delete_property(&ctx, req.id).await?;
    ok_json(true)
}

// ======================== Relation Handlers ========================

async fn list_relations(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
    body: Option<Json<ClassIdRequest>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    let req = body.map(|b| b.0).unwrap_or_default();
    let list = if let Some(cid) = resolve_optional_class_id(&st, ctx.tenant_id, &req).await? {
        st.model.list_relations_for_class(ctx.tenant_id, cid).await?
    } else {
        st.model.list_all_relations(ctx.tenant_id).await?
    };
    ok_json(serde_json::to_value(list).unwrap_or(Value::Null))
}

async fn create_relation(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
    Json(req): Json<CreateRelationRequest>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    require_perm(st.redis.as_ref(), &ctx, PERM_MODEL_EDIT).await?;
    let created = st.model.create_relation(&ctx, req).await?;
    ok_json(serde_json::to_value(created).unwrap_or(Value::Null))
}

async fn delete_relation(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
    Json(req): Json<IdRequest>,
) -> Result<Json<ApiResponse<bool>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    require_perm(st.redis.as_ref(), &ctx, PERM_MODEL_EDIT).await?;
    st.model.delete_relation(&ctx, req.id).await?;
    ok_json(true)
}

// ======================== Binding Handlers ========================

async fn list_data_bindings(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
    body: Option<Json<ClassIdRequest>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    let req = body.map(|b| b.0).unwrap_or_default();
    let cid = resolve_optional_class_id(&st, ctx.tenant_id, &req).await?;
    let list = st.binding.list_data_bindings(&ctx, cid).await?;
    ok_json(serde_json::to_value(list).unwrap_or(Value::Null))
}

async fn save_data_binding(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
    Json(req): Json<SaveDataBindingRequest>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    require_perm(st.redis.as_ref(), &ctx, PERM_BINDING_MANAGE).await?;
    let saved = st.binding.save_data_binding(&ctx, req).await?;
    ok_json(serde_json::to_value(saved).unwrap_or(Value::Null))
}

async fn delete_data_binding(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
    Json(req): Json<IdRequest>,
) -> Result<Json<ApiResponse<bool>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    require_perm(st.redis.as_ref(), &ctx, PERM_BINDING_MANAGE).await?;
    st.binding.delete_data_binding(&ctx, req.id).await?;
    ok_json(true)
}

async fn list_knowledge_bindings(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
    body: Option<Json<ClassIdRequest>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    let req = body.map(|b| b.0).unwrap_or_default();
    let cid = resolve_optional_class_id(&st, ctx.tenant_id, &req).await?;
    let list = st.binding.list_knowledge_bindings(&ctx, cid).await?;
    ok_json(serde_json::to_value(list).unwrap_or(Value::Null))
}

async fn save_knowledge_binding(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
    Json(req): Json<SaveKnowledgeBindingRequest>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    require_perm(st.redis.as_ref(), &ctx, PERM_BINDING_MANAGE).await?;
    let saved = st.binding.save_knowledge_binding(&ctx, req).await?;
    ok_json(serde_json::to_value(saved).unwrap_or(Value::Null))
}

async fn delete_knowledge_binding(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
    Json(req): Json<IdRequest>,
) -> Result<Json<ApiResponse<bool>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    require_perm(st.redis.as_ref(), &ctx, PERM_BINDING_MANAGE).await?;
    st.binding.delete_knowledge_binding(&ctx, req.id).await?;
    ok_json(true)
}

async fn list_actions(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
    body: Option<Json<ClassIdRequest>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    let req = body.map(|b| b.0).unwrap_or_default();
    let cid = resolve_optional_class_id(&st, ctx.tenant_id, &req).await?;
    let list = st.binding.list_actions(&ctx, cid).await?;
    ok_json(serde_json::to_value(list).unwrap_or(Value::Null))
}

async fn list_available_actions(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
    body: Option<Json<ClassIdRequest>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    let req = body.map(|b| b.0).unwrap_or_default();
    let cid = resolve_optional_class_id(&st, ctx.tenant_id, &req).await?;
    let list = st.binding.list_available_actions(&ctx, cid).await?;
    ok_json(serde_json::to_value(list).unwrap_or(Value::Null))
}

async fn save_action(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
    Json(req): Json<SaveActionRequest>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    require_perm(st.redis.as_ref(), &ctx, PERM_BINDING_MANAGE).await?;
    let saved = st.binding.save_action(&ctx, req).await?;
    ok_json(serde_json::to_value(saved).unwrap_or(Value::Null))
}

async fn delete_action(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
    Json(req): Json<IdRequest>,
) -> Result<Json<ApiResponse<bool>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    require_perm(st.redis.as_ref(), &ctx, PERM_BINDING_MANAGE).await?;
    st.binding.delete_action(&ctx, req.id).await?;
    ok_json(true)
}

// ======================== Engine & Governance Handlers ========================

async fn semantic_context(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
    Path(code): Path<String>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    let vo = st.engine.semantic_context(&ctx, &code).await?;
    ok_json(serde_json::to_value(vo).unwrap_or(Value::Null))
}

async fn preview_objects(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
    Path(code): Path<String>,
    body: Option<Json<PreviewObjectsRequest>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    let req = body.map(|b| b.0).unwrap_or_default();
    let vo = st.engine.preview_objects(&ctx, &code, req).await?;
    ok_json(serde_json::to_value(vo).unwrap_or(Value::Null))
}

async fn dry_run_action(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
    Path(action_code): Path<String>,
    body: Option<Json<ActionDispatchRequest>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    let req = body.map(|b| b.0).unwrap_or_default();
    let vo = st.engine.dry_run_action(&ctx, &action_code, req).await?;
    ok_json(serde_json::to_value(vo).unwrap_or(Value::Null))
}

async fn dispatch_action(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
    Path(action_code): Path<String>,
    body: Option<Json<ActionDispatchRequest>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    let req = body.map(|b| b.0).unwrap_or_default();
    let vo = st.engine.dispatch_action(&ctx, &action_code, req).await?;
    ok_json(serde_json::to_value(vo).unwrap_or(Value::Null))
}

async fn approve_action_ticket(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
    Path(ticket_id): Path<String>,
    body: Option<Json<ApproveTicketRequest>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    require_perm(st.redis.as_ref(), &ctx, PERM_ACTION_APPROVE).await?;
    let req = body.map(|b| b.0).unwrap_or_default();
    let ticket = st.engine.approve_action_ticket(&ctx, &ticket_id, req).await?;
    ok_json(serde_json::to_value(ticket).unwrap_or(Value::Null))
}

async fn drift_check(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
    Query(q): Query<ClassIdRequest>,
    body: Option<Json<ClassIdRequest>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    require_perm(st.redis.as_ref(), &ctx, PERM_BINDING_MANAGE).await?;
    let mut req = body.map(|b| b.0).unwrap_or_default();
    if req.class_id.is_none() {
        req.class_id = q.class_id;
    }
    if req.class_code.is_none() {
        req.class_code = q.class_code;
    }
    let cid = resolve_optional_class_id(&st, ctx.tenant_id, &req).await?;
    let vo = st.governance.drift_check(&ctx, cid).await?;
    ok_json(serde_json::to_value(vo).unwrap_or(Value::Null))
}

async fn impact_analysis(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
    Path(code): Path<String>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    let vo = st.governance.impact_analysis(&ctx, &code).await?;
    ok_json(serde_json::to_value(vo).unwrap_or(Value::Null))
}

async fn reverse_draft(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
    Json(req): Json<ReverseDraftRequest>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    require_perm(st.redis.as_ref(), &ctx, PERM_MODEL_EDIT).await?;
    let vo = st.governance.reverse_draft(&ctx, req).await?;
    ok_json(serde_json::to_value(vo).unwrap_or(Value::Null))
}

async fn publish_snapshot(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
    Json(req): Json<PublishSnapshotRequest>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    require_perm(st.redis.as_ref(), &ctx, PERM_SNAPSHOT_PUBLISH).await?;
    let snap = st.governance.publish_snapshot(&ctx, req).await?;
    ok_json(serde_json::to_value(snap).unwrap_or(Value::Null))
}

async fn list_snapshots(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    let snaps = st.governance.list_snapshots(&ctx).await?;
    ok_json(serde_json::to_value(snaps).unwrap_or(Value::Null))
}

async fn rollback_snapshot(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
    Path(id): Path<i64>,
) -> Result<Json<ApiResponse<bool>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    require_perm(st.redis.as_ref(), &ctx, PERM_SNAPSHOT_PUBLISH).await?;
    st.governance.rollback_snapshot(&ctx, id).await?;
    ok_json(true)
}

async fn resolve_optional_class_id(
    st: &OntologyHubState,
    tenant_id: i64,
    req: &ClassIdRequest,
) -> Result<Option<i64>, GatewayError> {
    if let Some(cid) = req.class_id.filter(|v| *v > 0) {
        return Ok(Some(cid));
    }
    if let Some(code) = req.class_code.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
        let cls = st.model.resolve_class(tenant_id, code).await?;
        return Ok(Some(cls.id));
    }
    Ok(None)
}

// ======================== Entity Key Binding Handlers (2) ========================

async fn save_entity_key_rule(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
    Json(req): Json<SaveEntityKeyRuleRequest>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    require_perm(st.redis.as_ref(), &ctx, PERM_MODEL_EDIT).await?;
    let saved = st.binding.save_entity_key_rule(&ctx, req).await?;
    ok_json(serde_json::to_value(saved).unwrap_or(Value::Null))
}

async fn get_entity_binding(
    State(st): State<OntologyHubState>,
    headers: HeaderMap,
    Path(code): Path<String>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &st.auth_cfg)?;
    let vo = st.binding.get_entity_binding(&ctx, &code).await?;
    ok_json(serde_json::to_value(vo).unwrap_or(Value::Null))
}
