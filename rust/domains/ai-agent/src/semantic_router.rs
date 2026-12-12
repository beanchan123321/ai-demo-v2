//! 语义层确定性路由模块（对齐 Java `AgentOrchestratorService` 的语义层直连与降级链路）。
//!
//! 当用户提问被 `DatasetQuestionParser` 识别为指标/统计/时间范围问数意图时，
//! 优先调用 `data-warehouse` 的 `/internal/warehouse/semantic/ask` 尝试确定性语义层 MQL 执行；
//! 命中后直接返回结构化结果与 SQL 摘要，未命中时返回解析后的 `QuestionShape` 供 ReAct 循环使用。

use crate::config::AiAgentDomainConfig;
use crate::dataset_parser::{self, QuestionShape};
use admin_infra::{build_http_client, InternalAuthConfig, TenantCtx};
use chrono::Utc;
use gateway_kernel::{HEADER_GATEWAY_VERIFIED, HEADER_INTERNAL_TOKEN, HEADER_USER_ID};
use serde_json::{json, Value};
use tracing::warn;

#[derive(Debug, Clone)]
pub struct SemanticRouteResult {
    pub matched: bool,
    pub query_source: String,
    pub summary_markdown: String,
    pub raw_payload: Value,
    pub shape: QuestionShape,
}

#[derive(Clone)]
pub struct SemanticRouter {
    cfg: AiAgentDomainConfig,
    internal_auth: InternalAuthConfig,
    http: reqwest::Client,
}

impl SemanticRouter {
    pub fn new(cfg: AiAgentDomainConfig, internal_auth: InternalAuthConfig) -> Self {
        let http = build_http_client(cfg.tool_timeout_seconds.max(10));
        Self {
            cfg,
            internal_auth,
            http,
        }
    }

    /// 分析问题形态并在具备问数意图时尝试调用数仓语义层 `/internal/warehouse/semantic/ask`。
    pub async fn try_route(
        &self,
        ctx: &TenantCtx,
        trace_id: &str,
        question: &str,
    ) -> SemanticRouteResult {
        let today = Utc::now().date_naive();
        let shape = dataset_parser::analyze(question, today);
        if !shape.is_analytical() || self.cfg.dw_service_url.trim().is_empty() {
            return SemanticRouteResult {
                matched: false,
                query_source: "NONE".to_string(),
                summary_markdown: String::new(),
                raw_payload: Value::Null,
                shape,
            };
        }

        let url = format!(
            "{}/internal/warehouse/semantic/ask",
            self.cfg.dw_service_url.trim_end_matches('/')
        );
        let resp = self
            .http
            .post(&url)
            .header(HEADER_GATEWAY_VERIFIED, "1")
            .header(HEADER_INTERNAL_TOKEN, &self.internal_auth.internal_token)
            .header(HEADER_USER_ID, ctx.user_id.to_string())
            .header("x-trace-id", trace_id)
            .json(&json!({ "question": question }))
            .send()
            .await;

        let body: Value = match resp {
            Ok(r) if r.status().is_success() => r.json().await.unwrap_or_else(|_| json!({})),
            Ok(r) => {
                warn!(status = %r.status(), "语义层路由调用 data-warehouse 返回非 200，回退 ReAct");
                return SemanticRouteResult {
                    matched: false,
                    query_source: "ERROR".to_string(),
                    summary_markdown: String::new(),
                    raw_payload: Value::Null,
                    shape,
                };
            }
            Err(e) => {
                warn!(error = %e, "语义层路由调用 data-warehouse 失败，回退 ReAct");
                return SemanticRouteResult {
                    matched: false,
                    query_source: "ERROR".to_string(),
                    summary_markdown: String::new(),
                    raw_payload: Value::Null,
                    shape,
                };
            }
        };

        let data = body.get("data").cloned().unwrap_or(body);
        let source = data
            .get("querySource")
            .and_then(Value::as_str)
            .unwrap_or("DATASET")
            .to_string();
        let is_semantic = source.starts_with("SEMANTIC");
        let total = data.get("total").and_then(Value::as_i64).unwrap_or(0);
        let has_sql = data
            .get("sql")
            .and_then(Value::as_str)
            .is_some_and(|s| !s.trim().is_empty());

        if !is_semantic || (!has_sql && total == 0) {
            return SemanticRouteResult {
                matched: false,
                query_source: source,
                summary_markdown: String::new(),
                raw_payload: data,
                shape,
            };
        }

        let summary_text = data
            .get("summaryText")
            .and_then(Value::as_str)
            .unwrap_or("语义层查询完成");
        let rows_preview = data
            .get("data")
            .and_then(Value::as_array)
            .map(|arr| {
                let take = arr.len().min(10);
                serde_json::to_string_pretty(&arr[..take]).unwrap_or_default()
            })
            .unwrap_or_default();
        let sql_block = data
            .get("sql")
            .and_then(Value::as_str)
            .map(|s| format!("\n\n```sql\n{}\n```", s))
            .unwrap_or_default();

        let md = format!(
            "{}（共返回 {} 行）{}\n\n```json\n{}\n```",
            summary_text, total, sql_block, rows_preview
        );

        SemanticRouteResult {
            matched: true,
            query_source: source,
            summary_markdown: md,
            raw_payload: data,
            shape,
        }
    }
}
