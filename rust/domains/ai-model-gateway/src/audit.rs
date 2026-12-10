//! AI 调用审计与成本统计管道（异步落库 `ai_usage_log` + `ai_call_audit`，严禁落盘明文 Prompt/正文）。

use crate::models::AiCallAudit;
use admin_infra::next_snowflake_id;
use chrono::{Duration, Local};
use gateway_kernel::GatewayError;
use serde_json::{json, Value};
use sqlx::{MySqlPool, Row};
use tokio::sync::mpsc;
use tokio::task::JoinHandle;
use tracing::warn;

const DEFAULT_DAYS: i32 = 7;
const MAX_DAYS: i32 = 90;
const MAX_PAGE_SIZE: i64 = 100;
const ERROR_MSG_MAX_LEN: usize = 500;

#[derive(Debug, Clone)]
pub struct UsageAuditEvent {
    pub tenant_id: i64,
    pub user_id: Option<i64>,
    pub trace_id: Option<String>,
    pub caller_service: String,
    pub biz_scene: String,
    pub logic_code: String,
    pub actual_model_name: Option<String>,
    pub input_tokens: i32,
    pub output_tokens: i32,
    pub latency_ms: i64,
    pub status: String,
    pub error_msg: Option<String>,
}

pub struct AuditPipeline {
    pub sender: mpsc::Sender<UsageAuditEvent>,
    handle: JoinHandle<()>,
}

impl AuditPipeline {
    pub fn start(capacity: usize, db: MySqlPool) -> Self {
        let (tx, mut rx) = mpsc::channel::<UsageAuditEvent>(capacity.max(256));
        let handle = tokio::spawn(async move {
            while let Some(ev) = rx.recv().await {
                if let Err(e) = persist_event(&db, &ev).await {
                    warn!(error = %e, "异步写入 ai_usage_log / ai_call_audit 失败（已降级忽略）");
                }
            }
        });
        Self { sender: tx, handle }
    }

    pub async fn shutdown(self) {
        drop(self.sender);
        let _ = self.handle.await;
    }
}

async fn persist_event(db: &MySqlPool, ev: &UsageAuditEvent) -> Result<(), sqlx::Error> {
    let usage_id = next_snowflake_id();
    let err_msg = ev.error_msg.as_deref().map(|s| truncate_chars(s, ERROR_MSG_MAX_LEN));
    sqlx::query(
        "INSERT INTO ai_usage_log ( \
            id, tenant_id, trace_id, caller_service, biz_scene, logic_code, \
            actual_model_name, input_tokens, output_tokens, latency_ms, status, error_msg \
         ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
    )
    .bind(usage_id)
    .bind(ev.tenant_id)
    .bind(ev.trace_id.as_deref().map(|s| truncate_chars(s, 64)))
    .bind(&ev.caller_service)
    .bind(&ev.biz_scene)
    .bind(&ev.logic_code)
    .bind(&ev.actual_model_name)
    .bind(ev.input_tokens.max(0))
    .bind(ev.output_tokens.max(0))
    .bind(ev.latency_ms.max(0))
    .bind(&ev.status)
    .bind(err_msg)
    .execute(db)
    .await?;

    let call_type = infer_call_type(&ev.biz_scene, &ev.logic_code);
    let norm_status = normalize_status(&ev.status);
    let guardrail_action = if norm_status == "BLOCKED" { "BLOCK" } else { "NONE" };
    let error_code = if norm_status == "SUCCESS" {
        None
    } else {
        Some(truncate_chars(&ev.status, 64))
    };
    let safe_prompt = ev.input_tokens.max(0);
    let safe_completion = ev.output_tokens.max(0);
    let total_tokens = safe_prompt + safe_completion;
    let model_alias = if ev.logic_code.trim().is_empty() {
        "unknown".to_string()
    } else {
        truncate_chars(&ev.logic_code, 64)
    };
    let cost = estimate_cost(&model_alias, call_type, safe_prompt, safe_completion);

    let audit_id = next_snowflake_id();
    sqlx::query(
        "INSERT INTO ai_call_audit ( \
            id, trace_id, tenant_id, user_id, model_alias, call_type, \
            prompt_tokens, completion_tokens, total_tokens, estimated_cost, \
            latency_ms, status, guardrail_action, error_code \
         ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
    )
    .bind(audit_id)
    .bind(ev.trace_id.as_deref().map(|s| truncate_chars(s, 64)))
    .bind(ev.tenant_id)
    .bind(ev.user_id)
    .bind(&model_alias)
    .bind(call_type)
    .bind(safe_prompt)
    .bind(safe_completion)
    .bind(total_tokens)
    .bind(cost)
    .bind(ev.latency_ms.max(0))
    .bind(norm_status)
    .bind(guardrail_action)
    .bind(error_code)
    .execute(db)
    .await?;

    Ok(())
}

/// 按模型单价估算费用（人民币元 / 千 Token），保留 6 位小数。
pub fn estimate_cost(model_alias: &str, call_type: &str, prompt_tokens: i32, completion_tokens: i32) -> f64 {
    let alias = model_alias.to_lowercase();
    let p = prompt_tokens.max(0) as f64;
    let c = completion_tokens.max(0) as f64;
    let raw = if call_type == "EMBEDDING" || alias.contains("embed") {
        (p / 1000.0) * 0.0007
    } else if call_type == "RERANK" || alias.contains("rerank") {
        (p / 1000.0) * 0.0010
    } else if alias.contains("strong") || alias.contains("max") || alias.contains("gpt-4") {
        (p / 1000.0) * 0.0200 + (c / 1000.0) * 0.0600
    } else {
        (p / 1000.0) * 0.0020 + (c / 1000.0) * 0.0060
    };
    round6(raw)
}

pub fn compute_p95(sorted_latencies: &[i64]) -> i64 {
    if sorted_latencies.is_empty() {
        return 0;
    }
    let idx = ((sorted_latencies.len() as f64) * 0.95).ceil() as isize - 1;
    let bounded = idx.clamp(0, (sorted_latencies.len() - 1) as isize) as usize;
    sorted_latencies[bounded]
}

fn round6(v: f64) -> f64 {
    (v * 1_000_000.0).round() / 1_000_000.0
}

fn round2(v: f64) -> f64 {
    (v * 100.0).round() / 100.0
}

fn clamp_days(days: Option<i32>) -> i32 {
    match days {
        Some(d) if d >= 1 => d.min(MAX_DAYS),
        _ => DEFAULT_DAYS,
    }
}

fn infer_call_type(biz_scene: &str, logic_code: &str) -> &'static str {
    let combined = format!("{} {}", biz_scene, logic_code).to_lowercase();
    if combined.contains("embed") {
        "EMBEDDING"
    } else if combined.contains("rerank") {
        "RERANK"
    } else {
        "CHAT"
    }
}

fn normalize_status(status: &str) -> &'static str {
    match status.trim().to_uppercase().as_str() {
        "FAILED" | "ERROR" => "ERROR",
        "BLOCKED" => "BLOCKED",
        _ => "SUCCESS",
    }
}

fn truncate_chars(text: &str, max_len: usize) -> String {
    text.chars().take(max_len).collect()
}

pub struct AiCallAuditService {
    db: MySqlPool,
    sender: mpsc::Sender<UsageAuditEvent>,
}

impl AiCallAuditService {
    pub fn new(db: MySqlPool, sender: mpsc::Sender<UsageAuditEvent>) -> Self {
        Self { db, sender }
    }

    pub fn record_async(&self, ev: UsageAuditEvent) {
        if let Err(e) = self.sender.try_send(ev) {
            warn!(error = %e, "AI 审计通道已满或已关闭，丢弃本条审计事件");
        }
    }

    /// 查询租户指定天数内的审计概览与趋势。
    pub async fn overview(&self, tenant_id: i64, days: Option<i32>) -> Result<Value, GatewayError> {
        let safe_days = clamp_days(days);
        let since = Local::now().naive_local() - Duration::days(i64::from(safe_days));

        let summary_row = sqlx::query(
            "SELECT \
                COUNT(*) AS totalCalls, \
                CAST(COALESCE(SUM(total_tokens), 0) AS SIGNED) AS totalTokens, \
                CAST(COALESCE(SUM(prompt_tokens), 0) AS SIGNED) AS totalPromptTokens, \
                CAST(COALESCE(SUM(completion_tokens), 0) AS SIGNED) AS totalCompletionTokens, \
                CAST(COALESCE(SUM(estimated_cost), 0) AS DOUBLE) AS totalCost, \
                CAST(COALESCE(SUM(CASE WHEN status IN ('ERROR', 'FAILED') THEN 1 ELSE 0 END), 0) AS SIGNED) AS failedCalls, \
                CAST(COALESCE(SUM(CASE WHEN status = 'BLOCKED' OR guardrail_action != 'NONE' THEN 1 ELSE 0 END), 0) AS SIGNED) AS guardrailHits \
             FROM ai_call_audit WHERE tenant_id = ? AND created_at >= ?",
        )
        .bind(tenant_id)
        .bind(since)
        .fetch_one(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询审计概览失败: {}", e)))?;

        let total_calls: i64 = summary_row.try_get("totalCalls").unwrap_or(0);
        let total_tokens: i64 = summary_row.try_get("totalTokens").unwrap_or(0);
        let total_prompt_tokens: i64 = summary_row.try_get("totalPromptTokens").unwrap_or(0);
        let total_completion_tokens: i64 = summary_row.try_get("totalCompletionTokens").unwrap_or(0);
        let total_cost: f64 = round6(summary_row.try_get::<f64, _>("totalCost").unwrap_or(0.0));
        let failed_calls: i64 = summary_row.try_get("failedCalls").unwrap_or(0);
        let guardrail_hits: i64 = summary_row.try_get("guardrailHits").unwrap_or(0);

        let latencies: Vec<i64> = sqlx::query_scalar(
            "SELECT latency_ms FROM ai_call_audit \
             WHERE tenant_id = ? AND created_at >= ? ORDER BY latency_ms ASC LIMIT 5000",
        )
        .bind(tenant_id)
        .bind(since)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询审计延迟失败: {}", e)))?;

        let p95_latency_ms = compute_p95(&latencies);
        let failure_rate = if total_calls > 0 {
            round2((failed_calls as f64) * 100.0 / (total_calls as f64))
        } else {
            0.0
        };

        let daily_rows = sqlx::query(
            "SELECT \
                DATE_FORMAT(created_at, '%Y-%m-%d') AS day, \
                COUNT(*) AS calls, \
                CAST(COALESCE(SUM(total_tokens), 0) AS SIGNED) AS tokens, \
                CAST(COALESCE(SUM(estimated_cost), 0) AS DOUBLE) AS cost \
             FROM ai_call_audit \
             WHERE tenant_id = ? AND created_at >= ? \
             GROUP BY DATE_FORMAT(created_at, '%Y-%m-%d') \
             ORDER BY day ASC",
        )
        .bind(tenant_id)
        .bind(since)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询日趋势失败: {}", e)))?;

        let daily_trend: Vec<Value> = daily_rows
            .into_iter()
            .map(|r| {
                json!({
                    "day": r.try_get::<String, _>("day").unwrap_or_default(),
                    "calls": r.try_get::<i64, _>("calls").unwrap_or(0),
                    "tokens": r.try_get::<i64, _>("tokens").unwrap_or(0),
                    "cost": round6(r.try_get::<f64, _>("cost").unwrap_or(0.0)),
                })
            })
            .collect();

        let breakdown_rows = sqlx::query(
            "SELECT \
                model_alias AS modelAlias, \
                call_type AS callType, \
                COUNT(*) AS calls, \
                CAST(COALESCE(SUM(total_tokens), 0) AS SIGNED) AS tokens, \
                CAST(COALESCE(SUM(estimated_cost), 0) AS DOUBLE) AS cost \
             FROM ai_call_audit \
             WHERE tenant_id = ? AND created_at >= ? \
             GROUP BY model_alias, call_type \
             ORDER BY tokens DESC LIMIT 20",
        )
        .bind(tenant_id)
        .bind(since)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询模型分布失败: {}", e)))?;

        let model_breakdown: Vec<Value> = breakdown_rows
            .into_iter()
            .map(|r| {
                json!({
                    "modelAlias": r.try_get::<String, _>("modelAlias").unwrap_or_default(),
                    "callType": r.try_get::<String, _>("callType").unwrap_or_default(),
                    "calls": r.try_get::<i64, _>("calls").unwrap_or(0),
                    "tokens": r.try_get::<i64, _>("tokens").unwrap_or(0),
                    "cost": round6(r.try_get::<f64, _>("cost").unwrap_or(0.0)),
                })
            })
            .collect();

        Ok(json!({
            "days": safe_days,
            "totalCalls": total_calls,
            "totalTokens": total_tokens,
            "totalPromptTokens": total_prompt_tokens,
            "totalCompletionTokens": total_completion_tokens,
            "totalCost": total_cost,
            "p95LatencyMs": p95_latency_ms,
            "failedCalls": failed_calls,
            "failureRate": failure_rate,
            "guardrailHits": guardrail_hits,
            "dailyTrend": daily_trend,
            "modelBreakdown": model_breakdown,
        }))
    }

    /// 分页查询租户审计明细（有界分页，严格租户隔离）。
    pub async fn page_logs(
        &self,
        tenant_id: i64,
        status: Option<&str>,
        model_alias: Option<&str>,
        days: Option<i32>,
        page: Option<i64>,
        size: Option<i64>,
    ) -> Result<Value, GatewayError> {
        let safe_days = clamp_days(days);
        let safe_page = page.filter(|&p| p >= 1).unwrap_or(1);
        let safe_size = size.filter(|&s| s >= 1).unwrap_or(20).min(MAX_PAGE_SIZE);
        let offset = (safe_page - 1) * safe_size;
        let since = Local::now().naive_local() - Duration::days(i64::from(safe_days));
        let clean_status = status
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(str::to_uppercase);
        let clean_alias = model_alias
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(ToString::to_string);

        let mut count_qb = sqlx::QueryBuilder::new(
            "SELECT COUNT(*) FROM ai_call_audit WHERE tenant_id = ",
        );
        count_qb.push_bind(tenant_id);
        count_qb.push(" AND created_at >= ").push_bind(since);
        if let Some(ref st) = clean_status {
            count_qb.push(" AND status = ").push_bind(st);
        }
        if let Some(ref al) = clean_alias {
            count_qb.push(" AND model_alias = ").push_bind(al);
        }
        let total: i64 = count_qb
            .build_query_scalar()
            .fetch_one(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("查询审计总数失败: {}", e)))?;

        let items: Vec<AiCallAudit> = if total > 0 {
            let mut qb = sqlx::QueryBuilder::new(
                "SELECT id, trace_id, tenant_id, user_id, model_alias, call_type, \
                        prompt_tokens, completion_tokens, total_tokens, \
                        CAST(estimated_cost AS DOUBLE) AS estimated_cost, \
                        latency_ms, status, guardrail_action, error_code, created_at \
                 FROM ai_call_audit WHERE tenant_id = ",
            );
            qb.push_bind(tenant_id);
            qb.push(" AND created_at >= ").push_bind(since);
            if let Some(ref st) = clean_status {
                qb.push(" AND status = ").push_bind(st);
            }
            if let Some(ref al) = clean_alias {
                qb.push(" AND model_alias = ").push_bind(al);
            }
            qb.push(" ORDER BY created_at DESC, id DESC LIMIT ")
                .push_bind(safe_size)
                .push(" OFFSET ")
                .push_bind(offset);
            qb.build_query_as()
                .fetch_all(&self.db)
                .await
                .map_err(|e| GatewayError::Internal(format!("分页查询审计明细失败: {}", e)))?
        } else {
            Vec::new()
        };

        Ok(json!({
            "total": total,
            "page": safe_page,
            "size": safe_size,
            "items": items,
        }))
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn cost_and_p95() {
        assert_eq!(estimate_cost("embed-default", "EMBEDDING", 1000, 0), 0.0007);
        assert_eq!(estimate_cost("rerank-v1", "RERANK", 1000, 0), 0.001);
        assert_eq!(estimate_cost("chat-strong", "CHAT", 1000, 500), 0.05);
        assert_eq!(estimate_cost("chat-default", "CHAT", 1000, 1000), 0.008);
        assert_eq!(compute_p95(&[]), 0);
        assert_eq!(compute_p95(&[10, 20, 30, 40, 50, 60, 70, 80, 90, 100]), 100);
    }
}
