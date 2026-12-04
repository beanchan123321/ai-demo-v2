package com.aidemo.api.agent.service;

import com.aidemo.api.agent.client.AiGatewayClient;
import com.aidemo.api.agent.client.PlatformToolExecutor;
import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.config.TenantContext;
import com.aidemo.api.agent.dto.AgentDtos;
import com.aidemo.api.agent.dto.PendingAction;
import com.aidemo.api.agent.dto.QueryRewriteResult;
import com.aidemo.api.agent.entity.AiAgent;
import com.aidemo.api.agent.entity.AiAgentRun;
import com.aidemo.api.agent.entity.AiAgentStep;
import com.aidemo.api.agent.entity.AiSkill;
import com.aidemo.api.agent.entity.AiToolRegistry;
import com.aidemo.api.agent.mapper.AiAgentMapper;
import com.aidemo.api.agent.mapper.AiAgentRunMapper;
import com.aidemo.api.agent.mapper.AiSkillMapper;
import com.aidemo.api.agent.mapper.AiToolRegistryMapper;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.aidemo.common.result.PageResult;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 多 Agent + 渐进式 Skill 运行时编排引擎（Phase 2.5 生产级加固版）。
 */
@Slf4j
@Service
public class AgentOrchestratorService {

    private static final int MAX_STEPS_HARD_CAP = 20;
    private static final int DEFAULT_MAX_STEPS = 12;
    private static final int MAX_SUB_SPECIALIST_TOOL_CALLS = 8;
    private static final Set<String> DW_READ_ACTION_CODES = Set.of(
            "dw_dataset_list", "dw_dataset_fields", "dw_dataset_digest",
            "dw_dataset_schema", "dw_dataset_recommend", "dw_dataset_query");
    private static final Set<String> DW_ONTOLOGY_TOOL_CODES = Set.of(
            "ontology_resolve_context", "ontology_list_actions", "ontology_preview_objects",
            "ontology_action_dry_run", "ontology_action_dispatch");
    private static final long SSE_TIMEOUT_MS = 180_000L;
    private static final int REPEAT_LOOP_LIMIT = 2;

    private static final String STATUS_RUNNING = "RUNNING";
    private static final String STATUS_WAITING_APPROVAL = "WAITING_APPROVAL";
    private static final String STATUS_ABORTED = "ABORTED";
    private static final String STATUS_APPROVED = "APPROVED";
    private static final String STATUS_COMPLETED = "COMPLETED";
    private static final String STEP_SKILL_LOAD = "SKILL_LOAD";
    private static final String STEP_TOOL_CALL = "TOOL_CALL";
    private static final String ACTION_CALL_TOOL = "CALL_TOOL";
    private static final String ACTION_DELEGATE = "DELEGATE";
    private static final String ACTION_FINAL_ANSWER = "FINAL_ANSWER";
    private static final String ROLE_SUPERVISOR = "SUPERVISOR";
    private static final String STEP_PREFIX = "STEP ";
    private static final String TOOL_RESULT_PREFIX = "TOOL_RESULT[";
    private static final String EV_TOOL_CALL = "tool_call";
    private static final String EV_TOOL_RESULT = "tool_result";

    private static final String K_RUN_ID = "runId";
    private static final String K_TRACE_ID = "traceId";
    private static final String K_STEP_NO = "stepNo";
    private static final String K_STEP_ID = "stepId";
    private static final String K_SKILL_CODE = "skillCode";
    private static final String K_UNLOCKED_TOOLS = "unlockedTools";
    private static final String K_TOOL_CODE = "toolCode";
    private static final String K_TOOL_NAME = "toolName";
    private static final String K_TOOL_ARGS = "toolArgs";
    private static final String K_TOOL_CALLS = "toolCalls";
    private static final String K_SUMMARY = "summary";
    private static final String K_STATUS = "status";
    private static final String K_STEP_COUNT = "stepCount";
    private static final String K_TOTAL_TOKENS = "totalTokens";
    private static final String K_ACTION = "action";
    private static final String K_FINAL_ANSWER = "finalAnswer";

    private static final String REACT_JSON_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "thought": {"type": "string"},
                "action": {"type": "string", "enum": ["load_skill", "call_tool", "DELEGATE", "CALL_TOOL", "ASK_USER", "FINAL_ANSWER", "delegate_agent", "final_answer"]},
                "skillCode": {"type": "string"},
                "toolCode": {"type": "string"},
                "toolArgs": {"type": "object"},
                "toolCalls": {
                  "type": "array",
                  "items": {
                    "type": "object",
                    "properties": {
                      "toolCode": {"type": "string"},
                      "toolArgs": {"type": "object"}
                    },
                    "required": ["toolCode"]
                  }
                },
                "delegateAgentCode": {"type": "string"},
                "delegateTask": {"type": "string"},
                "finalAnswer": {"type": "string"},
                "responseType": {"type": "string", "enum": ["ANSWER", "CLARIFY", "CONFIRM_REQUIRED"]},
                "actionPayload": {"type": "object"}
              },
              "required": ["thought", "action"]
            }
            """;

    private static final String MSG_CANCELLED = "已取消当前操作";
    private static final String MSG_CLARIFY_OTHER = "好的，请用一句话补充您具体想查什么或执行什么操作，我来为您处理。";
    private static final String STATUS_QUEUED_SUPPLEMENT = "QUEUED_SUPPLEMENT";
    private static final int MAX_INTERRUPT_RERUNS = 3;
    private static final Set<String> CONFIRM_WORDS = Set.of("确认", "确定", "执行", "继续");
    private static final Set<String> CANCEL_WORDS = Set.of("取消", "算了", "不要了");

    private final AiAgentMapper agentMapper;
    private final AiSkillMapper skillMapper;
    private final AiToolRegistryMapper toolMapper;
    private final AiAgentRunMapper runMapper;
    private final AiGatewayClient aiGatewayClient;
    private final PlatformToolExecutor toolExecutor;
    private final ToolResultTrimmer trimmer;
    private final AiAgentProperties properties;
    private final SnowflakeIdGenerator idGenerator;
    private final ObjectMapper objectMapper;
    private final PendingActionStore pendingActionStore;
    private final AgentQueryRewriteService queryRewriteService;
    private final ChatInterruptManager interruptManager;

    @Autowired
    public AgentOrchestratorService(AiAgentMapper agentMapper, AiSkillMapper skillMapper,
                                    AiToolRegistryMapper toolMapper, AiAgentRunMapper runMapper,
                                    AiGatewayClient aiGatewayClient, PlatformToolExecutor toolExecutor,
                                    ToolResultTrimmer trimmer, AiAgentProperties properties,
                                    SnowflakeIdGenerator idGenerator, ObjectMapper objectMapper,
                                    PendingActionStore pendingActionStore,
                                    AgentQueryRewriteService queryRewriteService,
                                    ChatInterruptManager interruptManager) {
        this.agentMapper = agentMapper;
        this.skillMapper = skillMapper;
        this.toolMapper = toolMapper;
        this.runMapper = runMapper;
        this.aiGatewayClient = aiGatewayClient;
        this.toolExecutor = toolExecutor;
        this.trimmer = trimmer;
        this.properties = properties;
        this.idGenerator = idGenerator;
        this.objectMapper = objectMapper;
        this.pendingActionStore = pendingActionStore;
        this.queryRewriteService = queryRewriteService;
        this.interruptManager = interruptManager;
    }

    public AgentOrchestratorService(AiAgentMapper agentMapper, AiSkillMapper skillMapper,
                                    AiToolRegistryMapper toolMapper, AiAgentRunMapper runMapper,
                                    AiGatewayClient aiGatewayClient, PlatformToolExecutor toolExecutor,
                                    ToolResultTrimmer trimmer, AiAgentProperties properties,
                                    SnowflakeIdGenerator idGenerator, ObjectMapper objectMapper,
                                    PendingActionStore pendingActionStore,
                                    AgentQueryRewriteService queryRewriteService) {
        this(agentMapper, skillMapper, toolMapper, runMapper, aiGatewayClient, toolExecutor,
                trimmer, properties, idGenerator, objectMapper, pendingActionStore, queryRewriteService, null);
    }

    public AgentOrchestratorService(AiAgentMapper agentMapper, AiSkillMapper skillMapper,
                                    AiToolRegistryMapper toolMapper, AiAgentRunMapper runMapper,
                                    AiGatewayClient aiGatewayClient, PlatformToolExecutor toolExecutor,
                                    ToolResultTrimmer trimmer, AiAgentProperties properties,
                                    SnowflakeIdGenerator idGenerator, ObjectMapper objectMapper,
                                    PendingActionStore pendingActionStore) {
        this(agentMapper, skillMapper, toolMapper, runMapper, aiGatewayClient, toolExecutor,
                trimmer, properties, idGenerator, objectMapper, pendingActionStore, null, null);
    }

    public AgentOrchestratorService(AiAgentMapper agentMapper, AiSkillMapper skillMapper,
                                    AiToolRegistryMapper toolMapper, AiAgentRunMapper runMapper,
                                    AiGatewayClient aiGatewayClient, PlatformToolExecutor toolExecutor,
                                    ToolResultTrimmer trimmer, AiAgentProperties properties,
                                    SnowflakeIdGenerator idGenerator, ObjectMapper objectMapper) {
        this(agentMapper, skillMapper, toolMapper, runMapper, aiGatewayClient, toolExecutor,
                trimmer, properties, idGenerator, objectMapper, null, null, null);
    }

    private final Map<Long, AtomicBoolean> cancelFlags = new ConcurrentHashMap<>();

    public PageResult<AiAgentRun> listRuns(AgentDtos.RunQueryReq req) {
        TenantContext.Ctx ctx = TenantContext.require();
        int pageNum = req != null && req.pageNum() != null && req.pageNum() > 0 ? req.pageNum() : 1;
        int pageSize = req != null && req.pageSize() != null && req.pageSize() > 0 ? Math.min(req.pageSize(), 50) : 15;
        Long agentId = req != null ? req.agentId() : null;
        String status = req != null ? req.status() : null;
        int offset = (pageNum - 1) * pageSize;
        List<AiAgentRun> records = runMapper.listRuns(ctx.tenantId(), ctx.userId(), agentId, status, offset, pageSize);
        long total = runMapper.countRuns(ctx.tenantId(), ctx.userId(), agentId, status);
        return PageResult.of(records, total, pageNum, pageSize);
    }

    public List<AiAgentStep> listSteps(long runId) {
        TenantContext.Ctx ctx = TenantContext.require();
        AiAgentRun run = runMapper.findRunById(ctx.tenantId(), runId);
        if (run == null || !run.getUserId().equals(ctx.userId())) {
            throw new BusinessException(404, "运行记录不存在");
        }
        return runMapper.listStepsByRunId(ctx.tenantId(), runId);
    }

    public void cancelRun(long runId) {
        TenantContext.Ctx ctx = TenantContext.require();
        AiAgentRun run = runMapper.findRunById(ctx.tenantId(), runId);
        if (run == null || !run.getUserId().equals(ctx.userId())) {
            throw new BusinessException(404, "运行记录不存在");
        }
        cancelFlags.computeIfAbsent(runId, k -> new AtomicBoolean(false)).set(true);
        log.info("收到主动停止信号: tenantId={}, userId={}, runId={}", ctx.tenantId(), ctx.userId(), runId);
    }

    public SseEmitter streamRun(AgentDtos.RunStreamReq req) {
        TenantContext.Ctx ctx = TenantContext.require();
        AiAgent agent = agentMapper.findById(ctx.tenantId(), req.agentId());
        if (agent == null || !Boolean.TRUE.equals(agent.getEnabled())) {
            throw new BusinessException(404, "智能体不存在或已停用");
        }

        String sessionId = resolveSessionId(req.sessionId(), ctx, agent.getId());
        if (interruptManager != null && interruptManager.isRunning(sessionId)) {
            interruptManager.pushSupplement(sessionId, req.message());
            SseEmitter queuedEmitter = new SseEmitter(10_000L);
            sendEvent(queuedEmitter, "meta", Map.of("agentCode", agent.getCode(), "sessionId", sessionId));
            sendEvent(queuedEmitter, "done", Map.of(
                    K_STATUS, STATUS_QUEUED_SUPPLEMENT,
                    "sessionId", sessionId,
                    "responseType", AgentDtos.ResponseType.ANSWER.name()));
            completeEmitter(queuedEmitter);
            return queuedEmitter;
        }

        AiAgentRun run = new AiAgentRun();
        run.setId(idGenerator.nextId());
        run.setTenantId(ctx.tenantId());
        run.setUserId(ctx.userId());
        run.setTraceId(UUID.randomUUID().toString().replace("-", ""));
        run.setAgentId(agent.getId());
        run.setAgentCode(agent.getCode());
        run.setAgentName(agent.getName());
        run.setUserMessage(req.message());
        run.setStatus(STATUS_RUNNING);
        run.setStepCount(0);
        run.setLastStepNo(0);
        run.setTotalTokens(0);
        run.setLatencyMs(0L);
        runMapper.insertRun(run);

        AtomicBoolean cancelFlag = new AtomicBoolean(false);
        cancelFlags.put(run.getId(), cancelFlag);

        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        emitter.onCompletion(() -> cancelFlags.remove(run.getId()));
        emitter.onTimeout(() -> {
            cancelFlag.set(true);
            cancelFlags.remove(run.getId());
        });

        if (interruptManager != null) {
            interruptManager.markRunning(sessionId);
        }
        CompletableFuture.runAsync(() -> {
            TenantContext.set(ctx);
            try {
                executeTurn(run, agent, req.kbId(), sessionId, ctx, emitter, cancelFlag);
            } finally {
                if (interruptManager != null) {
                    interruptManager.clearRunning(sessionId);
                }
                TenantContext.clear();
                cancelFlags.remove(run.getId());
            }
        });
        return emitter;
    }

    public AgentDtos.ChatTurnResponse executeTurn(AiAgentRun run, AiAgent agent, Long kbId, String sessionId,
                                                  TenantContext.Ctx ctx, SseEmitter emitter, AtomicBoolean cancelFlag) {
        String effectiveSession = resolveSessionId(sessionId, ctx, agent.getId());
        if (interruptManager != null && interruptManager.isRunning(effectiveSession)
                && Boolean.TRUE.equals(run.getId() == null)) {
            interruptManager.pushSupplement(effectiveSession, run.getUserMessage());
            return new AgentDtos.ChatTurnResponse(null, STATUS_QUEUED_SUPPLEMENT, "", AgentDtos.ResponseType.ANSWER, null);
        }
        if (interruptManager != null) {
            interruptManager.markRunning(effectiveSession);
        }
        try {
            return executeTurnInternal(run, agent, kbId, effectiveSession, ctx, emitter, cancelFlag);
        } finally {
            if (interruptManager != null) {
                interruptManager.clearRunning(effectiveSession);
            }
        }
    }

    private AgentDtos.ChatTurnResponse executeTurnInternal(AiAgentRun run, AiAgent agent, Long kbId, String effectiveSession,
                                                          TenantContext.Ctx ctx, SseEmitter emitter, AtomicBoolean cancelFlag) {
        PendingAction pending = pendingActionStore != null ? pendingActionStore.get(effectiveSession).orElse(null) : null;
        if (pending != null) {
            String msg = run.getUserMessage() == null ? "" : run.getUserMessage().trim();
            if (isCancelReply(msg)) {
                pendingActionStore.delete(effectiveSession);
                return completeImmediateTurn(run, agent, emitter, MSG_CANCELLED);
            }
            if (pending.type() == PendingAction.Type.CONFIRM && isConfirmReply(msg)) {
                pendingActionStore.delete(effectiveSession);
                return executeConfirmedAction(run, agent, kbId, pending, ctx, emitter);
            }
            if (pending.type() == PendingAction.Type.CLARIFY) {
                if (isClarifyOtherReply(msg)) {
                    pendingActionStore.delete(effectiveSession);
                    return completeImmediateTurn(run, agent, emitter, MSG_CLARIFY_OTHER);
                }
                PendingAction.ClarifyCandidate chosen = matchClarifyCandidate(msg, pending.candidates());
                if (chosen != null) {
                    pendingActionStore.delete(effectiveSession);
                    String clarified = "[用户补充输入] 明确选择意图「" + chosen.label() + "」"
                            + (chosen.actionCode() != null ? "(actionCode=" + chosen.actionCode() + ")" : "")
                            + (chosen.targetAgent() != null ? "，目标专家=" + chosen.targetAgent() : "")
                            + (chosen.slots() != null && !chosen.slots().isEmpty() ? "，参数=" + toJson(chosen.slots()) : "")
                            + (pending.summary() != null && !pending.summary().isBlank() ? "；原始请求：" + pending.summary() : "");
                    run.setUserMessage(clarified);
                    return executeLoopWithOutcome(run, agent, kbId, effectiveSession, ctx, emitter, cancelFlag, null);
                }
            }
            // 切换新话题：清除旧挂起动作，走正常主控流程
            pendingActionStore.delete(effectiveSession);
        }
        String rawQuery = run.getUserMessage();
        String effectiveQuery = rawQuery;
        boolean skipOntologyTools = false;
        if (queryRewriteService != null && ROLE_SUPERVISOR.equalsIgnoreCase(agent.getRoleType())) {
            List<String> recentMessages = loadRecentConversationLines(ctx, agent.getId());
            QueryRewriteResult rewrite = queryRewriteService.rewrite(
                    effectiveSession, recentMessages, rawQuery, ctx.tenantId(), run.getTraceId());
            if (rewrite.ambiguous() || rewrite.confidence() < properties.getRewriteConfidenceThreshold()) {
                return triggerRewriteClarify(run, agent, effectiveSession, rawQuery, rewrite, emitter);
            }
            if (rewrite.rewrittenQuery() != null && !rewrite.rewrittenQuery().isBlank()) {
                effectiveQuery = rewrite.rewrittenQuery();
            }
            skipOntologyTools = rewrite.skipOntologyTools();
        }
        return executeLoopWithOutcome(run, agent, kbId, effectiveSession, effectiveQuery, skipOntologyTools,
                ctx, emitter, cancelFlag, null);
    }

    private List<String> loadRecentConversationLines(TenantContext.Ctx ctx, Long agentId) {
        try {
            List<AiAgentRun> recentRuns = runMapper.listRuns(ctx.tenantId(), ctx.userId(), agentId, STATUS_COMPLETED, 0, 5);
            if (recentRuns == null || recentRuns.isEmpty()) {
                return List.of();
            }
            List<String> lines = new ArrayList<>();
            for (int i = recentRuns.size() - 1; i >= 0; i--) {
                AiAgentRun r = recentRuns.get(i);
                if (r.getUserMessage() != null && !r.getUserMessage().isBlank()) {
                    lines.add("USER: " + r.getUserMessage());
                }
                if (r.getFinalAnswer() != null && !r.getFinalAnswer().isBlank()) {
                    lines.add("ASSISTANT: " + r.getFinalAnswer());
                }
            }
            return lines;
        } catch (Exception ex) {
            log.debug("读取近期对话历史失败，按首轮处理: {}", ex.getMessage());
            return List.of();
        }
    }

    private AgentDtos.ChatTurnResponse triggerRewriteClarify(AiAgentRun run, AiAgent agent, String sessionId,
                                                             String rawQuery, QueryRewriteResult rewrite,
                                                             SseEmitter emitter) {
        List<AgentDtos.ClarifyOption> options = new ArrayList<>();
        List<PendingAction.ClarifyCandidate> candidates = new ArrayList<>();
        if (rewrite.candidateOptions() != null) {
            int idx = 1;
            for (String opt : rewrite.candidateOptions()) {
                if (options.size() >= 2) {
                    break;
                }
                if (opt != null && !opt.isBlank() && !opt.trim().startsWith("其他")) {
                    String id = String.valueOf(idx++);
                    options.add(new AgentDtos.ClarifyOption(id, opt.trim(), null, null, Map.of()));
                    candidates.add(new PendingAction.ClarifyCandidate(id, opt.trim(), null, null, Map.of()));
                }
            }
        }
        options.add(AgentDtos.ClarifyOption.other());
        AgentDtos.ActionPayload payload = AgentDtos.ActionPayload.clarify(options);
        if (pendingActionStore != null) {
            pendingActionStore.save(sessionId, new PendingAction(
                    PendingAction.Type.CLARIFY, null, null, null, null, null,
                    candidates, rawQuery, null, System.currentTimeMillis()));
        }
        String clarifyText = "您的意图不够明确，请选择最符合的一项或补充说明：";
        run.setFinalAnswer(clarifyText);
        run.setStatus(STATUS_COMPLETED);
        run.setStepCount(0);
        run.setLastStepNo(0);
        run.setTotalTokens(0);
        run.setLatencyMs(1L);
        runMapper.updateRun(run);
        sendEvent(emitter, "meta", Map.of(K_RUN_ID, run.getId(), K_TRACE_ID, run.getTraceId(), "agentCode", agent.getCode()));
        emitTokens(emitter, clarifyText);
        Map<String, Object> donePayload = new LinkedHashMap<>();
        donePayload.put(K_RUN_ID, run.getId());
        donePayload.put(K_STATUS, STATUS_COMPLETED);
        donePayload.put(K_STEP_COUNT, 0);
        donePayload.put(K_TOTAL_TOKENS, 0);
        donePayload.put("latencyMs", 1L);
        donePayload.put("responseType", AgentDtos.ResponseType.CLARIFY.name());
        donePayload.put("actionPayload", payload);
        sendEvent(emitter, "done", donePayload);
        completeEmitter(emitter);
        return new AgentDtos.ChatTurnResponse(run.getId(), STATUS_COMPLETED, clarifyText, AgentDtos.ResponseType.CLARIFY, payload);
    }

    /**
     * 断线重连 SSE：按 runId 校验归属后回放已完成步骤；若仍在等待审批则推送审批卡片。
     */
    public SseEmitter reconnectStream(long runId) {
        TenantContext.Ctx ctx = TenantContext.require();
        AiAgentRun run = runMapper.findRunById(ctx.tenantId(), runId);
        if (run == null || !run.getUserId().equals(ctx.userId())) {
            throw new BusinessException(404, "运行记录不存在");
        }
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        CompletableFuture.runAsync(() -> {
            try {
                sendEvent(emitter, "meta", Map.of(K_RUN_ID, run.getId(), K_TRACE_ID, run.getTraceId(), "reconnected", true));
                List<AiAgentStep> steps = runMapper.listStepsByRunId(ctx.tenantId(), runId);
                replayStepEvents(emitter, run.getId(), steps);
                if (run.getFinalAnswer() != null && !run.getFinalAnswer().isEmpty()) {
                    emitTokens(emitter, run.getFinalAnswer());
                }
                sendEvent(emitter, "done", Map.of(
                        K_RUN_ID, run.getId(), K_STATUS, run.getStatus(),
                        K_STEP_COUNT, run.getStepCount(), K_TOTAL_TOKENS, run.getTotalTokens()));
                completeEmitter(emitter);
            } catch (Exception ex) {
                completeEmitter(emitter);
            }
        });
        return emitter;
    }

    private void replayStepEvents(SseEmitter emitter, long runId, List<AiAgentStep> steps) {
        for (AiAgentStep s : steps) {
            if (STEP_SKILL_LOAD.equals(s.getStepType())) {
                sendEvent(emitter, "skill_loaded", Map.of(
                        K_STEP_NO, s.getStepNo(), K_SKILL_CODE, String.valueOf(s.getSkillCode()),
                        "skillName", String.valueOf(s.getSkillCode()), K_UNLOCKED_TOOLS, List.of()));
            } else if (STEP_TOOL_CALL.equals(s.getStepType())) {
                sendEvent(emitter, EV_TOOL_CALL, Map.of(
                        K_STEP_NO, s.getStepNo(), K_TOOL_CODE, String.valueOf(s.getToolCode()),
                        "args", parseJsonMap(s.getToolArgsJson())));
                if ("PENDING".equals(s.getApprovalStatus())) {
                    sendEvent(emitter, "approval_required", Map.of(
                            K_RUN_ID, runId, K_STEP_ID, s.getId(), K_TOOL_CODE, s.getToolCode(),
                            K_TOOL_NAME, s.getToolCode(), "riskLevel", "WRITE",
                            K_TOOL_ARGS, parseJsonMap(s.getToolArgsJson())));
                } else {
                    sendEvent(emitter, EV_TOOL_RESULT, Map.of(
                            K_STEP_NO, s.getStepNo(), K_TOOL_CODE, String.valueOf(s.getToolCode()),
                            K_SUMMARY, String.valueOf(s.getToolResultSummary())));
                }
            }
        }
    }

    /**
     * 基于历史步骤创建分支重跑（不覆盖原记录）。
     */
    public AiAgentRun replayRun(long runId, int fromStepNo) {
        TenantContext.Ctx ctx = TenantContext.require();
        AiAgentRun origin = runMapper.findRunById(ctx.tenantId(), runId);
        if (origin == null || !origin.getUserId().equals(ctx.userId())) {
            throw new BusinessException(404, "运行记录不存在");
        }
        AiAgent agent = agentMapper.findById(ctx.tenantId(), origin.getAgentId());
        if (agent == null) {
            throw new BusinessException(404, "关联智能体不存在");
        }

        List<AiAgentStep> originSteps = runMapper.listStepsByRunId(ctx.tenantId(), runId);
        List<String> history = new ArrayList<>();
        history.add("USER_QUESTION: " + origin.getUserMessage());
        Set<String> unlockedTools = new LinkedHashSet<>(agentMapper.listToolCodes(ctx.tenantId(), agent.getId()));
        for (AiAgentStep s : originSteps) {
            if (s.getStepNo() < fromStepNo) {
                if (STEP_SKILL_LOAD.equals(s.getStepType()) && s.getSkillCode() != null) {
                    AiSkill sk = skillMapper.findByCode(ctx.tenantId(), s.getSkillCode());
                    if (sk != null) {
                        unlockedTools.addAll(skillMapper.listToolCodes(ctx.tenantId(), sk.getId()));
                    }
                }
                history.add("REPLAY_CONTEXT STEP " + s.getStepNo() + " [" + s.getStepType() + "]: " + s.getToolResultSummary());
            }
        }

        AiAgentRun branch = new AiAgentRun();
        branch.setId(idGenerator.nextId());
        branch.setTenantId(ctx.tenantId());
        branch.setUserId(ctx.userId());
        branch.setTraceId(UUID.randomUUID().toString().replace("-", ""));
        branch.setAgentId(agent.getId());
        branch.setAgentCode(agent.getCode());
        branch.setAgentName(agent.getName() + " (Replay#" + fromStepNo + ")");
        branch.setUserMessage(origin.getUserMessage());
        branch.setStatus(STATUS_RUNNING);
        branch.setStepCount(0);
        branch.setLastStepNo(0);
        branch.setTotalTokens(0);
        branch.setLatencyMs(0L);
        runMapper.insertRun(branch);

        log.info("创建分支重跑任务: tenantId={}, originRunId={}, branchRunId={}, fromStepNo={}",
                ctx.tenantId(), runId, branch.getId(), fromStepNo);
        executeLoop(branch, agent, null, ctx, null, new AtomicBoolean(false),
                new ResumeSnapshot(history, unlockedTools));
        return runMapper.findRunById(ctx.tenantId(), branch.getId());
    }

    public AiAgentRun approveRun(AgentDtos.RunApproveReq req) {
        TenantContext.Ctx ctx = TenantContext.require();
        AiAgentRun run = runMapper.findRunById(ctx.tenantId(), req.runId());
        if (run == null || !run.getUserId().equals(ctx.userId())) {
            throw new BusinessException(404, "运行记录不存在");
        }
        if (!STATUS_WAITING_APPROVAL.equals(run.getStatus())) {
            throw new BusinessException(400, "当前运行不在等待审批状态");
        }
        AiAgentStep pendingStep = runMapper.findPendingStep(ctx.tenantId(), run.getId(), req.stepId());
        if (pendingStep == null) {
            throw new BusinessException(404, "未找到待审批的工具步骤");
        }

        long t0 = System.currentTimeMillis();
        if (!Boolean.TRUE.equals(req.approved())) {
            runMapper.updateStepApproval(ctx.tenantId(), pendingStep.getId(), "REJECTED",
                    req.comment(), "{\"rejected\":true}", System.currentTimeMillis() - t0);
            run.setStatus(STATUS_ABORTED);
            run.setFinalAnswer("用户已拒绝执行高危工具 `" + pendingStep.getToolCode() + "`，本次任务已安全中止。");
            run.setErrorMessage("人工审批拒绝");
            runMapper.updateRun(run);
            return run;
        }

        // 写操作幂等去重校验：同一 idempotency_key 不得重复执行
        String idemKey = run.getId() + ":" + pendingStep.getStepNo();
        AiAgentStep existingIdem = runMapper.findByIdempotencyKey(ctx.tenantId(), idemKey);
        if (existingIdem != null && STATUS_APPROVED.equals(existingIdem.getApprovalStatus())) {
            log.warn("命中写操作幂等保护，跳过重复执行: idemKey={}", idemKey);
            return run;
        }

        AiToolRegistry tool = toolMapper.findByCode(pendingStep.getToolCode());
        if (tool == null || !Boolean.TRUE.equals(tool.getEnabled())) {
            throw new BusinessException(400, "工具不存在或已停用");
        }
        if (!ctx.hasPermissionOrAdmin(tool.getRequiredPerm())) {
            throw new BusinessException(403, "当前用户无权执行该工具: " + tool.getCode());
        }

        Map<String, Object> args = parseJsonMap(pendingStep.getToolArgsJson());
        PlatformToolExecutor.ExecutionOutcome outcome = toolExecutor.executeWithOutcome(
                tool, args, ctx, run.getTraceId(), idemKey);
        runMapper.updateStepApproval(ctx.tenantId(), pendingStep.getId(), STATUS_APPROVED,
                req.comment(), outcome.summary(), System.currentTimeMillis() - t0);

        AiAgent agent = agentMapper.findById(ctx.tenantId(), run.getAgentId());
        String snapJson = run.getCheckpointJson() != null && !run.getCheckpointJson().isBlank()
                ? run.getCheckpointJson() : run.getMessagesJson();
        Map<String, Object> resumeState = parseJsonMap(snapJson);
        List<String> history = new ArrayList<>();
        if (resumeState.get("history") instanceof List<?> list) {
            list.forEach(item -> history.add(String.valueOf(item)));
        }
        history.add(TOOL_RESULT_PREFIX + tool.getCode() + "](APPROVED): " + outcome.summary());

        Set<String> unlockedTools = new LinkedHashSet<>();
        if (resumeState.get(K_UNLOCKED_TOOLS) instanceof List<?> list) {
            list.forEach(item -> unlockedTools.add(String.valueOf(item)));
        }
        Long kbId = resumeState.get("kbId") instanceof Number n ? n.longValue() : null;

        run.setStatus(STATUS_RUNNING);
        runMapper.updateRun(run);
        executeLoop(run, agent, kbId, ctx, null, new AtomicBoolean(false),
                new ResumeSnapshot(history, unlockedTools));
        return runMapper.findRunById(ctx.tenantId(), run.getId());
    }

    public record ResumeSnapshot(List<String> history, Set<String> unlockedTools) {}

    private record StepExecCtx(TenantContext.Ctx ctx, AiAgentRun run, int stepNo,
                               SseEmitter emitter, LocalDateTime stepStartAt, int tokens) {}

    private record StepSpec(long tenantId, long runId, int stepNo, String agentCode, String stepType,
                            String skillCode, String toolCode, String toolArgsJson, String argsHash,
                            String idempotencyKey, String summary, String approvalStatus, int tokens,
                            long latencyMs, LocalDateTime startedAt, String guardrailAction) {}

    private record LoopInit(int maxSteps, int tokenBudget, List<AiSkill> publishedSkills,
                            Map<String, AiSkill> skillMap, Set<String> unlockedTools, List<String> history) {}

    private static final class LoopState {
        final AiAgentRun run;
        final AiAgent agent;
        final Long kbId;
        final TenantContext.Ctx ctx;
        final SseEmitter emitter;
        final AtomicBoolean cancelFlag;
        final long startMs;
        final int maxSteps;
        final int tokenBudget;
        final List<AiSkill> publishedSkills;
        final Map<String, AiSkill> skillMap;
        final Set<String> unlockedTools;
        final List<String> history;
        final String sessionId;
        final String effectiveQuery;
        int stepNo;
        int totalTokens;
        String lastSignature;
        int repeatCount;
        int interruptRerunCount;
        AgentDtos.ResponseType responseType = AgentDtos.ResponseType.ANSWER;
        AgentDtos.ActionPayload actionPayload;

        LoopState(AiAgentRun run, AiAgent agent, Long kbId, String sessionId, String effectiveQuery, TenantContext.Ctx ctx,
                  SseEmitter emitter, AtomicBoolean cancelFlag, LoopInit init) {
            this.run = run;
            this.agent = agent;
            this.kbId = kbId;
            this.sessionId = sessionId;
            this.effectiveQuery = effectiveQuery;
            this.ctx = ctx;
            this.emitter = emitter;
            this.cancelFlag = cancelFlag;
            this.startMs = System.currentTimeMillis();
            this.maxSteps = init.maxSteps();
            this.tokenBudget = init.tokenBudget();
            this.publishedSkills = init.publishedSkills();
            this.skillMap = init.skillMap();
            this.unlockedTools = init.unlockedTools();
            this.history = init.history();
            this.stepNo = run.getStepCount() != null ? run.getStepCount() : 0;
            this.totalTokens = run.getTotalTokens() != null ? run.getTotalTokens() : 0;
        }
    }

    public void executeLoop(AiAgentRun run, AiAgent agent, Long kbId, TenantContext.Ctx ctx,
                            SseEmitter emitter, AtomicBoolean cancelFlag, ResumeSnapshot resume) {
        String sessionId = resolveSessionId(null, ctx, agent.getId());
        executeLoopWithOutcome(run, agent, kbId, sessionId, run.getUserMessage(), false, ctx, emitter, cancelFlag, resume);
    }

    private AgentDtos.ChatTurnResponse executeLoopWithOutcome(AiAgentRun run, AiAgent agent, Long kbId, String sessionId,
                                                              TenantContext.Ctx ctx, SseEmitter emitter,
                                                              AtomicBoolean cancelFlag, ResumeSnapshot resume) {
        return executeLoopWithOutcome(run, agent, kbId, sessionId, run.getUserMessage(), false,
                ctx, emitter, cancelFlag, resume);
    }

    private AgentDtos.ChatTurnResponse executeLoopWithOutcome(AiAgentRun run, AiAgent agent, Long kbId, String sessionId,
                                                              String effectiveQuery, boolean skipOntologyTools,
                                                              TenantContext.Ctx ctx, SseEmitter emitter,
                                                              AtomicBoolean cancelFlag, ResumeSnapshot resume) {
        int maxSteps = Math.min(Math.max(agent.getMaxSteps() != null ? agent.getMaxSteps() : DEFAULT_MAX_STEPS, 1), MAX_STEPS_HARD_CAP);
        int tokenBudget = agent.getTokenBudget() != null && agent.getTokenBudget() > 0
                ? agent.getTokenBudget() : properties.getTokenBudgetPerRun();

        List<AiSkill> publishedSkills = skillMapper.listPublishedByAgent(ctx.tenantId(), agent.getId());
        Map<String, AiSkill> skillMap = new LinkedHashMap<>();
        publishedSkills.forEach(s -> skillMap.put(s.getCode(), s));

        Set<String> unlockedTools = new LinkedHashSet<>(
                resume != null && resume.unlockedTools() != null
                        ? resume.unlockedTools()
                        : agentMapper.listToolCodes(ctx.tenantId(), agent.getId()));
        List<String> history = resume != null && resume.history() != null
                ? new ArrayList<>(resume.history()) : new ArrayList<>();
        if (history.isEmpty()) {
            history.add("USER_QUESTION: " + effectiveQuery
                    + (kbId != null ? " (preferredKbId=" + kbId + ")" : "")
                    + (skipOntologyTools ? " [CHITCHAT_SKIP_ONTOLOGY]" : ""));
        }

        LoopState state = new LoopState(run, agent, kbId, sessionId, effectiveQuery, ctx, emitter, cancelFlag,
                new LoopInit(maxSteps, tokenBudget, publishedSkills, skillMap, unlockedTools, history));
        try {
            sendEvent(emitter, "meta", Map.of(K_RUN_ID, run.getId(), K_TRACE_ID, run.getTraceId(), "agentCode", agent.getCode()));
            runLoopSteps(state);
        } catch (Exception ex) {
            log.error("智能体编排异常: tenantId={}, runId={}, err={}", ctx.tenantId(), run.getId(), ex.getMessage(), ex);
            run.setStatus("FAILED");
            run.setStepCount(state.stepNo);
            run.setLastStepNo(state.stepNo);
            run.setTotalTokens(state.totalTokens);
            run.setLatencyMs(System.currentTimeMillis() - state.startMs);
            run.setErrorMessage(truncate(ex.getMessage(), 500));
            runMapper.updateRun(run);
            sendEvent(emitter, "error", Map.of(K_RUN_ID, run.getId(), "message", ex.getMessage() == null ? "执行失败" : ex.getMessage()));
            completeEmitter(emitter);
        }
        return new AgentDtos.ChatTurnResponse(run.getId(), run.getStatus(), run.getFinalAnswer(),
                state.responseType, state.actionPayload);
    }

    private static String checkLoopAbortReason(AtomicBoolean cancelFlag, int totalTokens, int tokenBudget) {
        if (cancelFlag.get()) {
            return "用户主动停止生成";
        }
        if (totalTokens >= tokenBudget) {
            return "超出单次任务 Token 预算上限(" + tokenBudget + ")";
        }
        return null;
    }

    private void runLoopSteps(LoopState state) {
        while (state.stepNo < state.maxSteps) {
            String abortReason = checkLoopAbortReason(state.cancelFlag, state.totalTokens, state.tokenBudget);
            if (abortReason != null) {
                finishAborted(state.run, state.startMs, state.stepNo, state.totalTokens, abortReason, state.emitter);
                return;
            }
            if (executeSingleIteration(state)) {
                return;
            }
        }
        finishAborted(state.run, state.startMs, state.stepNo, state.totalTokens,
                "达到最大执行步数上限(" + state.maxSteps + ")，已自动熔断", state.emitter);
    }

    private boolean executeSingleIteration(LoopState state) {
        state.stepNo++;
        LocalDateTime stepStartAt = LocalDateTime.now(ZoneId.systemDefault());
        long stepStart = System.currentTimeMillis();
        List<AiToolRegistry> allowedTools = resolvePermittedTools(state.unlockedTools, state.ctx);
        String activeModel = resolveStepModel(state.agent, state.stepNo);
        AiGatewayClient.ChatResult chatResult = aiGatewayClient.chat(
                state.ctx.tenantId(), state.run.getTraceId(), "agent-orchestration", activeModel,
                buildSystemPrompt(state.agent, state.publishedSkills, allowedTools, state.ctx.tenantId()),
                String.join("\n\n", trimmer.compactHistory(state.history, 10)), REACT_JSON_SCHEMA);
        state.totalTokens += chatResult.totalTokens();

        JsonNode decision = parseDecision(chatResult.content());
        String thought = decision.path("thought").asText("");
        String action = normalizeAction(decision.path(K_ACTION).asText(ACTION_FINAL_ANSWER));
        if (!thought.isBlank()) {
            sendEvent(state.emitter, "thinking", Map.of(
                    K_STEP_NO, state.stepNo, "agentCode", state.agent.getCode(), "model", activeModel, "thought", thought));
        }
        StepExecCtx stepCtx = new StepExecCtx(state.ctx, state.run, state.stepNo, state.emitter, stepStartAt, chatResult.totalTokens());
        if ("LOAD_SKILL".equals(action)) {
            handleLoadSkillStep(state, decision, stepCtx, thought, stepStart);
            saveCheckpoint(state.run, state.stepNo, state.totalTokens, state.startMs, state.history, state.unlockedTools, state.kbId);
            return false;
        }
        if (ACTION_DELEGATE.equals(action) && ROLE_SUPERVISOR.equalsIgnoreCase(state.agent.getRoleType())) {
            handleDelegateStep(decision, state.kbId, state.history, stepCtx, state.effectiveQuery, stepStart);
            injectSupplementsIfAny(state, "POST_TOOL");
            saveCheckpoint(state.run, state.stepNo, state.totalTokens, state.startMs, state.history, state.unlockedTools, state.kbId);
            return false;
        }
        if (ACTION_CALL_TOOL.equals(action)) {
            if (ROLE_SUPERVISOR.equalsIgnoreCase(state.agent.getRoleType())
                    && shouldRouteToolCallAsDelegate(decision, allowedTools, state.ctx.tenantId())) {
                handleDelegateStep(decision, state.kbId, state.history, stepCtx, state.effectiveQuery, stepStart);
                injectSupplementsIfAny(state, "POST_TOOL");
                saveCheckpoint(state.run, state.stepNo, state.totalTokens, state.startMs, state.history, state.unlockedTools, state.kbId);
                return false;
            }
            boolean doneOrPaused = processCallToolAction(state, decision, allowedTools, stepCtx, thought, stepStart);
            if (!doneOrPaused) {
                injectSupplementsIfAny(state, "POST_TOOL");
            }
            return doneOrPaused;
        }
        if (state.interruptRerunCount < MAX_INTERRUPT_RERUNS && injectSupplementsIfAny(state, "PRE_FINAL")) {
            state.interruptRerunCount++;
            return false;
        }
        handleFinalAnswerStep(state, decision, chatResult, stepCtx, stepStart);
        return true;
    }

    private boolean injectSupplementsIfAny(LoopState state, String phase) {
        if (interruptManager == null) {
            return false;
        }
        List<String> supplements = interruptManager.drainSupplements(state.sessionId);
        if (supplements.isEmpty()) {
            return false;
        }
        String merged = "[用户在工具执行期间的补充输入]：" + String.join("\n", supplements);
        state.history.add(merged);
        sendEvent(state.emitter, "supplement_applied", Map.of(
                K_STEP_NO, state.stepNo,
                "phase", phase,
                "count", supplements.size(),
                "supplements", supplements));
        return true;
    }

    private boolean processCallToolAction(LoopState state, JsonNode decision, List<AiToolRegistry> allowedTools,
                                          StepExecCtx stepCtx, String thought, long stepStart) {
        List<ToolCallSpec> batchCalls = extractToolCalls(decision, state.kbId);
        if (batchCalls.isEmpty()) {
            state.history.add(STEP_PREFIX + state.stepNo + " ERROR: action='call_tool' requires non-empty toolCode (or toolCalls). Either provide a valid toolCode, or use action='ASK_USER' / 'final_answer'.");
            return false;
        }
        ToolCallSpec primary = batchCalls.get(0);
        String sig = state.agent.getCode() + ":" + primary.toolCode() + ":" + sha256(toJson(primary.args()));
        state.repeatCount = sig.equals(state.lastSignature) ? state.repeatCount + 1 : 1;
        state.lastSignature = sig;
        if (state.repeatCount > REPEAT_LOOP_LIMIT) {
            finishAborted(state.run, state.startMs, state.stepNo, state.totalTokens,
                    "检测到同参死循环（" + primary.toolCode() + " 连续重复超过 " + REPEAT_LOOP_LIMIT + " 次）", state.emitter);
            return true;
        }
        boolean paused = handleCallToolStep(state, batchCalls, allowedTools, stepCtx, thought, stepStart);
        if (paused) {
            return true;
        }
        saveCheckpoint(state.run, state.stepNo, state.totalTokens, state.startMs, state.history, state.unlockedTools, state.kbId);
        return false;
    }

    private void handleLoadSkillStep(LoopState state, JsonNode decision, StepExecCtx sCtx, String thought, long stepStart) {
        String skillCode = decision.path(K_SKILL_CODE).asText("");
        AiSkill skill = state.skillMap.get(skillCode);
        String outcome;
        if (skill == null) {
            if (state.unlockedTools.contains(skillCode)) {
                outcome = "`" + skillCode + "` 是已解锁工具（Tool），不是 Skill；请改用 action='call_tool' 与 toolCode='" + skillCode + "' 调用。";
            } else {
                outcome = "Skill `" + skillCode + "` 未挂载或未发布。";
            }
        } else {
            List<String> skillTools = skillMapper.listToolCodes(sCtx.ctx().tenantId(), skill.getId());
            state.unlockedTools.addAll(skillTools);
            outcome = "已加载 Skill [" + skill.getName() + "] SOP:\n" + skill.getInstructionsMd();
            sendEvent(sCtx.emitter(), "skill_loaded", Map.of(
                    K_STEP_NO, sCtx.stepNo(), K_SKILL_CODE, skill.getCode(),
                    "skillName", skill.getName(), K_UNLOCKED_TOOLS, skillTools));
        }
        persistStep(new StepSpec(sCtx.ctx().tenantId(), sCtx.run().getId(), sCtx.stepNo(), state.agent.getCode(), STEP_SKILL_LOAD,
                skillCode, null, null, null, null, outcome, "NONE",
                sCtx.tokens(), System.currentTimeMillis() - stepStart, sCtx.stepStartAt(), "NONE"));
        state.history.add(STEP_PREFIX + sCtx.stepNo() + " THOUGHT: " + thought + "\n" + outcome);
    }

    private boolean shouldRouteToolCallAsDelegate(JsonNode decision, List<AiToolRegistry> allowedTools, long tenantId) {
        String candidate = decision.path(K_TOOL_CODE).asText("").trim();
        if (candidate.isEmpty()) {
            return false;
        }
        boolean isAllowedTool = allowedTools.stream().anyMatch(t -> candidate.equals(t.getCode()));
        if (isAllowedTool) {
            return false;
        }
        AiAgent specialist = agentMapper.findByCode(tenantId, candidate);
        return specialist != null && Boolean.TRUE.equals(specialist.getEnabled())
                && "SPECIALIST".equalsIgnoreCase(specialist.getRoleType());
    }

    private void handleDelegateStep(JsonNode decision, Long kbId, List<String> history,
                                    StepExecCtx sCtx, String defaultTask, long stepStart) {
        String targetCode = decision.path("delegateAgentCode").asText("");
        if (targetCode.isBlank()) {
            targetCode = decision.path(K_TOOL_CODE).asText("");
        }
        String task = decision.path("delegateTask").asText("");
        if (task.isBlank()) {
            JsonNode argsNode = decision.path(K_TOOL_ARGS);
            String argsTask = argsNode.path("task").asText("");
            if (!argsTask.isBlank()) {
                task = argsTask;
            } else if (argsNode.isObject() && !argsNode.isEmpty()) {
                task = defaultTask + " (" + argsNode.toString() + ")";
            } else {
                task = defaultTask;
            }
        }
        AiAgent specialist = agentMapper.findByCode(sCtx.ctx().tenantId(), targetCode);
        String delegateOut;
        if (specialist == null || !Boolean.TRUE.equals(specialist.getEnabled())
                || !"SPECIALIST".equalsIgnoreCase(specialist.getRoleType())) {
            delegateOut = "目标专职智能体 `" + targetCode + "` 不可用。";
        } else {
            sendEvent(sCtx.emitter(), EV_TOOL_CALL, Map.of(
                    K_STEP_NO, sCtx.stepNo(), K_TOOL_CODE, "delegate:" + targetCode, "args", Map.of("task", task)));
            delegateOut = runSubSpecialist(specialist, task, kbId, sCtx.ctx());
            sendEvent(sCtx.emitter(), EV_TOOL_RESULT, Map.of(
                    K_STEP_NO, sCtx.stepNo(), K_TOOL_CODE, "delegate:" + targetCode, K_SUMMARY, truncate(delegateOut, 400)));
        }
        persistStep(new StepSpec(sCtx.ctx().tenantId(), sCtx.run().getId(), sCtx.stepNo(), targetCode, ACTION_DELEGATE,
                null, "delegate_agent", toJson(Map.of("agent", targetCode, "task", task)),
                sha256(targetCode + task), null, truncate(delegateOut, 2000), "NONE",
                sCtx.tokens(), System.currentTimeMillis() - stepStart, sCtx.stepStartAt(), "NONE"));
        history.add("DELEGATE[" + targetCode + "] RESULT: " + delegateOut);
    }

    private boolean handleCallToolStep(LoopState state, List<ToolCallSpec> batchCalls,
                                       List<AiToolRegistry> allowedTools, StepExecCtx sCtx,
                                       String thought, long stepStart) {
        if (batchCalls.size() > 1 && batchCalls.stream().allMatch(c -> isReadTool(allowedTools, c.toolCode()))) {
            state.history.addAll(executeReadToolsConcurrently(batchCalls, allowedTools, sCtx));
            return false;
        }
        ToolCallSpec primary = batchCalls.get(0);
        String toolCode = primary.toolCode();
        Map<String, Object> toolArgs = primary.args();
        String argsJson = toJson(toolArgs);
        String argsHash = sha256(toolCode + argsJson);
        AiToolRegistry tool = allowedTools.stream().filter(t -> t.getCode().equals(toolCode)).findFirst().orElse(null);
        if (tool == null) {
            String denied = "工具 `" + toolCode + "` 不在当前已解锁白名单内或当前用户无权访问。";
            persistStep(new StepSpec(sCtx.ctx().tenantId(), sCtx.run().getId(), sCtx.stepNo(), state.agent.getCode(), STEP_TOOL_CALL,
                    null, toolCode, argsJson, argsHash, null, denied, "NONE",
                    sCtx.tokens(), System.currentTimeMillis() - stepStart, sCtx.stepStartAt(), "BLOCKED"));
            state.history.add("TOOL_DENIED[" + toolCode + "]: " + denied);
            return false;
        }
        if ("WRITE".equalsIgnoreCase(tool.getRiskLevel())) {
            pauseForApproval(state, tool, primary, sCtx, thought, stepStart);
            return true;
        }
        String toolName = tool.getName() != null ? tool.getName() : toolCode;
        sendEvent(sCtx.emitter(), EV_TOOL_CALL, Map.of(
                K_STEP_NO, sCtx.stepNo(), K_TOOL_CODE, toolCode, K_TOOL_NAME, toolName, "args", toolArgs));
        PlatformToolExecutor.ExecutionOutcome outcome = toolExecutor.executeWithOutcome(
                tool, toolArgs, sCtx.ctx(), sCtx.run().getTraceId(), null);
        String summary = outcome != null && outcome.summary() != null ? outcome.summary() : "{}";
        boolean wasTrimmed = outcome != null && outcome.trimmed();
        sendEvent(sCtx.emitter(), EV_TOOL_RESULT, Map.of(
                K_STEP_NO, sCtx.stepNo(), K_TOOL_CODE, toolCode, K_SUMMARY, truncate(summary, 400)));
        persistStep(new StepSpec(sCtx.ctx().tenantId(), sCtx.run().getId(), sCtx.stepNo(), state.agent.getCode(), STEP_TOOL_CALL,
                null, toolCode, argsJson, argsHash, null, summary, "NONE",
                sCtx.tokens(), System.currentTimeMillis() - stepStart, sCtx.stepStartAt(), wasTrimmed ? "TRIMMED" : "NONE"));
        state.history.add(TOOL_RESULT_PREFIX + toolCode + "]: " + summary);
        return false;
    }

    private void pauseForApproval(LoopState state, AiToolRegistry tool, ToolCallSpec primary,
                                  StepExecCtx sCtx, String thought, long stepStart) {
        String toolCode = primary.toolCode();
        String argsJson = toJson(primary.args());
        String argsHash = sha256(toolCode + argsJson);
        String idemKey = sCtx.run().getId() + ":" + sCtx.stepNo();
        AiAgentStep pending = persistStep(new StepSpec(sCtx.ctx().tenantId(), sCtx.run().getId(), sCtx.stepNo(),
                state.agent.getCode(), STEP_TOOL_CALL, null, toolCode, argsJson, argsHash, idemKey,
                "等待人工确认高危写操作", "PENDING", sCtx.tokens(), System.currentTimeMillis() - stepStart,
                sCtx.stepStartAt(), "NONE"));
        state.history.add(STEP_PREFIX + sCtx.stepNo() + " THOUGHT: " + thought + " -> 请求执行高危工具 " + toolCode);
        String snapStr = toJson(buildSnapshotMap(state.history, state.unlockedTools, state.kbId));
        AiAgentRun run = sCtx.run();
        run.setStatus(STATUS_WAITING_APPROVAL);
        run.setStepCount(sCtx.stepNo());
        run.setLastStepNo(sCtx.stepNo());
        run.setTotalTokens(state.totalTokens);
        run.setLatencyMs(System.currentTimeMillis() - state.startMs);
        run.setMessagesJson(snapStr);
        run.setCheckpointJson(snapStr);
        runMapper.updateRun(run);

        sendEvent(sCtx.emitter(), "approval_required", Map.of(
                K_RUN_ID, run.getId(), K_STEP_ID, pending.getId(), K_TOOL_CODE, tool.getCode(),
                K_TOOL_NAME, tool.getName(), "riskLevel", tool.getRiskLevel(), K_TOOL_ARGS, primary.args()));
        sendEvent(sCtx.emitter(), "done", Map.of(
                K_RUN_ID, run.getId(), K_STATUS, STATUS_WAITING_APPROVAL,
                K_STEP_COUNT, sCtx.stepNo(), K_TOTAL_TOKENS, state.totalTokens));
        completeEmitter(sCtx.emitter());
    }

    private void handleFinalAnswerStep(LoopState state, JsonNode decision, AiGatewayClient.ChatResult chatResult,
                                       StepExecCtx sCtx, long stepStart) {
        AiAgentRun run = state.run;
        String finalAnswer = extractFinalAnswer(decision, chatResult.content());
        persistStep(new StepSpec(sCtx.ctx().tenantId(), run.getId(), sCtx.stepNo(), state.agent.getCode(), "FINAL",
                null, null, null, null, null, truncate(finalAnswer, 1000), "NONE",
                chatResult.totalTokens(), System.currentTimeMillis() - stepStart, sCtx.stepStartAt(), "NONE"));

        run.setFinalAnswer(finalAnswer);
        run.setStatus(STATUS_COMPLETED);
        run.setStepCount(sCtx.stepNo());
        run.setLastStepNo(sCtx.stepNo());
        run.setTotalTokens(state.totalTokens);
        run.setLatencyMs(System.currentTimeMillis() - state.startMs);
        run.setCheckpointJson(toJson(buildSnapshotMap(state.history, state.unlockedTools, state.kbId)));
        runMapper.updateRun(run);

        resolveInterruptOutcome(state, decision, finalAnswer);

        emitTokens(sCtx.emitter(), finalAnswer);
        Map<String, Object> donePayload = new LinkedHashMap<>();
        donePayload.put(K_RUN_ID, run.getId());
        donePayload.put(K_STATUS, STATUS_COMPLETED);
        donePayload.put(K_STEP_COUNT, sCtx.stepNo());
        donePayload.put(K_TOTAL_TOKENS, state.totalTokens);
        donePayload.put("latencyMs", run.getLatencyMs());
        donePayload.put("responseType", state.responseType.name());
        if (state.actionPayload != null) {
            donePayload.put("actionPayload", state.actionPayload);
        }
        sendEvent(sCtx.emitter(), "done", donePayload);
        completeEmitter(sCtx.emitter());
        log.info("智能体运行完成: tenantId={}, runId={}, agent={}, steps={}, tokens={}, latencyMs={}, responseType={}",
                sCtx.ctx().tenantId(), run.getId(), state.agent.getCode(), sCtx.stepNo(), state.totalTokens,
                run.getLatencyMs(), state.responseType);
    }

    private void resolveInterruptOutcome(LoopState state, JsonNode decision, String finalAnswer) {
        if (!ROLE_SUPERVISOR.equalsIgnoreCase(state.agent.getRoleType())) {
            return;
        }
        String rawAction = normalizeAction(decision.path(K_ACTION).asText(""));
        String respType = decision.path("responseType").asText("").trim().toUpperCase();
        if (!"ASK_USER".equals(rawAction) && !"CLARIFY".equals(respType) && !"CONFIRM_REQUIRED".equals(respType)) {
            return;
        }
        JsonNode payloadNode = decision.path("actionPayload");
        if ("CONFIRM_REQUIRED".equals(respType)) {
            String actionCode = textOrFallback(payloadNode, decision, "actionCode", "");
            String actionName = textOrFallback(payloadNode, decision, "actionName", actionCode);
            String target = textOrFallback(payloadNode, decision, "target", "");
            String impact = textOrFallback(payloadNode, decision, "impact", "");
            String targetAgent = textOrFallback(payloadNode, decision, "targetAgent", "admin-ops-specialist");
            Map<String, Object> params = payloadNode.has("params") && payloadNode.get("params").isObject()
                    ? objectMapper.convertValue(payloadNode.get("params"), new TypeReference<>() {})
                    : new LinkedHashMap<>();
            state.responseType = AgentDtos.ResponseType.CONFIRM_REQUIRED;
            state.actionPayload = AgentDtos.ActionPayload.confirmRequired(actionCode, actionName, target, params, impact);
            if (pendingActionStore != null) {
                pendingActionStore.save(state.sessionId, new PendingAction(
                        PendingAction.Type.CONFIRM, targetAgent, actionCode, actionName, target,
                        params, null, finalAnswer, impact, System.currentTimeMillis()));
            }
            return;
        }
        // CLARIFY 分支：最多 2 个业务候选 + 1 个固定兜底项 OTHER
        List<AgentDtos.ClarifyOption> options = new ArrayList<>();
        List<PendingAction.ClarifyCandidate> candidates = new ArrayList<>();
        JsonNode arrNode = payloadNode.has("options") && payloadNode.get("options").isArray()
                ? payloadNode.get("options")
                : decision.path("candidates");
        if (arrNode != null && arrNode.isArray()) {
            int idx = 1;
            for (JsonNode item : arrNode) {
                if (options.size() >= 2) {
                    break;
                }
                String label = item.path("label").asText("").trim();
                if (label.isEmpty() || "OTHER".equalsIgnoreCase(item.path("id").asText("")) || label.startsWith("其他")) {
                    continue;
                }
                String optId = item.path("id").asText(String.valueOf(idx));
                String actCode = item.path("actionCode").asText(null);
                String tgtAgent = item.path("targetAgent").asText(null);
                Map<String, Object> slots = item.has("slots") && item.get("slots").isObject()
                        ? objectMapper.convertValue(item.get("slots"), new TypeReference<>() {})
                        : new LinkedHashMap<>();
                options.add(new AgentDtos.ClarifyOption(optId, label, actCode, tgtAgent, slots));
                candidates.add(new PendingAction.ClarifyCandidate(optId, label, actCode, tgtAgent, slots));
                idx++;
            }
        }
        options.add(AgentDtos.ClarifyOption.other());
        state.responseType = AgentDtos.ResponseType.CLARIFY;
        state.actionPayload = AgentDtos.ActionPayload.clarify(options);
        if (pendingActionStore != null) {
            pendingActionStore.save(state.sessionId, new PendingAction(
                    PendingAction.Type.CLARIFY, null, null, null, null,
                    null, candidates, state.run.getUserMessage(), null, System.currentTimeMillis()));
        }
    }

    private AgentDtos.ChatTurnResponse completeImmediateTurn(AiAgentRun run, AiAgent agent, SseEmitter emitter, String answer) {
        long latency = 1L;
        run.setFinalAnswer(answer);
        run.setStatus(STATUS_COMPLETED);
        run.setStepCount(0);
        run.setLastStepNo(0);
        run.setTotalTokens(0);
        run.setLatencyMs(latency);
        runMapper.updateRun(run);
        sendEvent(emitter, "meta", Map.of(K_RUN_ID, run.getId(), K_TRACE_ID, run.getTraceId(), "agentCode", agent.getCode()));
        emitTokens(emitter, answer);
        sendEvent(emitter, "done", Map.of(
                K_RUN_ID, run.getId(), K_STATUS, STATUS_COMPLETED,
                K_STEP_COUNT, 0, K_TOTAL_TOKENS, 0, "latencyMs", latency,
                "responseType", AgentDtos.ResponseType.ANSWER.name()));
        completeEmitter(emitter);
        return new AgentDtos.ChatTurnResponse(run.getId(), STATUS_COMPLETED, answer, AgentDtos.ResponseType.ANSWER, null);
    }

    private AgentDtos.ChatTurnResponse executeConfirmedAction(AiAgentRun run, AiAgent supervisor, Long kbId,
                                                              PendingAction pending, TenantContext.Ctx ctx, SseEmitter emitter) {
        long startMs = System.currentTimeMillis();
        sendEvent(emitter, "meta", Map.of(K_RUN_ID, run.getId(), K_TRACE_ID, run.getTraceId(), "agentCode", supervisor.getCode()));
        String confirmedTask = "[已获用户二次确认] 执行动作: " + pending.actionCode()
                + (pending.target() != null && !pending.target().isBlank() ? "，目标对象: " + pending.target() : "")
                + "，参数: " + toJson(pending.slots() != null ? pending.slots() : Map.of());
        String answer;
        AiAgent specialist = pending.targetAgent() != null && !pending.targetAgent().isBlank()
                ? agentMapper.findByCode(ctx.tenantId(), pending.targetAgent()) : null;
        if (specialist != null && Boolean.TRUE.equals(specialist.getEnabled())
                && "SPECIALIST".equalsIgnoreCase(specialist.getRoleType())) {
            sendEvent(emitter, EV_TOOL_CALL, Map.of(
                    K_STEP_NO, 1, K_TOOL_CODE, "delegate:" + specialist.getCode(), "args", Map.of("task", confirmedTask)));
            answer = runSubSpecialist(specialist, confirmedTask, kbId, ctx);
            sendEvent(emitter, EV_TOOL_RESULT, Map.of(
                    K_STEP_NO, 1, K_TOOL_CODE, "delegate:" + specialist.getCode(), K_SUMMARY, truncate(answer, 400)));
        } else {
            run.setUserMessage(confirmedTask);
            return executeLoopWithOutcome(run, supervisor, kbId, resolveSessionId(null, ctx, supervisor.getId()),
                    ctx, emitter, new AtomicBoolean(false), null);
        }
        long latency = System.currentTimeMillis() - startMs;
        run.setFinalAnswer(answer);
        run.setStatus(STATUS_COMPLETED);
        run.setStepCount(1);
        run.setLastStepNo(1);
        run.setTotalTokens(0);
        run.setLatencyMs(latency);
        runMapper.updateRun(run);
        emitTokens(emitter, answer);
        sendEvent(emitter, "done", Map.of(
                K_RUN_ID, run.getId(), K_STATUS, STATUS_COMPLETED,
                K_STEP_COUNT, 1, K_TOTAL_TOKENS, 0, "latencyMs", latency,
                "responseType", AgentDtos.ResponseType.ANSWER.name()));
        completeEmitter(emitter);
        return new AgentDtos.ChatTurnResponse(run.getId(), STATUS_COMPLETED, answer, AgentDtos.ResponseType.ANSWER, null);
    }

    private String resolveSessionId(String sessionId, TenantContext.Ctx ctx, Long agentId) {
        if (sessionId != null && !sessionId.isBlank()) {
            return sessionId.trim();
        }
        return ctx.tenantId() + ":" + ctx.userId() + ":" + agentId;
    }

    private static boolean isConfirmReply(String msg) {
        return CONFIRM_WORDS.contains(msg.trim());
    }

    private static boolean isCancelReply(String msg) {
        return CANCEL_WORDS.contains(msg.trim());
    }

    private static boolean isClarifyOtherReply(String msg) {
        String s = msg.trim();
        return "3".equals(s) || "其他".equals(s) || "OTHER".equalsIgnoreCase(s)
                || "其他（我来补充说明）".equals(s) || "其他（请补充说明）".equals(s);
    }

    private static PendingAction.ClarifyCandidate matchClarifyCandidate(String msg, List<PendingAction.ClarifyCandidate> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            return null;
        }
        String s = msg.trim();
        if ("1".equals(s) && !candidates.isEmpty()) {
            return candidates.get(0);
        }
        if ("2".equals(s) && candidates.size() >= 2) {
            return candidates.get(1);
        }
        for (PendingAction.ClarifyCandidate c : candidates) {
            if (s.equalsIgnoreCase(c.id()) || s.equalsIgnoreCase(c.label())
                    || (c.actionCode() != null && s.equalsIgnoreCase(c.actionCode()))) {
                return c;
            }
        }
        return null;
    }

    private static String textOrFallback(JsonNode primary, JsonNode secondary, String field, String def) {
        String v = primary != null ? primary.path(field).asText("").trim() : "";
        if (!v.isEmpty()) {
            return v;
        }
        String v2 = secondary != null ? secondary.path(field).asText("").trim() : "";
        return !v2.isEmpty() ? v2 : def;
    }

    private List<String> executeReadToolsConcurrently(List<ToolCallSpec> calls, List<AiToolRegistry> allowedTools,
                                                      StepExecCtx sCtx) {
        List<String> outputs = new ArrayList<>();
        long timeoutMs = Math.max(properties.getToolTimeoutMs(), 3000);
        try (ExecutorService vte = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<String>> futures = calls.stream()
                    .map(spec -> vte.submit(() -> executeSingleReadTool(spec, allowedTools, sCtx, calls.size())))
                    .toList();
            for (Future<String> f : futures) {
                try {
                    outputs.add(f.get(timeoutMs, TimeUnit.MILLISECONDS));
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    outputs.add("TOOL_RESULT[INTERRUPTED]: {\"status\":\"UNAVAILABLE\",\"hint\":\"并发工具被中断\"}");
                } catch (Exception ex) {
                    outputs.add("TOOL_RESULT[TIMEOUT]: {\"status\":\"UNAVAILABLE\",\"hint\":\"并发工具超时\"}");
                }
            }
        }
        return outputs;
    }

    private String executeSingleReadTool(ToolCallSpec spec, List<AiToolRegistry> allowedTools,
                                         StepExecCtx sCtx, int batchSize) {
        TenantContext.set(sCtx.ctx());
        long t0 = System.currentTimeMillis();
        try {
            AiToolRegistry tool = allowedTools.stream()
                    .filter(t -> t.getCode().equals(spec.toolCode()) && "READ".equalsIgnoreCase(t.getRiskLevel()))
                    .findFirst().orElse(null);
            if (tool == null) {
                return "TOOL_DENIED[" + spec.toolCode() + "]";
            }
            sendEvent(sCtx.emitter(), EV_TOOL_CALL, Map.of(
                    K_STEP_NO, sCtx.stepNo(), K_TOOL_CODE, spec.toolCode(),
                    K_TOOL_NAME, tool.getName(), "args", spec.args()));
            PlatformToolExecutor.ExecutionOutcome outcome = toolExecutor.executeWithOutcome(
                    tool, spec.args(), sCtx.ctx(), sCtx.run().getTraceId(), null);
            sendEvent(sCtx.emitter(), EV_TOOL_RESULT, Map.of(
                    K_STEP_NO, sCtx.stepNo(), K_TOOL_CODE, spec.toolCode(), K_SUMMARY, truncate(outcome.summary(), 400)));
            persistStep(new StepSpec(sCtx.ctx().tenantId(), sCtx.run().getId(), sCtx.stepNo(), sCtx.run().getAgentCode(),
                    STEP_TOOL_CALL, null, spec.toolCode(), toJson(spec.args()), sha256(spec.toolCode() + toJson(spec.args())),
                    null, outcome.summary(), "NONE", sCtx.tokens() / Math.max(batchSize, 1),
                    System.currentTimeMillis() - t0, sCtx.stepStartAt(), outcome.trimmed() ? "TRIMMED" : "NONE"));
            return TOOL_RESULT_PREFIX + spec.toolCode() + "]: " + outcome.summary();
        } finally {
            TenantContext.clear();
        }
    }

    private String resolveStepModel(AiAgent agent, int stepNo) {
        if (ROLE_SUPERVISOR.equalsIgnoreCase(agent.getRoleType()) && stepNo == 1
                && agent.getRouterModelAlias() != null && !agent.getRouterModelAlias().isBlank()) {
            return agent.getRouterModelAlias();
        }
        return agent.getModelAlias() != null && !agent.getModelAlias().isBlank() ? agent.getModelAlias() : "chat-default";
    }

    private String runSubSpecialist(AiAgent specialist, String task, Long kbId, TenantContext.Ctx ctx) {
        List<AiSkill> skills = skillMapper.listPublishedByAgent(ctx.tenantId(), specialist.getId());
        List<String> toolCodes = new ArrayList<>(agentMapper.listToolCodes(ctx.tenantId(), specialist.getId()));
        skills.forEach(s -> toolCodes.addAll(skillMapper.listToolCodes(ctx.tenantId(), s.getId())));
        List<AiToolRegistry> tools = resolvePermittedTools(new LinkedHashSet<>(toolCodes), ctx);

        StringBuilder subSys = new StringBuilder(specialist.getSystemPrompt());
        if (!skills.isEmpty()) {
            subSys.append("\n\nPublished Skills:\n");
            skills.forEach(s -> {
                subSys.append("\n## ").append(s.getCode()).append("\n")
                        .append(s.getDescription()).append('\n');
                if (s.getInstructionsMd() != null && !s.getInstructionsMd().isBlank()) {
                    subSys.append(s.getInstructionsMd()).append('\n');
                }
            });
        }
        subSys.append("\nAvailable Tools (all routed & authorized via Ontology):\n");
        tools.stream().filter(t -> isSubSpecialistTool(t, specialist.getCode()))
                .forEach(t -> subSys.append("- ").append(t.getCode()).append('(').append(t.getDescription())
                        .append(") | schema=").append(t.getInputSchemaJson()).append('\n'));
        if ("dw-data-specialist".equals(specialist.getCode())) {
            subSys.append("\n数据集查询强制流程：未提供 datasetId 时，先通过 ontology_action_dispatch(actionCode=dw_dataset_list) "
                    + "或 ontology_preview_objects(classCode=DwDataset) 发现当前用户可见的数据集；询问总数时直接读取清单的 total，"
                    + "无需选择单个数据集。按日期、指标或异常状态统计时，先依据数据集名称/摘要选择唯一匹配项，再读取推荐字段/字段语义，"
                    + "最后执行聚合查询。不得跳过发现步骤，不得以缺少内部 datasetId 为由让用户提供 ID；若多个数据集都匹配，"
                    + "请展示业务名称并询问用户选哪一个；若没有匹配的数据集，明确说明未找到并请用户补充业务范围。"
                    + "工具结果会在后续步骤中提供，必须据此继续推理；只根据工具真实结果作答。\n");
        }

        String traceId = UUID.randomUUID().toString();
        StringBuilder subtaskContext = new StringBuilder("Subtask: ").append(task);
        if (kbId != null) {
            subtaskContext.append(" (kbId=").append(kbId).append(')');
        }
        boolean successfulAggregateQuery = false;
        boolean latestDwReadFailed = false;
        String latestDwReadError = "";
        Set<String> visibleDatasetIds = Collections.emptySet();

        if ("dw-data-specialist".equals(specialist.getCode())) {
            AiToolRegistry dispatchTool = tools.stream()
                    .filter(t -> "ontology_action_dispatch".equals(t.getCode()))
                    .filter(t -> isSubSpecialistTool(t, specialist.getCode()))
                    .findFirst().orElse(null);
            if (dispatchTool == null) {
                return "当前账号没有访问数仓数据集清单的权限，暂时无法完成查询。";
            }
            Map<String, Object> discoveryArgs = Map.of(
                    "actionCode", "dw_dataset_list",
                    "params", Map.of("pageNum", 1, "pageSize", 100));
            String discoveryResult = toolExecutor.execute(
                    dispatchTool, discoveryArgs, ctx, "sub-" + specialist.getCode());
            if (isSubSpecialistToolFailure(discoveryResult)) {
                return "读取当前可见的数据集清单失败，暂时无法完成查询。请稍后重试；本次没有生成统计结果。";
            }
            visibleDatasetIds = extractVisibleDatasetIds(discoveryResult);
            subtaskContext.append("\n\n强制预检：系统已成功读取当前可见的数据集清单。只可基于以下实际结果继续：\n")
                    .append(truncate(discoveryResult, 12000));
            if (isDatasetCountQuestion(task)) {
                Long total = findLongField(parseToolResult(discoveryResult), "total");
                if (total != null) {
                    return "当前可见的数据集共 " + total + " 个。";
                }
                return "已读取数据集清单，但响应中没有可验证的总数，因此无法给出可靠数量。";
            }
        }

        int configuredSteps = specialist.getMaxSteps() != null ? specialist.getMaxSteps() : DEFAULT_MAX_STEPS;
        int maxToolCalls = Math.min(Math.max(configuredSteps, 1), MAX_SUB_SPECIALIST_TOOL_CALLS);
        int toolCalls = 0;

        while (true) {
            AiGatewayClient.ChatResult result = aiGatewayClient.chat(
                    ctx.tenantId(), traceId, "agent-delegate",
                    specialist.getModelAlias(), subSys.toString(), subtaskContext.toString(), REACT_JSON_SCHEMA);
            JsonNode node = parseDecision(result.content());
            String action = normalizeAction(node.path(K_ACTION).asText());
            if (ACTION_CALL_TOOL.equals(action)) {
                if (toolCalls >= maxToolCalls) {
                    return summarizeSubSpecialistAtLimit(specialist, ctx.tenantId(), traceId, subSys.toString(),
                            subtaskContext.toString(), task, successfulAggregateQuery,
                            latestDwReadFailed, latestDwReadError);
                }

                String toolCode = node.path(K_TOOL_CODE).asText("");
                AiToolRegistry tool = tools.stream()
                        .filter(t -> t.getCode().equals(toolCode) && isSubSpecialistTool(t, specialist.getCode()))
                        .findFirst().orElse(null);
                Map<String, Object> args = objectMapper.convertValue(node.path(K_TOOL_ARGS), new TypeReference<>() {});
                if (args == null) {
                    args = Collections.emptyMap();
                }

                String validationError = tool == null
                        ? "请求的工具不在当前智能体的授权工具列表中。请仅使用系统提示中列出的工具。"
                        : validateSubSpecialistToolArgs(specialist.getCode(), toolCode, args, visibleDatasetIds);
                String toolOut = validationError != null
                        ? "{\"status\":\"INVALID_ARGUMENT\",\"message\":" + toJson(validationError) + "}"
                        : toolExecutor.execute(tool, args, ctx, "sub-" + specialist.getCode());
                toolCalls++;
                if ("dw-data-specialist".equals(specialist.getCode())
                        && "ontology_action_dispatch".equals(toolCode)) {
                    String actionCode = String.valueOf(args.getOrDefault("actionCode", "")).trim();
                    boolean failed = isSubSpecialistToolFailure(toolOut);
                    if (DW_READ_ACTION_CODES.contains(actionCode)) {
                        latestDwReadFailed = failed;
                        latestDwReadError = failed ? summarizeToolFailure(toolOut) : "";
                    }
                    if ("dw_dataset_query".equals(actionCode)) {
                        boolean hasAggregateResult = !failed && hasDwAggregateResult(toolOut);
                        latestDwReadFailed = !hasAggregateResult;
                        latestDwReadError = hasAggregateResult ? ""
                                : failed ? summarizeToolFailure(toolOut) : "查询响应未包含可验证的聚合结果";
                        if (hasAggregateResult) {
                            successfulAggregateQuery = true;
                        }
                    }
                } else if ("dw-data-specialist".equals(specialist.getCode())
                        && "ontology_preview_objects".equals(toolCode)) {
                    boolean failed = isSubSpecialistToolFailure(toolOut);
                    latestDwReadFailed = failed;
                    latestDwReadError = failed ? summarizeToolFailure(toolOut) : "";
                    if (!failed && isAggregatePreviewArgs(args) && hasDwAggregateResult(toolOut)) {
                        successfulAggregateQuery = true;
                    }
                }
                subtaskContext.append("\n\nTool[").append(toolCode).append("] result:\n")
                        .append(truncate(toolOut, 4000));
                continue;
            }

            String answer = node.path(K_FINAL_ANSWER).asText("");
            if (!answer.isBlank()) {
                if ("dw-data-specialist".equals(specialist.getCode())) {
                    if ("ASK_USER".equals(action)) {
                        return answer;
                    }
                    if (isDateBasedExceptionCountQuestion(task) && !successfulAggregateQuery) {
                        return latestDwReadFailed
                                ? "异常数据查询未成功（" + latestDwReadError + "），因此不能确认数量。本次没有返回 0 条作为查询结果。"
                                : "尚未取得异常数据的成功聚合查询结果，因此不能确认数量。本次没有生成统计数字。";
                    }
                    if (latestDwReadFailed) {
                        return "最近一次数仓查询未成功（" + latestDwReadError
                                + "），因此不能把模型生成的数字当作查询结果。请重试或缩小查询范围。";
                    }
                }
                return answer;
            }
            String fallback = node.path("thought").asText("");
            return fallback.isBlank() ? "子智能体未能完成工具执行，请重试或换个问法。" : fallback;
        }
    }

    private String summarizeSubSpecialistAtLimit(AiAgent specialist, long tenantId, String traceId,
                                                  String systemPrompt, String context, String task,
                                                  boolean successfulAggregateQuery, boolean latestDwReadFailed,
                                                  String latestDwReadError) {
        String boundedPrompt = context + "\n\n本次工具调用已达到安全上限。请只基于上方已返回的工具结果回答用户；"
                + "若证据不足，请明确说明还缺少什么信息，不要再请求调用工具，也不要猜测数据。";
        AiGatewayClient.ChatResult result = aiGatewayClient.chat(
                tenantId, traceId, "agent-delegate-summary",
                specialist.getModelAlias(), systemPrompt, boundedPrompt, REACT_JSON_SCHEMA);
        JsonNode decision = parseDecision(result.content());
        String answer = decision.path(K_FINAL_ANSWER).asText("");
        if (!answer.isBlank()) {
            if ("dw-data-specialist".equals(specialist.getCode())) {
                if (isDateBasedExceptionCountQuestion(task) && !successfulAggregateQuery) {
                    return latestDwReadFailed
                            ? "异常数据查询未成功（" + latestDwReadError + "），因此不能确认数量。本次没有返回 0 条作为查询结果。"
                            : "查询步骤已达到安全上限，且尚未取得异常数据的成功聚合查询结果，因此不能确认数量。";
                }
                if (latestDwReadFailed) {
                    return "最近一次数仓查询未成功（" + latestDwReadError
                            + "），因此不能把模型生成的数字当作查询结果。请重试或缩小查询范围。";
                }
            }
            return answer;
        }
        return "查询步骤已达到安全上限，尚无法基于已取得的数据得出可靠结果。请缩小查询范围后重试。";
    }

    private String validateSubSpecialistToolArgs(String specialistCode, String toolCode,
                                                 Map<String, Object> args, Set<String> visibleDatasetIds) {
        if ("ontology_preview_objects".equals(toolCode)
                && !"dw-data-specialist".equals(specialistCode)
                && String.valueOf(args.getOrDefault("classCode", "")).isBlank()) {
            return "ontology_preview_objects 缺少 classCode。请提供已知本体类编码后再调用。";
        }
        if ("ontology_preview_objects".equals(toolCode)
                && "dw-data-specialist".equals(specialistCode)
                && String.valueOf(args.getOrDefault("classCode", "")).isBlank()) {
            return "ontology_preview_objects 缺少 classCode。数仓查询请先使用系统提供的数据集清单，并优先通过 dw_dataset_query 执行聚合。";
        }
        if ("ontology_action_dispatch".equals(toolCode)) {
            String actionCode = String.valueOf(args.getOrDefault("actionCode", "")).trim();
            if ("dw-data-specialist".equals(specialistCode) && !DW_READ_ACTION_CODES.contains(actionCode)) {
                return "数仓专家仅允许经本体执行已登记的数据集只读查询动作。";
            }
            if ("dw_dataset_query".equals(actionCode) && !hasDatasetId(actionParams(args))) {
                return "dw_dataset_query 缺少 datasetId。请先通过 dw_dataset_list 或 ontology_preview_objects(classCode=DwDataset)"
                        + "发现当前用户可见的数据集，再选择匹配的数据集继续查询；不要要求用户提供内部 datasetId。";
            }
            if (Set.of("dw_dataset_fields", "dw_dataset_digest", "dw_dataset_schema", "dw_dataset_recommend")
                    .contains(actionCode) && !hasDatasetId(actionParams(args))) {
                return actionCode + " 缺少 datasetId。请先发现当前用户可见的数据集并匹配业务名称后继续。";
            }
            if (Set.of("dw_dataset_query", "dw_dataset_fields", "dw_dataset_digest", "dw_dataset_schema",
                    "dw_dataset_recommend").contains(actionCode)
                    && !isVisibleDatasetId(actionParams(args), visibleDatasetIds)) {
                return actionCode + " 的 datasetId 不在本次已发现的当前用户可见数据集清单中。"
                        + "请从清单选择数据集，或先澄清业务范围；本次未执行该数据集操作。";
            }
        }
        if ("dw_ai_query".equals(toolCode) || "dw_ai_recommend".equals(toolCode)
                || "dw_ai_schema".equals(toolCode) || "dw_ai_digest".equals(toolCode)) {
            if (!hasDatasetId(args)) {
                return toolCode + " 缺少 datasetId。请先发现当前用户可见的数据集并选择匹配项后继续。";
            }
            if (!isVisibleDatasetId(args, visibleDatasetIds)) {
                return toolCode + " 的 datasetId 不在本次已发现的当前用户可见数据集清单中。"
                        + "请从清单选择数据集，或先澄清业务范围；本次未执行该数据集操作。";
            }
        }
        return null;
    }

    private Set<String> extractVisibleDatasetIds(String datasetListResult) {
        JsonNode records = findFieldNode(parseToolResult(datasetListResult), "records");
        if (records == null || !records.isArray()) {
            return Collections.emptySet();
        }
        Set<String> visibleIds = new LinkedHashSet<>();
        for (JsonNode record : records) {
            JsonNode id = record.path("id");
            if (id.isIntegralNumber() && id.canConvertToLong() && id.longValue() > 0) {
                visibleIds.add(String.valueOf(id.longValue()));
            } else if (id.isTextual() && !id.asText().isBlank()) {
                String normalizedId = normalizeDatasetId(id.asText());
                if (normalizedId != null) {
                    visibleIds.add(normalizedId);
                }
            }
        }
        return Collections.unmodifiableSet(visibleIds);
    }

    private boolean isVisibleDatasetId(Map<?, ?> args, Set<String> visibleDatasetIds) {
        return visibleDatasetIds.contains(normalizeDatasetId(args.get("datasetId")));
    }

    private String normalizeDatasetId(Object rawDatasetId) {
        if (rawDatasetId == null) {
            return null;
        }
        String value = String.valueOf(rawDatasetId).trim();
        if (value.isEmpty() || !value.chars().allMatch(Character::isDigit)) {
            return null;
        }
        try {
            long numericId = Long.parseLong(value);
            return numericId > 0 ? String.valueOf(numericId) : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private boolean isAggregatePreviewArgs(Map<String, Object> args) {
        Object classCode = args.get("classCode");
        Object metrics = args.get("metrics");
        return classCode != null && !String.valueOf(classCode).isBlank()
                && metrics instanceof List<?> metricList && !metricList.isEmpty();
    }

    private boolean hasDwAggregateResult(String toolResult) {
        if (isSubSpecialistToolFailure(toolResult)) {
            return false;
        }
        JsonNode root = parseToolResult(toolResult);
        JsonNode records = findFieldNode(root, "records");
        return (records != null && records.isArray()) || findLongField(root, "total") != null;
    }

    private JsonNode findFieldNode(JsonNode node, String fieldName) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        JsonNode value = node.get(fieldName);
        if (value != null) {
            return value;
        }
        if (node.isContainerNode()) {
            for (JsonNode child : node) {
                JsonNode found = findFieldNode(child, fieldName);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private JsonNode parseToolResult(String toolResult) {
        try {
            return objectMapper.readTree(toolResult == null ? "{}" : toolResult);
        } catch (Exception ignored) {
            return objectMapper.createObjectNode();
        }
    }

    private Long findLongField(JsonNode node, String fieldName) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        JsonNode value = node.get(fieldName);
        if (value != null && value.isNumber() && value.canConvertToLong()) {
            return value.longValue();
        }
        if (value != null && value.isTextual()) {
            try {
                return Long.parseLong(value.asText());
            } catch (NumberFormatException ignored) {
                // Continue searching nested response envelopes.
            }
        }
        if (node.isContainerNode()) {
            for (JsonNode child : node) {
                Long found = findLongField(child, fieldName);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private boolean isSubSpecialistToolFailure(String toolResult) {
        JsonNode root = parseToolResult(toolResult);
        if (!root.isObject()) {
            return true;
        }
        return containsToolFailure(root);
    }

    private boolean containsToolFailure(JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return false;
        }
        if (node.isObject()) {
            String status = node.path("status").asText("").trim().toUpperCase();
            if (Set.of("INVALID_ARGUMENT", "UNAVAILABLE", "ERROR", "FAILED", "FAILURE", "DEGRADED")
                    .contains(status)) {
                return true;
            }
            if (node.path("degraded").asBoolean(false)) {
                return true;
            }
            JsonNode error = node.get("error");
            if (error != null && !error.isNull() && !error.asText("").isBlank()) {
                return true;
            }
            JsonNode code = node.get("code");
            if (code != null && code.isNumber() && code.intValue() != 200) {
                return true;
            }
            var fields = node.fields();
            while (fields.hasNext()) {
                if (containsToolFailure(fields.next().getValue())) {
                    return true;
                }
            }
        } else if (node.isArray()) {
            for (JsonNode child : node) {
                if (containsToolFailure(child)) {
                    return true;
                }
            }
        }
        return false;
    }

    private String summarizeToolFailure(String toolResult) {
        JsonNode root = parseToolResult(toolResult);
        String message = findTextField(root, "message");
        if (message.isBlank()) {
            message = findTextField(root, "error");
        }
        if (message.isBlank()) {
            message = findTextField(root, "degradeReason");
        }
        return message.isBlank() ? "下游工具返回失败状态" : truncate(message, 240);
    }

    private String findTextField(JsonNode node, String fieldName) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return "";
        }
        JsonNode value = node.get(fieldName);
        if (value != null && value.isTextual() && !value.asText().isBlank()) {
            return value.asText();
        }
        if (node.isContainerNode()) {
            for (JsonNode child : node) {
                String found = findTextField(child, fieldName);
                if (!found.isBlank()) {
                    return found;
                }
            }
        }
        return "";
    }

    private boolean isDatasetCountQuestion(String task) {
        if (task == null || !(task.contains("数据集") || task.toLowerCase().contains("dataset"))) {
            return false;
        }
        return task.contains("多少") || task.contains("总数") || task.contains("几个")
                || task.contains("数量") || task.contains("几条") || task.contains("总共");
    }

    private boolean isDateBasedExceptionCountQuestion(String task) {
        if (task == null || !task.contains("异常")) {
            return false;
        }
        return task.matches("(?s).*(?:\\d{1,2}月\\d{1,2}日|\\d{4}[-/]\\d{1,2}[-/]\\d{1,2}|今天|昨天|前天|本周|上周).*" )
                && (task.contains("多少") || task.contains("数量") || task.contains("几条")
                || task.contains("统计") || task.contains("总数"));
    }

    private Map<?, ?> actionParams(Map<String, Object> args) {
        Object params = args.get("params");
        return params instanceof Map<?, ?> paramMap ? paramMap : args;
    }

    private boolean hasDatasetId(Map<?, ?> args) {
        Object datasetId = args.get("datasetId");
        if (datasetId instanceof Number number) {
            return number.longValue() > 0;
        }
        return datasetId instanceof String value && !value.isBlank();
    }

    private static boolean isSubSpecialistTool(AiToolRegistry tool, String specialistCode) {
        if (tool == null) {
            return false;
        }
        if ("dw-data-specialist".equals(specialistCode)) {
            return DW_ONTOLOGY_TOOL_CODES.contains(tool.getCode())
                    && ("READ".equalsIgnoreCase(tool.getRiskLevel())
                    || "ontology_action_dispatch".equals(tool.getCode()));
        }
        // ontology_action_dispatch is HIGH risk. Only the data-warehouse specialist
        // gets the explicit read-action exception above; other specialists remain
        // restricted to READ tools and must not inherit the dispatch capability.
        return "READ".equalsIgnoreCase(tool.getRiskLevel());
    }

    private record ToolCallSpec(String toolCode, Map<String, Object> args) {}

    private List<ToolCallSpec> extractToolCalls(JsonNode decision, Long kbId) {
        List<ToolCallSpec> result = new ArrayList<>();
        JsonNode arrayNode = decision.get(K_TOOL_CALLS);
        if (arrayNode != null && arrayNode.isArray() && !arrayNode.isEmpty()) {
            for (JsonNode item : arrayNode) {
                addToolCallIfPresent(result, item.path(K_TOOL_CODE).asText(""), item.path(K_TOOL_ARGS), kbId);
            }
            return result;
        }
        addToolCallIfPresent(result, decision.path(K_TOOL_CODE).asText(""), decision.path(K_TOOL_ARGS), kbId);
        return result;
    }

    private void addToolCallIfPresent(List<ToolCallSpec> result, String code, JsonNode argsNode, Long kbId) {
        if (code == null || code.isBlank()) {
            return;
        }
        Map<String, Object> args = objectMapper.convertValue(argsNode, new TypeReference<>() {});
        if (args == null) {
            args = new LinkedHashMap<>();
        }
        if (kbId != null && !args.containsKey("kbId") && code.startsWith("kb_")) {
            args.put("kbId", kbId);
        }
        result.add(new ToolCallSpec(code, args));
    }

    private boolean isReadTool(List<AiToolRegistry> allowedTools, String code) {
        return allowedTools.stream().anyMatch(t -> t.getCode().equals(code) && "READ".equalsIgnoreCase(t.getRiskLevel()));
    }

    private String normalizeAction(String raw) {
        if (raw == null) return ACTION_FINAL_ANSWER;
        return switch (raw.trim().toLowerCase()) {
            case "load_skill" -> "LOAD_SKILL";
            case "call_tool" -> ACTION_CALL_TOOL;
            case "delegate_agent", "delegate" -> ACTION_DELEGATE;
            case "ask_user" -> "ASK_USER";
            default -> ACTION_FINAL_ANSWER;
        };
    }

    private List<AiToolRegistry> resolvePermittedTools(Set<String> candidateCodes, TenantContext.Ctx ctx) {
        if (candidateCodes == null || candidateCodes.isEmpty()) {
            return Collections.emptyList();
        }
        return toolMapper.listByCodes(new ArrayList<>(candidateCodes)).stream()
                .filter(t -> ctx.hasPermissionOrAdmin(t.getRequiredPerm()))
                .toList();
    }

    private String buildSystemPrompt(AiAgent agent, List<AiSkill> skills, List<AiToolRegistry> tools, long tenantId) {
        StringBuilder sb = new StringBuilder();
        sb.append(agent.getSystemPrompt()).append("\n\n");
        sb.append("You are running in a ReAct JSON orchestration loop. Respond strictly with a JSON instance (NEVER echo the JSON Schema wrapper with type/properties/required).\n");
        sb.append("When action is FINAL_ANSWER or ASK_USER, set finalAnswer to a clear human-readable Markdown string (never a JSON object or raw ReAct envelope).\n");
        if (ROLE_SUPERVISOR.equalsIgnoreCase(agent.getRoleType())) {
            sb.append("When clarifying ambiguous/confusable intent: set action='ASK_USER', responseType='CLARIFY', finalAnswer='...', and actionPayload={'options':[{'id':'1','label':'...','actionCode':'...','targetAgent':'...'},{'id':'2','label':'...','actionCode':'...','targetAgent':'...'}]}.\n");
            sb.append("When requesting high-risk confirmation: set action='ASK_USER', responseType='CONFIRM_REQUIRED', finalAnswer='...', and actionPayload={'actionCode':'...','actionName':'...','target':'...','params':{},'impact':'...','targetAgent':'...'}.\n");
        }
        if (!skills.isEmpty()) {
            sb.append("Available Skills (Progressive Disclosure - call load_skill with skillCode to read SOP & unlock bound tools):\n");
            for (AiSkill skill : skills) {
                sb.append("- ").append(skill.getCode()).append(" (").append(skill.getName()).append("): ")
                        .append(skill.getDescription()).append('\n');
            }
        }
        if (!tools.isEmpty()) {
            sb.append("Unlocked Tools (use call_tool or toolCalls array for parallel READ calls):\n");
            for (AiToolRegistry tool : tools) {
                sb.append("- ").append(tool.getCode()).append(" [").append(tool.getRiskLevel()).append("]: ")
                        .append(tool.getDescription()).append(" | schema=").append(tool.getInputSchemaJson()).append('\n');
            }
        }
        if (ROLE_SUPERVISOR.equalsIgnoreCase(agent.getRoleType())) {
            List<AiAgent> specialists = agentMapper.listEnabledSpecialists(tenantId);
            if (!specialists.isEmpty()) {
                sb.append("Specialist Agents (call DELEGATE with delegateAgentCode and delegateTask):\n");
                for (AiAgent sp : specialists) {
                    sb.append("- ").append(sp.getCode()).append(" (").append(sp.getName()).append("): ")
                            .append(sp.getDescription()).append('\n');
                }
            }
        }
        return sb.toString();
    }

    private void saveCheckpoint(AiAgentRun run, int stepNo, int totalTokens, long startMs,
                                List<String> history, Set<String> unlockedTools, Long kbId) {
        run.setStepCount(stepNo);
        run.setLastStepNo(stepNo);
        run.setTotalTokens(totalTokens);
        run.setLatencyMs(System.currentTimeMillis() - startMs);
        run.setCheckpointJson(toJson(buildSnapshotMap(history, unlockedTools, kbId)));
        runMapper.updateRun(run);
    }

    private Map<String, Object> buildSnapshotMap(List<String> history, Set<String> unlockedTools, Long kbId) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("history", history);
        snapshot.put(K_UNLOCKED_TOOLS, new ArrayList<>(unlockedTools));
        if (kbId != null) {
            snapshot.put("kbId", kbId);
        }
        return snapshot;
    }

    private void finishAborted(AiAgentRun run, long startMs, int stepNo, int totalTokens, String reason, SseEmitter emitter) {
        String partial = "【任务熔断】" + reason + "。可查看右侧执行轨迹了解已完成步骤。";
        run.setStatus(STATUS_ABORTED);
        run.setStepCount(stepNo);
        run.setLastStepNo(stepNo);
        run.setTotalTokens(totalTokens);
        run.setLatencyMs(System.currentTimeMillis() - startMs);
        run.setErrorMessage(reason);
        run.setFinalAnswer(partial);
        runMapper.updateRun(run);
        emitTokens(emitter, partial);
        sendEvent(emitter, "done", Map.of(K_RUN_ID, run.getId(), K_STATUS, STATUS_ABORTED, K_STEP_COUNT, stepNo, K_TOTAL_TOKENS, totalTokens, "reason", reason));
        completeEmitter(emitter);
        log.warn("智能体运行熔断中止: tenantId={}, runId={}, reason={}, steps={}",
                run.getTenantId(), run.getId(), reason, stepNo);
    }

    private AiAgentStep persistStep(StepSpec spec) {
        AiAgentStep step = new AiAgentStep();
        step.setId(idGenerator.nextId());
        step.setTenantId(spec.tenantId());
        step.setRunId(spec.runId());
        step.setStepNo(spec.stepNo());
        step.setAgentCode(spec.agentCode());
        step.setStepType(spec.stepType());
        step.setSkillCode(spec.skillCode());
        step.setToolCode(spec.toolCode());
        step.setToolArgsJson(spec.toolArgsJson());
        step.setArgsHash(spec.argsHash());
        step.setIdempotencyKey(spec.idempotencyKey());
        step.setToolResultSummary(spec.summary());
        step.setApprovalStatus(spec.approvalStatus());
        step.setTokensUsed(spec.tokens());
        step.setLatencyMs(spec.latencyMs());
        step.setStartedAt(spec.startedAt());
        step.setFinishedAt(LocalDateTime.now(ZoneId.systemDefault()));
        step.setGuardrailAction(spec.guardrailAction());
        runMapper.insertStep(step);
        return step;
    }

    private String sha256(String input) {
        if (input == null) return "";
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (Exception e) {
            return String.valueOf(input.hashCode());
        }
    }

    private JsonNode parseDecision(String raw) {
        if (raw == null || raw.isBlank()) {
            return objectMapper.createObjectNode().put(K_ACTION, ACTION_FINAL_ANSWER).put(K_FINAL_ANSWER, "");
        }
        String cleaned = raw.trim();
        if (cleaned.startsWith("```")) {
            int firstNl = cleaned.indexOf('\n');
            int lastFence = cleaned.lastIndexOf("```");
            if (firstNl > 0 && lastFence > firstNl) {
                cleaned = cleaned.substring(firstNl + 1, lastFence).trim();
            }
        }
        try {
            JsonNode node = objectMapper.readTree(cleaned);
            if (node.isObject() && "object".equalsIgnoreCase(node.path("type").asText(""))
                    && node.has("properties") && node.get("properties").isObject()) {
                node = node.get("properties");
            }
            return node;
        } catch (Exception e) {
            return objectMapper.createObjectNode().put(K_ACTION, ACTION_FINAL_ANSWER).put(K_FINAL_ANSWER, raw);
        }
    }

    private String extractFinalAnswer(JsonNode decision, String rawContent) {
        if (decision == null || decision.isMissingNode() || decision.isNull()) {
            return rawContent == null ? "" : rawContent;
        }
        JsonNode finalNode = decision.path(K_FINAL_ANSWER);
        if (finalNode.isTextual() && !finalNode.asText().isBlank()) {
            return finalNode.asText();
        }
        if (finalNode.isObject() || finalNode.isArray()) {
            try {
                return "```json\n" + objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(finalNode) + "\n```";
            } catch (Exception ignored) {
                return finalNode.toString();
            }
        }
        for (String fallbackKey : List.of("question", "answer", "message", "content", "thought")) {
            JsonNode alt = decision.path(fallbackKey);
            if (alt.isTextual() && !alt.asText().isBlank()) {
                return alt.asText();
            }
        }
        return rawContent == null ? "" : rawContent;
    }

    private Map<String, Object> parseJsonMap(String json) {
        if (json == null || json.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception e) {
            return new LinkedHashMap<>();
        }
    }

    private String toJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return "{}";
        }
    }

    private void emitTokens(SseEmitter emitter, String text) {
        if (emitter == null || text == null || text.isEmpty()) {
            return;
        }
        int chunkSize = 24;
        for (int i = 0; i < text.length(); i += chunkSize) {
            int end = Math.min(i + chunkSize, text.length());
            sendEvent(emitter, "token", Map.of("delta", text.substring(i, end)));
        }
    }

    private void sendEvent(SseEmitter emitter, String eventName, Object data) {
        if (emitter == null) {
            return;
        }
        try {
            emitter.send(SseEmitter.event().name(eventName).data(data));
        } catch (IOException e) {
            log.debug("SSE 推送中断: event={}, err={}", eventName, e.getMessage());
        }
    }

    private void completeEmitter(SseEmitter emitter) {
        if (emitter != null) {
            try {
                emitter.complete();
            } catch (Exception ex) {
                log.debug("完成 SSE 推送忽略异常: {}", ex.getMessage());
            }
        }
    }

    private String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() > max ? s.substring(0, max) : s;
    }

    /**
     * 接收 Ontology Action 调度，按 X-Idempotency-Key 幂等防重并委托 PlatformToolExecutor 执行。
     */
    public Map<String, Object> dispatchAction(AgentDtos.DispatchActionReq req, String idempotencyKey) {
        TenantContext.Ctx ctx = TenantContext.require();
        String normalizedKey = idempotencyKey == null || idempotencyKey.isBlank() ? null : idempotencyKey.trim();
        if (normalizedKey != null) {
            AiAgentStep existing = runMapper.findByIdempotencyKey(ctx.tenantId(), normalizedKey);
            if (existing != null) {
                Map<String, Object> replay = new LinkedHashMap<>();
                replay.put(K_RUN_ID, existing.getRunId());
                replay.put(K_STEP_ID, existing.getId());
                replay.put("idempotentReplay", true);
                replay.put(K_STATUS, STATUS_COMPLETED);
                replay.put("result", parseSummaryOrRaw(existing.getToolResultSummary()));
                return replay;
            }
        }

        String targetType = req.targetType().trim().toUpperCase();
        String targetCode = req.targetCode().trim();
        if ("SKILL".equals(targetType)) {
            return dispatchSkillAction(ctx, targetCode, req.params(), normalizedKey);
        }
        if (!"TOOL".equals(targetType)) {
            throw new BusinessException(400, "不支持的 targetType: " + targetType);
        }
        AiToolRegistry tool = toolMapper.findByCode(targetCode);
        if (tool == null || !Boolean.TRUE.equals(tool.getEnabled())) {
            throw new BusinessException(404, "目标工具不存在或已停用: " + targetCode);
        }
        if (!hasToolPermission(tool, ctx.aclRoles())) {
            throw new BusinessException(403, "缺少执行工具所需权限: " + tool.getRequiredPerm());
        }

        long startedMs = System.currentTimeMillis();
        LocalDateTime startedAt = LocalDateTime.now(ZoneId.systemDefault());
        String traceId = UUID.randomUUID().toString().replace("-", "");
        AiAgentRun run = new AiAgentRun();
        run.setId(idGenerator.nextId());
        run.setTenantId(ctx.tenantId());
        run.setUserId(ctx.userId());
        run.setTraceId(traceId);
        run.setAgentId(0L);
        run.setAgentCode("ONTOLOGY_ACTION");
        run.setAgentName("Ontology Action Dispatch");
        run.setUserMessage(targetType + ":" + targetCode);
        run.setStatus(STATUS_RUNNING);
        run.setStepCount(1);
        run.setLastStepNo(1);
        run.setTotalTokens(0);
        run.setLatencyMs(0L);
        runMapper.insertRun(run);

        PlatformToolExecutor.ExecutionOutcome outcome = toolExecutor.executeWithOutcome(
                tool, req.params(), ctx, traceId, normalizedKey);
        long elapsedMs = Math.max(1L, System.currentTimeMillis() - startedMs);

        AiAgentStep step = new AiAgentStep();
        step.setId(idGenerator.nextId());
        step.setTenantId(ctx.tenantId());
        step.setRunId(run.getId());
        step.setStepNo(1);
        step.setAgentCode("ONTOLOGY_ACTION");
        step.setStepType(ACTION_CALL_TOOL);
        step.setSkillCode("SKILL".equals(targetType) ? targetCode : null);
        step.setToolCode(tool.getCode());
        step.setToolArgsJson(toJson(req.params()));
        step.setArgsHash("");
        step.setIdempotencyKey(normalizedKey);
        step.setToolResultSummary(truncate(outcome.summary(), 4000));
        step.setApprovalStatus(STATUS_APPROVED);
        step.setTokensUsed(0);
        step.setLatencyMs(elapsedMs);
        step.setStartedAt(startedAt);
        step.setFinishedAt(LocalDateTime.now(ZoneId.systemDefault()));
        step.setGuardrailAction("ALLOW");
        runMapper.insertStep(step);

        run.setStatus(outcome.unavailable() ? "FAILED" : STATUS_COMPLETED);
        run.setFinalAnswer(truncate(outcome.summary(), 4000));
        run.setLatencyMs(elapsedMs);
        run.setErrorMessage(outcome.unavailable() ? "下游工具调用失败" : null);
        runMapper.updateRun(run);

        if (outcome.unavailable()) {
            throw new BusinessException(502, "下游工具执行失败: " + outcome.summary());
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put(K_RUN_ID, run.getId());
        result.put(K_STEP_ID, step.getId());
        result.put(K_TRACE_ID, traceId);
        result.put("idempotentReplay", false);
        result.put(K_STATUS, STATUS_COMPLETED);
        result.put("result", parseSummaryOrRaw(outcome.summary()));
        return result;
    }

    private Map<String, Object> dispatchSkillAction(TenantContext.Ctx ctx,
                                                      String skillCode,
                                                      Map<String, Object> params,
                                                      String normalizedKey) {
        AiSkill skill = skillMapper.findByCode(ctx.tenantId(), skillCode);
        if (skill == null || !"PUBLISHED".equalsIgnoreCase(skill.getStatus())) {
            throw new BusinessException(404, "Skill 不存在或未发布: " + skillCode);
        }
        List<String> boundCodes = skillMapper.listToolCodes(ctx.tenantId(), skill.getId());
        List<AiToolRegistry> boundTools = (boundCodes == null || boundCodes.isEmpty())
                ? List.of()
                : toolMapper.listByCodes(boundCodes).stream()
                        .filter(t -> Boolean.TRUE.equals(t.getEnabled()))
                        .toList();
        if (boundTools.isEmpty()) {
            throw new BusinessException(404, "Skill 未绑定可用工具: " + skillCode);
        }
        List<AiToolRegistry> permittedTools = boundTools.stream()
                .filter(t -> hasToolPermission(t, ctx.aclRoles()))
                .toList();
        if (permittedTools.isEmpty()) {
            throw new BusinessException(403, "缺少执行 Skill 绑定工具所需权限: " + skillCode);
        }

        String requestedTool = params != null && params.get("toolCode") != null
                ? String.valueOf(params.get("toolCode")).trim()
                : null;
        List<AiToolRegistry> toExecute;
        if (requestedTool != null && !requestedTool.isEmpty()) {
            AiToolRegistry matched = permittedTools.stream()
                    .filter(t -> requestedTool.equals(t.getCode()))
                    .findFirst()
                    .orElseThrow(() -> new BusinessException(403, "工具未绑定到该 Skill 或无权调用: " + requestedTool));
            toExecute = List.of(matched);
        } else {
            List<AiToolRegistry> readTools = permittedTools.stream()
                    .filter(t -> "READ".equalsIgnoreCase(t.getRiskLevel()))
                    .toList();
            toExecute = readTools.isEmpty() ? List.of(permittedTools.getFirst()) : readTools;
        }

        long startedMs = System.currentTimeMillis();
        LocalDateTime startedAt = LocalDateTime.now(ZoneId.systemDefault());
        String traceId = UUID.randomUUID().toString().replace("-", "");
        AiAgentRun run = new AiAgentRun();
        run.setId(idGenerator.nextId());
        run.setTenantId(ctx.tenantId());
        run.setUserId(ctx.userId());
        run.setTraceId(traceId);
        run.setAgentId(0L);
        run.setAgentCode("ONTOLOGY_SKILL");
        run.setAgentName(skill.getName());
        run.setUserMessage("SKILL:" + skillCode);
        run.setStatus(STATUS_RUNNING);
        run.setStepCount(toExecute.size());
        run.setLastStepNo(toExecute.size());
        run.setTotalTokens(0);
        run.setLatencyMs(0L);
        runMapper.insertRun(run);

        List<Map<String, Object>> stepResults = new ArrayList<>();
        Object lastResult = Collections.emptyMap();
        boolean anyUnavailable = false;
        int stepNo = 1;
        for (AiToolRegistry tool : toExecute) {
            long stepStart = System.currentTimeMillis();
            LocalDateTime stepStartedAt = LocalDateTime.now(ZoneId.systemDefault());
            PlatformToolExecutor.ExecutionOutcome outcome = toolExecutor.executeWithOutcome(
                    tool, params, ctx, traceId, stepNo == 1 ? normalizedKey : null);
            long stepElapsed = Math.max(1L, System.currentTimeMillis() - stepStart);

            AiAgentStep step = new AiAgentStep();
            step.setId(idGenerator.nextId());
            step.setTenantId(ctx.tenantId());
            step.setRunId(run.getId());
            step.setStepNo(stepNo);
            step.setAgentCode("ONTOLOGY_SKILL");
            step.setStepType(ACTION_CALL_TOOL);
            step.setSkillCode(skillCode);
            step.setToolCode(tool.getCode());
            step.setToolArgsJson(toJson(params));
            step.setArgsHash("");
            step.setIdempotencyKey(stepNo == 1 ? normalizedKey : null);
            step.setToolResultSummary(truncate(outcome.summary(), 4000));
            step.setApprovalStatus(STATUS_APPROVED);
            step.setTokensUsed(0);
            step.setLatencyMs(stepElapsed);
            step.setStartedAt(stepStartedAt);
            step.setFinishedAt(LocalDateTime.now(ZoneId.systemDefault()));
            step.setGuardrailAction("ALLOW");
            runMapper.insertStep(step);

            Object parsed = parseSummaryOrRaw(outcome.summary());
            lastResult = parsed;
            anyUnavailable = anyUnavailable || outcome.unavailable();
            Map<String, Object> stepMap = new LinkedHashMap<>();
            stepMap.put("stepNo", stepNo);
            stepMap.put("toolCode", tool.getCode());
            stepMap.put("unavailable", outcome.unavailable());
            stepMap.put("result", parsed);
            stepResults.add(stepMap);
            stepNo++;
        }

        long elapsedMs = Math.max(1L, System.currentTimeMillis() - startedMs);
        run.setStatus(anyUnavailable ? "FAILED" : STATUS_COMPLETED);
        run.setFinalAnswer(truncate(toJson(lastResult), 4000));
        run.setLatencyMs(elapsedMs);
        run.setErrorMessage(anyUnavailable ? "Skill 关联工具调用失败" : null);
        runMapper.updateRun(run);

        if (anyUnavailable) {
            throw new BusinessException(502, "Skill 关联工具执行失败: " + skillCode);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put(K_RUN_ID, run.getId());
        result.put(K_TRACE_ID, traceId);
        result.put("idempotentReplay", false);
        result.put(K_STATUS, STATUS_COMPLETED);
        result.put("skillCode", skillCode);
        result.put("skillName", skill.getName());
        result.put("sopSummary", truncate(skill.getInstructionsMd(), 500));
        result.put("boundTools", permittedTools.stream().map(AiToolRegistry::getCode).toList());
        result.put("steps", stepResults);
        result.put("result", lastResult);
        return result;
    }

    private static boolean hasToolPermission(AiToolRegistry tool, Set<String> perms) {
        if (tool.getRequiredPerm() == null || tool.getRequiredPerm().isBlank()) {
            return true;
        }
        return perms != null && (perms.contains(tool.getRequiredPerm())
                || perms.contains("SUPER_ADMIN") || perms.contains("*"));
    }

    private Object parseSummaryOrRaw(String summary) {
        if (summary == null || summary.isBlank()) {
            return Collections.emptyMap();
        }
        try {
            return objectMapper.readValue(summary, Object.class);
        } catch (Exception e) {
            return summary;
        }
    }
}
