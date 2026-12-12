//! Agent ReAct 流式编排核心引擎（完整对齐 Java `AgentOrchestratorService`）：
//! 支持 SSE 事件流、断线重连回放、步骤分支重放、高危工具人工审批中断/恢复、
//! 原子取消信号、重复调用熔断与 `dispatchAction`（TOOL/SKILL + 幂等键）。

use crate::config::AiAgentDomainConfig;
use crate::executor::{hex_encode, PlatformToolExecutor};
use crate::guard::AgentPromptComposer;
use crate::llm::{strip_json_fence, AgentQueryRewriteService, AiGatewayBridge};
use crate::models::{RunSupplementReq, RunSupplementResp, 
    AiAgent, AiAgentRun, AiAgentStep, AiSkill, AiToolRegistry, ChatHistoryMsg, DispatchActionReq,
    InternalTargetEnabledReq, PendingAction, RunApproveReq, RunQueryReq, RunStreamReq,
};
use crate::pending_store::PendingActionStore;
use crate::semantic_router::SemanticRouter;
use admin_infra::{next_snowflake_id, PageResult};
use axum::response::sse::Event;
use futures_util::Stream;
use gateway_kernel::GatewayError;
use moka::future::Cache;
use admin_infra::TenantCtx;
use serde_json::{json, Value};
use sha2::{Digest, Sha256};
use sqlx::MySqlPool;
use std::collections::{HashMap, HashSet};
use std::convert::Infallible;
use std::pin::Pin;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Arc;
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};
use tokio::sync::{mpsc, RwLock};
use tracing::warn;
use uuid::Uuid;

pub type AgentSseStream = Pin<Box<dyn Stream<Item = Result<Event, Infallible>> + Send>>;

#[derive(Default)]
struct ReactResumeState {
    skip_pre_routing: bool,
    initial_step_no: i32,
    initial_total_tokens: i32,
    scratchpad: Vec<String>,
    unlocked_tools: Vec<String>,
    seen_tool_calls: HashSet<String>,
    kb_id: Option<i64>,
}

enum ApprovalOutcome {
    Rejected(AiAgentRun),
    Approved {
        agent: AiAgent,
        run_id: i64,
        trace_id: String,
        user_msg: String,
        history: Vec<ChatHistoryMsg>,
        resume: ReactResumeState,
        step_no: i32,
        tool_code: String,
        summary: String,
        failed: bool,
    },
}

#[derive(Clone)]
pub struct AgentOrchestratorService {
    db: MySqlPool,
    cfg: AiAgentDomainConfig,
    bridge: AiGatewayBridge,
    rewriter: AgentQueryRewriteService,
    executor: PlatformToolExecutor,
    pending_store: PendingActionStore,
    semantic_router: SemanticRouter,
    cancel_flags: Arc<RwLock<HashMap<i64, Arc<AtomicBool>>>>,
    supplements: Arc<RwLock<HashMap<i64, Vec<String>>>>,
    idempotency_cache: Cache<String, Value>,
}

impl AgentOrchestratorService {
    pub fn new(
        db: MySqlPool,
        cfg: AiAgentDomainConfig,
        bridge: AiGatewayBridge,
        rewriter: AgentQueryRewriteService,
        executor: PlatformToolExecutor,
        pending_store: PendingActionStore,
        semantic_router: SemanticRouter,
    ) -> Self {
        let idempotency_cache = Cache::builder()
            .time_to_live(Duration::from_secs(600))
            .max_capacity(4096)
            .build();
        Self {
            db,
            cfg,
            bridge,
            rewriter,
            executor,
            pending_store,
            semantic_router,
            cancel_flags: Arc::new(RwLock::new(HashMap::new())),
            supplements: Arc::new(RwLock::new(HashMap::new())),
            idempotency_cache,
        }
    }

    /// 发起新的 Agent ReAct 流式执行（返回 Axum SSE Event 流）。
    pub async fn stream_run(
        &self,
        ctx: TenantCtx,
        req: RunStreamReq,
    ) -> Result<AgentSseStream, GatewayError> {
        let msg = req.message.trim();
        if msg.is_empty() {
            return Err(GatewayError::BadRequest("message 不能为空".to_string()));
        }
        let agent = self
            .resolve_agent(ctx.tenant_id, req.agent_id, req.agent_code.as_deref())
            .await?;

        let run_id = next_snowflake_id();
        let trace_id = Uuid::new_v4().to_string();
        let max_steps = req.max_steps.unwrap_or(agent.max_steps).clamp(1, 20);
        let token_budget = req.token_budget.unwrap_or(agent.token_budget).max(1000);

        sqlx::query(
            "INSERT INTO ai_agent_run \
             (id, tenant_id, user_id, trace_id, agent_id, agent_code, agent_name, user_message, \
              status, step_count, last_step_no, total_tokens, latency_ms, created_at, updated_at) \
             VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'RUNNING', 0, 0, 0, 0, NOW(), NOW())",
        )
        .bind(run_id)
        .bind(ctx.tenant_id)
        .bind(ctx.user_id)
        .bind(&trace_id)
        .bind(agent.id)
        .bind(&agent.code)
        .bind(&agent.name)
        .bind(msg)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("创建 Agent 运行记录失败: {}", e)))?;

        let cancel_flag = Arc::new(AtomicBool::new(false));
        self.cancel_flags
            .write()
            .await
            .insert(run_id, cancel_flag.clone());

        let (tx, rx) = mpsc::channel::<Result<Event, Infallible>>(64);
        let svc = self.clone();
        let session_id = req.session_id.clone();
        let history = req.history.clone().unwrap_or_default();
        let user_msg = msg.to_string();
        let resume = ReactResumeState {
            kb_id: req.kb_id,
            ..Default::default()
        };

        tokio::spawn(async move {
            svc.execute_react_loop(
                ctx,
                agent,
                run_id,
                trace_id,
                user_msg,
                session_id,
                history,
                max_steps,
                token_budget,
                cancel_flag,
                resume,
                tx,
            )
            .await;
            svc.cancel_flags.write().await.remove(&run_id);
        });

        Ok(mpsc_to_sse_stream(rx))
    }

    #[allow(clippy::too_many_arguments)]
    async fn execute_react_loop(
        &self,
        ctx: TenantCtx,
        agent: AiAgent,
        run_id: i64,
        trace_id: String,
        user_msg: String,
        session_id: Option<String>,
        history: Vec<ChatHistoryMsg>,
        max_steps: i32,
        token_budget: i32,
        cancel_flag: Arc<AtomicBool>,
        resume: ReactResumeState,
        tx: mpsc::Sender<Result<Event, Infallible>>,
    ) {
        let started = Instant::now();
        send_sse(
            &tx,
            "meta",
            json!({
                "runId": run_id.to_string(),
                "traceId": trace_id,
                "agentId": agent.id.to_string(),
                "agentCode": agent.code,
                "agentName": agent.name
            }),
        )
        .await;

        let mut initial_query = user_msg.clone();
        if !resume.skip_pre_routing {
            // 1. 查询改写与待澄清状态检查
            let mut effective_query = user_msg.clone();
            if let Some(ref sid) = session_id {
                if let Some(pending) = self.pending_store.get(sid).await {
                    effective_query = format!(
                        "上一轮待确认提示: {}\n用户最新回复: {}",
                        pending.prompt, user_msg
                    );
                    self.pending_store.clear(sid).await;
                    send_sse(
                        &tx,
                        "supplement_applied",
                        json!({ "runId": run_id.to_string(), "sessionId": sid, "actionType": pending.action_type }),
                    )
                    .await;
                }
            }
            let rewrite = self
                .rewriter
                .rewrite(ctx.tenant_id, &trace_id, &effective_query, &history)
                .await;
            if rewrite.ambiguous && !rewrite.candidate_options.is_empty() {
                let prompt = format!(
                    "您的意图存在多种可能，请确认：\n{}",
                    rewrite
                        .candidate_options
                        .iter()
                        .enumerate()
                        .map(|(i, o)| format!("{}. {}", i + 1, o))
                        .collect::<Vec<_>>()
                        .join("\n")
                );
                if let Some(ref sid) = session_id {
                    let now_ms = SystemTime::now()
                        .duration_since(UNIX_EPOCH)
                        .map(|d| d.as_millis() as i64)
                        .unwrap_or(0);
                    self.pending_store
                        .save(&PendingAction {
                            session_id: sid.clone(),
                            action_type: "CLARIFY".to_string(),
                            prompt: prompt.clone(),
                            target_code: None,
                            params: None,
                            candidate_options: rewrite.candidate_options.clone(),
                            created_at_ms: now_ms,
                        })
                        .await;
                }
                send_sse(&tx, "token", json!({ "delta": prompt })).await;
                let latency = started.elapsed().as_millis() as i64;
                self.finish_run(run_id, "COMPLETED", Some(&prompt), 0, 0, latency, None)
                    .await;
                send_sse(
                    &tx,
                    "done",
                    json!({
                        "runId": run_id.to_string(),
                        "status": "COMPLETED",
                        "stepCount": 0,
                        "totalTokens": 0,
                        "responseType": "CLARIFY",
                        "actionPayload": { "candidateOptions": rewrite.candidate_options }
                    }),
                )
                .await;
                return;
            }

            // 1.5. 语义层确定性直连路由（DatasetQuestionParser 识别问数意图后优先走 MQL 确定性执行）
            let sem_route = self
                .semantic_router
                .try_route(&ctx, &trace_id, &effective_query)
                .await;
            if sem_route.matched {
                send_sse(
                    &tx,
                    "semantic_hit",
                    json!({
                        "runId": run_id.to_string(),
                        "querySource": sem_route.query_source,
                        "intent": sem_route.shape.intent,
                        "payload": sem_route.raw_payload,
                    }),
                )
                .await;
                send_sse(&tx, "token", json!({ "delta": sem_route.summary_markdown })).await;
                let latency = started.elapsed().as_millis() as i64;
                self.finish_run(
                    run_id,
                    "COMPLETED",
                    Some(&sem_route.summary_markdown),
                    1,
                    0,
                    latency,
                    None,
                )
                .await;
                send_sse(
                    &tx,
                    "done",
                    json!({
                        "runId": run_id.to_string(),
                        "status": "COMPLETED",
                        "stepCount": 1,
                        "totalTokens": 0,
                        "responseType": "SEMANTIC_DIRECT",
                        "querySource": sem_route.query_source,
                    }),
                )
                .await;
                return;
            }
            initial_query = rewrite.rewritten_query;
        }

        // 2. 加载 Agent 绑定的工具与已发布技能
        let (mut tools, skills) = match self.load_agent_capabilities(ctx.tenant_id, agent.id).await {
            Ok(v) => v,
            Err(e) => {
                let latency = started.elapsed().as_millis() as i64;
                self.finish_run(run_id, "FAILED", None, 0, 0, latency, Some(&e.to_string()))
                    .await;
                send_sse(&tx, "error", json!({ "runId": run_id.to_string(), "message": e.to_string() })).await;
                return;
            }
        };
        let mut tool_map: HashMap<String, AiToolRegistry> =
            tools.iter().cloned().map(|t| (t.code.clone(), t)).collect();
        let mut unlocked_tools = resume.unlocked_tools;
        if !unlocked_tools.is_empty() {
            let extra_tools = self.load_tools_by_codes(&unlocked_tools).await;
            for ut in extra_tools {
                if !tool_map.contains_key(&ut.code) {
                    tools.push(ut.clone());
                }
                tool_map.insert(ut.code.clone(), ut);
            }
        }
        let skill_map: HashMap<String, AiSkill> =
            skills.iter().cloned().map(|s| (s.code.clone(), s)).collect();
        let skill_summaries: Vec<(String, String)> = skills
            .iter()
            .map(|s| (s.code.clone(), s.description.clone()))
            .collect();

        let mut system_prompt = AgentPromptComposer::compose_system_prompt(
            &agent.system_prompt,
            &tools,
            &skill_summaries,
            &self.cfg,
        );

        let mut scratchpad: Vec<String> = if resume.scratchpad.is_empty() {
            vec![format!("用户问题: {}", initial_query)]
        } else {
            resume.scratchpad
        };
        let mut seen_tool_calls: HashSet<String> = resume.seen_tool_calls;
        let mut total_tokens = resume.initial_total_tokens;
        let mut step_no = resume.initial_step_no;
        let kb_id = resume.kb_id;
        let mut final_answer: Option<String> = None;

        while step_no < max_steps {
            if cancel_flag.load(Ordering::Relaxed) {
                let latency = started.elapsed().as_millis() as i64;
                self.finish_run(run_id, "ABORTED", None, step_no, total_tokens, latency, Some("用户主动取消"))
                    .await;
                send_sse(
                    &tx,
                    "done",
                    json!({ "runId": run_id.to_string(), "status": "ABORTED", "stepCount": step_no, "totalTokens": total_tokens }),
                )
                .await;
                return;
            }
            if total_tokens >= token_budget {
                let msg = "已达到本次运行 Token 预算上限，提前结束推理。";
                final_answer = Some(msg.to_string());
                break;
            }

            step_no += 1;
            let step_start = Instant::now();
            let model_resp = match self
                .bridge
                .chat(
                    ctx.tenant_id,
                    &trace_id,
                    "agent-react",
                    &agent.model_alias,
                    Some(system_prompt.clone()),
                    scratchpad.join("\n\n"),
                    Some(0.2),
                )
                .await
            {
                Ok(r) => r,
                Err(e) => {
                    let latency = started.elapsed().as_millis() as i64;
                    self.finish_run(
                        run_id,
                        "FAILED",
                        None,
                        step_no,
                        total_tokens,
                        latency,
                        Some(&e.to_string()),
                    )
                    .await;
                    send_sse(&tx, "error", json!({ "runId": run_id.to_string(), "message": e.to_string() })).await;
                    return;
                }
            };

            let step_tokens = model_resp.input_tokens + model_resp.output_tokens;
            total_tokens += step_tokens;
            let decision = parse_react_decision(&model_resp.content);

            if !decision.thought.is_empty() {
                send_sse(
                    &tx,
                    "thinking",
                    json!({ "runId": run_id.to_string(), "stepNo": step_no, "thought": decision.thought }),
                )
                .await;
            }

            match decision.action.as_str() {
                "LOAD_SKILL" => {
                    let sc = decision.skill_code.trim();
                    let summary = if let Some(skill) = skill_map.get(sc) {
                        let skill_tools = self.load_skill_tools(skill.id).await;
                        let unlocked_names = unlock_tools_into_loop(
                            skill_tools,
                            &mut unlocked_tools,
                            &mut tools,
                            &mut tool_map,
                        );
                        if unlocked_names.is_empty() {
                            scratchpad.push(format!("已加载技能 `{}` SOP:\n{}", sc, skill.instructions_md));
                        } else {
                            system_prompt = AgentPromptComposer::compose_system_prompt(
                                &agent.system_prompt,
                                &tools,
                                &skill_summaries,
                                &self.cfg,
                            );
                            scratchpad.push(format!(
                                "已加载技能 `{}` SOP:\n{}\n已解锁关联工具: {}",
                                sc,
                                skill.instructions_md,
                                unlocked_names.join(", ")
                            ));
                        }
                        send_sse(
                            &tx,
                            "skill_loaded",
                            json!({ "runId": run_id.to_string(), "stepNo": step_no, "skillCode": sc, "skillName": skill.name }),
                        )
                        .await;
                        format!("loaded skill {}", sc)
                    } else {
                        scratchpad.push(format!("技能 `{}` 不存在或未绑定", sc));
                        format!("skill {} not found", sc)
                    };
                    self.record_step(
                        ctx.tenant_id,
                        run_id,
                        step_no,
                        &agent.code,
                        "SKILL_LOAD",
                        Some(sc),
                        None,
                        None,
                        None,
                        Some(&summary),
                        "NONE",
                        step_tokens,
                        step_start.elapsed().as_millis() as i64,
                    )
                    .await;
                }
                "CALL_TOOL" => {
                    let tc = decision.tool_code.trim();
                    let args_val = decision.tool_args.clone().unwrap_or_else(|| json!({}));
                    let args_str = serde_json::to_string(&args_val).unwrap_or_else(|_| "{}".to_string());
                    let args_hash = sha256_hex(&format!("{}:{}", tc, args_str));

                    if !seen_tool_calls.insert(args_hash.clone()) {
                        scratchpad.push(format!(
                            "检测到重复调用 `{}` 且参数完全一致，已熔断，请直接整合已有结果作答。",
                            tc
                        ));
                        continue;
                    }

                    let Some(tool) = tool_map.get(tc) else {
                        scratchpad.push(format!("工具 `{}` 不存在或未授权给当前智能体", tc));
                        continue;
                    };

                    if let Some(perm) = tool
                        .required_perm
                        .as_deref()
                        .map(str::trim)
                        .filter(|s| !s.is_empty())
                    {
                        if !self.executor.has_permission(&ctx, perm).await {
                            let msg = format!("缺少工具 `{}` 所需权限: {}", tc, perm);
                            scratchpad.push(msg.clone());
                            self.record_step(
                                ctx.tenant_id,
                                run_id,
                                step_no,
                                &agent.code,
                                "TOOL_CALL",
                                None,
                                Some(tc),
                                Some(&args_str),
                                Some(&args_hash),
                                Some(&msg),
                                "NONE",
                                step_tokens,
                                step_start.elapsed().as_millis() as i64,
                            )
                            .await;
                            continue;
                        }
                    }

                    // WRITE / HIGH 风险工具进入人工审批中断态（ontology_action_dispatch 按目标本体动作的实际风险等级判定）
                    let mut risk = tool.risk_level.trim().to_ascii_uppercase();
                    if tc.eq_ignore_ascii_case("ontology_action_dispatch") {
                        let action_code = args_val
                            .get("actionCode")
                            .or_else(|| args_val.get("code"))
                            .and_then(Value::as_str)
                            .unwrap_or("")
                            .trim();
                        if !action_code.is_empty() {
                            if let Ok(action) = self
                                .executor
                                .ontology
                                .engine
                                .find_enabled_action(ctx.tenant_id, action_code)
                                .await
                            {
                                let need_approval = action.require_approval.unwrap_or(0) == 1
                                    || action.requires_confirmation.unwrap_or(0) == 1;
                                let action_risk = action
                                    .risk_level
                                    .as_deref()
                                    .unwrap_or("LOW")
                                    .trim()
                                    .to_ascii_uppercase();
                                if !need_approval
                                    && action_risk != "HIGH"
                                    && action_risk != "WRITE"
                                    && action_risk != "CRITICAL"
                                {
                                    risk = action_risk;
                                }
                            }
                        }
                    }
                    if risk == "WRITE" || risk == "HIGH" {
                        self.record_step(
                            ctx.tenant_id,
                            run_id,
                            step_no,
                            &agent.code,
                            "TOOL_CALL",
                            None,
                            Some(tc),
                            Some(&args_str),
                            Some(&args_hash),
                            Some("等待人工审批"),
                            "PENDING",
                            step_tokens,
                            step_start.elapsed().as_millis() as i64,
                        )
                        .await;
                        let checkpoint = json!({
                            "stepNo": step_no,
                            "toolCode": tc,
                            "toolArgs": args_val,
                            "scratchpad": scratchpad,
                            "history": history,
                            "unlockedTools": unlocked_tools,
                            "kbId": kb_id,
                            "seenToolCalls": seen_tool_calls.iter().collect::<Vec<_>>()
                        });
                        let cp_str = serde_json::to_string(&checkpoint).unwrap_or_default();
                        let latency = started.elapsed().as_millis() as i64;
                        let _ = sqlx::query(
                            "UPDATE ai_agent_run SET status = 'WAITING_APPROVAL', step_count = ?, \
                             last_step_no = ?, total_tokens = ?, latency_ms = ?, checkpoint_json = ?, \
                             updated_at = NOW() WHERE id = ?",
                        )
                        .bind(step_no)
                        .bind(step_no)
                        .bind(total_tokens)
                        .bind(latency)
                        .bind(&cp_str)
                        .bind(run_id)
                        .execute(&self.db)
                        .await;

                        send_sse(
                            &tx,
                            "approval_required",
                            json!({
                                "runId": run_id.to_string(),
                                "stepNo": step_no,
                                "toolCode": tc,
                                "toolName": tool.name,
                                "riskLevel": risk,
                                "toolArgs": args_val
                            }),
                        )
                        .await;
                        send_sse(
                            &tx,
                            "done",
                            json!({
                                "runId": run_id.to_string(),
                                "status": "WAITING_APPROVAL",
                                "stepCount": step_no,
                                "totalTokens": total_tokens,
                                "responseType": "APPROVAL_REQUIRED"
                            }),
                        )
                        .await;
                        return;
                    }

                    send_sse(
                        &tx,
                        "tool_call",
                        json!({ "runId": run_id.to_string(), "stepNo": step_no, "toolCode": tc, "toolArgs": args_val }),
                    )
                    .await;
                    let (_raw_val, summary, failed) = self.executor.execute(&ctx, tool, &args_val).await;
                    send_sse(
                        &tx,
                        "tool_result",
                        json!({
                            "runId": run_id.to_string(),
                            "stepNo": step_no,
                            "toolCode": tc,
                            "failed": failed,
                            "result": summary
                        }),
                    )
                    .await;
                    scratchpad.push(format!("工具 `{}` 返回结果:\n{}", tc, summary));
                    self.record_step(
                        ctx.tenant_id,
                        run_id,
                        step_no,
                        &agent.code,
                        "TOOL_CALL",
                        None,
                        Some(tc),
                        Some(&args_str),
                        Some(&args_hash),
                        Some(&summary),
                        "NONE",
                        step_tokens,
                        step_start.elapsed().as_millis() as i64,
                    )
                    .await;
                }
                "DELEGATE" => {
                    let target_code = decision.delegate_agent_code.trim();
                    let task_desc = if decision.delegate_task.trim().is_empty() {
                        initial_query.as_str()
                    } else {
                        decision.delegate_task.trim()
                    };
                    if target_code.is_empty() || target_code.eq_ignore_ascii_case(&agent.code) {
                        scratchpad.push("委派目标智能体编码为空或与当前智能体相同，已跳过委派，请直接继续推理。".to_string());
                        continue;
                    }
                    send_sse(
                        &tx,
                        "delegate",
                        json!({
                            "runId": run_id.to_string(),
                            "stepNo": step_no,
                            "fromAgentCode": agent.code,
                            "toAgentCode": target_code,
                            "task": task_desc
                        }),
                    )
                    .await;
                    let sub_summary = match self
                        .run_specialist_delegate(ctx.tenant_id, &trace_id, target_code, task_desc)
                        .await
                    {
                        Ok((sub_answer, sub_tokens, spec_tools)) => {
                            total_tokens += sub_tokens;
                            let unlocked_names = unlock_tools_into_loop(
                                spec_tools,
                                &mut unlocked_tools,
                                &mut tools,
                                &mut tool_map,
                            );
                            if !unlocked_names.is_empty() {
                                system_prompt = AgentPromptComposer::compose_system_prompt(
                                    &agent.system_prompt,
                                    &tools,
                                    &skill_summaries,
                                    &self.cfg,
                                );
                            }
                            send_sse(
                                &tx,
                                "delegate_result",
                                json!({
                                    "runId": run_id.to_string(),
                                    "stepNo": step_no,
                                    "toAgentCode": target_code,
                                    "result": sub_answer
                                }),
                            )
                            .await;
                            let unlock_hint = if unlocked_names.is_empty() {
                                String::new()
                            } else {
                                format!("\n已解锁专家可用工具: {}", unlocked_names.join(", "))
                            };
                            scratchpad.push(format!(
                                "专家智能体 `{}` 子任务执行结果:\n{}{}",
                                target_code, sub_answer, unlock_hint
                            ));
                            sub_answer
                        }
                        Err(e) => {
                            let err_msg = format!("委派专家 `{}` 失败: {}", target_code, e);
                            scratchpad.push(err_msg.clone());
                            err_msg
                        }
                    };
                    self.record_step(
                        ctx.tenant_id,
                        run_id,
                        step_no,
                        &agent.code,
                        "DELEGATE",
                        None,
                        Some(target_code),
                        Some(task_desc),
                        None,
                        Some(&sub_summary),
                        "NONE",
                        step_tokens,
                        step_start.elapsed().as_millis() as i64,
                    )
                    .await;
                }
                _ => {
                    let ans = if decision.answer.trim().is_empty() {
                        model_resp.content.clone()
                    } else {
                        decision.answer.clone()
                    };
                    self.record_step(
                        ctx.tenant_id,
                        run_id,
                        step_no,
                        &agent.code,
                        "FINAL",
                        None,
                        None,
                        None,
                        None,
                        Some(&ans),
                        "NONE",
                        step_tokens,
                        step_start.elapsed().as_millis() as i64,
                    )
                    .await;
                    final_answer = Some(ans);
                    break;
                }
            }
        }

        let answer_text = final_answer
            .unwrap_or_else(|| "已达到最大推理步数，请缩小问题范围后重试。".to_string());
        send_sse(&tx, "token", json!({ "delta": answer_text })).await;
        let latency = started.elapsed().as_millis() as i64;
        self.finish_run(
            run_id,
            "COMPLETED",
            Some(&answer_text),
            step_no,
            total_tokens,
            latency,
            None,
        )
        .await;
        send_sse(
            &tx,
            "done",
            json!({
                "runId": run_id.to_string(),
                "status": "COMPLETED",
                "stepCount": step_no,
                "totalTokens": total_tokens,
                "responseType": "ANSWER"
            }),
        )
        .await;
    }

    /// 断线重连 SSE 回放既有步骤与最终结果。
    pub async fn reconnect_stream(
        &self,
        ctx: &TenantCtx,
        run_id: i64,
    ) -> Result<AgentSseStream, GatewayError> {
        let run = self.get_run(ctx.tenant_id, run_id).await?;
        self.ensure_run_owner(ctx, &run).await?;
        let steps = self.list_steps(ctx, run_id).await?;
        let (tx, rx) = mpsc::channel::<Result<Event, Infallible>>(32);

        tokio::spawn(async move {
            send_sse(
                &tx,
                "meta",
                json!({
                    "runId": run.id.to_string(),
                    "traceId": run.trace_id,
                    "agentCode": run.agent_code,
                    "status": run.status
                }),
            )
            .await;
            for st in steps {
                if st.step_type == "SKILL_LOAD" {
                    send_sse(
                        &tx,
                        "skill_loaded",
                        json!({
                            "runId": run.id.to_string(),
                            "stepNo": st.step_no,
                            "skillCode": st.skill_code,
                            "result": st.tool_result_summary
                        }),
                    )
                    .await;
                } else if st.step_type == "TOOL_CALL" {
                    if st.approval_status == "PENDING" {
                        let tool_args: Value = st
                            .tool_args_json
                            .as_deref()
                            .and_then(|s| serde_json::from_str(s).ok())
                            .unwrap_or_else(|| json!({}));
                        send_sse(
                            &tx,
                            "approval_required",
                            json!({
                                "runId": run.id.to_string(),
                                "stepNo": st.step_no,
                                "toolCode": st.tool_code,
                                "toolArgs": tool_args,
                                "approvalStatus": st.approval_status
                            }),
                        )
                        .await;
                    } else {
                        send_sse(
                            &tx,
                            "tool_result",
                            json!({
                                "runId": run.id.to_string(),
                                "stepNo": st.step_no,
                                "toolCode": st.tool_code,
                                "approvalStatus": st.approval_status,
                                "result": st.tool_result_summary
                            }),
                        )
                        .await;
                    }
                }
            }
            if let Some(ref ans) = run.final_answer {
                send_sse(&tx, "token", json!({ "delta": ans })).await;
            }
            send_sse(
                &tx,
                "done",
                json!({
                    "runId": run.id.to_string(),
                    "status": run.status,
                    "stepCount": run.step_count,
                    "totalTokens": run.total_tokens
                }),
            )
            .await;
        });

        Ok(mpsc_to_sse_stream(rx))
    }

    /// 从指定步骤号分叉创建新的运行记录并重新执行。
    pub async fn replay_run(
        &self,
        ctx: TenantCtx,
        run_id: i64,
        from_step_no: i32,
    ) -> Result<AiAgentRun, GatewayError> {
        let old = self.get_run(ctx.tenant_id, run_id).await?;
        self.ensure_run_owner(&ctx, &old).await?;
        let agent = self
            .resolve_agent(ctx.tenant_id, Some(old.agent_id), Some(&old.agent_code))
            .await?;

        let prior_steps: Vec<AiAgentStep> = sqlx::query_as(
            "SELECT id, tenant_id, run_id, step_no, agent_code, step_type, skill_code, tool_code, \
             tool_args_json, args_hash, idempotency_key, tool_result_summary, approval_status, \
             approval_comment, tokens_used, latency_ms, started_at, finished_at, guardrail_action, created_at \
             FROM ai_agent_step WHERE tenant_id = ? AND run_id = ? AND step_no < ? ORDER BY step_no ASC, id ASC",
        )
        .bind(ctx.tenant_id)
        .bind(run_id)
        .bind(from_step_no)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询重放前置步骤失败: {}", e)))?;

        let new_run_id = next_snowflake_id();
        let trace_id = Uuid::new_v4().to_string();
        let prior_step_count = prior_steps.len() as i32;
        let prior_last_step_no = prior_steps.iter().map(|s| s.step_no).max().unwrap_or(0);
        let prior_total_tokens: i32 = prior_steps.iter().map(|s| s.tokens_used).sum();

        sqlx::query(
            "INSERT INTO ai_agent_run \
             (id, tenant_id, user_id, trace_id, agent_id, agent_code, agent_name, user_message, \
              status, step_count, last_step_no, total_tokens, latency_ms, created_at, updated_at) \
             VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'RUNNING', ?, ?, ?, 0, NOW(), NOW())",
        )
        .bind(new_run_id)
        .bind(ctx.tenant_id)
        .bind(ctx.user_id)
        .bind(&trace_id)
        .bind(old.agent_id)
        .bind(&old.agent_code)
        .bind(&old.agent_name)
        .bind(&old.user_message)
        .bind(prior_step_count)
        .bind(prior_last_step_no)
        .bind(prior_total_tokens)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("创建重放分支失败: {}", e)))?;

        let mut scratchpad = vec![format!("用户问题: {}", old.user_message)];
        let mut unlocked_tools: Vec<String> = Vec::new();
        let mut seen_tool_calls: HashSet<String> = HashSet::new();

        for st in &prior_steps {
            let new_step_id = next_snowflake_id();
            sqlx::query(
                "INSERT INTO ai_agent_step \
                 (id, tenant_id, run_id, step_no, agent_code, step_type, skill_code, tool_code, \
                  tool_args_json, args_hash, idempotency_key, tool_result_summary, approval_status, \
                  approval_comment, tokens_used, latency_ms, started_at, finished_at, guardrail_action, created_at) \
                 VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NULL, ?, ?, ?, ?, ?, ?, ?, ?, NOW())",
            )
            .bind(new_step_id)
            .bind(ctx.tenant_id)
            .bind(new_run_id)
            .bind(st.step_no)
            .bind(&st.agent_code)
            .bind(&st.step_type)
            .bind(&st.skill_code)
            .bind(&st.tool_code)
            .bind(&st.tool_args_json)
            .bind(&st.args_hash)
            .bind(&st.tool_result_summary)
            .bind(&st.approval_status)
            .bind(&st.approval_comment)
            .bind(st.tokens_used)
            .bind(st.latency_ms)
            .bind(st.started_at)
            .bind(st.finished_at)
            .bind(&st.guardrail_action)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("复制重放前置步骤失败: {}", e)))?;

            match st.step_type.as_str() {
                "SKILL_LOAD" => {
                    if let Some(ref sc) = st.skill_code {
                        if let Some((skill, skill_tools)) = self.load_skill_and_tools_by_code(ctx.tenant_id, sc).await {
                            for tool_code in skill_tools {
                                if !unlocked_tools.contains(&tool_code) {
                                    unlocked_tools.push(tool_code);
                                }
                            }
                            scratchpad.push(format!("已加载技能 `{}` SOP:\n{}", sc, skill.instructions_md));
                        } else if let Some(ref summary) = st.tool_result_summary {
                            scratchpad.push(format!("已加载技能 `{}`: {}", sc, summary));
                        }
                    }
                }
                "TOOL_CALL" => {
                    if let Some(ref h) = st.args_hash {
                        seen_tool_calls.insert(h.clone());
                    }
                    if let (Some(ref tc), Some(ref summary)) = (&st.tool_code, &st.tool_result_summary) {
                        scratchpad.push(format!("工具 `{}` 返回结果:\n{}", tc, summary));
                    }
                }
                "DELEGATE" => {
                    if let (Some(ref tc), Some(ref summary)) = (&st.tool_code, &st.tool_result_summary) {
                        scratchpad.push(format!("专家智能体 `{}` 子任务执行结果:\n{}", tc, summary));
                    }
                }
                _ => {}
            }
        }

        let (cp_history, cp_unlocked, cp_kb_id, _) = parse_checkpoint(old.checkpoint_json.as_deref());
        for ut in cp_unlocked {
            if !unlocked_tools.contains(&ut) {
                unlocked_tools.push(ut);
            }
        }

        let created_run = self.get_run(ctx.tenant_id, new_run_id).await?;
        let max_steps = agent.max_steps.clamp(1, 20);
        let token_budget = agent.token_budget.max(1000);
        let cancel_flag = Arc::new(AtomicBool::new(false));
        self.cancel_flags
            .write()
            .await
            .insert(new_run_id, cancel_flag.clone());

        let (tx, mut rx) = mpsc::channel::<Result<Event, Infallible>>(64);
        tokio::spawn(async move { while rx.recv().await.is_some() {} });

        let svc = self.clone();
        let user_msg = old.user_message.clone();
        let resume = ReactResumeState {
            skip_pre_routing: true,
            initial_step_no: prior_last_step_no,
            initial_total_tokens: prior_total_tokens,
            scratchpad,
            unlocked_tools,
            seen_tool_calls,
            kb_id: cp_kb_id,
        };
        tokio::spawn(async move {
            svc.execute_react_loop(
                ctx,
                agent,
                new_run_id,
                trace_id,
                user_msg,
                None,
                cp_history,
                max_steps,
                token_budget,
                cancel_flag,
                resume,
                tx,
            )
            .await;
            svc.cancel_flags.write().await.remove(&new_run_id);
        });

        Ok(created_run)
    }

    async fn execute_approved_step(
        &self,
        ctx: &TenantCtx,
        req: &RunApproveReq,
    ) -> Result<ApprovalOutcome, GatewayError> {
        let run = self.get_run(ctx.tenant_id, req.run_id).await?;
        self.ensure_run_owner(ctx, &run).await?;
        if run.status != "WAITING_APPROVAL" {
            return Err(GatewayError::BadRequest(format!(
                "当前运行状态为 {}，无需审批",
                run.status
            )));
        }
        let step: AiAgentStep = if let Some(sid) = req.step_id {
            sqlx::query_as(
                "SELECT id, tenant_id, run_id, step_no, agent_code, step_type, skill_code, tool_code, \
                 tool_args_json, args_hash, idempotency_key, tool_result_summary, approval_status, \
                 approval_comment, tokens_used, latency_ms, started_at, finished_at, guardrail_action, created_at \
                 FROM ai_agent_step WHERE id = ? AND run_id = ? AND tenant_id = ?",
            )
            .bind(sid)
            .bind(req.run_id)
            .bind(ctx.tenant_id)
            .fetch_optional(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("查询待审批步骤失败: {}", e)))?
        } else {
            let step_no = req.step_no.unwrap_or(run.last_step_no);
            sqlx::query_as(
                "SELECT id, tenant_id, run_id, step_no, agent_code, step_type, skill_code, tool_code, \
                 tool_args_json, args_hash, idempotency_key, tool_result_summary, approval_status, \
                 approval_comment, tokens_used, latency_ms, started_at, finished_at, guardrail_action, created_at \
                 FROM ai_agent_step WHERE run_id = ? AND step_no = ? AND tenant_id = ?",
            )
            .bind(req.run_id)
            .bind(step_no)
            .bind(ctx.tenant_id)
            .fetch_optional(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("查询待审批步骤失败: {}", e)))?
        }
        .ok_or_else(|| GatewayError::NotFound("待审批步骤不存在".to_string()))?;
        let step_no = step.step_no;

        if step.approval_status != "PENDING" {
            return Err(GatewayError::BadRequest(format!(
                "该步骤已处理（{}），禁止重复审批",
                step.approval_status
            )));
        }

        let idem_key = format!("{}:{}", req.run_id, step_no);
        if !req.approved {
            sqlx::query(
                "UPDATE ai_agent_step SET approval_status = 'REJECTED', approval_comment = ?, \
                 idempotency_key = ? WHERE id = ?",
            )
            .bind(req.comment.as_deref())
            .bind(&idem_key)
            .bind(step.id)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("更新拒绝状态失败: {}", e)))?;

            self.finish_run(
                req.run_id,
                "ABORTED",
                Some("审批已拒绝，操作已取消。"),
                run.step_count,
                run.total_tokens,
                run.latency_ms,
                req.comment.as_deref(),
            )
            .await;

            let rejected = self.get_run(ctx.tenant_id, req.run_id).await?;
            return Ok(ApprovalOutcome::Rejected(rejected));
        }

        let tool_code = step
            .tool_code
            .as_deref()
            .ok_or_else(|| GatewayError::BadRequest("待审批步骤缺少 toolCode".to_string()))?;
        let tool: AiToolRegistry = sqlx::query_as(
            "SELECT id, code, name, description, target_service, http_method, endpoint_path, \
             input_schema_json, request_body_template, risk_level, required_perm, ontology_class_code, \
             source_type, mcp_server_id, enabled, created_at, updated_at \
             FROM ai_tool_registry WHERE code = ? AND enabled = 1",
        )
        .bind(tool_code)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询工具失败: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound(format!("工具不可用: {}", tool_code)))?;

        let args_val: Value = step
            .tool_args_json
            .as_deref()
            .and_then(|s| serde_json::from_str(s).ok())
            .unwrap_or_else(|| json!({}));

        let (_result_val, summary, failed) = self.executor.execute(ctx, &tool, &args_val).await;

        sqlx::query(
            "UPDATE ai_agent_step SET approval_status = 'APPROVED', approval_comment = ?, \
             idempotency_key = ?, tool_result_summary = ?, finished_at = NOW() WHERE id = ?",
        )
        .bind(req.comment.as_deref())
        .bind(&idem_key)
        .bind(&summary)
        .bind(step.id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("更新审批执行结果失败: {}", e)))?;

        let (history, unlocked_tools, kb_id, mut scratchpad, mut seen_tool_calls) =
            parse_checkpoint_full(run.checkpoint_json.as_deref(), &run.user_message);
        if let Some(ref h) = step.args_hash {
            seen_tool_calls.insert(h.clone());
        }
        scratchpad.push(format!(
            "工具 `{}` 审批通过并执行返回结果{}:\n{}",
            tool_code,
            if failed { "（执行失败）" } else { "" },
            summary
        ));

        sqlx::query("UPDATE ai_agent_run SET status = 'RUNNING', updated_at = NOW() WHERE id = ?")
            .bind(req.run_id)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("恢复运行状态失败: {}", e)))?;

        let agent = self
            .resolve_agent(ctx.tenant_id, Some(run.agent_id), Some(&run.agent_code))
            .await?;
        let trace_id = run
            .trace_id
            .clone()
            .unwrap_or_else(|| Uuid::new_v4().to_string());

        Ok(ApprovalOutcome::Approved {
            agent,
            run_id: run.id,
            trace_id,
            user_msg: run.user_message,
            history,
            resume: ReactResumeState {
                skip_pre_routing: true,
                initial_step_no: step_no.max(run.last_step_no),
                initial_total_tokens: run.total_tokens,
                scratchpad,
                unlocked_tools,
                seen_tool_calls,
                kb_id,
            },
            step_no,
            tool_code: tool_code.to_string(),
            summary,
            failed,
        })
    }

    /// 审批 `WAITING_APPROVAL` 态的高危工具调用（带 `runId:stepNo` 幂等键防重放），并恢复 ReAct 推理循环。
    pub async fn approve_run(
        &self,
        ctx: &TenantCtx,
        req: RunApproveReq,
    ) -> Result<AiAgentRun, GatewayError> {
        match self.execute_approved_step(ctx, &req).await? {
            ApprovalOutcome::Rejected(run) => Ok(run),
            ApprovalOutcome::Approved {
                agent,
                run_id,
                trace_id,
                user_msg,
                history,
                resume,
                ..
            } => {
                let max_steps = agent.max_steps.clamp(1, 20);
                let token_budget = agent.token_budget.max(1000);
                let cancel_flag = Arc::new(AtomicBool::new(false));
                self.cancel_flags
                    .write()
                    .await
                    .insert(run_id, cancel_flag.clone());

                let (tx, mut rx) = mpsc::channel::<Result<Event, Infallible>>(64);
                let drain = tokio::spawn(async move { while rx.recv().await.is_some() {} });

                self.execute_react_loop(
                    ctx.clone(),
                    agent,
                    run_id,
                    trace_id,
                    user_msg,
                    None,
                    history,
                    max_steps,
                    token_budget,
                    cancel_flag,
                    resume,
                    tx,
                )
                .await;
                self.cancel_flags.write().await.remove(&run_id);
                let _ = drain.await;

                self.get_run(ctx.tenant_id, run_id).await
            }
        }
    }

    /// 流式审批续跑：执行审批后恢复 ReAct 推理循环并实时流式推送 SSE 事件。
    pub async fn approve_run_stream(
        &self,
        ctx: TenantCtx,
        req: RunApproveReq,
    ) -> Result<AgentSseStream, GatewayError> {
        match self.execute_approved_step(&ctx, &req).await? {
            ApprovalOutcome::Rejected(updated) => {
                let mut events: Vec<Result<Event, Infallible>> = Vec::with_capacity(3);
                events.push(Ok(Event::default().event("meta").data(
                    json!({
                        "runId": updated.id.to_string(),
                        "traceId": updated.trace_id,
                        "resumed": true,
                        "status": updated.status,
                    })
                    .to_string(),
                )));
                if let Some(ref ans) = updated.final_answer {
                    events.push(Ok(Event::default()
                        .event("delta")
                        .data(json!({ "content": ans }).to_string())));
                }
                events.push(Ok(Event::default().event("done").data(
                    json!({
                        "runId": updated.id.to_string(),
                        "status": updated.status,
                        "finalAnswer": updated.final_answer,
                    })
                    .to_string(),
                )));
                Ok(Box::pin(futures_util::stream::iter(events)))
            }
            ApprovalOutcome::Approved {
                agent,
                run_id,
                trace_id,
                user_msg,
                history,
                resume,
                step_no,
                tool_code,
                summary,
                failed,
            } => {
                let max_steps = agent.max_steps.clamp(1, 20);
                let token_budget = agent.token_budget.max(1000);
                let cancel_flag = Arc::new(AtomicBool::new(false));
                self.cancel_flags
                    .write()
                    .await
                    .insert(run_id, cancel_flag.clone());

                let (tx, rx) = mpsc::channel::<Result<Event, Infallible>>(64);
                let svc = self.clone();
                tokio::spawn(async move {
                    send_sse(
                        &tx,
                        "tool_result",
                        json!({
                            "runId": run_id.to_string(),
                            "stepNo": step_no,
                            "toolCode": tool_code,
                            "failed": failed,
                            "result": summary
                        }),
                    )
                    .await;
                    svc.execute_react_loop(
                        ctx,
                        agent,
                        run_id,
                        trace_id,
                        user_msg,
                        None,
                        history,
                        max_steps,
                        token_budget,
                        cancel_flag,
                        resume,
                        tx,
                    )
                    .await;
                    svc.cancel_flags.write().await.remove(&run_id);
                });

                Ok(mpsc_to_sse_stream(rx))
            }
        }
    }

    /// 流中补充输入（1:1 对齐 Java `AgentOrchestratorService.supplementRun`）。
    pub async fn supplement_run(
        &self,
        ctx: &TenantCtx,
        run_id: i64,
        req: RunSupplementReq,
    ) -> Result<RunSupplementResp, GatewayError> {
        let msg = req.message.trim();
        if msg.is_empty() {
            return Err(GatewayError::BadRequest("补充输入内容不能为空".to_string()));
        }
        let run = self.get_run(ctx.tenant_id, run_id).await?;
        if run.user_id != ctx.user_id {
            return Err(GatewayError::NotFound("运行记录不存在".to_string()));
        }
        if run.status != "RUNNING" {
            return Ok(RunSupplementResp {
                run_id,
                status: run.status,
                accepted: false,
                reason: Some("RUN_NOT_RUNNING".to_string()),
            });
        }
        self.supplements
            .write()
            .await
            .entry(run_id)
            .or_default()
            .push(msg.to_string());
        Ok(RunSupplementResp {
            run_id,
            status: "RUNNING".to_string(),
            accepted: true,
            reason: None,
        })
    }

    pub async fn cancel_run(&self, ctx: &TenantCtx, run_id: i64) -> Result<(), GatewayError> {
        let run = self.get_run(ctx.tenant_id, run_id).await?;
        self.ensure_run_owner(ctx, &run).await?;
        if let Some(flag) = self.cancel_flags.read().await.get(&run_id) {
            flag.store(true, Ordering::Relaxed);
        }
        sqlx::query(
            "UPDATE ai_agent_run SET status = 'ABORTED', updated_at = NOW() \
             WHERE id = ? AND tenant_id = ? AND status IN ('RUNNING', 'WAITING_APPROVAL')",
        )
        .bind(run_id)
        .bind(ctx.tenant_id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("取消运行失败: {}", e)))?;
        Ok(())
    }

    pub async fn list_runs(
        &self,
        ctx: &TenantCtx,
        req: RunQueryReq,
    ) -> Result<PageResult<AiAgentRun>, GatewayError> {
        let bounds = gateway_kernel::PageBounds::new(
            req.page_num.map(|v| i64::try_from(v).unwrap_or(i64::MAX)),
            req.page_size.map(|v| i64::try_from(v).unwrap_or(i64::MAX)),
            20,
            100,
        );
        let page = bounds.page;
        let page_size = bounds.size;
        let offset = bounds.offset;
        let status_filter = req
            .status
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty());
        let user_filter: Option<i64> = if self.executor.is_admin(ctx).await {
            None
        } else {
            Some(ctx.user_id)
        };

        let total: (i64,) = sqlx::query_as(
            "SELECT COUNT(*) FROM ai_agent_run WHERE tenant_id = ? \
             AND (? IS NULL OR user_id = ?) \
             AND (? IS NULL OR agent_id = ?) AND (? IS NULL OR status = ?)",
        )
        .bind(ctx.tenant_id)
        .bind(user_filter)
        .bind(user_filter)
        .bind(req.agent_id)
        .bind(req.agent_id)
        .bind(status_filter)
        .bind(status_filter)
        .fetch_one(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("统计运行记录失败: {}", e)))?;

        let rows: Vec<AiAgentRun> = sqlx::query_as(
            "SELECT id, tenant_id, user_id, trace_id, agent_id, agent_code, agent_name, user_message, \
             final_answer, status, step_count, last_step_no, total_tokens, latency_ms, messages_json, \
             checkpoint_json, error_message, created_at, updated_at \
             FROM ai_agent_run WHERE tenant_id = ? \
             AND (? IS NULL OR user_id = ?) \
             AND (? IS NULL OR agent_id = ?) AND (? IS NULL OR status = ?) \
             ORDER BY id DESC LIMIT ? OFFSET ?",
        )
        .bind(ctx.tenant_id)
        .bind(user_filter)
        .bind(user_filter)
        .bind(req.agent_id)
        .bind(req.agent_id)
        .bind(status_filter)
        .bind(status_filter)
        .bind(page_size)
        .bind(offset)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("分页查询运行记录失败: {}", e)))?;

        Ok(PageResult::of(rows, total.0, page, page_size))
    }

    pub async fn list_steps(
        &self,
        ctx: &TenantCtx,
        run_id: i64,
    ) -> Result<Vec<AiAgentStep>, GatewayError> {
        let run = self.get_run(ctx.tenant_id, run_id).await?;
        self.ensure_run_owner(ctx, &run).await?;
        sqlx::query_as(
            "SELECT id, tenant_id, run_id, step_no, agent_code, step_type, skill_code, tool_code, \
             tool_args_json, args_hash, idempotency_key, tool_result_summary, approval_status, \
             approval_comment, tokens_used, latency_ms, started_at, finished_at, guardrail_action, created_at \
             FROM ai_agent_step WHERE tenant_id = ? AND run_id = ? ORDER BY step_no ASC, id ASC",
        )
        .bind(ctx.tenant_id)
        .bind(run_id)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询运行步骤失败: {}", e)))
    }

    /// 供本体中心或前端直接派发 `TOOL` / `SKILL` 动作（支持 `X-Idempotency-Key` 幂等回放）。
    pub async fn dispatch_action(
        &self,
        ctx: &TenantCtx,
        req: DispatchActionReq,
        idempotency_key: Option<&str>,
    ) -> Result<Value, GatewayError> {
        let idem_cache_key = idempotency_key
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(|k| format!("{}:{}", ctx.tenant_id, k));

        if let Some(ref ck) = idem_cache_key {
            if let Some(cached) = self.idempotency_cache.get(ck).await {
                return Ok(cached);
            }
        }

        let target_type = req.target_type.trim().to_ascii_uppercase();
        let target_code = req.target_code.trim();
        let params = req.params.unwrap_or_else(|| json!({}));

        let result = if target_type == "TOOL" {
            let tool: AiToolRegistry = sqlx::query_as(
                "SELECT id, code, name, description, target_service, http_method, endpoint_path, \
                 input_schema_json, request_body_template, risk_level, required_perm, ontology_class_code, \
                 source_type, mcp_server_id, enabled, created_at, updated_at \
                 FROM ai_tool_registry WHERE code = ? AND enabled = 1",
            )
            .bind(target_code)
            .fetch_optional(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("查询工具失败: {}", e)))?
            .ok_or_else(|| GatewayError::NotFound(format!("工具不存在或未启用: {}", target_code)))?;

            let (val, summary, failed) = self.executor.execute(ctx, &tool, &params).await;
            json!({
                "targetType": "TOOL",
                "targetCode": target_code,
                "status": if failed { "FAILED" } else { "COMPLETED" },
                "summary": summary,
                "data": val
            })
        } else if target_type == "SKILL" {
            let skill: AiSkill = sqlx::query_as(
                "SELECT id, tenant_id, code, name, description, instructions_md, version, status, \
                 visibility, deleted, created_at, updated_at \
                 FROM ai_skill WHERE code = ? AND (tenant_id = ? OR visibility = 'PUBLIC') \
                 AND status = 'PUBLISHED' AND deleted = 0",
            )
            .bind(target_code)
            .bind(ctx.tenant_id)
            .fetch_optional(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("查询技能失败: {}", e)))?
            .ok_or_else(|| GatewayError::NotFound(format!("已发布技能不存在: {}", target_code)))?;

            let trace_id = Uuid::new_v4().to_string();
            let prompt = format!(
                "请严格遵循以下技能 SOP 执行用户请求并给出结构化结果：\n\n{}\n\n输入参数：{}",
                skill.instructions_md,
                serde_json::to_string(&params).unwrap_or_else(|_| "{}".to_string())
            );
            let resp = self
                .bridge
                .chat(
                    ctx.tenant_id,
                    &trace_id,
                    "skill-dispatch",
                    &self.cfg.default_model_alias,
                    None,
                    prompt,
                    Some(0.2),
                )
                .await?;
            json!({
                "targetType": "SKILL",
                "targetCode": target_code,
                "status": "COMPLETED",
                "answer": resp.content,
                "tokensUsed": resp.input_tokens + resp.output_tokens
            })
        } else {
            return Err(GatewayError::BadRequest(format!(
                "不支持的 targetType: {}（仅允许 TOOL 或 SKILL）",
                target_type
            )));
        };

        if let Some(ck) = idem_cache_key {
            self.idempotency_cache.insert(ck, result.clone()).await;
        }
        Ok(result)
    }

    /// 供本体中心治理检查回调：校验目标 TOOL 或 SKILL 是否存在且启用/已发布。
    pub async fn is_target_enabled(
        &self,
        tenant_id: i64,
        req: InternalTargetEnabledReq,
    ) -> Result<bool, GatewayError> {
        let tt = req
            .target_type
            .as_deref()
            .unwrap_or("")
            .trim()
            .to_ascii_uppercase();
        let tc = req.target_code.as_deref().unwrap_or("").trim();
        if tc.is_empty() {
            return Ok(false);
        }
        let eff_tenant = req.tenant_id.unwrap_or(tenant_id);
        if tt == "TOOL" {
            let row: Option<(bool,)> =
                sqlx::query_as("SELECT enabled FROM ai_tool_registry WHERE code = ?")
                    .bind(tc)
                    .fetch_optional(&self.db)
                    .await
                    .map_err(|e| GatewayError::Internal(format!("查询工具状态失败: {}", e)))?;
            Ok(row.map(|(en,)| en).unwrap_or(false))
        } else if tt == "SKILL" {
            let row: Option<(String,)> = sqlx::query_as(
                "SELECT status FROM ai_skill WHERE code = ? AND (tenant_id = ? OR visibility = 'PUBLIC') AND deleted = 0",
            )
            .bind(tc)
            .bind(eff_tenant)
            .fetch_optional(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("查询技能状态失败: {}", e)))?;
            Ok(row
                .map(|(s,)| s.eq_ignore_ascii_case("PUBLISHED"))
                .unwrap_or(false))
        } else {
            Ok(false)
        }
    }

    /// 执行单跳专家智能体子任务（防递归循环、同租户隔离、Token 计入父运行预算）。
    async fn run_specialist_delegate(
        &self,
        tenant_id: i64,
        trace_id: &str,
        target_agent_code: &str,
        task_desc: &str,
    ) -> Result<(String, i32, Vec<AiToolRegistry>), GatewayError> {
        let specialist = self
            .resolve_agent(tenant_id, None, Some(target_agent_code))
            .await?;
        let (spec_tools, _) = self
            .load_agent_capabilities(tenant_id, specialist.id)
            .await
            .unwrap_or_default();
        let resp = self
            .bridge
            .chat(
                tenant_id,
                trace_id,
                "agent-delegate",
                &specialist.model_alias,
                Some(specialist.system_prompt.clone()),
                task_desc.to_string(),
                Some(0.2),
            )
            .await?;
        Ok((resp.content, resp.input_tokens + resp.output_tokens, spec_tools))
    }

    async fn resolve_agent(
        &self,
        tenant_id: i64,
        agent_id: Option<i64>,
        agent_code: Option<&str>,
    ) -> Result<AiAgent, GatewayError> {
        let agent: Option<AiAgent> = if let Some(id) = agent_id {
            sqlx::query_as(
                "SELECT id, tenant_id, code, name, role_type, description, system_prompt, model_alias, \
                 router_model_alias, kb_ids_json, max_steps, token_budget, enabled, deleted, created_at, updated_at \
                 FROM ai_agent WHERE id = ? AND tenant_id = ? AND enabled = 1 AND deleted = 0",
            )
            .bind(id)
            .bind(tenant_id)
            .fetch_optional(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("查询智能体失败: {}", e)))?
        } else if let Some(code) = agent_code.map(str::trim).filter(|s| !s.is_empty()) {
            sqlx::query_as(
                "SELECT id, tenant_id, code, name, role_type, description, system_prompt, model_alias, \
                 router_model_alias, kb_ids_json, max_steps, token_budget, enabled, deleted, created_at, updated_at \
                 FROM ai_agent WHERE code = ? AND tenant_id = ? AND enabled = 1 AND deleted = 0",
            )
            .bind(code)
            .bind(tenant_id)
            .fetch_optional(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("查询智能体失败: {}", e)))?
        } else {
            sqlx::query_as(
                "SELECT id, tenant_id, code, name, role_type, description, system_prompt, model_alias, \
                 router_model_alias, kb_ids_json, max_steps, token_budget, enabled, deleted, created_at, updated_at \
                 FROM ai_agent WHERE tenant_id = ? AND enabled = 1 AND deleted = 0 ORDER BY id ASC LIMIT 1",
            )
            .bind(tenant_id)
            .fetch_optional(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("查询默认智能体失败: {}", e)))?
        };
        agent.ok_or_else(|| GatewayError::NotFound("未找到可用的启用智能体".to_string()))
    }

    async fn load_agent_capabilities(
        &self,
        tenant_id: i64,
        agent_id: i64,
    ) -> Result<(Vec<AiToolRegistry>, Vec<AiSkill>), GatewayError> {
        let tools: Vec<AiToolRegistry> = sqlx::query_as(
            "SELECT t.id, t.code, t.name, t.description, t.target_service, t.http_method, t.endpoint_path, \
             t.input_schema_json, t.request_body_template, t.risk_level, t.required_perm, \
             t.ontology_class_code, t.source_type, t.mcp_server_id, t.enabled, t.created_at, t.updated_at \
             FROM ai_tool_registry t \
             INNER JOIN ai_agent_tool_rel r ON r.tool_code = t.code \
             WHERE r.tenant_id = ? AND r.agent_id = ? AND t.enabled = 1",
        )
        .bind(tenant_id)
        .bind(agent_id)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("加载智能体工具集失败: {}", e)))?;

        let skills: Vec<AiSkill> = sqlx::query_as(
            "SELECT s.id, s.tenant_id, s.code, s.name, s.description, s.instructions_md, s.version, \
             s.status, s.visibility, s.deleted, s.created_at, s.updated_at \
             FROM ai_skill s \
             INNER JOIN ai_agent_skill_rel r ON r.skill_id = s.id \
             WHERE r.tenant_id = ? AND r.agent_id = ? AND s.status = 'PUBLISHED' AND s.deleted = 0",
        )
        .bind(tenant_id)
        .bind(agent_id)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("加载智能体技能集失败: {}", e)))?;

        Ok((tools, skills))
    }

    async fn ensure_run_owner(
        &self,
        ctx: &TenantCtx,
        run: &AiAgentRun,
    ) -> Result<(), GatewayError> {
        if run.user_id != ctx.user_id && !self.executor.is_admin(ctx).await {
            return Err(GatewayError::Forbidden(
                "无权访问或操作其他用户的运行记录".to_string(),
            ));
        }
        Ok(())
    }

    async fn load_skill_tools(&self, skill_id: i64) -> Vec<AiToolRegistry> {
        sqlx::query_as(
            "SELECT t.id, t.code, t.name, t.description, t.target_service, t.http_method, t.endpoint_path, \
             t.input_schema_json, t.request_body_template, t.risk_level, t.required_perm, \
             t.ontology_class_code, t.source_type, t.mcp_server_id, t.enabled, t.created_at, t.updated_at \
             FROM ai_tool_registry t \
             INNER JOIN ai_skill_tool_rel r ON r.tool_code = t.code \
             WHERE r.skill_id = ? AND t.enabled = 1",
        )
        .bind(skill_id)
        .fetch_all(&self.db)
        .await
        .unwrap_or_default()
    }

    async fn load_tools_by_codes(&self, codes: &[String]) -> Vec<AiToolRegistry> {
        if codes.is_empty() {
            return Vec::new();
        }
        let placeholders = std::iter::repeat("?").take(codes.len()).collect::<Vec<_>>().join(", ");
        let sql = format!(
            "SELECT id, code, name, description, target_service, http_method, endpoint_path, \
             input_schema_json, request_body_template, risk_level, required_perm, \
             ontology_class_code, source_type, mcp_server_id, enabled, created_at, updated_at \
             FROM ai_tool_registry WHERE code IN ({}) AND enabled = 1",
            placeholders
        );
        let mut q = sqlx::query_as::<_, AiToolRegistry>(&sql);
        for c in codes {
            q = q.bind(c);
        }
        q.fetch_all(&self.db).await.unwrap_or_default()
    }

    async fn load_skill_and_tools_by_code(
        &self,
        tenant_id: i64,
        skill_code: &str,
    ) -> Option<(AiSkill, Vec<String>)> {
        let skill: AiSkill = sqlx::query_as(
            "SELECT id, tenant_id, code, name, description, instructions_md, version, \
             status, visibility, deleted, created_at, updated_at \
             FROM ai_skill WHERE code = ? AND tenant_id = ? AND deleted = 0 LIMIT 1",
        )
        .bind(skill_code)
        .bind(tenant_id)
        .fetch_optional(&self.db)
        .await
        .ok()??;
        let tool_codes: Vec<String> = sqlx::query_scalar(
            "SELECT tool_code FROM ai_skill_tool_rel WHERE skill_id = ?",
        )
        .bind(skill.id)
        .fetch_all(&self.db)
        .await
        .unwrap_or_default();
        Some((skill, tool_codes))
    }

    async fn get_run(&self, tenant_id: i64, run_id: i64) -> Result<AiAgentRun, GatewayError> {
        sqlx::query_as(
            "SELECT id, tenant_id, user_id, trace_id, agent_id, agent_code, agent_name, user_message, \
             final_answer, status, step_count, last_step_no, total_tokens, latency_ms, messages_json, \
             checkpoint_json, error_message, created_at, updated_at \
             FROM ai_agent_run WHERE id = ? AND tenant_id = ?",
        )
        .bind(run_id)
        .bind(tenant_id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询运行记录失败: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound(format!("运行记录不存在: {}", run_id)))
    }

    #[allow(clippy::too_many_arguments)]
    async fn record_step(
        &self,
        tenant_id: i64,
        run_id: i64,
        step_no: i32,
        agent_code: &str,
        step_type: &str,
        skill_code: Option<&str>,
        tool_code: Option<&str>,
        tool_args_json: Option<&str>,
        args_hash: Option<&str>,
        summary: Option<&str>,
        approval_status: &str,
        tokens_used: i32,
        latency_ms: i64,
    ) {
        if let Err(e) = sqlx::query(
            "INSERT INTO ai_agent_step \
             (id, tenant_id, run_id, step_no, agent_code, step_type, skill_code, tool_code, \
              tool_args_json, args_hash, tool_result_summary, approval_status, tokens_used, \
              latency_ms, started_at, finished_at, created_at) \
             VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NOW(), NOW(), NOW())",
        )
        .bind(next_snowflake_id())
        .bind(tenant_id)
        .bind(run_id)
        .bind(step_no)
        .bind(agent_code)
        .bind(step_type)
        .bind(skill_code)
        .bind(tool_code)
        .bind(tool_args_json)
        .bind(args_hash)
        .bind(summary)
        .bind(approval_status)
        .bind(tokens_used)
        .bind(latency_ms)
        .execute(&self.db)
        .await
        {
            warn!(run_id, step_no, error = %e, "写入 ai_agent_step 失败");
        }
    }

    #[allow(clippy::too_many_arguments)]
    async fn finish_run(
        &self,
        run_id: i64,
        status: &str,
        final_answer: Option<&str>,
        step_count: i32,
        total_tokens: i32,
        latency_ms: i64,
        error_message: Option<&str>,
    ) {
        if let Err(e) = sqlx::query(
            "UPDATE ai_agent_run SET status = ?, final_answer = ?, step_count = ?, last_step_no = ?, \
             total_tokens = ?, latency_ms = ?, error_message = ?, updated_at = NOW() WHERE id = ?",
        )
        .bind(status)
        .bind(final_answer)
        .bind(step_count)
        .bind(step_count)
        .bind(total_tokens)
        .bind(latency_ms)
        .bind(error_message)
        .bind(run_id)
        .execute(&self.db)
        .await
        {
            warn!(run_id, status, error = %e, "更新 ai_agent_run 终态失败");
        }
    }
}

struct ReactDecision {
    action: String,
    thought: String,
    skill_code: String,
    tool_code: String,
    tool_args: Option<Value>,
    delegate_agent_code: String,
    delegate_task: String,
    answer: String,
}

fn parse_react_decision(raw: &str) -> ReactDecision {
    let clean = strip_json_fence(raw);
    if let Ok(v) = serde_json::from_str::<Value>(&clean) {
        if v.is_object() {
            return ReactDecision {
                action: v
                    .get("action")
                    .and_then(Value::as_str)
                    .unwrap_or("FINAL_ANSWER")
                    .trim()
                    .to_ascii_uppercase(),
                thought: v
                    .get("thought")
                    .and_then(Value::as_str)
                    .unwrap_or("")
                    .to_string(),
                skill_code: v
                    .get("skillCode")
                    .and_then(Value::as_str)
                    .unwrap_or("")
                    .to_string(),
                tool_code: v
                    .get("toolCode")
                    .and_then(Value::as_str)
                    .unwrap_or("")
                    .to_string(),
                tool_args: v.get("toolArgs").cloned(),
                delegate_agent_code: v
                    .get("delegateAgentCode")
                    .and_then(Value::as_str)
                    .unwrap_or("")
                    .to_string(),
                delegate_task: v
                    .get("delegateTask")
                    .and_then(Value::as_str)
                    .unwrap_or("")
                    .to_string(),
                answer: v
                    .get("answer")
                    .and_then(Value::as_str)
                    .unwrap_or("")
                    .to_string(),
            };
        }
    }
    ReactDecision {
        action: "FINAL_ANSWER".to_string(),
        thought: String::new(),
        skill_code: String::new(),
        tool_code: String::new(),
        tool_args: None,
        delegate_agent_code: String::new(),
        delegate_task: String::new(),
        answer: raw.to_string(),
    }
}

fn unlock_tools_into_loop(
    new_tools: Vec<AiToolRegistry>,
    unlocked_tools: &mut Vec<String>,
    tools: &mut Vec<AiToolRegistry>,
    tool_map: &mut HashMap<String, AiToolRegistry>,
) -> Vec<String> {
    let mut unlocked_names = Vec::with_capacity(new_tools.len());
    for st in new_tools {
        unlocked_names.push(format!("{}({})", st.code, st.name));
        if !unlocked_tools.contains(&st.code) {
            unlocked_tools.push(st.code.clone());
        }
        if !tool_map.contains_key(&st.code) {
            tools.push(st.clone());
        }
        tool_map.insert(st.code.clone(), st);
    }
    unlocked_names
}

fn sha256_hex(input: &str) -> String {
    let mut h = Sha256::new();
    h.update(input.as_bytes());
    hex_encode(&h.finalize())
}

async fn send_sse(tx: &mpsc::Sender<Result<Event, Infallible>>, event_name: &str, data: Value) {
    let ev = Event::default().event(event_name).data(data.to_string());
    let _ = tx.send(Ok(ev)).await;
}

fn parse_checkpoint(
    checkpoint_json: Option<&str>,
) -> (Vec<ChatHistoryMsg>, Vec<String>, Option<i64>, Vec<String>) {
    let Some(raw) = checkpoint_json.map(str::trim).filter(|s| !s.is_empty()) else {
        return (Vec::new(), Vec::new(), None, Vec::new());
    };
    let Ok(v) = serde_json::from_str::<Value>(raw) else {
        return (Vec::new(), Vec::new(), None, Vec::new());
    };
    let history = v
        .get("history")
        .and_then(|h| serde_json::from_value::<Vec<ChatHistoryMsg>>(h.clone()).ok())
        .unwrap_or_default();
    let unlocked_tools = v
        .get("unlockedTools")
        .and_then(Value::as_array)
        .map(|arr| {
            arr.iter()
                .filter_map(Value::as_str)
                .map(ToString::to_string)
                .collect()
        })
        .unwrap_or_default();
    let kb_id = v.get("kbId").and_then(Value::as_i64);
    let scratchpad = v
        .get("scratchpad")
        .and_then(Value::as_array)
        .map(|arr| {
            arr.iter()
                .filter_map(Value::as_str)
                .map(ToString::to_string)
                .collect()
        })
        .unwrap_or_default();
    (history, unlocked_tools, kb_id, scratchpad)
}

fn parse_checkpoint_full(
    checkpoint_json: Option<&str>,
    user_message: &str,
) -> (
    Vec<ChatHistoryMsg>,
    Vec<String>,
    Option<i64>,
    Vec<String>,
    HashSet<String>,
) {
    let (history, unlocked_tools, kb_id, mut scratchpad) = parse_checkpoint(checkpoint_json);
    if scratchpad.is_empty() {
        scratchpad.push(format!("用户问题: {}", user_message));
    }
    let seen_tool_calls = checkpoint_json
        .and_then(|raw| serde_json::from_str::<Value>(raw).ok())
        .and_then(|v| {
            v.get("seenToolCalls").and_then(Value::as_array).map(|arr| {
                arr.iter()
                    .filter_map(Value::as_str)
                    .map(ToString::to_string)
                    .collect::<HashSet<String>>()
            })
        })
        .unwrap_or_default();
    (history, unlocked_tools, kb_id, scratchpad, seen_tool_calls)
}

fn mpsc_to_sse_stream(rx: mpsc::Receiver<Result<Event, Infallible>>) -> AgentSseStream {
    Box::pin(futures_util::stream::unfold(rx, |mut rx| async move {
        rx.recv().await.map(|item| (item, rx))
    }))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parse_react_delegate_decision() {
        let raw = r#"```json
{"action":"delegate","thought":"交给订单专家排查","delegateAgentCode":"order_specialist","delegateTask":"核查订单 1001 异常状态"}
```"#;
        let d = parse_react_decision(raw);
        assert_eq!(d.action, "DELEGATE");
        assert_eq!(d.delegate_agent_code, "order_specialist");
        assert!(d.delegate_task.contains("1001"));
    }

    #[test]
    fn parse_checkpoint_restores_history_unlocked_tools_and_kb_id() {
        let cp = json!({
            "stepNo": 2,
            "history": [{ "role": "user", "content": "hi" }],
            "unlockedTools": ["tool_a", "tool_b"],
            "kbId": 42,
            "scratchpad": ["用户问题: hi", "已加载技能"],
            "seenToolCalls": ["hash1"]
        })
        .to_string();
        let (history, unlocked, kb_id, scratchpad, seen) =
            parse_checkpoint_full(Some(&cp), "fallback");
        assert_eq!(history.len(), 1);
        assert_eq!(history[0].content, "hi");
        assert_eq!(unlocked, vec!["tool_a", "tool_b"]);
        assert_eq!(kb_id, Some(42));
        assert_eq!(scratchpad.len(), 2);
        assert!(seen.contains("hash1"));
    }
}
