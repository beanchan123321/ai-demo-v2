//! 路由评测服务与意图识别离线评测服务（等价于 Java `RouteEvalService` + `IntentEvalService`）。

use crate::config::AiAgentDomainConfig;
use crate::llm::{strip_json_fence, AgentQueryRewriteService, AiGatewayBridge};
use crate::models::{
    AiAgent, AiRouteEvalCase, AiRouteEvalRun, IntentEvalItemResult, IntentEvalRunReq,
    IntentEvalRunResp, RouteEvalCaseSaveReq,
};
use admin_infra::next_snowflake_id;
use gateway_kernel::GatewayError;
use ontology_hub::auth::TenantCtx;
use serde_json::{json, Value};
use sqlx::MySqlPool;
use std::collections::HashMap;
use std::time::Instant;

// ======================== RouteEvalService ========================

#[derive(Clone)]
pub struct RouteEvalService {
    db: MySqlPool,
    cfg: AiAgentDomainConfig,
    bridge: AiGatewayBridge,
}

impl RouteEvalService {
    pub fn new(db: MySqlPool, cfg: AiAgentDomainConfig, bridge: AiGatewayBridge) -> Self {
        Self { db, cfg, bridge }
    }

    pub async fn list_cases(&self, ctx: &TenantCtx) -> Result<Vec<AiRouteEvalCase>, GatewayError> {
        sqlx::query_as(
            "SELECT id, tenant_id, question, expected_agent_code, expected_skill_code, \
             expected_tool_code, enabled, created_at, updated_at \
             FROM ai_route_eval_case WHERE tenant_id = ? ORDER BY id DESC",
        )
        .bind(ctx.tenant_id)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询路由评测用例失败: {}", e)))
    }

    pub async fn save_case(
        &self,
        ctx: &TenantCtx,
        req: RouteEvalCaseSaveReq,
    ) -> Result<AiRouteEvalCase, GatewayError> {
        let q = req.question.trim();
        if q.is_empty() {
            return Err(GatewayError::BadRequest("评测问题 question 不能为空".to_string()));
        }
        let enabled: i8 = if req.enabled.unwrap_or(true) { 1 } else { 0 };
        let id = if let Some(existing_id) = req.id {
            sqlx::query(
                "UPDATE ai_route_eval_case SET question = ?, expected_agent_code = ?, \
                 expected_skill_code = ?, expected_tool_code = ?, enabled = ?, updated_at = NOW() \
                 WHERE id = ? AND tenant_id = ?",
            )
            .bind(q)
            .bind(req.expected_agent_code.as_deref())
            .bind(req.expected_skill_code.as_deref())
            .bind(req.expected_tool_code.as_deref())
            .bind(enabled)
            .bind(existing_id)
            .bind(ctx.tenant_id)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("更新路由评测用例失败: {}", e)))?;
            existing_id
        } else {
            let new_id = next_snowflake_id();
            sqlx::query(
                "INSERT INTO ai_route_eval_case \
                 (id, tenant_id, question, expected_agent_code, expected_skill_code, expected_tool_code, enabled, created_at, updated_at) \
                 VALUES (?, ?, ?, ?, ?, ?, ?, NOW(), NOW())",
            )
            .bind(new_id)
            .bind(ctx.tenant_id)
            .bind(q)
            .bind(req.expected_agent_code.as_deref())
            .bind(req.expected_skill_code.as_deref())
            .bind(req.expected_tool_code.as_deref())
            .bind(enabled)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("创建路由评测用例失败: {}", e)))?;
            new_id
        };

        sqlx::query_as(
            "SELECT id, tenant_id, question, expected_agent_code, expected_skill_code, \
             expected_tool_code, enabled, created_at, updated_at \
             FROM ai_route_eval_case WHERE id = ? AND tenant_id = ?",
        )
        .bind(id)
        .bind(ctx.tenant_id)
        .fetch_one(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("回读评测用例失败: {}", e)))
    }

    pub async fn delete_case(&self, ctx: &TenantCtx, id: i64) -> Result<(), GatewayError> {
        let res = sqlx::query("DELETE FROM ai_route_eval_case WHERE id = ? AND tenant_id = ?")
            .bind(id)
            .bind(ctx.tenant_id)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("删除评测用例失败: {}", e)))?;
        if res.rows_affected() == 0 {
            return Err(GatewayError::NotFound(format!("评测用例不存在: {}", id)));
        }
        Ok(())
    }

    pub async fn list_runs(&self, ctx: &TenantCtx) -> Result<Vec<AiRouteEvalRun>, GatewayError> {
        sqlx::query_as(
            "SELECT id, tenant_id, total_cases, CAST(agent_accuracy AS DOUBLE) AS agent_accuracy, \
             CAST(skill_accuracy AS DOUBLE) AS skill_accuracy, avg_latency_ms, detail_json, created_at \
             FROM ai_route_eval_run WHERE tenant_id = ? ORDER BY id DESC LIMIT 50",
        )
        .bind(ctx.tenant_id)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询评测运行记录失败: {}", e)))
    }

    pub async fn run_eval(&self, ctx: &TenantCtx) -> Result<AiRouteEvalRun, GatewayError> {
        let cases: Vec<AiRouteEvalCase> = sqlx::query_as(
            "SELECT id, tenant_id, question, expected_agent_code, expected_skill_code, \
             expected_tool_code, enabled, created_at, updated_at \
             FROM ai_route_eval_case WHERE tenant_id = ? AND enabled = 1 ORDER BY id ASC",
        )
        .bind(ctx.tenant_id)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询启用评测用例失败: {}", e)))?;

        if cases.is_empty() {
            return Err(GatewayError::BadRequest("当前租户没有启用的路由评测用例".to_string()));
        }

        let agents: Vec<AiAgent> = sqlx::query_as(
            "SELECT id, tenant_id, code, name, role_type, description, system_prompt, model_alias, \
             router_model_alias, kb_ids_json, max_steps, token_budget, enabled, deleted, created_at, updated_at \
             FROM ai_agent WHERE tenant_id = ? AND enabled = 1 AND deleted = 0",
        )
        .bind(ctx.tenant_id)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询智能体列表失败: {}", e)))?;

        let agent_catalog: Vec<String> = agents
            .iter()
            .map(|a| format!("- {}: {}", a.code, a.description.as_deref().unwrap_or(&a.name)))
            .collect();
        let sys_prompt = format!(
            "你是智能体路由器。根据用户问题，从候选智能体中选择最匹配的一个，仅返回 JSON：\
             {{\"agentCode\":\"...\",\"skillCode\":\"...\"}}。\n候选智能体：\n{}",
            agent_catalog.join("\n")
        );

        let mut agent_hit = 0usize;
        let mut skill_total = 0usize;
        let mut skill_hit = 0usize;
        let mut total_latency_ms = 0i64;
        let mut details = Vec::with_capacity(cases.len());

        for c in &cases {
            let start = Instant::now();
            let trace_id = format!("route-eval-{}", c.id);
            let resp = self
                .bridge
                .chat(
                    ctx.tenant_id,
                    &trace_id,
                    "route-eval",
                    &self.cfg.default_router_model_alias,
                    Some(sys_prompt.clone()),
                    c.question.clone(),
                    Some(0.0),
                )
                .await;
            let latency = start.elapsed().as_millis() as i64;
            total_latency_ms += latency;

            let (pred_agent, pred_skill) = match resp {
                Ok(r) => {
                    let clean = strip_json_fence(&r.content);
                    if let Ok(v) = serde_json::from_str::<Value>(&clean) {
                        (
                            v.get("agentCode")
                                .and_then(Value::as_str)
                                .unwrap_or("")
                                .trim()
                                .to_string(),
                            v.get("skillCode")
                                .and_then(Value::as_str)
                                .unwrap_or("")
                                .trim()
                                .to_string(),
                        )
                    } else {
                        (String::new(), String::new())
                    }
                }
                Err(_) => (String::new(), String::new()),
            };

            let exp_agent = c.expected_agent_code.as_deref().unwrap_or("").trim();
            let a_ok = !exp_agent.is_empty() && pred_agent.eq_ignore_ascii_case(exp_agent);
            if a_ok {
                agent_hit += 1;
            }
            let exp_skill = c.expected_skill_code.as_deref().unwrap_or("").trim();
            let s_ok = if !exp_skill.is_empty() {
                skill_total += 1;
                let hit = pred_skill.eq_ignore_ascii_case(exp_skill);
                if hit {
                    skill_hit += 1;
                }
                Some(hit)
            } else {
                None
            };

            details.push(json!({
                "caseId": c.id,
                "question": c.question,
                "expectedAgentCode": exp_agent,
                "predictedAgentCode": pred_agent,
                "agentMatched": a_ok,
                "expectedSkillCode": exp_skill,
                "predictedSkillCode": pred_skill,
                "skillMatched": s_ok,
                "latencyMs": latency
            }));
        }

        let total = cases.len() as i32;
        let agent_acc = agent_hit as f64 / cases.len() as f64;
        let skill_acc = if skill_total > 0 {
            skill_hit as f64 / skill_total as f64
        } else {
            1.0
        };
        let avg_latency = total_latency_ms / cases.len() as i64;
        let detail_json = serde_json::to_string(&details).unwrap_or_else(|_| "[]".to_string());
        let run_id = next_snowflake_id();

        sqlx::query(
            "INSERT INTO ai_route_eval_run \
             (id, tenant_id, total_cases, agent_accuracy, skill_accuracy, avg_latency_ms, detail_json, created_at) \
             VALUES (?, ?, ?, ?, ?, ?, ?, NOW())",
        )
        .bind(run_id)
        .bind(ctx.tenant_id)
        .bind(total)
        .bind(agent_acc)
        .bind(skill_acc)
        .bind(avg_latency)
        .bind(&detail_json)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("保存评测运行记录失败: {}", e)))?;

        sqlx::query_as(
            "SELECT id, tenant_id, total_cases, CAST(agent_accuracy AS DOUBLE) AS agent_accuracy, \
             CAST(skill_accuracy AS DOUBLE) AS skill_accuracy, avg_latency_ms, detail_json, created_at \
             FROM ai_route_eval_run WHERE id = ?",
        )
        .bind(run_id)
        .fetch_one(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("回读评测运行记录失败: {}", e)))
    }
}

// ======================== IntentEvalService ========================

#[derive(Clone)]
pub struct IntentEvalService {
    rewriter: AgentQueryRewriteService,
}

impl IntentEvalService {
    pub fn new(rewriter: AgentQueryRewriteService) -> Self {
        Self { rewriter }
    }

    pub async fn run(&self, req: IntentEvalRunReq) -> Result<IntentEvalRunResp, GatewayError> {
        if req.cases.is_empty() {
            return Err(GatewayError::BadRequest("cases 不能为空".to_string()));
        }
        if req.cases.len() > 200 {
            return Err(GatewayError::BadRequest("单次意图评测最多支持 200 条用例".to_string()));
        }
        let tenant_id = req.tenant_id.unwrap_or(1);
        let mut details = Vec::with_capacity(req.cases.len());
        let mut confusion: HashMap<String, HashMap<String, usize>> = HashMap::new();
        let mut matched_count = 0usize;
        let mut total_latency = 0i64;

        for (idx, c) in req.cases.iter().enumerate() {
            let start = Instant::now();
            let trace_id = format!("intent-eval-{}", idx);
            let res = self
                .rewriter
                .rewrite(
                    tenant_id,
                    &trace_id,
                    &c.query,
                    c.history.as_deref().unwrap_or(&[]),
                )
                .await;
            let latency = start.elapsed().as_millis() as i64;
            total_latency += latency;

            let expected = c.expected_intent.trim().to_ascii_uppercase();
            let predicted = res.intent.trim().to_ascii_uppercase();
            let matched = expected == predicted;
            if matched {
                matched_count += 1;
            }
            *confusion
                .entry(expected.clone())
                .or_default()
                .entry(predicted.clone())
                .or_insert(0) += 1;

            details.push(IntentEvalItemResult {
                id: c.id.clone(),
                query: c.query.clone(),
                expected_intent: expected,
                predicted_intent: predicted,
                confidence: res.confidence,
                matched,
                latency_ms: latency,
            });
        }

        let total = req.cases.len();
        Ok(IntentEvalRunResp {
            total,
            matched: matched_count,
            accuracy: matched_count as f64 / total as f64,
            avg_latency_ms: total_latency / total as i64,
            confusion_matrix: confusion,
            details,
        })
    }
}
