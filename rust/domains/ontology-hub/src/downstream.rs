//! 下游微服务受控调用客户端（等价于 Java `OntologyDownstreamClient`）。
//! 自动注入 `X-Gateway-Verified: 1`、`X-Internal-Token` 以及 HMAC-SHA256 签名的
//! `X-User-Id`、`X-User-Ts`、`X-User-Sig`、`X-Tenant-Id`、`X-Tenant-Sig` 请求头。

use crate::auth::TenantCtx;
use crate::config::OntologyDomainConfig;
use admin_infra::InternalAuthConfig;
use async_trait::async_trait;
use axum::http::HeaderMap;
use gateway_kernel::{GatewayError, GatewayMarker, IdentitySigner};
use once_cell::sync::Lazy;
use regex::Regex;
use reqwest::{Client, Method};
use serde_json::{json, Map, Value};
use std::collections::HashMap;
use std::sync::{Arc, OnceLock};
use std::time::Duration;
use tracing::warn;
use uuid::Uuid;

static PATH_VAR_PATTERN: Lazy<Regex> = Lazy::new(|| Regex::new(r"\{([a-zA-Z0-9_.-]+)\}").unwrap());

#[derive(Debug, Clone)]
pub struct TableColumnMeta {
    pub name: String,
    pub data_type: String,
    pub comment: Option<String>,
    pub nullable: bool,
}

/// 进程内零跳调用 `ai-agent` 的桥接 Trait（由 `ai-core` 在启动时注册，彻底消除本机回环 HTTP）。
#[async_trait]
pub trait AgentInProcessBridge: Send + Sync {
    async fn dispatch_action(
        &self,
        ctx: &TenantCtx,
        action_code: &str,
        target_type: &str,
        target_code: &str,
        mapped_params: &Map<String, Value>,
    ) -> Result<Value, GatewayError>;

    async fn check_target_enabled(
        &self,
        tenant_id: i64,
        target_type: &str,
        target_code: &str,
    ) -> Result<bool, String>;
}

#[derive(Clone)]
pub struct OntologyDownstreamClient {
    http: Client,
    cfg: OntologyDomainConfig,
    auth_cfg: InternalAuthConfig,
    agent_bridge: Arc<OnceLock<Arc<dyn AgentInProcessBridge>>>,
}

impl OntologyDownstreamClient {
    pub fn new(cfg: OntologyDomainConfig, auth_cfg: InternalAuthConfig) -> Result<Self, GatewayError> {
        let http = Client::builder()
            .timeout(Duration::from_secs(cfg.downstream_timeout_seconds.max(3)))
            .build()
            .map_err(|e| GatewayError::Internal(format!("reqwest init failed: {}", e)))?;
        Ok(Self {
            http,
            cfg,
            auth_cfg,
            agent_bridge: Arc::new(OnceLock::new()),
        })
    }

    /// 注册同进程 `ai-agent` 零跳桥接实现（无锁 `OnceLock`，注册后全局生效）。
    pub fn register_agent_bridge(&self, bridge: Arc<dyn AgentInProcessBridge>) {
        let _ = self.agent_bridge.set(bridge);
    }

    pub fn config(&self) -> &OntologyDomainConfig {
        &self.cfg
    }

    fn signed_headers(&self, ctx: &TenantCtx) -> Result<HeaderMap, GatewayError> {
        let mut headers = HeaderMap::new();
        let req_id = Uuid::new_v4().simple().to_string();
        GatewayMarker::apply(&mut headers, &self.auth_cfg.internal_token, &req_id, "127.0.0.1");
        let signer = IdentitySigner::new(self.auth_cfg.internal_token.clone());
        signer.inject_signed_identity(
            &mut headers,
            &ctx.user_id.to_string(),
            &ctx.username,
            &ctx.tenant_id.to_string(),
            &ctx.header_roles,
        )?;
        Ok(headers)
    }

    /// 调用 `admin-api` 获取当前用户可访问的组织/部门 ID 列表，用于行级数据域下推。
    pub async fn resolve_user_org_scope(&self, ctx: &TenantCtx) -> Vec<String> {
        let Some(base) = self.cfg.resolve_service_base_url("admin-api") else {
            return Vec::new();
        };
        let url = format!("{}/api/admin/user/data-scope", base);
        let Ok(headers) = self.signed_headers(ctx) else {
            return Vec::new();
        };
        match self.http.get(&url).headers(headers).send().await {
            Ok(resp) if resp.status().is_success() => {
                if let Ok(body) = resp.json::<Value>().await {
                    let data = body.get("data").unwrap_or(&body);
                    if let Some(arr) = data.get("orgIds").and_then(Value::as_array) {
                        return arr
                            .iter()
                            .filter_map(|v| match v {
                                Value::String(s) => Some(s.clone()),
                                Value::Number(n) => Some(n.to_string()),
                                _ => None,
                            })
                            .collect();
                    }
                    if let Some(arr) = data.as_array() {
                        return arr
                            .iter()
                            .filter_map(|v| match v {
                                Value::String(s) => Some(s.clone()),
                                Value::Number(n) => Some(n.to_string()),
                                _ => None,
                            })
                            .collect();
                    }
                }
                Vec::new()
            }
            Ok(resp) => {
                warn!(status = %resp.status(), "查询用户行级数据域失败");
                Vec::new()
            }
            Err(e) => {
                warn!(error = %e, "查询用户行级数据域请求异常");
                Vec::new()
            }
        }
    }

    /// 受控对象预览：调用 `data-warehouse` 执行带行级条件与上限约束的查询。
    #[allow(clippy::too_many_arguments)]
    pub async fn preview_controlled_objects(
        &self,
        ctx: &TenantCtx,
        source_service: &str,
        dataset_or_table: &str,
        filters: &HashMap<String, Value>,
        row_scope_field: Option<&str>,
        org_scope: &[String],
        limit: i32,
    ) -> Result<Vec<Map<String, Value>>, GatewayError> {
        let base = self
            .cfg
            .resolve_service_base_url(source_service)
            .or_else(|| self.cfg.resolve_service_base_url("data-warehouse"))
            .ok_or_else(|| {
                GatewayError::BadGateway(format!("无法解析下游数据服务地址: {}", source_service))
            })?;
        let url = format!("{}/internal/ontology/preview-objects", base);
        let headers = self.signed_headers(ctx)?;

        let payload = json!({
            "datasetOrTable": dataset_or_table,
            "filters": filters,
            "rowScopeField": row_scope_field,
            "allowedScopeValues": org_scope,
            "limit": limit.clamp(1, self.cfg.preview_max_rows.max(1)),
        });

        let resp = self
            .http
            .post(&url)
            .headers(headers)
            .json(&payload)
            .send()
            .await
            .map_err(|e| GatewayError::BadGateway(format!("调用数据预览服务失败: {}", e)))?;

        if !resp.status().is_success() {
            return Err(GatewayError::BadGateway(format!(
                "数据预览服务返回异常状态: {}",
                resp.status()
            )));
        }
        let body: Value = resp
            .json()
            .await
            .map_err(|e| GatewayError::BadGateway(format!("解析数据预览响应失败: {}", e)))?;
        let data = body.get("data").unwrap_or(&body);
        let rows_val = data
            .get("rows")
            .or_else(|| data.get("records"))
            .unwrap_or(data);
        let mut out = Vec::new();
        if let Some(arr) = rows_val.as_array() {
            for item in arr {
                if let Some(obj) = item.as_object() {
                    out.push(obj.clone());
                }
            }
        }
        Ok(out)
    }

    /// 直连 REST 动作派发（自动替换路径 `{placeholder}` 占位符）。
    pub async fn dispatch_direct_rest_action(
        &self,
        ctx: &TenantCtx,
        target_service: &str,
        http_method: &str,
        endpoint_path: &str,
        mapped_params: &Map<String, Value>,
    ) -> Result<Value, GatewayError> {
        let base = self
            .cfg
            .resolve_service_base_url(target_service)
            .ok_or_else(|| {
                GatewayError::BadGateway(format!("无法解析目标服务地址: {}", target_service))
            })?;
        let mut remaining = mapped_params.clone();
        let resolved_path = PATH_VAR_PATTERN.replace_all(endpoint_path, |caps: &regex::Captures| {
            let key = &caps[1];
            if let Some(v) = remaining.remove(key) {
                match v {
                    Value::String(s) => s,
                    other => other.to_string(),
                }
            } else {
                caps[0].to_string()
            }
        });

        let url = format!("{}{}", base, resolved_path);
        let method = Method::from_bytes(http_method.trim().to_ascii_uppercase().as_bytes())
            .unwrap_or(Method::POST);
        let headers = self.signed_headers(ctx)?;

        let mut req = self.http.request(method.clone(), &url).headers(headers);
        if method == Method::GET || method == Method::DELETE {
            let pairs: Vec<(String, String)> = remaining
                .iter()
                .map(|(k, v)| {
                    let s = match v {
                        Value::String(sv) => sv.clone(),
                        other => other.to_string(),
                    };
                    (k.clone(), s)
                })
                .collect();
            if !pairs.is_empty() {
                req = req.query(&pairs);
            }
        } else {
            req = req.json(&Value::Object(remaining));
        }

        let resp = req
            .send()
            .await
            .map_err(|e| GatewayError::BadGateway(format!("直连动作执行失败: {}", e)))?;
        let status = resp.status();
        let text = resp
            .text()
            .await
            .unwrap_or_else(|_| "{}".to_string());
        if !status.is_success() {
            return Err(GatewayError::BadGateway(format!(
                "下游动作执行返回 HTTP {}: {}",
                status.as_u16(),
                text.chars().take(240).collect::<String>()
            )));
        }
        Ok(serde_json::from_str::<Value>(&text).unwrap_or_else(|_| json!({ "raw": text })))
    }

    /// 委托 `ai-agent-service` 执行动作（`/api/agent/runs/dispatch-action`）。
    pub async fn dispatch_agent_action(
        &self,
        ctx: &TenantCtx,
        action_code: &str,
        target_type: &str,
        target_code: &str,
        mapped_params: &Map<String, Value>,
    ) -> Result<Value, GatewayError> {
        if let Some(bridge) = self.agent_bridge.get() {
            return bridge
                .dispatch_action(ctx, action_code, target_type, target_code, mapped_params)
                .await;
        }
        let base = self
            .cfg
            .resolve_service_base_url("ai-agent-service")
            .ok_or_else(|| GatewayError::BadGateway("未配置 ai-agent-service 地址".to_string()))?;
        let url = format!("{}/api/agent/runs/dispatch-action", base);
        let headers = self.signed_headers(ctx)?;
        let payload = json!({
            "actionCode": action_code,
            "targetType": target_type,
            "targetCode": target_code,
            "params": Value::Object(mapped_params.clone()),
        });

        let resp = self
            .http
            .post(&url)
            .headers(headers)
            .json(&payload)
            .send()
            .await
            .map_err(|e| GatewayError::BadGateway(format!("调用智能体动作派发失败: {}", e)))?;
        let status = resp.status();
        let text = resp.text().await.unwrap_or_else(|_| "{}".to_string());
        if !status.is_success() {
            return Err(GatewayError::BadGateway(format!(
                "智能体动作派发失败 HTTP {}: {}",
                status.as_u16(),
                text.chars().take(240).collect::<String>()
            )));
        }
        Ok(serde_json::from_str::<Value>(&text).unwrap_or_else(|_| json!({ "raw": text })))
    }

    /// 获取数据资产的血缘/质量/画像情报（用于语义上下文增强，失败时静默降级）。
    pub async fn fetch_dataset_intelligence(
        &self,
        ctx: &TenantCtx,
        source_service: &str,
        dataset_or_table: &str,
    ) -> Option<Value> {
        let base = self
            .cfg
            .resolve_service_base_url(source_service)
            .or_else(|| self.cfg.resolve_service_base_url("data-warehouse"))?;
        let url = format!("{}/internal/ontology/dataset-intelligence", base);
        let headers = self.signed_headers(ctx).ok()?;
        let resp = self
            .http
            .post(&url)
            .headers(headers)
            .json(&json!({ "datasetOrTable": dataset_or_table }))
            .send()
            .await
            .ok()?;
        if !resp.status().is_success() {
            return None;
        }
        let body: Value = resp.json().await.ok()?;
        Some(body.get("data").cloned().unwrap_or(body))
    }

    /// 拉取数据表列结构（用于反向建模草稿与数据绑定漂移巡检）。
    pub async fn fetch_table_columns(
        &self,
        ctx: &TenantCtx,
        source_service: &str,
        dataset_or_table: &str,
    ) -> Result<Vec<TableColumnMeta>, GatewayError> {
        let base = self
            .cfg
            .resolve_service_base_url(source_service)
            .or_else(|| self.cfg.resolve_service_base_url("data-warehouse"))
            .ok_or_else(|| {
                GatewayError::BadGateway(format!("无法解析下游数据服务地址: {}", source_service))
            })?;
        let url = format!("{}/internal/ontology/table-columns", base);
        let headers = self.signed_headers(ctx)?;
        let resp = self
            .http
            .post(&url)
            .headers(headers)
            .json(&json!({ "datasetOrTable": dataset_or_table }))
            .send()
            .await
            .map_err(|e| GatewayError::BadGateway(format!("获取表结构失败: {}", e)))?;
        if !resp.status().is_success() {
            return Err(GatewayError::BadGateway(format!(
                "获取表结构返回 HTTP {}",
                resp.status().as_u16()
            )));
        }
        let body: Value = resp
            .json()
            .await
            .map_err(|e| GatewayError::BadGateway(format!("解析表结构响应失败: {}", e)))?;
        let data = body.get("data").unwrap_or(&body);
        let arr = data
            .get("columns")
            .and_then(Value::as_array)
            .or_else(|| data.as_array())
            .cloned()
            .unwrap_or_default();

        let mut cols = Vec::with_capacity(arr.len());
        for item in arr {
            let name = item
                .get("name")
                .or_else(|| item.get("columnName"))
                .and_then(Value::as_str)
                .unwrap_or("")
                .trim()
                .to_string();
            if name.is_empty() {
                continue;
            }
            let data_type = item
                .get("dataType")
                .or_else(|| item.get("type"))
                .and_then(Value::as_str)
                .unwrap_or("STRING")
                .to_string();
            let comment = item
                .get("comment")
                .or_else(|| item.get("description"))
                .and_then(Value::as_str)
                .map(|s| s.to_string());
            let nullable = item
                .get("nullable")
                .and_then(Value::as_bool)
                .unwrap_or(true);
            cols.push(TableColumnMeta {
                name,
                data_type,
                comment,
                nullable,
            });
        }
        Ok(cols)
    }

    /// 巡检知识绑定目标是否在 `kb-service` 中存在。
    pub async fn check_knowledge_asset_exists(
        &self,
        ctx: &TenantCtx,
        target_type: &str,
        target_id: &str,
    ) -> Result<bool, String> {
        let Some(base) = self.cfg.resolve_service_base_url("kb-service") else {
            return Err("未配置 kb-service 地址".to_string());
        };
        let url = format!("{}/internal/kb/asset-exists", base);
        let headers = self.signed_headers(ctx).map_err(|e| e.to_string())?;
        let resp = self
            .http
            .post(&url)
            .headers(headers)
            .json(&json!({ "targetType": target_type, "targetId": target_id }))
            .send()
            .await
            .map_err(|e| format!("kb-service 请求失败: {}", e))?;
        if !resp.status().is_success() {
            return Err(format!("kb-service 返回 HTTP {}", resp.status().as_u16()));
        }
        let body: Value = resp
            .json()
            .await
            .map_err(|e| format!("解析 kb-service 响应失败: {}", e))?;
        let data = body.get("data").unwrap_or(&body);
        Ok(data
            .as_bool()
            .or_else(|| data.get("exists").and_then(Value::as_bool))
            .unwrap_or(false))
    }

    /// 巡检智能体动作目标（TOOL/SKILL）是否在 `ai-agent-service` 中启用。
    pub async fn check_agent_target_enabled(
        &self,
        ctx: &TenantCtx,
        target_type: &str,
        target_code: &str,
    ) -> Result<bool, String> {
        if let Some(bridge) = self.agent_bridge.get() {
            return bridge
                .check_target_enabled(ctx.tenant_id, target_type, target_code)
                .await;
        }
        let Some(base) = self.cfg.resolve_service_base_url("ai-agent-service") else {
            return Err("未配置 ai-agent-service 地址".to_string());
        };
        let url = format!("{}/internal/agent/target-enabled", base);
        let headers = self.signed_headers(ctx).map_err(|e| e.to_string())?;
        let resp = self
            .http
            .post(&url)
            .headers(headers)
            .json(&json!({
                "tenantId": ctx.tenant_id,
                "targetType": target_type,
                "targetCode": target_code
            }))
            .send()
            .await
            .map_err(|e| format!("ai-agent-service 请求失败: {}", e))?;
        if !resp.status().is_success() {
            return Err(format!(
                "ai-agent-service 返回 HTTP {}",
                resp.status().as_u16()
            ));
        }
        let body: Value = resp
            .json()
            .await
            .map_err(|e| format!("解析 ai-agent-service 响应失败: {}", e))?;
        let data = body.get("data").unwrap_or(&body);
        Ok(data
            .as_bool()
            .or_else(|| data.get("enabled").and_then(Value::as_bool))
            .unwrap_or(false))
    }
}
