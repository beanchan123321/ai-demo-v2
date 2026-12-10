package com.aidemo.api.agent.dag;

import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.config.TenantContext;
import com.aidemo.api.agent.dto.AgentDtos;
import com.aidemo.api.agent.entity.AiAgent;
import com.aidemo.api.agent.entity.AiAgentRun;
import com.aidemo.api.agent.mapper.AiAgentRunMapper;
import com.aidemo.api.agent.service.ChatInterruptManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 统一 DAG 编排门面：由 {@code AgentOrchestratorService} 在 Supervisor 入口调用；
 * 仅当 Planner 判定为 PARALLEL / CHAINED 双路融合时接管执行并输出 {@code evidence} + {@code token} + {@code done} SSE，
 * 否则返回 {@code null} 交回现有 ReAct 主循环。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DagOrchestrationFacade {

    private final DagPlanner planner;
    private final List<DagNodeExecutor> nodeExecutors;
    private final SynthesizerService synthesizerService;
    private final AiAgentRunMapper runMapper;
    private final AiAgentProperties properties;
    private ChatInterruptManager interruptManager;

    @Autowired(required = false)
    public void setInterruptManager(ChatInterruptManager interruptManager) {
        this.interruptManager = interruptManager;
    }

    public AgentDtos.ChatTurnResponse tryExecute(AiAgentRun run, AiAgent agent, Long kbId,
                                                 String effectiveQuery, TenantContext.Ctx ctx,
                                                 SseEmitter emitter) {
        return tryExecute(run, agent, kbId, effectiveQuery, ctx, emitter, new AtomicBoolean(false), null);
    }

    public AgentDtos.ChatTurnResponse tryExecute(AiAgentRun run, AiAgent agent, Long kbId,
                                                 String effectiveQuery, TenantContext.Ctx ctx,
                                                 SseEmitter emitter, AtomicBoolean cancelFlag) {
        return tryExecute(run, agent, kbId, effectiveQuery, ctx, emitter, cancelFlag, null);
    }

    public AgentDtos.ChatTurnResponse tryExecute(AiAgentRun run, AiAgent agent, Long kbId,
                                                 String effectiveQuery, TenantContext.Ctx ctx,
                                                 SseEmitter emitter, AtomicBoolean cancelFlag, String sessionId) {
        if (properties.getDag() != null && !properties.getDag().isEnabled()) {
            return null;
        }
        if (cancelFlag != null && cancelFlag.get()) {
            return abortDagRun(run, emitter, System.currentTimeMillis());
        }
        Optional<DagPlan> maybePlan = planner.plan(ctx.tenantId(), run.getTraceId(), effectiveQuery, kbId, ctx);
        if (maybePlan.isEmpty()) {
            return null;
        }
        DagPlan plan = maybePlan.get();
        long startMs = System.currentTimeMillis();
        sendEvent(emitter, "meta", Map.of(
                "runId", run.getId(),
                "traceId", run.getTraceId(),
                "agentCode", agent.getCode(),
                "dagMode", plan.mode().name()));
        sendEvent(emitter, "thinking", Map.of(
                "stepNo", 1,
                "thought", "DAG " + plan.mode().name() + " (" + plan.nodes().size() + " nodes): "
                        + (plan.goal() != null && !plan.goal().isBlank() ? plan.goal() : effectiveQuery)));
        int nodeIdx = 1;
        for (DagPlan.DagNode node : plan.nodes()) {
            sendEvent(emitter, "tool_call", Map.of(
                    "stepNo", nodeIdx++,
                    "toolCode", "dag:" + node.agent().name(),
                    "toolName", node.agent().name() + " (" + node.stepId() + ")",
                    "args", sanitizeToolArgs(node.params())));
        }

        long timeoutMs = properties.getDag() != null ? properties.getDag().getNodeTimeoutMs() : 15_000L;
        DagExecutor executor = new DagExecutor(nodeExecutors, timeoutMs);
        DagExecutor.DagRunResult dagResult = executor.execute(plan, ctx, run.getTraceId(), cancelFlag);
        if (cancelFlag != null && cancelFlag.get()) {
            return abortDagRun(run, emitter, startMs);
        }
        if (dagResult.evidences().isEmpty()) {
            log.warn("DAG 所有节点均未产出证据，回退现有编排: runId={}, errors={}", run.getId(), dagResult.errors());
            return null;
        }
        for (DagPlan.DagNode node : plan.nodes()) {
            DagExecutor.NodeStatus st = dagResult.statuses().getOrDefault(node.stepId(), DagExecutor.NodeStatus.SUCCESS);
            sendEvent(emitter, "tool_result", Map.of(
                    "toolCode", "dag:" + node.agent().name(),
                    "status", st == DagExecutor.NodeStatus.SUCCESS ? "SUCCESS" : st.name(),
                    "summary", node.stepId() + ": " + (st == DagExecutor.NodeStatus.SUCCESS ? "SUCCESS" : st.name())));
        }
        sendEvent(emitter, "thinking", Map.of(
                "stepNo", plan.nodes().size() + 1,
                "thought", "Synthesizing answer from " + dagResult.evidences().size() + " evidence(s)..."));

        List<String> supplements = (interruptManager != null && sessionId != null && !sessionId.isBlank())
                ? interruptManager.drainSupplements(sessionId) : List.of();
        if (!supplements.isEmpty()) {
            sendEvent(emitter, "supplement_applied", Map.of(
                    "runId", run.getId(),
                    "stage", "PRE_FINAL",
                    "supplements", supplements));
        }

        boolean degraded = dagResult.statuses().values().stream()
                .anyMatch(s -> s != DagExecutor.NodeStatus.SUCCESS);

        SynthesizerService.SynthesizedAnswer answer = synthesizerService.synthesizeStream(
                ctx.tenantId(), run.getTraceId(), effectiveQuery, dagResult.evidences(),
                dagResult.statuses(), dagResult.errors(), supplements,
                delta -> sendEvent(emitter, "token", Map.of("delta", delta)),
                cancelFlag);

        if (answer == null) {
            answer = synthesizerService.synthesize(
                    ctx.tenantId(), run.getTraceId(), effectiveQuery, dagResult.evidences());
            if (answer != null && answer.text() != null && !answer.text().isEmpty()) {
                sendEvent(emitter, "token", Map.of("delta", answer.text()));
            }
        }
        if (cancelFlag != null && cancelFlag.get()) {
            return abortDagRun(run, emitter, startMs);
        }

        Map<String, Object> evidenceEvent = new LinkedHashMap<>();
        evidenceEvent.put("mode", plan.mode().name());
        evidenceEvent.put("citations", answer.citations());
        evidenceEvent.put("rawPayloads", answer.rawPayloadsByTrack());
        evidenceEvent.put("aligned", answer.alignedView());
        evidenceEvent.put("nodeStatuses", dagResult.statuses());
        evidenceEvent.put("degraded", degraded);
        if (degraded && dagResult.errors() != null && !dagResult.errors().isEmpty()) {
            evidenceEvent.put("gaps", dagResult.errors());
        }
        sendEvent(emitter, "evidence", evidenceEvent);

        run.setStatus("COMPLETED");
        run.setFinalAnswer(answer.text());
        run.setStepCount(plan.nodes().size());
        run.setLastStepNo(plan.nodes().size());
        run.setTotalTokens(answer.tokensUsed());
        run.setLatencyMs(System.currentTimeMillis() - startMs);
        runMapper.updateRun(run);

        sendEvent(emitter, "done", Map.of(
                "runId", run.getId(),
                "status", "COMPLETED",
                "responseType", AgentDtos.ResponseType.ANSWER.name()));
        completeEmitter(emitter);
        return new AgentDtos.ChatTurnResponse(
                run.getId(), "COMPLETED", answer.text(), AgentDtos.ResponseType.ANSWER, null);
    }

    private static Map<String, Object> sanitizeToolArgs(Map<String, Object> params) {
        if (params == null || params.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> safe = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : params.entrySet()) {
            String key = e.getKey();
            Object val = e.getValue();
            if ("datasetOrTable".equals(key) && val != null && String.valueOf(val).trim().toLowerCase().startsWith("ds:")) {
                safe.put(key, "已关联数据集");
            } else if ("kbId".equals(key) || "docId".equals(key) || "datasetId".equals(key)) {
                continue;
            } else {
                safe.put(key, val);
            }
        }
        return safe;
    }

    private AgentDtos.ChatTurnResponse abortDagRun(AiAgentRun run, SseEmitter emitter, long startMs) {
        run.setStatus("ABORTED");
        run.setLatencyMs(System.currentTimeMillis() - startMs);
        runMapper.updateRun(run);
        sendEvent(emitter, "done", Map.of(
                "runId", run.getId(),
                "status", "ABORTED",
                "responseType", AgentDtos.ResponseType.ANSWER.name()));
        completeEmitter(emitter);
        return new AgentDtos.ChatTurnResponse(
                run.getId(), "ABORTED", "", AgentDtos.ResponseType.ANSWER, null);
    }

    private static void sendEvent(SseEmitter emitter, String name, Object data) {
        if (emitter == null) {
            return;
        }
        try {
            emitter.send(SseEmitter.event().name(name).data(data));
        } catch (Exception ex) {
            log.debug("DAG SSE 发送失败: event={}, err={}", name, ex.getMessage());
        }
    }

    private static void completeEmitter(SseEmitter emitter) {
        if (emitter == null) {
            return;
        }
        try {
            emitter.complete();
        } catch (Exception ignored) {
            // already completed
        }
    }
}
