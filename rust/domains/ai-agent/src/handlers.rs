//! `ai-agent` 领域全部 38 个 HTTP 端点（100% 路由与 JSON 协议对齐原 Java `api/ai-agent-service`）。

use crate::content_version_service::{
    default_answer_templates, default_message_templates, ContentDetailReq, ContentEvictReq,
    ContentHistoryReq, ContentQueryReq, ContentSaveDraftReq, ContentVersionActionReq,
    TYPE_ANSWER_TEMPLATE, TYPE_MESSAGE,
};
use crate::models::{
    AgentQueryReq, AgentSaveReq, DispatchActionReq, IdReq, IntentEvalRunReq,
    InternalTargetEnabledReq, McpQueryReq, McpServerSaveReq, ReplayQuery, RouteEvalCaseSaveReq,
    RunApproveReq, RunCancelReq, RunQueryReq, RunStepsReq, RunStreamReq, RunSupplementReq,
    SkillImportMdReq,
    SkillQueryReq, SkillSaveReq, ToggleReq, ToolListReq, ToolSaveReq,
};
use crate::AiAgentState;
use axum::extract::{Path, Query, State};
use axum::http::HeaderMap;
use axum::response::sse::{KeepAlive, Sse};
use axum::routing::{get, post};
use axum::{Json, Router};
use gateway_kernel::{ApiResponse, GatewayError};
use ontology_hub::auth::extract_tenant_ctx;
use serde_json::{json, Value};

pub fn build_ai_agent_router(state: AiAgentState) -> Router {
    Router::new()
        // Agent Manage (6)
        .route("/api/agent/agents/list", post(list_agents))
        .route("/api/agent/agents/detail", post(agent_detail))
        .route("/api/agent/agents/create", post(create_agent))
        .route("/api/agent/agents/update", post(update_agent))
        .route("/api/agent/agents/toggle", post(toggle_agent))
        .route("/api/agent/agents/delete", post(delete_agent))
        // Skill Manage (8)
        .route("/api/agent/skills/list", post(list_skills))
        .route("/api/agent/skills/detail", post(skill_detail))
        .route("/api/agent/skills/create", post(create_skill))
        .route("/api/agent/skills/update", post(update_skill))
        .route("/api/agent/skills/publish", post(publish_skill))
        .route("/api/agent/skills/import-md", post(import_skill_md))
        .route("/api/agent/skills/export-md", post(export_skill_md))
        .route("/api/agent/skills/delete", post(delete_skill))
        // Tool Registry & Governance (5)
        .route("/api/agent/tools/list", post(list_tools))
        .route("/api/agent/tools/toggle", post(toggle_tool))
        .route("/api/agent/tools/save", post(save_tool))
        .route("/api/agent/tools/governance-report", post(governance_report))
        .route("/api/agent/tools/governance-align", post(governance_align))
        // MCP Servers (4)
        .route("/api/agent/mcp-servers/list", post(list_mcp_servers))
        .route("/api/agent/mcp-servers/save", post(save_mcp_server))
        .route("/api/agent/mcp-servers/:id/sync-tools", post(sync_mcp_tools))
        .route("/api/agent/mcp-servers/delete", post(delete_mcp_server))
        // Route Eval (5)
        .route("/api/agent/eval/cases/list", post(list_eval_cases))
        .route("/api/agent/eval/cases", post(save_eval_case))
        .route("/api/agent/eval/cases/delete", post(delete_eval_case))
        .route("/api/agent/eval/runs", post(run_route_eval))
        .route("/api/agent/eval/runs/list", post(list_eval_runs))
        // Agent Runs & SSE (8)
        .route("/api/agent/runs/stream", post(stream_run))
        .route("/api/agent/runs/:run_id/stream", get(reconnect_run_stream))
        .route("/api/agent/runs/:run_id/replay", post(replay_run))
        .route("/api/agent/runs/approve", post(approve_run))
        .route("/api/agent/runs/approve/stream", post(approve_run_stream))
        .route("/api/agent/runs/:run_id/supplement", post(supplement_run))
        .route("/api/agent/runs/cancel", post(cancel_run))
        .route("/api/agent/runs/:run_id/cancel", post(cancel_run_by_id))
        // Content Versioning (10)
        .route("/api/agent/contents/list", post(list_contents))
        .route("/api/agent/contents/detail", post(content_detail))
        .route("/api/agent/contents/save-draft", post(save_content_draft))
        .route("/api/agent/contents/publish", post(publish_content))
        .route("/api/agent/contents/rollback", post(rollback_content))
        .route("/api/agent/contents/archive", post(archive_content))
        .route("/api/agent/contents/history", post(content_history))
        .route(
            "/api/agent/contents/import-answer-templates",
            post(import_answer_templates),
        )
        .route("/api/agent/contents/import-messages", post(import_messages))
        .route("/api/agent/contents/evict-cache", post(evict_content_cache))
        .route("/api/agent/runs/list", post(list_runs))
        .route("/api/agent/runs/steps", post(list_steps))
        .route("/api/agent/runs/dispatch-action", post(dispatch_action))
        // Internal (2)
        .route("/internal/agent/target-enabled", post(internal_target_enabled))
        .route("/internal/agent/intent-eval/run", post(internal_intent_eval_run))
        .with_state(state)
}

fn verify_internal_token(headers: &HeaderMap, expected: &str) -> Result<(), GatewayError> {
    let token = headers
        .get("X-Internal-Token")
        .and_then(|v| v.to_str().ok())
        .map(str::trim)
        .unwrap_or("");
    if expected.trim().is_empty() || token != expected.trim() {
        return Err(GatewayError::Unauthorized("非法的内部调用令牌".to_string()));
    }
    Ok(())
}

// ======================== Agent Manage ========================

async fn list_agents(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    req: Option<Json<AgentQueryReq>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let list = state
        .agents
        .list_agents(&ctx, req.map(|Json(v)| v).unwrap_or_default())
        .await?;
    Ok(Json(ApiResponse::ok(json!(list))))
}

async fn agent_detail(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Json(req): Json<IdReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let vo = state.agents.get_detail(&ctx, req.id).await?;
    Ok(Json(ApiResponse::ok(json!(vo))))
}

async fn create_agent(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Json(req): Json<AgentSaveReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let vo = state.agents.create_agent(&ctx, req).await?;
    Ok(Json(ApiResponse::ok(json!(vo))))
}

async fn update_agent(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Json(req): Json<AgentSaveReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let vo = state.agents.update_agent(&ctx, req).await?;
    Ok(Json(ApiResponse::ok(json!(vo))))
}

async fn toggle_agent(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Json(req): Json<ToggleReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    state.agents.toggle_agent(&ctx, req.id, req.enabled).await?;
    Ok(Json(ApiResponse::ok(json!(true))))
}

async fn delete_agent(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Json(req): Json<IdReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    state.agents.delete_agent(&ctx, req.id).await?;
    Ok(Json(ApiResponse::ok(json!(true))))
}

// ======================== Skill Manage ========================

async fn list_skills(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    req: Option<Json<SkillQueryReq>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let list = state
        .skills
        .list_skills(&ctx, req.map(|Json(v)| v).unwrap_or_default())
        .await?;
    Ok(Json(ApiResponse::ok(json!(list))))
}

async fn skill_detail(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Json(req): Json<IdReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let vo = state.skills.get_detail(&ctx, req.id).await?;
    Ok(Json(ApiResponse::ok(json!(vo))))
}

async fn create_skill(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Json(req): Json<SkillSaveReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let vo = state.skills.create_skill(&ctx, req).await?;
    Ok(Json(ApiResponse::ok(json!(vo))))
}

async fn update_skill(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Json(req): Json<SkillSaveReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let vo = state.skills.update_skill(&ctx, req).await?;
    Ok(Json(ApiResponse::ok(json!(vo))))
}

async fn publish_skill(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Json(req): Json<IdReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let vo = state.skills.publish_skill(&ctx, req.id).await?;
    Ok(Json(ApiResponse::ok(json!(vo))))
}

async fn import_skill_md(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Json(req): Json<SkillImportMdReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let vo = state.skills.import_markdown(&ctx, &req.markdown).await?;
    Ok(Json(ApiResponse::ok(json!(vo))))
}

async fn export_skill_md(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Json(req): Json<IdReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let md = state.skills.export_markdown(&ctx, req.id).await?;
    Ok(Json(ApiResponse::ok(json!({ "markdown": md }))))
}

async fn delete_skill(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Json(req): Json<IdReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    state.skills.delete_skill(&ctx, req.id).await?;
    Ok(Json(ApiResponse::ok(json!(true))))
}

// ======================== Tool Registry & Governance ========================

async fn list_tools(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    req: Option<Json<ToolListReq>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let _ = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let filter = req.map(|Json(v)| v).unwrap_or_default();
    let list = state.tools.list_tools(filter).await?;
    Ok(Json(ApiResponse::ok(json!(list))))
}

async fn toggle_tool(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Json(req): Json<ToggleReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let _ = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    state.tools.toggle_tool(req.id, req.enabled).await?;
    Ok(Json(ApiResponse::ok(json!(true))))
}

async fn save_tool(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Json(req): Json<ToolSaveReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let _ = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let saved = state.tools.save_tool(req).await?;
    Ok(Json(ApiResponse::ok(json!(saved))))
}

async fn governance_report(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let report = state.governance.report(&ctx).await?;
    Ok(Json(ApiResponse::ok(json!(report))))
}

async fn governance_align(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let res = state.governance.align(&ctx).await?;
    Ok(Json(ApiResponse::ok(json!(res))))
}

// ======================== MCP Servers ========================

async fn list_mcp_servers(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    req: Option<Json<McpQueryReq>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let list = state
        .mcp
        .list_servers(&ctx, req.map(|Json(v)| v).unwrap_or_default())
        .await?;
    Ok(Json(ApiResponse::ok(json!(list))))
}

async fn save_mcp_server(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Json(req): Json<McpServerSaveReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let saved = state.mcp.save_server(&ctx, req).await?;
    Ok(Json(ApiResponse::ok(json!(saved))))
}

async fn sync_mcp_tools(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Path(id): Path<i64>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let res = state.mcp.sync_tools(&ctx, id).await?;
    Ok(Json(ApiResponse::ok(json!(res))))
}

async fn delete_mcp_server(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Json(req): Json<IdReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    state.mcp.delete_server(&ctx, req.id).await?;
    Ok(Json(ApiResponse::ok(json!(true))))
}

// ======================== Route Eval ========================

async fn list_eval_cases(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let list = state.route_eval.list_cases(&ctx).await?;
    Ok(Json(ApiResponse::ok(json!(list))))
}

async fn save_eval_case(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Json(req): Json<RouteEvalCaseSaveReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let saved = state.route_eval.save_case(&ctx, req).await?;
    Ok(Json(ApiResponse::ok(json!(saved))))
}

async fn delete_eval_case(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Json(req): Json<IdReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    state.route_eval.delete_case(&ctx, req.id).await?;
    Ok(Json(ApiResponse::ok(json!(true))))
}

async fn run_route_eval(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let run = state.route_eval.run_eval(&ctx).await?;
    Ok(Json(ApiResponse::ok(json!(run))))
}

async fn list_eval_runs(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let runs = state.route_eval.list_runs(&ctx).await?;
    Ok(Json(ApiResponse::ok(json!(runs))))
}

// ======================== Agent Runs & SSE ========================

async fn stream_run(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Json(req): Json<RunStreamReq>,
) -> Result<Sse<crate::orchestrator::AgentSseStream>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let stream = state.orchestrator.stream_run(ctx, req).await?;
    Ok(Sse::new(stream).keep_alive(KeepAlive::default()))
}

async fn reconnect_run_stream(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Path(run_id): Path<i64>,
) -> Result<Sse<crate::orchestrator::AgentSseStream>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let stream = state.orchestrator.reconnect_stream(&ctx, run_id).await?;
    Ok(Sse::new(stream).keep_alive(KeepAlive::default()))
}

async fn replay_run(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Path(run_id): Path<i64>,
    Query(q): Query<ReplayQuery>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let res = state
        .orchestrator
        .replay_run(ctx, run_id, q.from_step_no.unwrap_or(1))
        .await?;
    Ok(Json(ApiResponse::ok(json!(res))))
}

async fn approve_run(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Json(req): Json<RunApproveReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let res = state.orchestrator.approve_run(&ctx, req).await?;
    Ok(Json(ApiResponse::ok(json!(res))))
}

async fn cancel_run(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Json(req): Json<RunCancelReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    state.orchestrator.cancel_run(&ctx, req.run_id).await?;
    Ok(Json(ApiResponse::ok(json!(true))))
}

async fn list_runs(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    req: Option<Json<RunQueryReq>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let page_req = req.map(|Json(v)| v).unwrap_or_default();
    let res = state.orchestrator.list_runs(&ctx, page_req).await?;
    Ok(Json(ApiResponse::ok(json!(res))))
}

async fn list_steps(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Json(req): Json<RunStepsReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let list = state.orchestrator.list_steps(&ctx, req.run_id).await?;
    Ok(Json(ApiResponse::ok(json!(list))))
}

async fn dispatch_action(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Json(req): Json<DispatchActionReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let idem_key = headers.get("X-Idempotency-Key").and_then(|v| v.to_str().ok());
    let res = state.orchestrator.dispatch_action(&ctx, req, idem_key).await?;
    Ok(Json(ApiResponse::ok(res)))
}

// ======================== Internal ========================

async fn internal_target_enabled(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    req: Option<Json<InternalTargetEnabledReq>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    verify_internal_token(&headers, &state.auth_cfg.internal_token)?;
    let header_tenant = headers
        .get("X-Tenant-Id")
        .and_then(|v| v.to_str().ok())
        .and_then(|s| s.trim().parse::<i64>().ok())
        .unwrap_or(1);
    let enabled = state
        .orchestrator
        .is_target_enabled(header_tenant, req.map(|Json(v)| v).unwrap_or_default())
        .await?;
    Ok(Json(ApiResponse::ok(json!(enabled))))
}

async fn internal_intent_eval_run(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Json(req): Json<IntentEvalRunReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    verify_internal_token(&headers, &state.auth_cfg.internal_token)?;
    let res = state.intent_eval.run(req).await?;
    Ok(Json(ApiResponse::ok(json!(res))))
}

// ======================== Run Stream Approve / Supplement / Cancel By Id ========================

async fn approve_run_stream(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Json(req): Json<RunApproveReq>,
) -> Result<Sse<crate::orchestrator::AgentSseStream>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let stream = state.orchestrator.approve_run_stream(ctx, req).await?;
    Ok(Sse::new(stream).keep_alive(KeepAlive::default()))
}

async fn supplement_run(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Path(run_id): Path<i64>,
    Json(req): Json<RunSupplementReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let resp = state.orchestrator.supplement_run(&ctx, run_id, req).await?;
    Ok(Json(ApiResponse::ok(json!(resp))))
}

async fn cancel_run_by_id(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Path(run_id): Path<i64>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    state.orchestrator.cancel_run(&ctx, run_id).await?;
    Ok(Json(ApiResponse::ok(json!(true))))
}

// ======================== Content Versioning (10) ========================

async fn list_contents(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    req: Option<Json<ContentQueryReq>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let q = req.map(|Json(v)| v).unwrap_or_default();
    let list = state
        .contents
        .list_summaries(
            ctx.tenant_id,
            q.content_type.as_deref(),
            q.content_code.as_deref(),
            q.limit.unwrap_or(200),
        )
        .await?;
    Ok(Json(ApiResponse::ok(json!(list))))
}

async fn content_detail(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Json(req): Json<ContentDetailReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let vo = state
        .contents
        .detail(ctx.tenant_id, &req.content_type, &req.content_code)
        .await?;
    Ok(Json(ApiResponse::ok(json!(vo))))
}

async fn save_content_draft(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Json(req): Json<ContentSaveDraftReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let version = state
        .contents
        .save_draft(
            ctx.tenant_id,
            &req.content_type,
            &req.content_code,
            &req.body,
            req.change_note.as_deref(),
            &ctx.username,
        )
        .await?;
    Ok(Json(ApiResponse::ok(json!({ "version": version }))))
}

async fn publish_content(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Json(req): Json<ContentVersionActionReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    state
        .contents
        .publish(
            ctx.tenant_id,
            &req.content_type,
            &req.content_code,
            req.version,
            req.change_note.as_deref(),
            &ctx.username,
        )
        .await?;
    Ok(Json(ApiResponse::ok(json!(true))))
}

async fn rollback_content(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Json(req): Json<ContentVersionActionReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    state
        .contents
        .rollback(
            ctx.tenant_id,
            &req.content_type,
            &req.content_code,
            req.version,
            req.change_note.as_deref(),
            &ctx.username,
        )
        .await?;
    Ok(Json(ApiResponse::ok(json!(true))))
}

async fn archive_content(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Json(req): Json<ContentVersionActionReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    state
        .contents
        .archive(
            ctx.tenant_id,
            &req.content_type,
            &req.content_code,
            req.version,
            req.change_note.as_deref(),
            &ctx.username,
        )
        .await?;
    Ok(Json(ApiResponse::ok(json!(true))))
}

async fn content_history(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    Json(req): Json<ContentHistoryReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let logs = state
        .contents
        .history(
            ctx.tenant_id,
            &req.content_type,
            &req.content_code,
            req.limit.unwrap_or(100),
        )
        .await?;
    Ok(Json(ApiResponse::ok(json!(logs))))
}

async fn import_answer_templates(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let res = state
        .contents
        .import_defaults(
            ctx.tenant_id,
            TYPE_ANSWER_TEMPLATE,
            default_answer_templates(),
            &ctx.username,
        )
        .await?;
    Ok(Json(ApiResponse::ok(json!(res))))
}

async fn import_messages(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let res = state
        .contents
        .import_defaults(
            ctx.tenant_id,
            TYPE_MESSAGE,
            default_message_templates(),
            &ctx.username,
        )
        .await?;
    Ok(Json(ApiResponse::ok(json!(res))))
}

async fn evict_content_cache(
    State(state): State<AiAgentState>,
    headers: HeaderMap,
    req: Option<Json<ContentEvictReq>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ctx = extract_tenant_ctx(&headers, &state.auth_cfg)?;
    let q = req.map(|Json(v)| v).unwrap_or_default();
    match (
        q.content_type.as_deref().map(str::trim).filter(|s| !s.is_empty()),
        q.content_code.as_deref().map(str::trim).filter(|s| !s.is_empty()),
    ) {
        (Some(t), Some(c)) => state.contents.evict(ctx.tenant_id, t, c),
        _ => state.contents.evict_all(),
    }
    Ok(Json(ApiResponse::ok(json!(true))))
}
