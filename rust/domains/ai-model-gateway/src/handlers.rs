//! HTTP 路由与处理器：完整对齐 `ModelConfigController`、`AiGuardrailAndQuotaController`、
//! `AiCallAuditController` 与 `InternalAiController` 的全部端点。

use crate::guardrail::GuardrailConfigVO;
use crate::invoke::SseEventStream;
use crate::models::{
    AiTenantQuotaRow, ChatCompletionRequest, ChatCompletionResponse, EmbeddingRequest,
    EmbeddingResponse, ModelConfigReq, ModelConfigVO, RerankRequest, RerankResponse,
};
use crate::AiGatewayState;
use admin_infra::next_snowflake_id;
use axum::extract::{Path, Query, State};
use axum::http::HeaderMap;
use axum::response::sse::{KeepAlive, Sse};
use axum::routing::{get, post, put};
use axum::{Json, Router};
use gateway_kernel::{ApiResponse, GatewayError, HEADER_TENANT_ID, HEADER_TRACE_ID};
use serde::Deserialize;
use serde_json::{json, Value};
use sqlx::Row;
use std::collections::HashMap;
use std::sync::Arc;
use uuid::Uuid;

const DEFAULT_QPS_LIMIT: i32 = 20;
const DEFAULT_DAILY_TOKEN_LIMIT: i64 = 1_000_000;
const HEADER_CALLER_SERVICE: &str = "X-Caller-Service";
const HEADER_BIZ_SCENE: &str = "X-Biz-Scene";

pub fn router(state: Arc<AiGatewayState>) -> Router {
    Router::new()
        // ModelConfigController (/api/ai-gateway/models)
        .route("/api/ai-gateway/models", get(list_models_get).post(create_model))
        .route("/api/ai-gateway/models/list", post(list_models_post))
        .route(
            "/api/ai-gateway/models/:id",
            get(get_model).put(update_model).delete(delete_model),
        )
        .route(
            "/api/ai-gateway/models/:id/detail",
            get(get_model).post(get_model),
        )
        .route(
            "/api/ai-gateway/models/:id/update",
            put(update_model).post(update_model),
        )
        .route(
            "/api/ai-gateway/models/:id/status",
            put(update_model_status).post(update_model_status),
        )
        .route(
            "/api/ai-gateway/models/:id/delete",
            axum::routing::delete(delete_model).post(delete_model),
        )
        .route("/api/ai-gateway/models/:id/test", post(test_model_connection))
        // AiGuardrailAndQuotaController (/api/ai-gateway/settings)
        .route(
            "/api/ai-gateway/settings/guardrail",
            post(get_guardrail).get(get_guardrail),
        )
        .route(
            "/api/ai-gateway/settings/guardrail/update",
            post(update_guardrail),
        )
        .route("/api/ai-gateway/settings/quota", post(get_quota_overview))
        .route("/api/ai-gateway/settings/quota/update", post(update_quota))
        // AiCallAuditController (/api/ai-gateway/audit)
        .route("/api/ai-gateway/audit/overview", post(audit_overview))
        .route("/api/ai-gateway/audit/logs", post(audit_logs))
        // InternalAiController (/internal/ai/v1)
        .route("/internal/ai/v1/embeddings", post(internal_embeddings))
        .route(
            "/internal/ai/v1/chat/completions",
            post(internal_chat_completions),
        )
        .route("/internal/ai/v1/chat/stream", post(internal_chat_stream))
        .route("/internal/ai/v1/rerank", post(internal_rerank))
        .with_state(state)
}

fn resolve_tenant_id(headers: &HeaderMap, default_tenant_id: i64) -> i64 {
    headers
        .get(HEADER_TENANT_ID)
        .and_then(|v| v.to_str().ok())
        .map(str::trim)
        .and_then(|s| s.parse::<i64>().ok())
        .unwrap_or(default_tenant_id)
}

struct InternalCallHeaders {
    tenant_id: i64,
    caller_service: String,
    biz_scene: String,
    trace_id: String,
}

fn parse_internal_headers(headers: &HeaderMap) -> Result<InternalCallHeaders, GatewayError> {
    let raw_tenant = headers
        .get(HEADER_TENANT_ID)
        .and_then(|v| v.to_str().ok())
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .ok_or_else(|| GatewayError::BadRequest(format!("缺少必填请求头: {}", HEADER_TENANT_ID)))?;
    let tenant_id = raw_tenant
        .parse::<i64>()
        .map_err(|_| GatewayError::BadRequest("请求头 X-Tenant-Id 格式非法".to_string()))?;

    let caller_service = headers
        .get(HEADER_CALLER_SERVICE)
        .and_then(|v| v.to_str().ok())
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .ok_or_else(|| {
            GatewayError::BadRequest(format!("缺少必填请求头: {}", HEADER_CALLER_SERVICE))
        })?
        .to_string();

    let biz_scene = headers
        .get(HEADER_BIZ_SCENE)
        .and_then(|v| v.to_str().ok())
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .ok_or_else(|| GatewayError::BadRequest(format!("缺少必填请求头: {}", HEADER_BIZ_SCENE)))?
        .to_string();

    let trace_id = headers
        .get(HEADER_TRACE_ID)
        .and_then(|v| v.to_str().ok())
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(ToString::to_string)
        .unwrap_or_else(|| Uuid::new_v4().simple().to_string());

    Ok(InternalCallHeaders {
        tenant_id,
        caller_service,
        biz_scene,
        trace_id,
    })
}

#[derive(Debug, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
struct ModelListReq {
    model_type: Option<String>,
    keyword: Option<String>,
}

async fn list_models_get(
    State(state): State<Arc<AiGatewayState>>,
    headers: HeaderMap,
    Query(q): Query<ModelListReq>,
) -> Result<Json<ApiResponse<Vec<ModelConfigVO>>>, GatewayError> {
    let tid = resolve_tenant_id(&headers, state.config.default_tenant_id);
    let data = state
        .model_config
        .list(tid, q.model_type.as_deref(), q.keyword.as_deref())
        .await?;
    Ok(Json(ApiResponse::ok(data)))
}

async fn list_models_post(
    State(state): State<Arc<AiGatewayState>>,
    headers: HeaderMap,
    body: Option<Json<ModelListReq>>,
) -> Result<Json<ApiResponse<Vec<ModelConfigVO>>>, GatewayError> {
    let tid = resolve_tenant_id(&headers, state.config.default_tenant_id);
    let req = body.map(|b| b.0).unwrap_or_default();
    let data = state
        .model_config
        .list(tid, req.model_type.as_deref(), req.keyword.as_deref())
        .await?;
    Ok(Json(ApiResponse::ok(data)))
}

async fn get_model(
    State(state): State<Arc<AiGatewayState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
) -> Result<Json<ApiResponse<ModelConfigVO>>, GatewayError> {
    let tid = resolve_tenant_id(&headers, state.config.default_tenant_id);
    let vo = state.model_config.get_by_id(tid, id).await?;
    Ok(Json(ApiResponse::ok(vo)))
}

async fn create_model(
    State(state): State<Arc<AiGatewayState>>,
    headers: HeaderMap,
    Json(req): Json<ModelConfigReq>,
) -> Result<Json<ApiResponse<ModelConfigVO>>, GatewayError> {
    let tid = resolve_tenant_id(&headers, state.config.default_tenant_id);
    let vo = state.model_config.create(tid, req).await?;
    Ok(Json(ApiResponse::ok(vo)))
}

async fn update_model(
    State(state): State<Arc<AiGatewayState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
    Json(req): Json<ModelConfigReq>,
) -> Result<Json<ApiResponse<ModelConfigVO>>, GatewayError> {
    let tid = resolve_tenant_id(&headers, state.config.default_tenant_id);
    let vo = state.model_config.update(tid, id, req).await?;
    Ok(Json(ApiResponse::ok(vo)))
}

async fn update_model_status(
    State(state): State<Arc<AiGatewayState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
    Json(body): Json<HashMap<String, i32>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let tid = resolve_tenant_id(&headers, state.config.default_tenant_id);
    let is_enabled = body.get("isEnabled").copied();
    state.model_config.update_status(tid, id, is_enabled).await?;
    Ok(Json(ApiResponse::ok(Value::Null)))
}

async fn delete_model(
    State(state): State<Arc<AiGatewayState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let tid = resolve_tenant_id(&headers, state.config.default_tenant_id);
    state.model_config.delete(tid, id).await?;
    Ok(Json(ApiResponse::ok(Value::Null)))
}

async fn test_model_connection(
    State(state): State<Arc<AiGatewayState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let tid = resolve_tenant_id(&headers, state.config.default_tenant_id);
    let res = state.model_config.test_connection(tid, id).await?;
    Ok(Json(ApiResponse::ok(res)))
}

#[derive(Debug, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
struct GuardrailUpdateReq {
    jailbreak_enabled: Option<bool>,
    output_sanitize_enabled: Option<bool>,
    blocked_words: Option<Vec<String>>,
}

async fn get_guardrail(
    State(state): State<Arc<AiGatewayState>>,
) -> Json<ApiResponse<GuardrailConfigVO>> {
    Json(ApiResponse::ok(state.guardrail.get_config()))
}

async fn update_guardrail(
    State(state): State<Arc<AiGatewayState>>,
    body: Option<Json<GuardrailUpdateReq>>,
) -> Json<ApiResponse<GuardrailConfigVO>> {
    let req = body.map(|b| b.0).unwrap_or_default();
    let cfg = state.guardrail.update_config(
        req.jailbreak_enabled,
        req.output_sanitize_enabled,
        req.blocked_words,
    );
    Json(ApiResponse::ok(cfg))
}

#[derive(Debug, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
struct QuotaQueryReq {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    days: Option<i32>,
}

#[derive(Debug, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
struct QuotaUpdateReq {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    qps_limit: Option<i32>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    daily_token_limit: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    is_enabled: Option<i32>,
}

async fn get_quota_overview(
    State(state): State<Arc<AiGatewayState>>,
    headers: HeaderMap,
    body: Option<Json<QuotaQueryReq>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let tid = resolve_tenant_id(&headers, state.config.default_tenant_id);
    let days = body.and_then(|b| b.0.days).unwrap_or(7).clamp(1, 90);
    let data = query_quota_overview(&state, tid, days).await?;
    Ok(Json(ApiResponse::ok(data)))
}

async fn update_quota(
    State(state): State<Arc<AiGatewayState>>,
    headers: HeaderMap,
    body: Option<Json<QuotaUpdateReq>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let tid = resolve_tenant_id(&headers, state.config.default_tenant_id);
    let req = body.map(|b| b.0).unwrap_or_default();
    let qps = req
        .qps_limit
        .map(|v| v.clamp(1, 10_000))
        .unwrap_or(DEFAULT_QPS_LIMIT);
    let daily_limit = req
        .daily_token_limit
        .map(|v| v.clamp(1_000, 1_000_000_000))
        .unwrap_or(DEFAULT_DAILY_TOKEN_LIMIT);
    let enabled = if req.is_enabled == Some(0) { 0 } else { 1 };

    let existing: Option<AiTenantQuotaRow> = sqlx::query_as(
        "SELECT id, tenant_id, qps_limit, daily_token_limit, is_enabled, created_at, updated_at \
         FROM ai_tenant_quota WHERE tenant_id = ? LIMIT 1",
    )
    .bind(tid)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("查询租户配额失败: {}", e)))?;

    if let Some(row) = existing {
        sqlx::query(
            "UPDATE ai_tenant_quota SET qps_limit = ?, daily_token_limit = ?, is_enabled = ? \
             WHERE id = ? AND tenant_id = ?",
        )
        .bind(qps)
        .bind(daily_limit)
        .bind(enabled)
        .bind(row.id)
        .bind(tid)
        .execute(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("更新租户配额失败: {}", e)))?;
    } else {
        sqlx::query(
            "INSERT INTO ai_tenant_quota (id, tenant_id, qps_limit, daily_token_limit, is_enabled) \
             VALUES (?, ?, ?, ?, ?)",
        )
        .bind(next_snowflake_id())
        .bind(tid)
        .bind(qps)
        .bind(daily_limit)
        .bind(enabled)
        .execute(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("新增租户配额失败: {}", e)))?;
    }

    let data = query_quota_overview(&state, tid, 7).await?;
    Ok(Json(ApiResponse::ok(data)))
}

async fn query_quota_overview(
    state: &AiGatewayState,
    tenant_id: i64,
    bounded_days: i32,
) -> Result<Value, GatewayError> {
    let quota: Option<AiTenantQuotaRow> = sqlx::query_as(
        "SELECT id, tenant_id, qps_limit, daily_token_limit, is_enabled, created_at, updated_at \
         FROM ai_tenant_quota WHERE tenant_id = ? LIMIT 1",
    )
    .bind(tenant_id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("查询租户配额失败: {}", e)))?;

    let qps = quota.as_ref().map(|q| q.qps_limit).unwrap_or(DEFAULT_QPS_LIMIT);
    let daily_limit = quota
        .as_ref()
        .map(|q| q.daily_token_limit)
        .unwrap_or(DEFAULT_DAILY_TOKEN_LIMIT);
    let enabled = quota.as_ref().map(|q| i32::from(q.is_enabled)).unwrap_or(1);

    let summary_row = sqlx::query(
        "SELECT \
            COUNT(*) AS totalCalls, \
            CAST(COALESCE(SUM(CASE WHEN status = 'SUCCESS' THEN 1 ELSE 0 END), 0) AS SIGNED) AS successCalls, \
            CAST(COALESCE(SUM(input_tokens), 0) AS SIGNED) AS totalInputTokens, \
            CAST(COALESCE(SUM(output_tokens), 0) AS SIGNED) AS totalOutputTokens, \
            CAST(COALESCE(ROUND(AVG(latency_ms), 0), 0) AS SIGNED) AS avgLatencyMs \
         FROM ai_usage_log \
         WHERE tenant_id = ? AND created_at >= DATE_SUB(NOW(), INTERVAL ? DAY)",
    )
    .bind(tenant_id)
    .bind(bounded_days)
    .fetch_one(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("查询用量汇总失败: {}", e)))?;

    let summary = json!({
        "totalCalls": summary_row.try_get::<i64, _>("totalCalls").unwrap_or(0),
        "successCalls": summary_row.try_get::<i64, _>("successCalls").unwrap_or(0),
        "totalInputTokens": summary_row.try_get::<i64, _>("totalInputTokens").unwrap_or(0),
        "totalOutputTokens": summary_row.try_get::<i64, _>("totalOutputTokens").unwrap_or(0),
        "avgLatencyMs": summary_row.try_get::<i64, _>("avgLatencyMs").unwrap_or(0),
    });

    let daily_rows = sqlx::query(
        "SELECT \
            DATE_FORMAT(created_at, '%Y-%m-%d') AS day, \
            COUNT(*) AS calls, \
            CAST(COALESCE(SUM(input_tokens + output_tokens), 0) AS SIGNED) AS tokens \
         FROM ai_usage_log \
         WHERE tenant_id = ? AND created_at >= DATE_SUB(NOW(), INTERVAL ? DAY) \
         GROUP BY DATE_FORMAT(created_at, '%Y-%m-%d') \
         ORDER BY day ASC",
    )
    .bind(tenant_id)
    .bind(bounded_days)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("查询每日用量失败: {}", e)))?;

    let daily_usage: Vec<Value> = daily_rows
        .into_iter()
        .map(|r| {
            json!({
                "day": r.try_get::<String, _>("day").unwrap_or_default(),
                "calls": r.try_get::<i64, _>("calls").unwrap_or(0),
                "tokens": r.try_get::<i64, _>("tokens").unwrap_or(0),
            })
        })
        .collect();

    Ok(json!({
        "tenantId": tenant_id,
        "qpsLimit": qps,
        "dailyTokenLimit": daily_limit,
        "isEnabled": enabled,
        "summary": summary,
        "dailyUsage": daily_usage,
    }))
}

#[derive(Debug, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
struct AuditOverviewReq {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    days: Option<i32>,
}

#[derive(Debug, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
struct AuditLogsReq {
    status: Option<String>,
    model_alias: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    days: Option<i32>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    page: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    size: Option<i64>,
}

async fn audit_overview(
    State(state): State<Arc<AiGatewayState>>,
    headers: HeaderMap,
    body: Option<Json<AuditOverviewReq>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let tid = resolve_tenant_id(&headers, state.config.default_tenant_id);
    let days = body.and_then(|b| b.0.days);
    let data = state.audit.overview(tid, days).await?;
    Ok(Json(ApiResponse::ok(data)))
}

async fn audit_logs(
    State(state): State<Arc<AiGatewayState>>,
    headers: HeaderMap,
    body: Option<Json<AuditLogsReq>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let tid = resolve_tenant_id(&headers, state.config.default_tenant_id);
    let req = body.map(|b| b.0).unwrap_or_default();
    let data = state
        .audit
        .page_logs(
            tid,
            req.status.as_deref(),
            req.model_alias.as_deref(),
            req.days,
            req.page,
            req.size,
        )
        .await?;
    Ok(Json(ApiResponse::ok(data)))
}

async fn internal_embeddings(
    State(state): State<Arc<AiGatewayState>>,
    headers: HeaderMap,
    Json(req): Json<EmbeddingRequest>,
) -> Result<Json<ApiResponse<EmbeddingResponse>>, GatewayError> {
    let hdr = parse_internal_headers(&headers)?;
    let resp = state
        .invoke
        .embed(
            hdr.tenant_id,
            &hdr.trace_id,
            &hdr.caller_service,
            &hdr.biz_scene,
            req,
        )
        .await?;
    Ok(Json(ApiResponse::ok(resp)))
}

async fn internal_chat_completions(
    State(state): State<Arc<AiGatewayState>>,
    headers: HeaderMap,
    Json(req): Json<ChatCompletionRequest>,
) -> Result<Json<ApiResponse<ChatCompletionResponse>>, GatewayError> {
    let hdr = parse_internal_headers(&headers)?;
    let resp = state
        .invoke
        .chat(
            hdr.tenant_id,
            &hdr.trace_id,
            &hdr.caller_service,
            &hdr.biz_scene,
            req,
        )
        .await?;
    Ok(Json(ApiResponse::ok(resp)))
}

async fn internal_chat_stream(
    State(state): State<Arc<AiGatewayState>>,
    headers: HeaderMap,
    Json(req): Json<ChatCompletionRequest>,
) -> Result<Sse<SseEventStream>, GatewayError> {
    let hdr = parse_internal_headers(&headers)?;
    let stream = state
        .invoke
        .stream(
            hdr.tenant_id,
            hdr.trace_id,
            hdr.caller_service,
            hdr.biz_scene,
            req,
        )
        .await?;
    Ok(Sse::new(stream).keep_alive(KeepAlive::default()))
}

async fn internal_rerank(
    State(state): State<Arc<AiGatewayState>>,
    headers: HeaderMap,
    Json(req): Json<RerankRequest>,
) -> Result<Json<ApiResponse<RerankResponse>>, GatewayError> {
    let hdr = parse_internal_headers(&headers)?;
    let resp = state
        .invoke
        .rerank(
            hdr.tenant_id,
            &hdr.trace_id,
            &hdr.caller_service,
            &hdr.biz_scene,
            req,
        )
        .await?;
    Ok(Json(ApiResponse::ok(resp)))
}
