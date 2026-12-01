package com.aidemo.api.agent.service;

import com.aidemo.api.agent.client.AiGatewayClient;
import com.aidemo.api.agent.client.PlatformToolExecutor;
import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.config.TenantContext;
import com.aidemo.api.agent.dto.AgentDtos;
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
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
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
@RequiredArgsConstructor
public class AgentOrchestratorService {

    private static final int MAX_STEPS_HARD_CAP = 20;
    private static final int DEFAULT_MAX_STEPS = 12;
    private static final long SSE_TIMEOUT_MS = 180_000L;
    private static final int REPEAT_LOOP_LIMIT = 2;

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
                "finalAnswer": {"type": "string"}
              },
              "required": ["thought", "action"]
            }
            """;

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

        AiAgentRun run = new AiAgentRun();
        run.setId(idGenerator.nextId());
        run.setTenantId(ctx.tenantId());
        run.setUserId(ctx.userId());
        run.setTraceId(UUID.randomUUID().toString().replace("-", ""));
        run.setAgentId(agent.getId());
        run.setAgentCode(agent.getCode());
        run.setAgentName(agent.getName());
        run.setUserMessage(req.message());
        run.setStatus("RUNNING");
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

        CompletableFuture.runAsync(() -> {
            TenantContext.set(ctx);
            try {
                executeLoop(run, agent, req.kbId(), ctx, emitter, cancelFlag, null);
            } finally {
                TenantContext.clear();
                cancelFlags.remove(run.getId());
            }
        });
        return emitter;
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
                sendEvent(emitter, "meta", Map.of("runId", run.getId(), "traceId", run.getTraceId(), "reconnected", true));
                List<AiAgentStep> steps = runMapper.listStepsByRunId(ctx.tenantId(), runId);
                for (AiAgentStep s : steps) {
                    if ("SKILL_LOAD".equals(s.getStepType())) {
                        sendEvent(emitter, "skill_loaded", Map.of("stepNo", s.getStepNo(), "skillCode", String.valueOf(s.getSkillCode()), "skillName", String.valueOf(s.getSkillCode()), "unlockedTools", List.of()));
                    } else if ("TOOL_CALL".equals(s.getStepType())) {
                        sendEvent(emitter, "tool_call", Map.of("stepNo", s.getStepNo(), "toolCode", String.valueOf(s.getToolCode()), "args", parseJsonMap(s.getToolArgsJson())));
                        if ("PENDING".equals(s.getApprovalStatus())) {
                            sendEvent(emitter, "approval_required", Map.of("runId", run.getId(), "stepId", s.getId(), "toolCode", s.getToolCode(), "toolName", s.getToolCode(), "riskLevel", "WRITE", "toolArgs", parseJsonMap(s.getToolArgsJson())));
                        } else {
                            sendEvent(emitter, "tool_result", Map.of("stepNo", s.getStepNo(), "toolCode", String.valueOf(s.getToolCode()), "summary", String.valueOf(s.getToolResultSummary())));
                        }
                    }
                }
                if (run.getFinalAnswer() != null && !run.getFinalAnswer().isEmpty()) {
                    emitTokens(emitter, run.getFinalAnswer());
                }
                sendEvent(emitter, "done", Map.of("runId", run.getId(), "status", run.getStatus(), "stepCount", run.getStepCount(), "totalTokens", run.getTotalTokens()));
                completeEmitter(emitter);
            } catch (Exception ex) {
                completeEmitter(emitter);
            }
        });
        return emitter;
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
                if ("SKILL_LOAD".equals(s.getStepType()) && s.getSkillCode() != null) {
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
        branch.setStatus("RUNNING");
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
        if (!"WAITING_APPROVAL".equals(run.getStatus())) {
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
            run.setStatus("ABORTED");
            run.setFinalAnswer("用户已拒绝执行高危工具 `" + pendingStep.getToolCode() + "`，本次任务已安全中止。");
            run.setErrorMessage("人工审批拒绝");
            runMapper.updateRun(run);
            return run;
        }

        // 写操作幂等去重校验：同一 idempotency_key 不得重复执行
        String idemKey = run.getId() + ":" + pendingStep.getStepNo();
        AiAgentStep existingIdem = runMapper.findByIdempotencyKey(ctx.tenantId(), idemKey);
        if (existingIdem != null && "APPROVED".equals(existingIdem.getApprovalStatus())) {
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
        runMapper.updateStepApproval(ctx.tenantId(), pendingStep.getId(), "APPROVED",
                req.comment(), outcome.summary(), System.currentTimeMillis() - t0);

        AiAgent agent = agentMapper.findById(ctx.tenantId(), run.getAgentId());
        String snapJson = run.getCheckpointJson() != null && !run.getCheckpointJson().isBlank()
                ? run.getCheckpointJson() : run.getMessagesJson();
        Map<String, Object> resumeState = parseJsonMap(snapJson);
        List<String> history = new ArrayList<>();
        if (resumeState.get("history") instanceof List<?> list) {
            list.forEach(item -> history.add(String.valueOf(item)));
        }
        history.add("TOOL_RESULT[" + tool.getCode() + "](APPROVED): " + outcome.summary());

        Set<String> unlockedTools = new LinkedHashSet<>();
        if (resumeState.get("unlockedTools") instanceof List<?> list) {
            list.forEach(item -> unlockedTools.add(String.valueOf(item)));
        }
        Long kbId = resumeState.get("kbId") instanceof Number n ? n.longValue() : null;

        run.setStatus("RUNNING");
        runMapper.updateRun(run);
        executeLoop(run, agent, kbId, ctx, null, new AtomicBoolean(false),
                new ResumeSnapshot(history, unlockedTools));
        return runMapper.findRunById(ctx.tenantId(), run.getId());
    }

    public record ResumeSnapshot(List<String> history, Set<String> unlockedTools) {}

    public void executeLoop(AiAgentRun run, AiAgent agent, Long kbId, TenantContext.Ctx ctx,
                            SseEmitter emitter, AtomicBoolean cancelFlag, ResumeSnapshot resume) {
        long startMs = System.currentTimeMillis();
        int maxSteps = Math.min(Math.max(agent.getMaxSteps() != null ? agent.getMaxSteps() : DEFAULT_MAX_STEPS, 1), MAX_STEPS_HARD_CAP);
        int tokenBudget = agent.getTokenBudget() != null && agent.getTokenBudget() > 0
                ? agent.getTokenBudget() : properties.getTokenBudgetPerRun();

        List<AiSkill> publishedSkills = skillMapper.listPublishedByAgent(ctx.tenantId(), agent.getId());
        Map<String, AiSkill> skillMap = new LinkedHashMap<>();
        publishedSkills.forEach(s -> skillMap.put(s.getCode(), s));

        Set<String> unlockedTools = new LinkedHashSet<>();
        if (resume != null && resume.unlockedTools() != null) {
            unlockedTools.addAll(resume.unlockedTools());
        } else {
            unlockedTools.addAll(agentMapper.listToolCodes(ctx.tenantId(), agent.getId()));
        }

        List<String> history = resume != null && resume.history() != null
                ? new ArrayList<>(resume.history())
                : new ArrayList<>();
        if (history.isEmpty()) {
            history.add("USER_QUESTION: " + run.getUserMessage() + (kbId != null ? " (preferredKbId=" + kbId + ")" : ""));
        }

        int stepNo = run.getStepCount() != null ? run.getStepCount() : 0;
        int totalTokens = run.getTotalTokens() != null ? run.getTotalTokens() : 0;
        String lastSignature = null;
        int repeatCount = 0;

        try {
            sendEvent(emitter, "meta", Map.of("runId", run.getId(), "traceId", run.getTraceId(), "agentCode", agent.getCode()));

            while (stepNo < maxSteps) {
                if (cancelFlag.get()) {
                    finishAborted(run, startMs, stepNo, totalTokens, "用户主动停止生成", emitter);
                    return;
                }
                if (totalTokens >= tokenBudget) {
                    finishAborted(run, startMs, stepNo, totalTokens, "超出单次任务 Token 预算上限(" + tokenBudget + ")", emitter);
                    return;
                }

                stepNo++;
                LocalDateTime stepStartAt = LocalDateTime.now();
                long stepStart = System.currentTimeMillis();
                List<AiToolRegistry> allowedTools = resolvePermittedTools(unlockedTools, ctx);
                List<String> compactHist = trimmer.compactHistory(history, 10);

                // 快慢模型分离：第一轮及 Supervisor 路由阶段优先用快模型
                String activeModel = resolveStepModel(agent, stepNo);
                String systemPrompt = buildSystemPrompt(agent, publishedSkills, allowedTools, ctx.tenantId());
                String userPrompt = String.join("\n\n", compactHist);

                AiGatewayClient.ChatResult chatResult = aiGatewayClient.chat(
                        ctx.tenantId(), run.getTraceId(), "agent-orchestration",
                        activeModel, systemPrompt, userPrompt, REACT_JSON_SCHEMA);
                totalTokens += chatResult.totalTokens();

                JsonNode decision = parseDecision(chatResult.content());
                String thought = decision.path("thought").asText("");
                String action = normalizeAction(decision.path("action").asText("FINAL_ANSWER"));

                if (!thought.isBlank()) {
                    sendEvent(emitter, "thinking", Map.of("stepNo", stepNo, "agentCode", agent.getCode(), "model", activeModel, "thought", thought));
                }

                if ("LOAD_SKILL".equals(action)) {
                    String skillCode = decision.path("skillCode").asText("");
                    AiSkill skill = skillMap.get(skillCode);
                    String outcome;
                    if (skill == null) {
                        outcome = "Skill `" + skillCode + "` 未挂载或未发布。";
                    } else {
                        List<String> skillTools = skillMapper.listToolCodes(ctx.tenantId(), skill.getId());
                        unlockedTools.addAll(skillTools);
                        outcome = "已加载 Skill [" + skill.getName() + "] SOP:\n" + skill.getInstructionsMd();
                        sendEvent(emitter, "skill_loaded", Map.of(
                                "stepNo", stepNo, "skillCode", skill.getCode(),
                                "skillName", skill.getName(), "unlockedTools", skillTools));
                    }
                    saveStep(ctx.tenantId(), run.getId(), stepNo, agent.getCode(), "SKILL_LOAD",
                            skillCode, null, null, null, null, outcome, "NONE",
                            chatResult.totalTokens(), System.currentTimeMillis() - stepStart, stepStartAt, "NONE");
                    history.add("STEP " + stepNo + " THOUGHT: " + thought + "\n" + outcome);
                    saveCheckpoint(run, stepNo, totalTokens, startMs, history, unlockedTools, kbId);
                    continue;
                }

                if ("DELEGATE".equals(action) && "SUPERVISOR".equalsIgnoreCase(agent.getRoleType())) {
                    String targetCode = decision.path("delegateAgentCode").asText("");
                    String task = decision.path("delegateTask").asText(run.getUserMessage());
                    AiAgent specialist = agentMapper.findByCode(ctx.tenantId(), targetCode);
                    String delegateOut;
                    if (specialist == null || !Boolean.TRUE.equals(specialist.getEnabled()) || !"SPECIALIST".equalsIgnoreCase(specialist.getRoleType())) {
                        delegateOut = "目标专职智能体 `" + targetCode + "` 不可用。";
                    } else {
                        sendEvent(emitter, "tool_call", Map.of("stepNo", stepNo, "toolCode", "delegate:" + targetCode, "args", Map.of("task", task)));
                        delegateOut = runSubSpecialist(specialist, task, kbId, ctx);
                        sendEvent(emitter, "tool_result", Map.of("stepNo", stepNo, "toolCode", "delegate:" + targetCode, "summary", truncate(delegateOut, 400)));
                    }
                    saveStep(ctx.tenantId(), run.getId(), stepNo, targetCode, "DELEGATE",
                            null, "delegate_agent", toJson(Map.of("agent", targetCode, "task", task)),
                            sha256(targetCode + task), null, truncate(delegateOut, 2000), "NONE",
                            chatResult.totalTokens(), System.currentTimeMillis() - stepStart, stepStartAt, "NONE");
                    history.add("DELEGATE[" + targetCode + "] RESULT: " + delegateOut);
                    saveCheckpoint(run, stepNo, totalTokens, startMs, history, unlockedTools, kbId);
                    continue;
                }

                if ("CALL_TOOL".equals(action)) {
                    List<ToolCallSpec> batchCalls = extractToolCalls(decision, kbId);
                    if (batchCalls.isEmpty()) {
                        history.add("STEP " + stepNo + " ERROR: missing toolCode");
                        continue;
                    }

                    // 同参死循环检测
                    ToolCallSpec primary = batchCalls.get(0);
                    String sig = agent.getCode() + ":" + primary.toolCode() + ":" + sha256(toJson(primary.args()));
                    if (sig.equals(lastSignature)) {
                        repeatCount++;
                        if (repeatCount > REPEAT_LOOP_LIMIT) {
                            finishAborted(run, startMs, stepNo, totalTokens,
                                    "检测到同参死循环（" + primary.toolCode() + " 连续重复超过 " + REPEAT_LOOP_LIMIT + " 次）", emitter);
                            return;
                        }
                    } else {
                        lastSignature = sig;
                        repeatCount = 1;
                    }

                    // 多个只读工具：使用 JDK 25 虚拟线程并发执行
                    if (batchCalls.size() > 1 && batchCalls.stream().allMatch(c -> isReadTool(allowedTools, c.toolCode()))) {
                        List<String> parallelResults = executeReadToolsConcurrently(
                                batchCalls, allowedTools, ctx, run, stepNo, emitter, stepStartAt, chatResult.totalTokens());
                        history.addAll(parallelResults);
                        saveCheckpoint(run, stepNo, totalTokens, startMs, history, unlockedTools, kbId);
                        continue;
                    }

                    // 单工具执行（含 WRITE 人工确认挂起与强幂等保护）
                    String toolCode = primary.toolCode();
                    Map<String, Object> toolArgs = primary.args();
                    String argsJson = toJson(toolArgs);
                    String argsHash = sha256(toolCode + argsJson);

                    AiToolRegistry tool = allowedTools.stream().filter(t -> t.getCode().equals(toolCode)).findFirst().orElse(null);
                    if (tool == null) {
                        String denied = "工具 `" + toolCode + "` 不在当前已解锁白名单内或当前用户无权访问。";
                        saveStep(ctx.tenantId(), run.getId(), stepNo, agent.getCode(), "TOOL_CALL",
                                null, toolCode, argsJson, argsHash, null, denied, "NONE",
                                chatResult.totalTokens(), System.currentTimeMillis() - stepStart, stepStartAt, "BLOCKED");
                        history.add("TOOL_DENIED[" + toolCode + "]: " + denied);
                        saveCheckpoint(run, stepNo, totalTokens, startMs, history, unlockedTools, kbId);
                        continue;
                    }

                    if ("WRITE".equalsIgnoreCase(tool.getRiskLevel())) {
                        String idemKey = run.getId() + ":" + stepNo;
                        AiAgentStep pending = saveStep(ctx.tenantId(), run.getId(), stepNo, agent.getCode(), "TOOL_CALL",
                                null, toolCode, argsJson, argsHash, idemKey, "等待人工确认高危写操作", "PENDING",
                                chatResult.totalTokens(), System.currentTimeMillis() - stepStart, stepStartAt, "NONE");
                        history.add("STEP " + stepNo + " THOUGHT: " + thought + " -> 请求执行高危工具 " + toolCode);
                        Map<String, Object> snapshot = buildSnapshotMap(history, unlockedTools, kbId);
                        String snapStr = toJson(snapshot);
                        run.setStatus("WAITING_APPROVAL");
                        run.setStepCount(stepNo);
                        run.setLastStepNo(stepNo);
                        run.setTotalTokens(totalTokens);
                        run.setLatencyMs(System.currentTimeMillis() - startMs);
                        run.setMessagesJson(snapStr);
                        run.setCheckpointJson(snapStr);
                        runMapper.updateRun(run);

                        sendEvent(emitter, "approval_required", Map.of(
                                "runId", run.getId(),
                                "stepId", pending.getId(),
                                "toolCode", tool.getCode(),
                                "toolName", tool.getName(),
                                "riskLevel", tool.getRiskLevel(),
                                "toolArgs", toolArgs));
                        sendEvent(emitter, "done", Map.of("runId", run.getId(), "status", "WAITING_APPROVAL", "stepCount", stepNo, "totalTokens", totalTokens));
                        completeEmitter(emitter);
                        return;
                    }

                    sendEvent(emitter, "tool_call", Map.of("stepNo", stepNo, "toolCode", toolCode, "toolName", tool.getName() != null ? tool.getName() : toolCode, "args", toolArgs));
                    PlatformToolExecutor.ExecutionOutcome outcome = toolExecutor.executeWithOutcome(tool, toolArgs, ctx, run.getTraceId(), null);
                    String summary = outcome != null && outcome.summary() != null ? outcome.summary() : "{}";
                    boolean wasTrimmed = outcome != null && outcome.trimmed();
                    sendEvent(emitter, "tool_result", Map.of("stepNo", stepNo, "toolCode", toolCode, "summary", truncate(summary, 400)));
                    saveStep(ctx.tenantId(), run.getId(), stepNo, agent.getCode(), "TOOL_CALL",
                            null, toolCode, argsJson, argsHash, null, summary, "NONE",
                            chatResult.totalTokens(), System.currentTimeMillis() - stepStart, stepStartAt,
                            wasTrimmed ? "TRIMMED" : "NONE");
                    history.add("TOOL_RESULT[" + toolCode + "]: " + summary);
                    saveCheckpoint(run, stepNo, totalTokens, startMs, history, unlockedTools, kbId);
                    continue;
                }

                // FINAL_ANSWER / ASK_USER
                String finalAnswer = decision.path("finalAnswer").asText(chatResult.content());
                saveStep(ctx.tenantId(), run.getId(), stepNo, agent.getCode(), "FINAL",
                        null, null, null, null, null, truncate(finalAnswer, 1000), "NONE",
                        chatResult.totalTokens(), System.currentTimeMillis() - stepStart, stepStartAt, "NONE");

                run.setFinalAnswer(finalAnswer);
                run.setStatus("COMPLETED");
                run.setStepCount(stepNo);
                run.setLastStepNo(stepNo);
                run.setTotalTokens(totalTokens);
                run.setLatencyMs(System.currentTimeMillis() - startMs);
                run.setCheckpointJson(toJson(buildSnapshotMap(history, unlockedTools, kbId)));
                runMapper.updateRun(run);

                emitTokens(emitter, finalAnswer);
                sendEvent(emitter, "done", Map.of(
                        "runId", run.getId(),
                        "status", "COMPLETED",
                        "stepCount", stepNo,
                        "totalTokens", totalTokens,
                        "latencyMs", run.getLatencyMs()));
                completeEmitter(emitter);
                log.info("智能体运行完成: tenantId={}, runId={}, agent={}, steps={}, tokens={}, latencyMs={}",
                        ctx.tenantId(), run.getId(), agent.getCode(), stepNo, totalTokens, run.getLatencyMs());
                return;
            }

            finishAborted(run, startMs, stepNo, totalTokens, "达到最大执行步数上限(" + maxSteps + ")，已自动熔断", emitter);
        } catch (Exception ex) {
            log.error("智能体编排异常: tenantId={}, runId={}, err={}", ctx.tenantId(), run.getId(), ex.getMessage(), ex);
            run.setStatus("FAILED");
            run.setStepCount(stepNo);
            run.setLastStepNo(stepNo);
            run.setTotalTokens(totalTokens);
            run.setLatencyMs(System.currentTimeMillis() - startMs);
            run.setErrorMessage(truncate(ex.getMessage(), 500));
            runMapper.updateRun(run);
            sendEvent(emitter, "error", Map.of("runId", run.getId(), "message", ex.getMessage() == null ? "执行失败" : ex.getMessage()));
            completeEmitter(emitter);
        }
    }

    private List<String> executeReadToolsConcurrently(List<ToolCallSpec> calls, List<AiToolRegistry> allowedTools,
                                                      TenantContext.Ctx ctx, AiAgentRun run, int stepNo,
                                                      SseEmitter emitter, LocalDateTime stepStartAt, int tokens) {
        List<String> outputs = new ArrayList<>();
        long timeoutMs = Math.max(properties.getToolTimeoutMs(), 3000);
        try (ExecutorService vte = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<String>> futures = new ArrayList<>();
            for (ToolCallSpec spec : calls) {
                futures.add(vte.submit(() -> {
                    TenantContext.set(ctx);
                    long t0 = System.currentTimeMillis();
                    try {
                        AiToolRegistry tool = allowedTools.stream()
                                .filter(t -> t.getCode().equals(spec.toolCode()) && "READ".equalsIgnoreCase(t.getRiskLevel()))
                                .findFirst().orElse(null);
                        if (tool == null) {
                            return "TOOL_DENIED[" + spec.toolCode() + "]";
                        }
                        sendEvent(emitter, "tool_call", Map.of("stepNo", stepNo, "toolCode", spec.toolCode(), "toolName", tool.getName(), "args", spec.args()));
                        PlatformToolExecutor.ExecutionOutcome outcome = toolExecutor.executeWithOutcome(tool, spec.args(), ctx, run.getTraceId(), null);
                        sendEvent(emitter, "tool_result", Map.of("stepNo", stepNo, "toolCode", spec.toolCode(), "summary", truncate(outcome.summary(), 400)));
                        saveStep(ctx.tenantId(), run.getId(), stepNo, run.getAgentCode(), "TOOL_CALL",
                                null, spec.toolCode(), toJson(spec.args()), sha256(spec.toolCode() + toJson(spec.args())),
                                null, outcome.summary(), "NONE", tokens / Math.max(calls.size(), 1),
                                System.currentTimeMillis() - t0, stepStartAt, outcome.trimmed() ? "TRIMMED" : "NONE");
                        return "TOOL_RESULT[" + spec.toolCode() + "]: " + outcome.summary();
                    } finally {
                        TenantContext.clear();
                    }
                }));
            }
            for (Future<String> f : futures) {
                try {
                    outputs.add(f.get(timeoutMs, TimeUnit.MILLISECONDS));
                } catch (Exception e) {
                    outputs.add("TOOL_RESULT[TIMEOUT]: {\"status\":\"UNAVAILABLE\",\"hint\":\"并发工具超时\"}");
                }
            }
        }
        return outputs;
    }

    private String resolveStepModel(AiAgent agent, int stepNo) {
        if ("SUPERVISOR".equalsIgnoreCase(agent.getRoleType()) && stepNo == 1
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
            skills.forEach(s -> subSys.append("- ").append(s.getCode()).append(": ").append(s.getDescription()).append('\n'));
        }
        subSys.append("\nAvailable Read Tools: ");
        tools.stream().filter(t -> "READ".equalsIgnoreCase(t.getRiskLevel()))
                .forEach(t -> subSys.append(t.getCode()).append('(').append(t.getDescription()).append("); "));

        AiGatewayClient.ChatResult first = aiGatewayClient.chat(
                ctx.tenantId(), UUID.randomUUID().toString(), "agent-delegate",
                specialist.getModelAlias(), subSys.toString(),
                "Subtask: " + task + (kbId != null ? " (kbId=" + kbId + ")" : ""), REACT_JSON_SCHEMA);
        JsonNode node = parseDecision(first.content());
        String act = normalizeAction(node.path("action").asText());
        if ("CALL_TOOL".equals(act)) {
            String toolCode = node.path("toolCode").asText("");
            AiToolRegistry tool = tools.stream().filter(t -> t.getCode().equals(toolCode) && "READ".equalsIgnoreCase(t.getRiskLevel())).findFirst().orElse(null);
            if (tool != null) {
                Map<String, Object> args = objectMapper.convertValue(node.path("toolArgs"), new TypeReference<>() {});
                String toolOut = toolExecutor.execute(tool, args, ctx, "sub-" + specialist.getCode());
                AiGatewayClient.ChatResult summary = aiGatewayClient.chat(
                        ctx.tenantId(), UUID.randomUUID().toString(), "agent-delegate-summary",
                        specialist.getModelAlias(), specialist.getSystemPrompt(),
                        "Task: " + task + "\nTool[" + toolCode + "] Output: " + toolOut + "\n请直接给出简洁汇总。", null);
                return summary.content();
            }
        }
        return node.path("finalAnswer").asText(first.content());
    }

    private record ToolCallSpec(String toolCode, Map<String, Object> args) {}

    private List<ToolCallSpec> extractToolCalls(JsonNode decision, Long kbId) {
        List<ToolCallSpec> result = new ArrayList<>();
        if (decision.has("toolCalls") && decision.get("toolCalls").isArray() && !decision.get("toolCalls").isEmpty()) {
            for (JsonNode item : decision.get("toolCalls")) {
                String code = item.path("toolCode").asText("");
                if (!code.isBlank()) {
                    Map<String, Object> args = objectMapper.convertValue(item.path("toolArgs"), new TypeReference<>() {});
                    if (args == null) args = new LinkedHashMap<>();
                    if (kbId != null && !args.containsKey("kbId") && code.startsWith("kb_")) args.put("kbId", kbId);
                    result.add(new ToolCallSpec(code, args));
                }
            }
            return result;
        }
        String singleCode = decision.path("toolCode").asText("");
        if (!singleCode.isBlank()) {
            Map<String, Object> args = objectMapper.convertValue(decision.path("toolArgs"), new TypeReference<>() {});
            if (args == null) args = new LinkedHashMap<>();
            if (kbId != null && !args.containsKey("kbId") && singleCode.startsWith("kb_")) args.put("kbId", kbId);
            result.add(new ToolCallSpec(singleCode, args));
        }
        return result;
    }

    private boolean isReadTool(List<AiToolRegistry> allowedTools, String code) {
        return allowedTools.stream().anyMatch(t -> t.getCode().equals(code) && "READ".equalsIgnoreCase(t.getRiskLevel()));
    }

    private String normalizeAction(String raw) {
        if (raw == null) return "FINAL_ANSWER";
        return switch (raw.trim().toLowerCase()) {
            case "load_skill" -> "LOAD_SKILL";
            case "call_tool" -> "CALL_TOOL";
            case "delegate_agent", "delegate" -> "DELEGATE";
            case "ask_user" -> "ASK_USER";
            default -> "FINAL_ANSWER";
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
        sb.append("You are running in a ReAct JSON orchestration loop. Respond strictly in JSON matching the schema.\n");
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
        if ("SUPERVISOR".equalsIgnoreCase(agent.getRoleType())) {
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
        snapshot.put("unlockedTools", new ArrayList<>(unlockedTools));
        if (kbId != null) {
            snapshot.put("kbId", kbId);
        }
        return snapshot;
    }

    private void finishAborted(AiAgentRun run, long startMs, int stepNo, int totalTokens, String reason, SseEmitter emitter) {
        String partial = "【任务熔断】" + reason + "。可查看右侧执行轨迹了解已完成步骤。";
        run.setStatus("ABORTED");
        run.setStepCount(stepNo);
        run.setLastStepNo(stepNo);
        run.setTotalTokens(totalTokens);
        run.setLatencyMs(System.currentTimeMillis() - startMs);
        run.setErrorMessage(reason);
        run.setFinalAnswer(partial);
        runMapper.updateRun(run);
        emitTokens(emitter, partial);
        sendEvent(emitter, "done", Map.of("runId", run.getId(), "status", "ABORTED", "stepCount", stepNo, "totalTokens", totalTokens, "reason", reason));
        completeEmitter(emitter);
        log.warn("智能体运行熔断中止: tenantId={}, runId={}, reason={}, steps={}",
                run.getTenantId(), run.getId(), reason, stepNo);
    }

    private AiAgentStep saveStep(long tenantId, long runId, int stepNo, String agentCode, String stepType,
                                 String skillCode, String toolCode, String toolArgsJson, String argsHash,
                                 String idempotencyKey, String summary, String approvalStatus, int tokens,
                                 long latencyMs, LocalDateTime startedAt, String guardrailAction) {
        AiAgentStep step = new AiAgentStep();
        step.setId(idGenerator.nextId());
        step.setTenantId(tenantId);
        step.setRunId(runId);
        step.setStepNo(stepNo);
        step.setAgentCode(agentCode);
        step.setStepType(stepType);
        step.setSkillCode(skillCode);
        step.setToolCode(toolCode);
        step.setToolArgsJson(toolArgsJson);
        step.setArgsHash(argsHash);
        step.setIdempotencyKey(idempotencyKey);
        step.setToolResultSummary(summary);
        step.setApprovalStatus(approvalStatus);
        step.setTokensUsed(tokens);
        step.setLatencyMs(latencyMs);
        step.setStartedAt(startedAt);
        step.setFinishedAt(LocalDateTime.now());
        step.setGuardrailAction(guardrailAction);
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
            return objectMapper.createObjectNode().put("action", "FINAL_ANSWER").put("finalAnswer", "");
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
            return objectMapper.readTree(cleaned);
        } catch (Exception e) {
            return objectMapper.createObjectNode().put("action", "FINAL_ANSWER").put("finalAnswer", raw);
        }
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
            } catch (Exception ignored) {
            }
        }
    }

    private String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() > max ? s.substring(0, max) : s;
    }
}
