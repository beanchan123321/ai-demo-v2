//! 平台工具执行器（等价于 Java `PlatformToolExecutor`）：
//! 支持 REST 与 MCP 工具派发、路径 `{param}` 与请求体 `{{template}}` 渲染、
//! L1 `moka` 缓存、内部 HMAC 签名透传、4KB 裁剪与结构化 `UNAVAILABLE` 降级。

use crate::config::AiAgentDomainConfig;
use crate::guard::{ToolInvocationGuard, ToolResultTrimmer};
use crate::mcp::McpSyncService;
use crate::models::AiToolRegistry;
use admin_infra::InternalAuthConfig;
use gateway_kernel::GatewayError;
use hmac::{Hmac, Mac};
use moka::future::Cache;
use admin_infra::TenantCtx;
use ontology_hub::models::{ActionDispatchRequest, PreviewObjectsRequest};
use ontology_hub::OntologyHubState;
use reqwest::{Client, Method};
use serde_json::{json, Map, Value};
use sha2::{Digest, Sha256};
use std::collections::{HashMap, HashSet};
use std::time::{Duration, SystemTime, UNIX_EPOCH};
use tracing::warn;

type HmacSha256 = Hmac<Sha256>;

#[derive(Clone)]
pub struct PlatformToolExecutor {
    cfg: AiAgentDomainConfig,
    auth_cfg: InternalAuthConfig,
    http: Client,
    mcp: McpSyncService,
    pub(crate) ontology: OntologyHubState,
    l1_cache: Cache<String, Value>,
}

impl PlatformToolExecutor {
    pub fn new(
        cfg: AiAgentDomainConfig,
        auth_cfg: InternalAuthConfig,
        mcp: McpSyncService,
        ontology: OntologyHubState,
    ) -> Result<Self, GatewayError> {
        let http = Client::builder()
            .connect_timeout(Duration::from_secs(5))
            .timeout(Duration::from_secs(cfg.tool_timeout_seconds.max(5)))
            .build()
            .map_err(|e| GatewayError::Internal(format!("工具执行器 HTTP 客户端初始化失败: {}", e)))?;
        let l1_cache = Cache::builder()
            .time_to_live(Duration::from_secs(cfg.tool_cache_ttl_seconds.max(10)))
            .max_capacity(2048)
            .build();
        Ok(Self {
            cfg,
            auth_cfg,
            http,
            mcp,
            ontology,
            l1_cache,
        })
    }

    pub fn redis(&self) -> Option<&admin_infra::RedisHelper> {
        self.ontology.redis.as_ref()
    }

    pub async fn is_admin(&self, ctx: &TenantCtx) -> bool {
        if has_admin_role(&ctx.header_roles) {
            return true;
        }
        ontology_hub::auth::load_user_permissions(self.ontology.redis.as_ref(), ctx.user_id)
            .await
            .is_admin()
    }

    pub async fn has_permission(&self, ctx: &TenantCtx, perm_code: &str) -> bool {
        if has_admin_role(&ctx.header_roles) {
            return true;
        }
        ontology_hub::auth::load_user_permissions(self.ontology.redis.as_ref(), ctx.user_id)
            .await
            .has_perm(perm_code)
    }

    /// 执行单个注册工具，自动完成权限校验、参数清洗、必填校验、缓存命中、REST/MCP 派发与 4KB 安全裁剪。
    pub async fn execute(
        &self,
        ctx: &TenantCtx,
        tool: &AiToolRegistry,
        raw_args: &Value,
    ) -> (Value, String, bool) {
        if let Some(perm) = tool.required_perm.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            if !self.has_permission(ctx, perm).await {
                let err_val = json!({
                    "status": "FORBIDDEN",
                    "error": format!("缺少工具执行权限: {}", perm),
                    "requiredPerm": perm
                });
                let summary = ToolResultTrimmer::trim_value(&err_val, self.cfg.tool_result_max_bytes);
                return (err_val, summary, true);
            }
        }
        let sanitized = ToolInvocationGuard::sanitize_args(raw_args, tool.input_schema_json.as_deref());
        let missing = ToolInvocationGuard::check_required_args(&sanitized, tool.input_schema_json.as_deref());
        if !missing.is_empty() {
            let err_val = json!({
                "status": "INVALID_ARGUMENT",
                "error": format!("缺少必填参数: {}", missing.join(", ")),
                "missingFields": missing
            });
            let summary = ToolResultTrimmer::trim_value(&err_val, self.cfg.tool_result_max_bytes);
            return (err_val, summary, true);
        }

        let sanitized_val = Value::Object(sanitized.clone());
        let cache_key = if self.cfg.is_cacheable_tool(&tool.code) {
            Some(build_cache_key(ctx.tenant_id, ctx.user_id, &tool.code, &sanitized_val))
        } else {
            None
        };
        if let Some(ref ck) = cache_key {
            if let Some(hit) = self.l1_cache.get(ck).await {
                let summary = ToolResultTrimmer::trim_value(&hit, self.cfg.tool_result_max_bytes);
                return (hit, summary, false);
            }
        }

        let res = if let Some(in_proc) = self.try_execute_builtin_ontology(ctx, &tool.code, &sanitized).await {
            in_proc
        } else if tool.source_type.eq_ignore_ascii_case("MCP") {
            match tool.mcp_server_id {
                Some(server_id) => {
                    self.mcp
                        .call_mcp_tool(server_id, &tool.endpoint_path, &sanitized_val)
                        .await
                }
                None => Err(GatewayError::BadRequest("MCP 工具缺少 mcpServerId".to_string())),
            }
        } else {
            self.execute_rest(ctx, tool, &sanitized).await
        };

        match res {
            Ok(val) => {
                let failed = ToolInvocationGuard::is_failure_payload(&val);
                if !failed {
                    if let Some(ck) = cache_key {
                        self.l1_cache.insert(ck, val.clone()).await;
                    }
                }
                let summary = ToolResultTrimmer::trim_value(&val, self.cfg.tool_result_max_bytes);
                (val, summary, failed)
            }
            Err(e) => {
                warn!(tool = %tool.code, error = %e, "工具执行失败，返回结构化 UNAVAILABLE 降级体");
                let degraded = json!({
                    "status": "UNAVAILABLE",
                    "degraded": true,
                    "toolCode": tool.code,
                    "error": e.to_string()
                });
                let summary = ToolResultTrimmer::trim_value(&degraded, self.cfg.tool_result_max_bytes);
                (degraded, summary, true)
            }
        }
    }

    /// 进程内零跳执行 6 个内置 `ontology_*` 工具，彻底绕开 loopback HTTP 与重复 HMAC 验签。
    async fn try_execute_builtin_ontology(
        &self,
        ctx: &TenantCtx,
        tool_code: &str,
        args: &Map<String, Value>,
    ) -> Option<Result<Value, GatewayError>> {
        match tool_code.trim().to_ascii_lowercase().as_str() {
            "ontology_list_classes" => {
                let r = self
                    .ontology
                    .binding
                    .class_catalog(ctx)
                    .await
                    .map(|v| json!({ "code": 200, "data": v }));
                Some(r)
            }
            "ontology_list_actions" => {
                let class_id = args.get("classId").and_then(Value::as_i64);
                let r = self
                    .ontology
                    .binding
                    .list_available_actions(ctx, class_id)
                    .await
                    .map(|v| json!({ "code": 200, "data": v }));
                Some(r)
            }
            "ontology_resolve_context" => {
                let key = extract_string_arg(args, &["classCode", "codeOrId", "classId", "code"]);
                if key.is_empty() {
                    return Some(Err(GatewayError::BadRequest(
                        "ontology_resolve_context 缺少 classCode/codeOrId".to_string(),
                    )));
                }
                let r = self
                    .ontology
                    .engine
                    .semantic_context(ctx, &key)
                    .await
                    .map(|v| json!({ "code": 200, "data": v }));
                Some(r)
            }
            "ontology_preview_objects" => {
                let key = extract_string_arg(args, &["classCode", "codeOrId", "classId", "code"]);
                if key.is_empty() {
                    return Some(Err(GatewayError::BadRequest(
                        "ontology_preview_objects 缺少 classCode/codeOrId".to_string(),
                    )));
                }
                let filters = args.get("filters").and_then(Value::as_object).map(|m| {
                    m.iter()
                        .map(|(k, v)| (k.clone(), v.clone()))
                        .collect::<HashMap<String, Value>>()
                });
                let req = PreviewObjectsRequest {
                    binding_id: args.get("bindingId").and_then(Value::as_i64),
                    limit: args.get("limit").and_then(Value::as_i64).map(|n| n as i32),
                    filters,
                    expand_relations: args.get("expandRelations").and_then(Value::as_bool),
                };
                let r = self
                    .ontology
                    .engine
                    .preview_objects(ctx, &key, req)
                    .await
                    .map(|v| json!({ "code": 200, "data": v }));
                Some(r)
            }
            "ontology_action_dry_run" | "ontology_action_dispatch" => {
                let action_code = extract_string_arg(args, &["actionCode", "code"]);
                if action_code.is_empty() {
                    return Some(Err(GatewayError::BadRequest(
                        "缺少 actionCode 参数".to_string(),
                    )));
                }
                let object_ids = args.get("objectIds").and_then(Value::as_array).map(|arr| {
                    arr.iter()
                        .filter_map(value_to_scalar)
                        .collect::<Vec<String>>()
                });
                let params = args.get("params").and_then(Value::as_object).map(|m| {
                    m.iter()
                        .map(|(k, v)| (k.clone(), v.clone()))
                        .collect::<HashMap<String, Value>>()
                });
                let req = ActionDispatchRequest {
                    object_ids,
                    params,
                    approval_ticket_id: args
                        .get("approvalTicketId")
                        .and_then(Value::as_str)
                        .map(ToString::to_string),
                    reason: args
                        .get("reason")
                        .and_then(Value::as_str)
                        .map(ToString::to_string),
                };
                let is_dry = tool_code.eq_ignore_ascii_case("ontology_action_dry_run");
                let r = if is_dry {
                    self.ontology
                        .engine
                        .dry_run_action(ctx, &action_code, req)
                        .await
                        .map(|v| json!({ "code": 200, "data": v }))
                } else {
                    self.ontology
                        .engine
                        .dispatch_action(ctx, &action_code, req)
                        .await
                        .map(|v| json!({ "code": 200, "data": v }))
                };
                Some(r)
            }
            _ => None,
        }
    }

    async fn execute_rest(
        &self,
        ctx: &TenantCtx,
        tool: &AiToolRegistry,
        args: &Map<String, Value>,
    ) -> Result<Value, GatewayError> {
        let base_url = self
            .cfg
            .resolve_service_base_url(&tool.target_service)
            .ok_or_else(|| {
                GatewayError::BadRequest(format!("未配置下游服务地址: {}", tool.target_service))
            })?;

        let (resolved_path, consumed_keys) = substitute_path_params(&tool.endpoint_path, args);
        let url = format!(
            "{}/{}",
            base_url.trim_end_matches('/'),
            resolved_path.trim_start_matches('/')
        );
        let method = Method::from_bytes(tool.http_method.trim().to_ascii_uppercase().as_bytes())
            .map_err(|_| GatewayError::BadRequest(format!("非法 HTTP 方法: {}", tool.http_method)))?;

        let mut req = self.http.request(method.clone(), &url);
        req = self.attach_signed_headers(req, ctx);

        if method == Method::GET || method == Method::DELETE {
            let query_pairs: Vec<(String, String)> = args
                .iter()
                .filter(|(k, _)| !consumed_keys.contains(k.as_str()))
                .filter_map(|(k, v)| value_to_scalar(v).map(|s| (k.clone(), s)))
                .collect();
            if !query_pairs.is_empty() {
                req = req.query(&query_pairs);
            }
        } else {
            let body = if let Some(ref tmpl) = tool.request_body_template {
                if !tmpl.trim().is_empty() {
                    render_body_template(tmpl, args, &consumed_keys)?
                } else {
                    remaining_args_object(args, &consumed_keys)
                }
            } else {
                remaining_args_object(args, &consumed_keys)
            };
            req = req.json(&body);
        }

        let resp = req
            .send()
            .await
            .map_err(|e| GatewayError::BadGateway(format!("调用工具接口失败: {}", e)))?;
        let status = resp.status();
        let text = resp
            .text()
            .await
            .map_err(|e| GatewayError::BadGateway(format!("读取工具响应失败: {}", e)))?;
        let parsed: Value = serde_json::from_str(&text).unwrap_or_else(|_| json!({ "raw": text }));
        if !status.is_success() {
            return Err(GatewayError::BadGateway(format!(
                "下游工具返回 HTTP {}: {}",
                status.as_u16(),
                parsed
            )));
        }
        Ok(parsed)
    }

    fn attach_signed_headers(
        &self,
        mut req: reqwest::RequestBuilder,
        ctx: &TenantCtx,
    ) -> reqwest::RequestBuilder {
        let ts = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map(|d| d.as_millis().to_string())
            .unwrap_or_else(|_| "0".to_string());
        let user_id_str = ctx.user_id.to_string();
        let tenant_id_str = ctx.tenant_id.to_string();
        let roles_str = ctx.header_roles.join(",");

        req = req
            .header("X-User-Id", &user_id_str)
            .header("X-Tenant-Id", &tenant_id_str)
            .header("X-Username", &ctx.username)
            .header("X-User-Roles", &roles_str)
            .header("X-Auth-Timestamp", &ts)
            .header("X-Internal-Token", &self.auth_cfg.internal_token);

        if let Ok(mut mac) = HmacSha256::new_from_slice(self.auth_cfg.internal_token.as_bytes()) {
            let payload = format!("{}|{}|{}|{}", user_id_str, tenant_id_str, roles_str, ts);
            mac.update(payload.as_bytes());
            let sig = hex_encode(&mac.finalize().into_bytes());
            req = req.header("X-Internal-Signature", sig);
        }
        req
    }
}

pub fn substitute_path_params(path: &str, args: &Map<String, Value>) -> (String, HashSet<String>) {
    let mut out = path.to_string();
    let mut consumed = HashSet::new();
    for (k, v) in args {
        let token = format!("{{{}}}", k);
        if out.contains(&token) {
            if let Some(s) = value_to_scalar(v) {
                out = out.replace(&token, &s);
                consumed.insert(k.clone());
            }
        }
    }
    (out, consumed)
}

pub fn render_body_template(
    template: &str,
    args: &Map<String, Value>,
    path_consumed: &HashSet<String>,
) -> Result<Value, GatewayError> {
    let mut rendered = template.to_string();
    let mut used = path_consumed.clone();

    let all_json = serde_json::to_string(&Value::Object(args.clone())).unwrap_or_else(|_| "{}".to_string());
    rendered = rendered.replace("{{params}}", &all_json);

    for (k, v) in args {
        let token = format!("{{{{{}}}}}", k);
        if rendered.contains(&token) {
            let val_json = serde_json::to_string(v).unwrap_or_else(|_| "null".to_string());
            rendered = rendered.replace(&token, &val_json);
            used.insert(k.clone());
        }
    }

    let rest = remaining_args_object(args, &used);
    let rest_json = serde_json::to_string(&rest).unwrap_or_else(|_| "{}".to_string());
    rendered = rendered.replace("{{rest}}", &rest_json);

    // 清理未匹配的 {{...}} 占位符为 null
    let re = regex::Regex::new(r"\{\{[a-zA-Z0-9_.-]+\}\}").expect("valid regex");
    let cleaned = re.replace_all(&rendered, "null");
    serde_json::from_str::<Value>(&cleaned)
        .map_err(|e| GatewayError::BadRequest(format!("requestBodyTemplate 渲染后非合法 JSON: {}", e)))
}

fn remaining_args_object(args: &Map<String, Value>, excluded: &HashSet<String>) -> Value {
    let mut out = Map::new();
    for (k, v) in args {
        if !excluded.contains(k.as_str()) {
            out.insert(k.clone(), v.clone());
        }
    }
    Value::Object(out)
}

fn extract_string_arg(args: &Map<String, Value>, keys: &[&str]) -> String {
    for k in keys {
        if let Some(v) = args.get(*k) {
            if let Some(s) = value_to_scalar(v) {
                let t = s.trim();
                if !t.is_empty() {
                    return t.to_string();
                }
            }
        }
    }
    String::new()
}

fn value_to_scalar(v: &Value) -> Option<String> {
    match v {
        Value::String(s) => Some(s.clone()),
        Value::Number(n) => Some(n.to_string()),
        Value::Bool(b) => Some(b.to_string()),
        _ => None,
    }
}

fn build_cache_key(tenant_id: i64, user_id: i64, tool_code: &str, args: &Value) -> String {
    let mut hasher = Sha256::new();
    hasher.update(serde_json::to_string(args).unwrap_or_default().as_bytes());
    let digest = hex_encode(&hasher.finalize());
    format!("{}:{}:{}:{}", tenant_id, user_id, tool_code, digest)
}

pub fn hex_encode(bytes: &[u8]) -> String {
    bytes.iter().map(|b| format!("{:02x}", b)).collect()
}

pub(crate) fn has_admin_role(roles: &[String]) -> bool {
    roles.iter().any(|r| {
        let up = r.trim().to_ascii_uppercase();
        up == "SUPER_ADMIN" || up == "ADMIN" || up == "ROLE_SUPER_ADMIN" || up == "ROLE_ADMIN"
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn path_and_body_template_rendering() {
        let mut args = Map::new();
        args.insert("id".to_string(), json!(42));
        args.insert("keyword".to_string(), json!("订单"));
        args.insert("limit".to_string(), json!(10));

        let (path, consumed) = substitute_path_params("/api/orders/{id}/search", &args);
        assert_eq!(path, "/api/orders/42/search");
        assert!(consumed.contains("id"));

        let body = render_body_template(
            r#"{"q": {{keyword}}, "extra": {{rest}}, "missing": {{opt}}}"#,
            &args,
            &consumed,
        )
        .unwrap();
        assert_eq!(body["q"], json!("订单"));
        assert_eq!(body["extra"]["limit"], json!(10));
        assert!(body["missing"].is_null());
    }
}
