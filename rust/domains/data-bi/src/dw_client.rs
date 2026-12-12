//! `data-warehouse` HTTP 客户端：图表数据查询、字段探测、分享者上下文获取与服务间身份签名。

use crate::config::DataBiState;
use chrono::Utc;
use gateway_kernel::{bytes_to_lower_hex, GatewayError};
use hmac::{Hmac, Mac};
use jsonwebtoken::{encode, Algorithm, EncodingKey, Header};
use serde::{Deserialize, Serialize};
use serde_json::{json, Map, Value};
use sha2::Sha256;
use tracing::{error, warn};

#[derive(Debug, Deserialize)]
struct DwEnvelope {
    code: i32,
    message: Option<String>,
    data: Option<Value>,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
struct OperatorJwtClaims {
    sub: String,
    user_id: i64,
    #[serde(skip_serializing_if = "Option::is_none")]
    username: Option<String>,
    iat: i64,
    exp: i64,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
struct DatasetContextJwtClaims {
    sub: String,
    user_id: i64,
    username: String,
    dept_id: i64,
    dept_ids: Vec<String>,
    token_type: String,
    context_type: String,
    iat: i64,
    exp: i64,
}

/// 【等保2.0 B2-A3】HMAC-SHA256(subject:ts_sec, internalToken) 十六进制小写签名
pub fn sign_identity_pair(subject: &str, internal_token: &str) -> Option<(String, String)> {
    let subj = subject.trim();
    if subj.is_empty() || internal_token.trim().is_empty() {
        return None;
    }
    let ts = Utc::now().timestamp().to_string();
    let payload = format!("{}:{}", subj, ts);
    let mut mac = Hmac::<Sha256>::new_from_slice(internal_token.as_bytes()).ok()?;
    mac.update(payload.as_bytes());
    let sig = bytes_to_lower_hex(&mac.finalize().into_bytes());
    Some((ts, sig))
}

fn attach_service_headers(
    mut req: reqwest::RequestBuilder,
    state: &DataBiState,
    user_id: Option<&str>,
    operator_name: Option<&str>,
    bearer_token: Option<&str>,
) -> reqwest::RequestBuilder {
    let internal_token = state.internal_auth.internal_token.trim();
    if !internal_token.is_empty() {
        req = req.header("X-Internal-Token", internal_token);
    }

    if let Some(uid) = user_id.map(str::trim).filter(|s| !s.is_empty()) {
        if let Some((ts, sig)) = sign_identity_pair(uid, internal_token) {
            req = req
                .header("X-User-Id", uid)
                .header("X-Operator-Id", uid)
                .header("X-User-Ts", ts)
                .header("X-User-Sig", sig);
            if let Some(op) = operator_name.map(str::trim).filter(|s| !s.is_empty()) {
                req = req.header("X-Operator-Name", op).header("X-Username", op);
            }
        } else {
            warn!("aidemo.internal-token 未配置，无法签名身份头，降级为匿名调用");
        }
    }

    if let Some(tok) = bearer_token.map(str::trim).filter(|s| !s.is_empty()) {
        if tok.starts_with("Bearer ") {
            req = req.header("Authorization", tok);
        } else {
            req = req.bearer_auth(tok);
        }
    }
    req
}

fn build_operator_token(
    state: &DataBiState,
    user_id: Option<&str>,
    operator_name: Option<&str>,
) -> Option<String> {
    let secret = state.config.jwt_secret.trim();
    if secret.is_empty() {
        return None;
    }
    let uid = user_id?.trim().parse::<i64>().ok()?;
    let now = Utc::now().timestamp();
    let claims = OperatorJwtClaims {
        sub: uid.to_string(),
        user_id: uid,
        username: operator_name.map(ToString::to_string),
        iat: now,
        exp: now + 300,
    };
    encode(
        &Header::new(Algorithm::HS256),
        &claims,
        &EncodingKey::from_secret(secret.as_bytes()),
    )
    .ok()
}

fn build_dataset_context_token(
    state: &DataBiState,
    user_context: &Map<String, Value>,
    expected_user_id: Option<&str>,
) -> Result<Option<String>, GatewayError> {
    let raw_dept_ids = user_context.get("deptIds").and_then(|v| v.as_array());
    let Some(ids_arr) = raw_dept_ids.filter(|a| !a.is_empty()) else {
        return Err(GatewayError::BadRequest("分享者部门上下文为空".to_string()));
    };
    let ctx_uid = user_context
        .get("userId")
        .and_then(crate::models::parse_json_i64)
        .ok_or_else(|| GatewayError::BadRequest("分享者上下文用户无效".to_string()))?;
    if let Some(uid_str) = expected_user_id {
        if uid_str != ctx_uid.to_string() {
            return Err(GatewayError::BadRequest("分享者上下文用户不匹配".to_string()));
        }
    }
    let dept_id = user_context
        .get("deptId")
        .and_then(crate::models::parse_json_i64)
        .ok_or_else(|| GatewayError::BadRequest("分享者部门ID无效".to_string()))?;
    let username = user_context
        .get("username")
        .and_then(|v| v.as_str())
        .unwrap_or_default()
        .to_string();
    let dept_ids: Vec<String> = ids_arr
        .iter()
        .map(|v| match v {
            Value::String(s) => s.clone(),
            other => other.to_string(),
        })
        .collect();

    let secret = state.config.jwt_secret.trim();
    if secret.is_empty() {
        return Ok(None);
    }
    let now = Utc::now().timestamp();
    let claims = DatasetContextJwtClaims {
        sub: ctx_uid.to_string(),
        user_id: ctx_uid,
        username,
        dept_id,
        dept_ids,
        token_type: "dataset_context".to_string(),
        context_type: "BI_DATASET_CONTEXT".to_string(),
        iat: now,
        exp: now + 300,
    };
    Ok(encode(
        &Header::new(Algorithm::HS256),
        &claims,
        &EncodingKey::from_secret(secret.as_bytes()),
    )
    .ok())
}

fn base_url(state: &DataBiState) -> &str {
    state.config.warehouse_base_url.trim_end_matches('/')
}

/// 获取数据集字段列表（POST `/api/warehouse/ai/datasets/fields`）
pub async fn get_dataset_fields(
    state: &DataBiState,
    dataset_id: i64,
    user_id: Option<&str>,
    operator_name: Option<&str>,
) -> Result<Value, GatewayError> {
    let url = format!("{}/api/warehouse/ai/datasets/fields", base_url(state));
    let req = attach_service_headers(
        state.http.post(&url).json(&json!({ "id": dataset_id })),
        state,
        user_id,
        operator_name,
        None,
    );
    let resp = req.send().await.map_err(|e| {
        error!(error = %e, dataset_id, "调用 data-warehouse 获取字段列表失败");
        GatewayError::BadGateway("获取字段列表服务不可用，请稍后重试".to_string())
    })?;
    let env: DwEnvelope = resp.json().await.map_err(|e| {
        error!(error = %e, dataset_id, "解析 data-warehouse 字段列表响应失败");
        GatewayError::BadGateway("获取字段列表服务不可用，请稍后重试".to_string())
    })?;
    if env.code == 200 {
        return Ok(env.data.unwrap_or(json!({})));
    }
    Err(GatewayError::BadRequest(format!(
        "获取字段列表失败: {}",
        env.message.unwrap_or_else(|| "无响应".to_string())
    )))
}

/// 数据集存在性探测（模板应用降级用）：
/// `Some(true)` = 存在，`Some(false)` = 缺失（空字段），`None` = 服务不可用无法判定。
pub async fn dataset_has_fields(state: &DataBiState, dataset_id: i64) -> Option<bool> {
    let url = format!("{}/api/warehouse/ai/datasets/fields", base_url(state));
    let req = attach_service_headers(
        state.http.post(&url).json(&json!({ "id": dataset_id })),
        state,
        None,
        None,
        None,
    );
    let resp = match req.send().await {
        Ok(r) => r,
        Err(e) => {
            warn!(dataset_id, error = %e, "[datasetHasFields] 数据集存在性探测失败");
            return None;
        }
    };
    let env: DwEnvelope = match resp.json().await {
        Ok(e) => e,
        Err(e) => {
            warn!(dataset_id, error = %e, "[datasetHasFields] 响应解析失败");
            return None;
        }
    };
    if env.code != 200 {
        return None;
    }
    match env.data {
        Some(Value::Array(arr)) => Some(!arr.is_empty()),
        Some(Value::Object(map)) => map
            .get("fields")
            .and_then(|v| v.as_array())
            .map(|arr| !arr.is_empty()),
        _ => Some(false),
    }
}

/// 获取分享者上下文（POST `/api/warehouse/chart/user-context`）
pub async fn get_user_context(
    state: &DataBiState,
    user_id: i64,
    authorization: Option<&str>,
) -> Result<Map<String, Value>, GatewayError> {
    let url = format!("{}/api/warehouse/chart/user-context", base_url(state));
    let uid_str = user_id.to_string();
    let req = attach_service_headers(
        state.http.post(&url).json(&json!({ "userId": user_id })),
        state,
        Some(&uid_str),
        None,
        authorization,
    );
    let resp = req.send().await.map_err(|e| {
        error!(error = %e, user_id, "调用 data-warehouse 获取分享者上下文失败");
        GatewayError::BadRequest("无法解析完整分享者上下文，不能创建公开链接".to_string())
    })?;
    let env: DwEnvelope = resp.json().await.map_err(|e| {
        error!(error = %e, user_id, "解析分享者上下文响应失败");
        GatewayError::BadRequest("无法解析完整分享者上下文，不能创建公开链接".to_string())
    })?;
    if env.code == 200 {
        if let Some(Value::Object(map)) = env.data {
            return Ok(map);
        }
    }
    Err(GatewayError::BadRequest(
        "无法解析完整分享者上下文，不能创建公开链接".to_string(),
    ))
}

/// 图表数据查询（带当前登录用户身份）
pub async fn get_chart_data(
    state: &DataBiState,
    mut request: Map<String, Value>,
    user_id: Option<&str>,
    operator_name: Option<&str>,
) -> Result<Value, GatewayError> {
    request.remove("userContext");
    execute_chart_data_query(state, request, user_id, operator_name, false).await
}

/// 图表数据查询（公开链接使用分享者上下文快照）
pub async fn get_chart_data_with_user_context(
    state: &DataBiState,
    mut request: Map<String, Value>,
    user_context: Map<String, Value>,
) -> Result<Value, GatewayError> {
    let uid_str = user_context
        .get("userId")
        .map(|v| match v {
            Value::String(s) => s.clone(),
            other => other.to_string(),
        });
    let uname = user_context
        .get("username")
        .and_then(|v| v.as_str())
        .map(ToString::to_string);
    request.insert("userContext".to_string(), Value::Object(user_context));
    execute_chart_data_query(state, request, uid_str.as_deref(), uname.as_deref(), true).await
}

async fn execute_chart_data_query(
    state: &DataBiState,
    mut request: Map<String, Value>,
    user_id: Option<&str>,
    operator_name: Option<&str>,
    trusted_context: bool,
) -> Result<Value, GatewayError> {
    // 前端发送 datasetId，data-warehouse 期望 tableId
    if !request.contains_key("tableId") {
        if let Some(ds) = request.remove("datasetId") {
            request.insert("tableId".to_string(), ds);
        }
    }

    let service_token = if trusted_context {
        if let Some(Value::Object(ctx)) = request.get("userContext") {
            build_dataset_context_token(state, ctx, user_id)?
        } else {
            None
        }
    } else {
        build_operator_token(state, user_id, operator_name)
    };

    let url = format!("{}/api/warehouse/chart/data", base_url(state));
    let req = attach_service_headers(
        state.http.post(&url).json(&Value::Object(request)),
        state,
        user_id,
        operator_name,
        service_token.as_deref(),
    );
    let resp = req.send().await.map_err(|e| {
        error!(error = %e, "调用 data-warehouse 图表查询失败");
        GatewayError::BadGateway("数据查询服务不可用，请稍后重试".to_string())
    })?;
    let env: DwEnvelope = resp.json().await.map_err(|e| {
        error!(error = %e, "解析 data-warehouse 图表查询响应失败");
        GatewayError::BadGateway("数据查询服务不可用，请稍后重试".to_string())
    })?;
    if env.code == 200 {
        return Ok(env.data.unwrap_or(json!({})));
    }
    Err(GatewayError::BadRequest(format!(
        "数据查询失败: {}",
        env.message.unwrap_or_else(|| "无响应".to_string())
    )))
}
