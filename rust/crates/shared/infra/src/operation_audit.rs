//! 全服务统一操作审计日志中间件（对齐 Java `@OperationLog` + `OperationLogAspect`）
//!
//! - 拦截所有写操作与状态变更请求（`POST`/`PUT`/`PATCH`/`DELETE`），跳过健康检查、纯读查询与已显式记录的登录/登出接口；
//! - `admin-core` 通过进程内回调零开销直写 `admin-log` 异步通道；
//! - 其他业务服务（`ai-core`/`kb-service`/`data-core`/`data-bi`/`ai-gateway`）通过有界异步通道批量上报至 `POST /api/internal/log/ingest`；
//! - 任何日志上报异常或队列满仅记录告警，绝不阻塞或影响主业务请求。

use crate::{build_http_client_with_connect, header_str, next_snowflake_id};
use axum::extract::{Request, State};
use axum::http::Method;
use axum::middleware::Next;
use axum::response::Response;
use chrono::Utc;
use gateway_kernel::{HEADER_GATEWAY_VERIFIED, HEADER_INTERNAL_TOKEN};
use std::sync::Arc;
use std::time::{Duration, Instant};
use tokio::sync::mpsc;
use tracing::{debug, warn};

const AUDIT_CHANNEL_CAPACITY: usize = 4096;
const AUDIT_BATCH_SIZE: usize = 50;
const AUDIT_FLUSH_INTERVAL_MS: u64 = 500;

/// 统一操作日志发送器（支持进程内回调或跨服务异步批量 HTTP 上报）。
#[derive(Clone)]
pub struct OperationAuditSender {
    service_name: String,
    sink: OperationAuditSink,
}

#[derive(Clone)]
enum OperationAuditSink {
    Callback(Arc<dyn Fn(serde_json::Value) + Send + Sync>),
    Channel(mpsc::Sender<serde_json::Value>),
}

impl OperationAuditSender {
    /// 进程内直连模式（供 `admin-core` 直接写入 `LogSender`）。
    pub fn from_callback<F>(service_name: impl Into<String>, callback: F) -> Self
    where
        F: Fn(serde_json::Value) + Send + Sync + 'static,
    {
        Self {
            service_name: service_name.into(),
            sink: OperationAuditSink::Callback(Arc::new(callback)),
        }
    }

    /// 跨服务异步批量 HTTP 上报模式（供 `ai-core`/`kb-service`/`data-core`/`data-bi`/`ai-gateway` 使用）。
    pub fn from_http(
        service_name: impl Into<String>,
        admin_base_url: impl Into<String>,
        internal_token: impl Into<String>,
    ) -> Self {
        let base = admin_base_url.into().trim_end_matches('/').to_string();
        let ingest_url = format!("{}/api/internal/log/ingest", base);
        let token = internal_token.into();
        let (tx, mut rx) = mpsc::channel::<serde_json::Value>(AUDIT_CHANNEL_CAPACITY);

        tokio::spawn(async move {
            let client = build_http_client_with_connect(5, 2);
            let mut buf: Vec<serde_json::Value> = Vec::with_capacity(AUDIT_BATCH_SIZE);
            let mut ticker = tokio::time::interval(Duration::from_millis(AUDIT_FLUSH_INTERVAL_MS));

            loop {
                tokio::select! {
                    maybe = rx.recv() => {
                        match maybe {
                            Some(ev) => {
                                buf.push(ev);
                                while buf.len() < AUDIT_BATCH_SIZE {
                                    match rx.try_recv() {
                                        Ok(more) => buf.push(more),
                                        Err(_) => break,
                                    }
                                }
                                if buf.len() >= AUDIT_BATCH_SIZE {
                                    flush_batch(&client, &ingest_url, &token, &mut buf).await;
                                }
                            }
                            None => {
                                if !buf.is_empty() {
                                    flush_batch(&client, &ingest_url, &token, &mut buf).await;
                                }
                                break;
                            }
                        }
                    }
                    _ = ticker.tick() => {
                        if !buf.is_empty() {
                            flush_batch(&client, &ingest_url, &token, &mut buf).await;
                        }
                    }
                }
            }
        });

        Self {
            service_name: service_name.into(),
            sink: OperationAuditSink::Channel(tx),
        }
    }

    /// 从环境变量解析 `admin-core` 基础地址并创建 HTTP 上报发送器。
    pub fn from_env(
        service_name: impl Into<String>,
        default_admin_url: &str,
        internal_token: impl Into<String>,
    ) -> Self {
        let url = std::env::var("ADMIN_CORE_URL")
            .or_else(|_| std::env::var("ADMIN_BASE_URL"))
            .ok()
            .map(|s| s.trim().to_string())
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| default_admin_url.to_string());
        Self::from_http(service_name, url, internal_token)
    }

    /// 非阻塞投递一条操作审计日志（对应 `admin-log` 的 `LogEvent::Operation(UserOperationRecord)`）。
    pub fn try_send(&self, payload: serde_json::Value) {
        match &self.sink {
            OperationAuditSink::Callback(cb) => cb(payload),
            OperationAuditSink::Channel(tx) => {
                let event = serde_json::json!({
                    "kind": "operation",
                    "payload": payload,
                });
                if let Err(err) = tx.try_send(event) {
                    debug!(service = %self.service_name, error = %err, "operation audit channel busy, dropping record");
                }
            }
        }
    }
}

async fn flush_batch(
    client: &reqwest::Client,
    ingest_url: &str,
    internal_token: &str,
    buf: &mut Vec<serde_json::Value>,
) {
    let events = std::mem::take(buf);
    let body = serde_json::json!({ "events": events });
    let mut req = client
        .post(ingest_url)
        .header(HEADER_GATEWAY_VERIFIED, "1")
        .json(&body);
    if !internal_token.trim().is_empty() {
        req = req.header(HEADER_INTERNAL_TOKEN, internal_token);
    }
    match req.send().await {
        Ok(resp) if resp.status().is_success() => {}
        Ok(resp) => {
            warn!(status = %resp.status(), url = %ingest_url, "operation audit batch ingest non-2xx");
        }
        Err(err) => {
            debug!(error = %err, url = %ingest_url, "operation audit batch ingest failed");
        }
    }
}

/// Axum 全局操作审计中间件：自动记录业务写操作至 `user_operation_log`。
pub async fn operation_audit_middleware(
    State(sender): State<OperationAuditSender>,
    req: Request,
    next: Next,
) -> Response {
    let method = req.method().clone();
    let path = req.uri().path().to_string();

    if !should_audit(&method, &path) {
        return next.run(req).await;
    }

    let query = req.uri().query().map(str::to_string);
    let headers = req.headers();
    let operator_id = header_str(headers, "x-user-id").and_then(|s| s.parse::<i64>().ok());
    let operator_name = header_str(headers, "x-user-name")
        .or_else(|| header_str(headers, "x-username"));
    let ip = header_str(headers, "x-real-ip").or_else(|| {
        header_str(headers, "x-forwarded-for")
            .and_then(|v| v.split(',').next().map(|s| s.trim().to_string()))
            .filter(|s| !s.is_empty())
    });
    let request_id = header_str(headers, "x-request-id");
    let trace_id = header_str(headers, "x-trace-id")
        .or_else(|| header_str(headers, "x-request-id"));

    let started = Instant::now();
    let resp = next.run(req).await;
    let elapsed_ms = started.elapsed().as_millis() as u64;
    let status_code = resp.status();
    let ok = status_code.is_success();
    let error_msg = if ok {
        None
    } else {
        Some(format!("HTTP {}", status_code.as_u16()))
    };

    let (module, resource_type) = classify_module(&path, &sender.service_name);
    let operation = infer_operation(&method, &path);
    let risk_level = infer_risk_level(&method, &path);
    let resource_id = extract_resource_id(&path);

    let record = serde_json::json!({
        "messageId": format!("op-{}", next_snowflake_id()),
        "module": module,
        "operation": operation,
        "description": format!("{} {}", method.as_str(), path),
        "httpMethod": method.as_str(),
        "requestUri": path,
        "requestParams": query,
        "executionTime": elapsed_ms,
        "status": ok,
        "errorMsg": error_msg,
        "operatorId": operator_id,
        "operatorName": operator_name,
        "ip": ip,
        "requestId": request_id,
        "isAudit": true,
        "riskLevel": risk_level,
        "resourceType": resource_type,
        "resourceId": resource_id,
        "beforeValue": serde_json::Value::Null,
        "afterValue": serde_json::Value::Null,
        "traceId": trace_id,
        "createTime": Utc::now().to_rfc3339(),
    });

    sender.try_send(record);
    resp
}

fn should_audit(method: &Method, path: &str) -> bool {
    // 仅审计状态变更 HTTP 方法
    if !matches!(
        *method,
        Method::POST | Method::PUT | Method::PATCH | Method::DELETE
    ) {
        return false;
    }

    // 跳过健康检查、内部鉴权、日志自上报（防递归风暴）、内部上下文查询
    if path == "/health"
        || path.starts_with("/actuator/")
        || path.starts_with("/metrics")
        || path == "/api/auth/check"
        || path == "/api/auth/health"
        || path == "/api/internal/log/ingest"
        || path == "/api/internal/org/user-context"
    {
        return false;
    }

    // 跳过 admin-system 已显式写入定制描述的操作日志接口，避免重复落库
    if matches!(
        path,
        "/api/admin/user/login"
            | "/api/admin/user/login/totp"
            | "/api/admin/user/logout"
            | "/api/admin/user/password"
            | "/api/admin/user/profile"
            | "/api/admin/user/guide/complete"
    ) {
        return false;
    }

    // 跳过纯查询型 POST（分页、列表、详情、树、校验、搜索）
    if *method == Method::POST {
        let lower = path.to_ascii_lowercase();
        if lower.ends_with("/page")
            || lower.ends_with("/list")
            || lower.ends_with("/detail")
            || lower.ends_with("/tree")
            || lower.ends_with("/current")
            || lower.ends_with("/status")
            || lower.ends_with("/check")
            || lower.ends_with("/verify-password")
            || lower.ends_with("/query")
            || lower.ends_with("/search")
            || lower.ends_with("/preview")
            || lower.ends_with("/unread-count")
        {
            return false;
        }
    }

    true
}

fn classify_module(path: &str, fallback_service: &str) -> (&'static str, &'static str) {
    if path.starts_with("/api/admin/user") {
        ("用户管理", "SYS_USER")
    } else if path.starts_with("/api/admin/role-group") {
        ("角色组管理", "SYS_ROLE_GROUP")
    } else if path.starts_with("/api/admin/role") {
        ("角色管理", "SYS_ROLE")
    } else if path.starts_with("/api/admin/menu") {
        ("菜单管理", "SYS_MENU")
    } else if path.starts_with("/api/admin/permission") {
        ("权限管理", "SYS_PERMISSION")
    } else if path.starts_with("/api/admin/dept") {
        ("部门管理", "SYS_DEPT")
    } else if path.starts_with("/api/admin/config") {
        ("系统配置", "SYS_CONFIG")
    } else if path.starts_with("/api/admin/dict") {
        ("字典管理", "SYS_DICT")
    } else if path.starts_with("/api/admin/message") {
        ("站内消息", "SYS_MESSAGE")
    } else if path.starts_with("/api/admin/totp") {
        ("双因素认证", "SYS_TOTP")
    } else if path.starts_with("/api/admin/micro-app") {
        ("微应用管理", "SYS_MICRO_APP")
    } else if path.starts_with("/api/admin/import") || path.starts_with("/api/admin/export") {
        ("导入导出", "SYS_IMPORT_EXPORT")
    } else if path.starts_with("/api/log") {
        ("日志审计", "AUDIT_LOG")
    } else if path.starts_with("/api/auth") {
        ("认证中心", "AUTH")
    } else if path.starts_with("/api/ai/agent") {
        ("AI智能体", "AI_AGENT")
    } else if path.starts_with("/api/ai") {
        ("AI模型网关", "AI_MODEL")
    } else if path.starts_with("/api/kb") {
        ("知识库管理", "KB")
    } else if path.starts_with("/api/dw") || path.starts_with("/api/data-warehouse") {
        ("数仓语义层", "DATA_WAREHOUSE")
    } else if path.starts_with("/api/bi") {
        ("数据BI", "DATA_BI")
    } else if path.starts_with("/api/ontology") {
        ("本体中心", "ONTOLOGY")
    } else if fallback_service == "ai-gateway" {
        ("API网关", "GATEWAY")
    } else {
        ("业务操作", "API")
    }
}

fn infer_operation(method: &Method, path: &str) -> String {
    let seg = path
        .trim_end_matches('/')
        .rsplit('/')
        .find(|s| !s.is_empty() && !s.chars().all(|c| c.is_ascii_digit()))
        .unwrap_or("request");
    format!("{}:{}", method.as_str().to_ascii_lowercase(), seg)
}

fn infer_risk_level(method: &Method, path: &str) -> &'static str {
    let lower = path.to_ascii_lowercase();
    if *method == Method::DELETE
        || lower.contains("delete")
        || lower.contains("remove")
        || lower.contains("reset")
        || lower.contains("disable")
        || lower.contains("revoke")
        || lower.contains("approve")
        || lower.contains("publish")
        || lower.contains("replay")
        || lower.contains("execute")
        || lower.contains("kill")
        || lower.contains("cancel")
    {
        "HIGH"
    } else if matches!(*method, Method::PUT | Method::PATCH)
        || lower.contains("update")
        || lower.contains("edit")
        || lower.contains("assign")
        || lower.contains("bind")
        || lower.contains("grant")
    {
        "MEDIUM"
    } else {
        "LOW"
    }
}

fn extract_resource_id(path: &str) -> Option<String> {
    path.trim_end_matches('/')
        .rsplit('/')
        .find(|s| !s.is_empty() && s.chars().all(|c| c.is_ascii_digit()))
        .map(str::to_string)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn should_audit_filters_reads_and_internal_endpoints() {
        assert!(!should_audit(&Method::GET, "/api/admin/user/1"));
        assert!(!should_audit(&Method::POST, "/api/internal/log/ingest"));
        assert!(!should_audit(&Method::POST, "/api/auth/check"));
        assert!(!should_audit(&Method::POST, "/api/admin/user/login"));
        assert!(!should_audit(&Method::POST, "/api/admin/user/page"));
        assert!(should_audit(&Method::POST, "/api/admin/user/save"));
        assert!(should_audit(&Method::PUT, "/api/ontology/models/123"));
        assert!(should_audit(&Method::DELETE, "/api/kb/documents/456"));
    }

    #[test]
    fn classify_and_risk_levels_match_domain() {
        assert_eq!(
            classify_module("/api/ontology/models/42", "data-core"),
            ("本体中心", "ONTOLOGY")
        );
        assert_eq!(extract_resource_id("/api/ontology/models/42").as_deref(), Some("42"));
        assert_eq!(infer_risk_level(&Method::DELETE, "/api/kb/docs/1"), "HIGH");
        assert_eq!(infer_risk_level(&Method::PUT, "/api/bi/panel/1"), "MEDIUM");
    }
}
