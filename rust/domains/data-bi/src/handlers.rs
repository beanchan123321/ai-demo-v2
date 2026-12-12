//! `data-bi` 全量 HTTP 路由与控制器（6 组控制器、55 个接口 1:1 对齐 Java `api/data-bi`）。

use crate::ai_service;
use crate::chart_service;
use crate::collab_service;
use crate::config::DataBiState;
use crate::dw_client;
use crate::models::{
    parse_json_i64, ChartBatchSaveRequest, ChartSaveRequest, ChartVO, DatasetIdSo,
    FavoriteToggleRequest, FilterSaveRequest, HomeScopeDeleteRequest, HomeScopeRequest, IdSo,
    LinkRequest, PanelIdSo, PanelRequest, PanelViewChartRequest, PanelViewRequest, PublishRequest,
    PublishedChartQuerySo, ShareRequest, TemplateApplySo, TemplateRequest,
};
use crate::panel_service;
use crate::template_service;
use axum::extract::{Multipart, Query, State};
use axum::http::header::{CONTENT_DISPOSITION, CONTENT_TYPE};
use axum::http::{HeaderMap, HeaderValue, StatusCode};
use axum::response::Response;
use axum::routing::{get, post};
use axum::{Json, Router};
use gateway_kernel::{bytes_to_lower_hex, ApiResponse, GatewayError};
use serde::Deserialize;
use serde_json::{json, Map, Value};
use sha2::{Digest, Sha256};
use tracing::warn;

pub fn data_bi_router(state: DataBiState) -> Router {
    Router::new()
        // ── 1. AiAnalysisController (/api/bi/ai) [3] ──
        .route("/api/bi/ai/chart-recommend", post(ai_chart_recommend))
        .route("/api/bi/ai/data-insights", post(ai_data_insights))
        .route("/api/bi/ai/anomaly-detect", post(ai_anomaly_detect))
        // ── 2. ChartController (/api/bi/chart) [8] ──
        .route("/api/bi/chart/save", post(chart_save))
        .route("/api/bi/chart/batch-save", post(chart_batch_save))
        .route("/api/bi/chart/detail", post(chart_detail))
        .route("/api/bi/chart/list", post(chart_list))
        .route("/api/bi/chart/delete", post(chart_delete))
        .route("/api/bi/chart/data", post(chart_data))
        .route("/api/bi/chart/drill", post(chart_drill))
        .route("/api/bi/chart/export", post(chart_export))
        // ── 3. FavoriteController (/api/bi/favorite) [3] ──
        .route("/api/bi/favorite/list", get(favorite_list))
        .route("/api/bi/favorite/toggle", post(favorite_toggle))
        .route("/api/bi/favorite/check", post(favorite_check))
        // ── 4. FilterController (/api/bi/filter) [3] ──
        .route("/api/bi/filter/list", post(filter_list))
        .route("/api/bi/filter/save", post(filter_save))
        .route("/api/bi/filter/delete", post(filter_delete))
        // ── 5. PanelController (/api/bi/panel) [30] ──
        .route("/api/bi/panel/tree", get(panel_tree))
        .route("/api/bi/panel/detail", post(panel_detail))
        .route("/api/bi/panel/my-published", get(panel_my_published))
        .route("/api/bi/panel/published", post(panel_published))
        .route("/api/bi/panel/published/chart-data", post(panel_published_chart_data))
        .route("/api/bi/panel/published/chart-data/drill", post(panel_published_chart_drill))
        .route("/api/bi/panel/save", post(panel_save))
        .route("/api/bi/panel/update", post(panel_update))
        .route("/api/bi/panel/rename", post(panel_rename))
        .route("/api/bi/panel/set-home", post(panel_set_home))
        .route("/api/bi/panel/set-default", post(panel_set_default))
        .route("/api/bi/panel/unset-default", post(panel_unset_default))
        .route("/api/bi/panel/home", get(panel_home))
        .route("/api/bi/panel/export-template", post(panel_export_template))
        .route("/api/bi/panel/delete", post(panel_delete))
        .route("/api/bi/panel/home-scope", post(panel_set_home_scope))
        .route("/api/bi/panel/home-scope/list", get(panel_list_home_scopes))
        .route("/api/bi/panel/home-scope/delete", post(panel_delete_home_scope))
        .route("/api/bi/panel/publish", post(panel_publish))
        .route("/api/bi/panel/publish-info", post(panel_publish_info))
        .route("/api/bi/panel/unpublish", post(panel_unpublish))
        .route("/api/bi/panel/link", post(panel_link_get_or_create))
        .route("/api/bi/panel/link/query", post(panel_link_query))
        .route("/api/bi/panel/view", post(panel_view_by_link))
        .route("/api/bi/panel/view/chart-data", post(panel_view_chart_data))
        .route("/api/bi/panel/view/filters", post(panel_view_filters))
        .route("/api/bi/panel/view/chart-data/drill", post(panel_view_chart_drill))
        .route("/api/bi/panel/share/list", post(panel_share_list))
        .route("/api/bi/panel/share", post(panel_share))
        .route("/api/bi/panel/share/delete", post(panel_share_delete))
        .route("/api/bi/panel/refs/by-dataset", post(panel_refs_by_dataset))
        // ── Internal service routes ──
        .route("/internal/bi/dataset-refs", get(internal_dataset_refs))
        // ── 6. TemplateController (/api/bi/template) [8] ──
        .route("/api/bi/template/list", get(template_list))
        .route("/api/bi/template/detail", post(template_detail))
        .route("/api/bi/template/save", post(template_save))
        .route("/api/bi/template/import", post(template_import))
        .route("/api/bi/template/use", post(template_use))
        .route("/api/bi/template/usages", post(template_usages))
        .route("/api/bi/template/delete", post(template_delete))
        .route("/api/bi/template/apply", post(template_apply))
        .with_state(state)
}

// ═══════════════════════════════════════════════════════════════════════════
// 公共 Header / 限流 / 辅助解析函数
// ═══════════════════════════════════════════════════════════════════════════

use admin_infra::header_str;

fn operator_from_headers(headers: &HeaderMap) -> Option<String> {
    header_str(headers, "x-operator-name").or_else(|| header_str(headers, "x-username"))
}

fn parse_user_id_or_none(headers: &HeaderMap) -> Option<i64> {
    header_str(headers, "x-user-id")
        .and_then(|s| s.parse::<i64>().ok())
        .filter(|&v| v > 0)
}

fn require_user_id(headers: &HeaderMap) -> Result<i64, GatewayError> {
    let raw = header_str(headers, "x-user-id")
        .ok_or_else(|| GatewayError::Unauthorized("未登录或缺少用户身份".to_string()))?;
    let parsed = raw
        .parse::<i64>()
        .map_err(|_| GatewayError::Unauthorized("用户身份无效".to_string()))?;
    if parsed <= 0 {
        return Err(GatewayError::Unauthorized("用户身份无效".to_string()));
    }
    Ok(parsed)
}

fn client_ip_from_headers(headers: &HeaderMap) -> String {
    if let Some(xff) = header_str(headers, "x-forwarded-for") {
        if let Some(first) = xff.split(',').next().map(str::trim).filter(|s| !s.is_empty()) {
            return first.to_string();
        }
    }
    header_str(headers, "x-real-ip").unwrap_or_else(|| "unknown".to_string())
}

/// 【等保2.0 B3-12】公开链接接口限流（默认 300 次/分钟，按 IP + URI 分桶）
async fn check_public_link_rate_limit(
    state: &DataBiState,
    headers: &HeaderMap,
    uri: &str,
) -> Result<(), GatewayError> {
    let limit = state.config.public_link_rate_limit_per_minute;
    if limit == 0 {
        return Ok(());
    }
    let ip = client_ip_from_headers(headers);
    let mut hasher = Sha256::new();
    hasher.update(format!("{}|{}", ip, uri).as_bytes());
    let hex = bytes_to_lower_hex(&hasher.finalize());
    let key = format!("bi:link:rl:{}", &hex[..32]);

    let count = if let Some(ref redis) = state.redis {
        match crate::config::redis_incr_with_ttl(redis, &key, 60).await {
            Ok(c) => c,
            Err(_) => {
                let next = state.link_rl_fallback.get(&key).await.unwrap_or(0) + 1;
                state.link_rl_fallback.insert(key.clone(), next).await;
                next
            }
        }
    } else {
        let next = state.link_rl_fallback.get(&key).await.unwrap_or(0) + 1;
        state.link_rl_fallback.insert(key.clone(), next).await;
        next
    };

    if count > limit {
        warn!(%uri, %ip, count, "[PublicLinkRateLimit] 限流命中");
        return Err(GatewayError::TooManyRequests(
            "请求过于频繁，请稍后重试".to_string(),
        ));
    }
    Ok(())
}

fn parse_required_id_val(val: Option<&Value>, label: &str) -> Result<i64, GatewayError> {
    let Some(v) = val.filter(|v| !v.is_null()) else {
        return Err(GatewayError::BadRequest(format!("{}不能为空", label)));
    };
    let parsed = parse_json_i64(v)
        .ok_or_else(|| GatewayError::BadRequest(format!("{}格式无效", label)))?;
    if parsed <= 0 {
        return Err(GatewayError::BadRequest(format!("{}格式无效", label)));
    }
    Ok(parsed)
}

fn parse_advanced_entity_resolve(advanced_config: Option<&str>) -> Option<bool> {
    let raw = advanced_config?.trim();
    if raw.is_empty() {
        return None;
    }
    let root: Value = serde_json::from_str(raw).ok()?;
    root.get("entityResolve").and_then(Value::as_bool)
}

fn build_chart_data_query(chart: &ChartVO) -> Map<String, Value> {
    let mut q = Map::new();
    if let Some(tid) = chart.table_id {
        q.insert("datasetId".to_string(), json!(tid));
    }
    q.insert("type".to_string(), json!(chart.chart_type));
    if let Some(ref x) = chart.x_axis {
        q.insert("xAxis".to_string(), json!(x));
    }
    if let Some(ref y) = chart.y_axis {
        q.insert("yAxis".to_string(), json!(y));
    }
    if let Some(ref cf) = chart.custom_filter {
        q.insert("customFilter".to_string(), json!(cf));
    }
    if let Some(rc) = chart.result_count {
        q.insert("resultCount".to_string(), json!(rc));
    }
    // 解析 customAttr.sqlParams 透传 SQL 数据集参数
    if let Some(ref attr) = chart.custom_attr {
        if let Ok(root) = serde_json::from_str::<Value>(attr) {
            if let Some(arr) = root.get("sqlParams").and_then(|v| v.as_array()) {
                let mut params = Map::new();
                for item in arr {
                    if let Some(name) = item
                        .get("name")
                        .and_then(|v| v.as_str())
                        .map(str::trim)
                        .filter(|s| !s.is_empty())
                    {
                        let val = item
                            .get("value")
                            .and_then(|v| v.as_str())
                            .unwrap_or("");
                        params.insert(name.to_string(), json!(val));
                    }
                }
                if !params.is_empty() {
                    q.insert("params".to_string(), Value::Object(params));
                }
            }
        }
    }
    if parse_advanced_entity_resolve(chart.advanced_config.as_deref()) == Some(false) {
        q.insert("entityResolve".to_string(), json!(false));
    }
    q
}

fn empty_unbound_chart_result() -> Value {
    json!({ "fields": [], "data": [], "total": 0 })
}

fn percent_encode_filename(name: &str) -> String {
    let mut out = String::with_capacity(name.len() * 3);
    for b in name.as_bytes() {
        if b.is_ascii_alphanumeric() || matches!(*b, b'-' | b'_' | b'.' | b'~') {
            out.push(*b as char);
        } else {
            out.push_str(&format!("%{:02X}", b));
        }
    }
    out
}

// ═══════════════════════════════════════════════════════════════════════════
// 1. AiAnalysisController (/api/bi/ai)
// ═══════════════════════════════════════════════════════════════════════════

async fn ai_chart_recommend(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(body): Json<Value>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ds_id = parse_required_id_val(body.get("datasetId"), "datasetId")?;
    let op = operator_from_headers(&headers);
    ai_service::assure_dataset_accessible(&state, ds_id, op.as_deref()).await?;
    let res = ai_service::recommend_chart_type(&state, ds_id, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(res)))
}

async fn ai_data_insights(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(body): Json<Value>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ds_id = parse_required_id_val(body.get("datasetId"), "datasetId")?;
    let op = operator_from_headers(&headers);
    ai_service::assure_dataset_accessible(&state, ds_id, op.as_deref()).await?;
    let res = ai_service::generate_insights(&state, ds_id, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(res)))
}

async fn ai_anomaly_detect(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(body): Json<Value>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let ds_id = parse_required_id_val(body.get("datasetId"), "datasetId")?;
    let op = operator_from_headers(&headers);
    ai_service::assure_dataset_accessible(&state, ds_id, op.as_deref()).await?;
    let field_name = body
        .get("fieldName")
        .and_then(|v| v.as_str())
        .map(ToString::to_string);
    let res =
        ai_service::detect_anomalies(&state, ds_id, field_name.as_deref(), op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(res)))
}

// ═══════════════════════════════════════════════════════════════════════════
// 2. ChartController (/api/bi/chart)
// ═══════════════════════════════════════════════════════════════════════════

async fn chart_save(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(req): Json<ChartSaveRequest>,
) -> Result<Json<ApiResponse<i64>>, GatewayError> {
    let op = operator_from_headers(&headers);
    let id = chart_service::save_chart(&state, req.panel_id, &req, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(id)))
}

async fn chart_batch_save(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(req): Json<ChartBatchSaveRequest>,
) -> Result<Json<ApiResponse<Vec<String>>>, GatewayError> {
    let op = operator_from_headers(&headers);
    let ids = chart_service::batch_save_charts(
        &state,
        req.panel_id,
        req.charts.as_deref(),
        req.deleted_ids.as_deref(),
        op.as_deref(),
    )
    .await?;
    Ok(Json(ApiResponse::ok(ids)))
}

async fn chart_detail(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<ChartVO>>, GatewayError> {
    let uid = require_user_id(&headers)?;
    let op = operator_from_headers(&headers);
    let chart = chart_service::get_by_id(&state, so.id).await?;
    panel_service::assure_draft_read_access(&state, chart.panel_id, op.as_deref()).await?;
    panel_service::ensure_panel_read_access(&state, chart.panel_id, uid).await?;
    Ok(Json(ApiResponse::ok(chart)))
}

async fn chart_list(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(so): Json<PanelIdSo>,
) -> Result<Json<ApiResponse<Vec<ChartVO>>>, GatewayError> {
    let uid = require_user_id(&headers)?;
    let op = operator_from_headers(&headers);
    panel_service::assure_draft_read_access(&state, so.panel_id, op.as_deref()).await?;
    panel_service::ensure_panel_read_access(&state, so.panel_id, uid).await?;
    let list = chart_service::list_by_panel_id(&state, so.panel_id).await?;
    Ok(Json(ApiResponse::ok(list)))
}

async fn chart_delete(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let op = operator_from_headers(&headers);
    chart_service::delete(&state, so.id, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(())))
}

async fn chart_data(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(mut req): Json<Map<String, Value>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let uid = require_user_id(&headers)?;
    let panel_id = parse_required_id_val(req.get("panelId"), "看板ID")?;
    let chart_id = req.get("chartId").and_then(parse_json_i64);
    let ds_val = req.get("tableId").or_else(|| req.get("datasetId"));
    let dataset_id = parse_required_id_val(ds_val, "数据集ID")?;

    panel_service::ensure_published_chart_data_access(&state, panel_id, chart_id, dataset_id, uid)
        .await?;
    if !req.contains_key("entityResolve") {
        if let Some(cid) = chart_id {
            if let Ok(chart) = chart_service::get_by_id(&state, cid).await {
                if parse_advanced_entity_resolve(chart.advanced_config.as_deref()) == Some(false) {
                    req.insert("entityResolve".to_string(), json!(false));
                }
            }
        }
    }
    req.remove("panelId");
    req.remove("chartId");
    let uid_str = uid.to_string();
    let op = header_str(&headers, "x-operator-name");
    let res = dw_client::get_chart_data(&state, req, Some(&uid_str), op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(res)))
}

async fn chart_drill(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(req): Json<Map<String, Value>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    chart_data(State(state), headers, Json(req)).await
}

async fn chart_export(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(mut query_req): Json<Map<String, Value>>,
) -> Result<Response, GatewayError> {
    let cid_val = query_req
        .remove("chartId")
        .ok_or_else(|| GatewayError::BadRequest("导出缺少图表ID".to_string()))?;
    let chart_id = parse_json_i64(&cid_val)
        .ok_or_else(|| GatewayError::BadRequest("ID格式无效".to_string()))?;
    let uid = require_user_id(&headers)?;
    let op = operator_from_headers(&headers);

    let chart = chart_service::get_by_id(&state, chart_id).await?;
    panel_service::assure_draft_read_access(&state, chart.panel_id, op.as_deref()).await?;
    panel_service::ensure_panel_read_access(&state, chart.panel_id, uid).await?;

    if let Some(req_tid) = query_req
        .get("tableId")
        .or_else(|| query_req.get("datasetId"))
    {
        let parsed = parse_json_i64(req_tid)
            .ok_or_else(|| GatewayError::BadRequest("ID格式无效".to_string()))?;
        if chart.table_id != Some(parsed) {
            return Err(GatewayError::Forbidden("导出数据集与图表不匹配".to_string()));
        }
    }
    query_req.remove("datasetId");
    if let Some(tid) = chart.table_id {
        query_req.insert("tableId".to_string(), json!(tid));
    }
    if !query_req.contains_key("entityResolve")
        && parse_advanced_entity_resolve(chart.advanced_config.as_deref()) == Some(false)
    {
        query_req.insert("entityResolve".to_string(), json!(false));
    }

    let chart_data = dw_client::get_chart_data(&state, query_req, None, op.as_deref()).await?;
    let data = chart_data
        .get("data")
        .and_then(|v| v.as_array())
        .cloned()
        .unwrap_or_default();
    let fields = if let Some(arr) = chart_data.get("fields").and_then(|v| v.as_array()) {
        arr.clone()
    } else if let Some(cols) = chart_data.get("columns").and_then(|v| v.as_array()) {
        cols.iter()
            .filter_map(|c| c.as_str())
            .map(|name| json!({ "name": name, "label": name }))
            .collect()
    } else if let Some(first_obj) = data.first().and_then(|r| r.as_object()) {
        first_obj
            .keys()
            .map(|name| json!({ "name": name, "label": name }))
            .collect()
    } else {
        Vec::new()
    };

    let bytes = chart_service::build_chart_excel_bytes(fields, data).await?;
    let title = chart.title.as_deref().unwrap_or(&chart.name);
    let encoded = percent_encode_filename(title);
    let disp = format!("attachment;filename={}.xlsx", encoded);
    let resp = Response::builder()
        .status(StatusCode::OK)
        .header(
            CONTENT_TYPE,
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        )
        .header(
            CONTENT_DISPOSITION,
            HeaderValue::from_str(&disp)
                .unwrap_or_else(|_| HeaderValue::from_static("attachment;filename=chart.xlsx")),
        )
        .body(axum::body::Body::from(bytes))
        .map_err(|e| GatewayError::Internal(format!("build xlsx response failed: {}", e)))?;
    Ok(resp)
}

// ═══════════════════════════════════════════════════════════════════════════
// 3. FavoriteController (/api/bi/favorite)
// ═══════════════════════════════════════════════════════════════════════════

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct FavoriteListQuery {
    target_type: Option<String>,
}

async fn favorite_list(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Query(q): Query<FavoriteListQuery>,
) -> Result<Json<ApiResponse<Vec<crate::models::BiUserFavorite>>>, GatewayError> {
    let uid = require_user_id(&headers)?;
    let list =
        collab_service::favorite_list_by_user(&state, uid, q.target_type.as_deref()).await?;
    Ok(Json(ApiResponse::ok(list)))
}

async fn favorite_toggle(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(req): Json<FavoriteToggleRequest>,
) -> Result<Json<ApiResponse<Option<i64>>>, GatewayError> {
    let uid = require_user_id(&headers)?;
    let tt = req.target_type.trim();
    if tt.is_empty()
        || tt.len() > 32
        || !tt.bytes().all(|b| b.is_ascii_alphabetic() || b == b'_')
    {
        return Err(GatewayError::BadRequest("收藏类型非法".to_string()));
    }
    let id = collab_service::favorite_toggle(&state, uid, tt, req.target_id).await?;
    Ok(Json(ApiResponse::ok(id)))
}

async fn favorite_check(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(req): Json<FavoriteToggleRequest>,
) -> Result<Json<ApiResponse<bool>>, GatewayError> {
    let uid = require_user_id(&headers)?;
    let checked =
        collab_service::favorite_check(&state, uid, req.target_type.trim(), req.target_id).await?;
    Ok(Json(ApiResponse::ok(checked)))
}

// ═══════════════════════════════════════════════════════════════════════════
// 4. FilterController (/api/bi/filter)
// ═══════════════════════════════════════════════════════════════════════════

async fn filter_list(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(so): Json<PanelIdSo>,
) -> Result<Json<ApiResponse<Vec<crate::models::FilterVO>>>, GatewayError> {
    let op = operator_from_headers(&headers);
    panel_service::assure_write_access(&state, so.panel_id, op.as_deref()).await?;
    let list = collab_service::filter_list_by_panel_id(&state, so.panel_id).await?;
    Ok(Json(ApiResponse::ok(list)))
}

async fn filter_save(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(req): Json<FilterSaveRequest>,
) -> Result<Json<ApiResponse<i64>>, GatewayError> {
    let op = operator_from_headers(&headers);
    let id = collab_service::filter_save(&state, req.panel_id, &req, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(id)))
}

async fn filter_delete(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let op = operator_from_headers(&headers);
    collab_service::filter_delete(&state, so.id, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(())))
}

// ═══════════════════════════════════════════════════════════════════════════
// 5. PanelController (/api/bi/panel)
// ═══════════════════════════════════════════════════════════════════════════

#[derive(Debug, Deserialize)]
struct TreeQuery {
    keyword: Option<String>,
}

async fn panel_tree(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Query(q): Query<TreeQuery>,
) -> Result<Json<ApiResponse<Vec<crate::models::PanelVO>>>, GatewayError> {
    let op = operator_from_headers(&headers);
    let uid = parse_user_id_or_none(&headers);
    let tree = panel_service::tree(&state, q.keyword.as_deref(), op.as_deref(), uid).await?;
    Ok(Json(ApiResponse::ok(tree)))
}

async fn panel_detail(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<crate::models::PanelVO>>, GatewayError> {
    let uid = require_user_id(&headers)?;
    let op = operator_from_headers(&headers);
    panel_service::ensure_panel_read_access(&state, so.id, uid).await?;
    let mut vo = panel_service::get_by_id(&state, so.id, op.as_deref()).await?;
    vo.can_edit = Some(panel_service::is_editable_by(
        vo.create_by.as_deref(),
        op.as_deref(),
    ));
    Ok(Json(ApiResponse::ok(vo)))
}

async fn panel_my_published(
    State(state): State<DataBiState>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<Vec<crate::models::PanelVO>>>, GatewayError> {
    let uid = require_user_id(&headers)?;
    let list = panel_service::list_published_for_user(&state, uid).await?;
    Ok(Json(ApiResponse::ok(list)))
}

async fn panel_published(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<crate::models::PanelVO>>, GatewayError> {
    let uid = require_user_id(&headers)?;
    let vo = panel_service::get_published_for_user(&state, so.id, uid).await?;
    Ok(Json(ApiResponse::ok(vo)))
}

async fn panel_published_chart_data(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(so): Json<PublishedChartQuerySo>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let uid = require_user_id(&headers)?;
    panel_service::ensure_published_access(&state, so.panel_id, uid).await?;
    let chart = panel_service::get_published_chart_vo(&state, so.panel_id, so.chart_id)
        .await?
        .ok_or_else(|| GatewayError::Forbidden("图表不属于该看板或未发布".to_string()))?;
    if chart.table_id.is_none() {
        return Ok(Json(ApiResponse::ok(empty_unbound_chart_result())));
    }
    let mut query = build_chart_data_query(&chart);
    if let Some(cf) = so.custom_filter.filter(|s| !s.trim().is_empty()) {
        query.insert("customFilter".to_string(), json!(cf));
    }
    let uid_str = uid.to_string();
    let op = operator_from_headers(&headers);
    let res = dw_client::get_chart_data(&state, query, Some(&uid_str), op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(res)))
}

async fn panel_published_chart_drill(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(mut body): Json<Map<String, Value>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let uid = require_user_id(&headers)?;
    let panel_id = parse_required_id_val(body.remove("panelId").as_ref(), "看板ID")?;
    let chart_id = parse_required_id_val(body.remove("chartId").as_ref(), "图表ID")?;
    panel_service::ensure_published_access(&state, panel_id, uid).await?;
    let chart = panel_service::get_published_chart_vo(&state, panel_id, chart_id)
        .await?
        .ok_or_else(|| GatewayError::Forbidden("图表不属于该看板或未发布".to_string()))?;
    let mut query = build_chart_data_query(&chart);
    for key in ["xAxis", "customFilter", "resultCount"] {
        if let Some(v) = body.get(key) {
            if !v.is_null() {
                query.insert(key.to_string(), v.clone());
            }
        }
    }
    let uid_str = uid.to_string();
    let op = operator_from_headers(&headers);
    let res = dw_client::get_chart_data(&state, query, Some(&uid_str), op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(res)))
}

async fn panel_save(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(req): Json<PanelRequest>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let op = operator_from_headers(&headers);
    panel_service::save(&state, &req, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(())))
}

async fn panel_update(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(req): Json<PanelRequest>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let id = req
        .id
        .ok_or_else(|| GatewayError::BadRequest("看板ID不能为空".to_string()))?;
    let op = operator_from_headers(&headers);
    panel_service::update(&state, id, &req, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(())))
}

async fn panel_rename(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(body): Json<Value>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let id = parse_required_id_val(body.get("id"), "看板ID")?;
    let name = body
        .get("name")
        .and_then(|v| v.as_str())
        .filter(|s| !s.trim().is_empty())
        .ok_or_else(|| GatewayError::BadRequest("驾驶舱名称不能为空".to_string()))?;
    let op = operator_from_headers(&headers);
    panel_service::rename_panel(&state, id, name, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(())))
}

async fn panel_set_home(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let op = operator_from_headers(&headers);
    panel_service::set_home_panel(&state, so.id, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(())))
}

async fn panel_set_default(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let op = operator_from_headers(&headers);
    panel_service::set_default_panel(&state, so.id, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(())))
}

async fn panel_unset_default(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let op = operator_from_headers(&headers);
    panel_service::unset_default_panel(&state, so.id, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(())))
}

async fn panel_home(
    State(state): State<DataBiState>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<Option<crate::models::PanelVO>>>, GatewayError> {
    let uid = require_user_id(&headers)?;
    let vo = panel_service::get_home_panel_for_user(&state, uid).await?;
    Ok(Json(ApiResponse::ok(vo)))
}

async fn panel_export_template(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(so): Json<IdSo>,
) -> Result<Response, GatewayError> {
    let op = operator_from_headers(&headers);
    panel_service::assure_write_access(&state, so.id, op.as_deref()).await?;
    let panel = panel_service::get_by_id(&state, so.id, op.as_deref()).await?;
    let pname = if panel.name.trim().is_empty() {
        "panel".to_string()
    } else {
        panel.name.clone()
    };
    let zip_bytes = template_service::write_panel_template_zip(panel).await?;
    let encoded = percent_encode_filename(&format!("{}-模板.zip", pname));
    let disp = format!("attachment;filename*=UTF-8''{}", encoded);
    Response::builder()
        .status(StatusCode::OK)
        .header(CONTENT_TYPE, "application/zip")
        .header(
            CONTENT_DISPOSITION,
            HeaderValue::from_str(&disp)
                .unwrap_or_else(|_| HeaderValue::from_static("attachment;filename=template.zip")),
        )
        .body(axum::body::Body::from(zip_bytes))
        .map_err(|e| GatewayError::Internal(format!("build zip response failed: {}", e)))
}

async fn panel_delete(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let op = operator_from_headers(&headers);
    panel_service::delete(&state, so.id, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(())))
}

async fn panel_set_home_scope(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(req): Json<HomeScopeRequest>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let pid = req
        .panel_id
        .ok_or_else(|| GatewayError::BadRequest("看板ID不能为空".to_string()))?;
    let uid = require_user_id(&headers)?;
    let op = operator_from_headers(&headers);
    panel_service::set_home_scope(&state, pid, &req, uid, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(())))
}

async fn panel_list_home_scopes(
    State(state): State<DataBiState>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<Vec<crate::models::HomeScopeVO>>>, GatewayError> {
    let op = operator_from_headers(&headers);
    let _ = panel_service::require_operator_name(op.as_deref())?;
    let list = panel_service::list_home_scopes(&state, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(list)))
}

async fn panel_delete_home_scope(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(req): Json<HomeScopeDeleteRequest>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let uid = require_user_id(&headers)?;
    let op = operator_from_headers(&headers);
    panel_service::delete_home_scope(&state, &req.scope_type, req.scope_id, uid, op.as_deref())
        .await?;
    Ok(Json(ApiResponse::ok(())))
}

async fn panel_publish(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(req): Json<PublishRequest>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let id = req
        .id
        .ok_or_else(|| GatewayError::BadRequest("看板ID不能为空".to_string()))?;
    let op = operator_from_headers(&headers);
    panel_service::publish(&state, id, &req, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(())))
}

async fn panel_publish_info(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let op = operator_from_headers(&headers);
    panel_service::assure_write_access(&state, so.id, op.as_deref()).await?;
    let info = panel_service::get_publish_info(&state, so.id).await?;
    Ok(Json(ApiResponse::ok(info)))
}

async fn panel_unpublish(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let op = operator_from_headers(&headers);
    panel_service::unpublish(&state, so.id, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(())))
}

async fn panel_link_get_or_create(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(req): Json<LinkRequest>,
) -> Result<Json<ApiResponse<crate::models::LinkVO>>, GatewayError> {
    let panel_id = req
        .panel_id
        .ok_or_else(|| GatewayError::BadRequest("看板ID不能为空".to_string()))?;
    let op = operator_from_headers(&headers);
    panel_service::assure_write_access(&state, panel_id, op.as_deref()).await?;
    let uid = require_user_id(&headers)?;
    let auth = header_str(&headers, "authorization");
    let ctx = dw_client::get_user_context(&state, uid, auth.as_deref()).await?;

    let dept_id = ctx.get("deptId").and_then(parse_json_i64);
    let dept_ids: Vec<String> = ctx
        .get("deptIds")
        .and_then(|v| v.as_array())
        .map(|arr| {
            arr.iter()
                .map(|v| match v {
                    Value::String(s) => s.clone(),
                    other => other.to_string(),
                })
                .collect()
        })
        .unwrap_or_default();
    let resolved_username = ctx
        .get("username")
        .and_then(|v| v.as_str())
        .map(ToString::to_string)
        .or_else(|| header_str(&headers, "x-username"));

    let vo = collab_service::link_get_or_create(
        &state,
        panel_id,
        &req,
        &uid.to_string(),
        resolved_username.as_deref(),
        dept_id,
        &dept_ids,
        op.as_deref(),
    )
    .await?;
    Ok(Json(ApiResponse::ok(vo)))
}

async fn panel_link_query(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(so): Json<PanelIdSo>,
) -> Result<Json<ApiResponse<Option<crate::models::LinkVO>>>, GatewayError> {
    let op = operator_from_headers(&headers);
    panel_service::assure_write_access(&state, so.panel_id, op.as_deref()).await?;
    let vo = collab_service::link_get_by_panel_id(&state, so.panel_id).await?;
    Ok(Json(ApiResponse::ok(vo)))
}

async fn panel_view_by_link(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(req): Json<PanelViewRequest>,
) -> Result<Json<ApiResponse<crate::models::PanelVO>>, GatewayError> {
    check_public_link_rate_limit(&state, &headers, "/api/bi/panel/view").await?;
    let link_id = req
        .link_id
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .ok_or_else(|| GatewayError::BadRequest("链接ID不能为空".to_string()))?;
    let ip = client_ip_from_headers(&headers);
    let vo = collab_service::link_view_by_token(&state, link_id, req.pwd.as_deref(), &ip).await?;
    Ok(Json(ApiResponse::ok(vo)))
}

async fn panel_view_chart_data(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(req): Json<PanelViewChartRequest>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    check_public_link_rate_limit(&state, &headers, "/api/bi/panel/view/chart-data").await?;
    let link_id = req
        .link_id
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .ok_or_else(|| GatewayError::BadRequest("链接ID不能为空".to_string()))?;
    let chart_id = req
        .chart_id
        .ok_or_else(|| GatewayError::BadRequest("图表ID不能为空".to_string()))?;
    let ip = client_ip_from_headers(&headers);
    let panel =
        collab_service::link_view_by_token(&state, link_id, req.pwd.as_deref(), &ip).await?;
    let chart = panel
        .charts
        .as_deref()
        .and_then(|list| list.iter().find(|c| c.id == chart_id))
        .ok_or_else(|| GatewayError::Forbidden("图表不属于该公开链接看板".to_string()))?;
    if chart.table_id.is_none() {
        return Ok(Json(ApiResponse::ok(empty_unbound_chart_result())));
    }
    let mut query = build_chart_data_query(chart);
    if let Some(cf) = req.custom_filter.filter(|s| !s.trim().is_empty()) {
        query.insert("customFilter".to_string(), json!(cf));
    }
    let user_ctx = collab_service::link_get_context_snapshot(&state, link_id).await?;
    let res = dw_client::get_chart_data_with_user_context(&state, query, user_ctx).await?;
    Ok(Json(ApiResponse::ok(res)))
}

async fn panel_view_filters(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(req): Json<PanelViewRequest>,
) -> Result<Json<ApiResponse<Vec<crate::models::FilterVO>>>, GatewayError> {
    check_public_link_rate_limit(&state, &headers, "/api/bi/panel/view/filters").await?;
    let link_id = req
        .link_id
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .ok_or_else(|| GatewayError::BadRequest("链接ID不能为空".to_string()))?;
    let ip = client_ip_from_headers(&headers);
    let panel =
        collab_service::link_view_by_token(&state, link_id, req.pwd.as_deref(), &ip).await?;
    let filters = collab_service::filter_list_by_panel_id(&state, panel.id).await?;
    Ok(Json(ApiResponse::ok(filters)))
}

async fn panel_view_chart_drill(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(mut body): Json<Map<String, Value>>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    check_public_link_rate_limit(&state, &headers, "/api/bi/panel/view/chart-data/drill").await?;
    let pwd = body
        .remove("pwd")
        .and_then(|v| v.as_str().map(ToString::to_string));
    let link_id = body
        .remove("linkId")
        .and_then(|v| v.as_str().map(ToString::to_string))
        .filter(|s| !s.trim().is_empty())
        .ok_or_else(|| GatewayError::BadRequest("链接ID不能为空".to_string()))?;
    let chart_id = parse_required_id_val(body.remove("chartId").as_ref(), "图表ID")?;
    let ip = client_ip_from_headers(&headers);
    let panel = collab_service::link_view_by_token(&state, &link_id, pwd.as_deref(), &ip).await?;
    let chart = panel
        .charts
        .as_deref()
        .and_then(|list| list.iter().find(|c| c.id == chart_id))
        .ok_or_else(|| GatewayError::Forbidden("图表不属于该公开链接看板".to_string()))?;
    let mut query = build_chart_data_query(chart);
    for key in ["xAxis", "customFilter", "resultCount"] {
        if let Some(v) = body.get(key) {
            if !v.is_null() {
                query.insert(key.to_string(), v.clone());
            }
        }
    }
    let user_ctx = collab_service::link_get_context_snapshot(&state, &link_id).await?;
    let res = dw_client::get_chart_data_with_user_context(&state, query, user_ctx).await?;
    Ok(Json(ApiResponse::ok(res)))
}

async fn panel_share_list(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(so): Json<PanelIdSo>,
) -> Result<Json<ApiResponse<Vec<crate::models::ShareVO>>>, GatewayError> {
    let op = operator_from_headers(&headers);
    panel_service::assure_write_access(&state, so.panel_id, op.as_deref()).await?;
    let list = collab_service::share_list_by_panel_id(&state, so.panel_id).await?;
    Ok(Json(ApiResponse::ok(list)))
}

async fn panel_share(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(req): Json<ShareRequest>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let op = operator_from_headers(&headers);
    collab_service::share_create(&state, &req, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(())))
}

async fn panel_share_delete(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let op = operator_from_headers(&headers);
    collab_service::share_delete(&state, so.id, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(())))
}

async fn panel_refs_by_dataset(
    State(state): State<DataBiState>,
    Json(so): Json<DatasetIdSo>,
) -> Result<Json<ApiResponse<Vec<Value>>>, GatewayError> {
    let list = panel_service::list_ref_panels_by_dataset(&state, so.dataset_id).await?;
    Ok(Json(ApiResponse::ok(list)))
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct DatasetRefsQuery {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    dataset_id: i64,
}

async fn internal_dataset_refs(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Query(q): Query<DatasetRefsQuery>,
) -> Result<Json<ApiResponse<Vec<Value>>>, GatewayError> {
    if state.internal_auth.enabled && !state.internal_auth.internal_token.trim().is_empty() {
        let token = header_str(&headers, "x-internal-token").unwrap_or_default();
        if !gateway_kernel::constant_time_eq(
            token.as_bytes(),
            state.internal_auth.internal_token.trim().as_bytes(),
        ) {
            return Err(GatewayError::Forbidden("内部服务认证失败".to_string()));
        }
    }
    let list = panel_service::list_ref_panels_by_dataset(&state, q.dataset_id).await?;
    Ok(Json(ApiResponse::ok(list)))
}

// ═══════════════════════════════════════════════════════════════════════════
// 6. TemplateController (/api/bi/template)
// ═══════════════════════════════════════════════════════════════════════════

async fn template_list(
    State(state): State<DataBiState>,
) -> Result<Json<ApiResponse<Vec<crate::models::TemplateVO>>>, GatewayError> {
    let list = template_service::list(&state).await?;
    Ok(Json(ApiResponse::ok(list)))
}

async fn template_detail(
    State(state): State<DataBiState>,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<crate::models::TemplateVO>>, GatewayError> {
    let vo = template_service::get_by_id(&state, so.id).await?;
    Ok(Json(ApiResponse::ok(vo)))
}

async fn template_save(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(req): Json<TemplateRequest>,
) -> Result<Json<ApiResponse<crate::models::TemplateVO>>, GatewayError> {
    let op = operator_from_headers(&headers);
    let vo = template_service::save(&state, &req, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(vo)))
}

#[derive(Debug, Deserialize)]
struct ImportQuery {
    category: Option<String>,
}

async fn template_import(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Query(q): Query<ImportQuery>,
    mut multipart: Multipart,
) -> Result<Json<ApiResponse<crate::models::TemplateVO>>, GatewayError> {
    let mut file_bytes: Vec<u8> = Vec::new();
    let mut file_name: Option<String> = None;
    let mut form_category: Option<String> = q.category;

    while let Some(field) = multipart
        .next_field()
        .await
        .map_err(|e| GatewayError::BadRequest(format!("解析上传表单失败: {}", e)))?
    {
        match field.name() {
            Some("file") => {
                file_name = field.file_name().map(ToString::to_string);
                let data = field
                    .bytes()
                    .await
                    .map_err(|e| GatewayError::BadRequest(format!("读取上传文件失败: {}", e)))?;
                file_bytes = data.to_vec();
            }
            Some("category") => {
                if let Ok(txt) = field.text().await {
                    if !txt.trim().is_empty() {
                        form_category = Some(txt);
                    }
                }
            }
            _ => {}
        }
    }

    let op = header_str(&headers, "x-operator-name");
    let vo = template_service::import_from_zip(
        &state,
        file_bytes,
        file_name,
        op.as_deref(),
        form_category.as_deref(),
    )
    .await?;
    Ok(Json(ApiResponse::ok(vo)))
}

async fn template_use(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(body): Json<Value>,
) -> Result<Json<ApiResponse<crate::models::PanelVO>>, GatewayError> {
    let template_id = parse_required_id_val(body.get("templateId"), "模板ID")?;
    let panel_name = body
        .get("panelName")
        .and_then(|v| v.as_str())
        .map(ToString::to_string);
    let real_name = body
        .get("realName")
        .and_then(|v| v.as_str())
        .map(ToString::to_string)
        .or_else(|| header_str(&headers, "x-operator-name"));
    let uid = parse_user_id_or_none(&headers);
    let username = header_str(&headers, "x-username");
    let vo = template_service::use_template(
        &state,
        template_id,
        uid,
        username.as_deref(),
        real_name.as_deref(),
        panel_name.as_deref(),
    )
    .await?;
    Ok(Json(ApiResponse::ok(vo)))
}

async fn template_usages(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<Vec<crate::models::TemplateUsageVO>>>, GatewayError> {
    let op = operator_from_headers(&headers);
    let list = template_service::list_usages(&state, so.id, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(list)))
}

async fn template_delete(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(so): Json<IdSo>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let op = operator_from_headers(&headers);
    template_service::delete(&state, so.id, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(())))
}

async fn template_apply(
    State(state): State<DataBiState>,
    headers: HeaderMap,
    Json(req): Json<TemplateApplySo>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let op = operator_from_headers(&headers);
    template_service::apply_to_panel(&state, req.template_id, req.panel_id, op.as_deref()).await?;
    Ok(Json(ApiResponse::ok(())))
}

#[cfg(test)]
mod entity_resolve_tests {
    use super::*;

    fn sample_chart(advanced_config: Option<&str>) -> ChartVO {
        ChartVO {
            id: 1,
            name: "test".to_string(),
            title: Some("test".to_string()),
            panel_id: 10,
            table_id: Some(100),
            chart_type: "bar".to_string(),
            render: None,
            x_axis: None,
            x_axis_ext: None,
            y_axis: None,
            y_axis_ext: None,
            custom_attr: None,
            custom_style: None,
            custom_filter: None,
            result_count: Some(100),
            refresh_enable: None,
            refresh_time: None,
            linkage_config: None,
            jump_config: None,
            drill_config: None,
            advanced_config: advanced_config.map(ToString::to_string),
            create_time: None,
            update_time: None,
            dataset_name: None,
        }
    }

    #[test]
    fn build_chart_data_query_propagates_entity_resolve_false() {
        let q_false = build_chart_data_query(&sample_chart(Some(r#"{"entityResolve":false}"#)));
        assert_eq!(q_false.get("entityResolve"), Some(&json!(false)));

        let q_true = build_chart_data_query(&sample_chart(Some(r#"{"entityResolve":true}"#)));
        assert!(!q_true.contains_key("entityResolve"));

        let q_none = build_chart_data_query(&sample_chart(None));
        assert!(!q_none.contains_key("entityResolve"));
    }
}
