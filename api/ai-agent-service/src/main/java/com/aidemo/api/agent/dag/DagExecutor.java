package com.aidemo.api.agent.dag;

import com.aidemo.api.agent.config.AgentContextPropagator;
import com.aidemo.api.agent.config.TenantContext;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 轻量级 DAG 调度执行器：
 * <ol>
 *   <li>拓扑分层，无依赖/同层节点使用虚拟线程并发执行；</li>
 *   <li>有依赖节点在调用前从 {@link AgentExecutionContext} 解析 {@code {{stepId.varName}}} 占位符并注入；</li>
 *   <li>单分支失败仅使依赖其的下游节点标记 {@code SKIPPED}，不阻断并行兄弟分支。</li>
 * </ol>
 */
@Slf4j
public class DagExecutor {

    public static final String VAR_ENTITY_IDS = "entity_ids";
    public static final String VAR_ENTITY_TYPE = "entity_type";
    public static final String VAR_ID_KIND = "id_kind";
    public static final String VAR_TRUNCATED = "truncated";
    public static final String VAR_TOTAL_COUNT = "total_count";
    public static final String VAR_SUMMARY = "summary";

    public enum NodeStatus {
        SUCCESS, FAILED, SKIPPED
    }

    public record DagRunResult(
            Map<String, NodeStatus> statuses,
            List<AgentEvidence> evidences,
            List<String> errors,
            AgentExecutionContext context
    ) {
    }

    private final Map<DagPlan.AgentKind, DagNodeExecutor> executors;
    private final long nodeTimeoutMs;

    public DagExecutor(List<DagNodeExecutor> executorList, long nodeTimeoutMs) {
        this.executors = new EnumMap<>(DagPlan.AgentKind.class);
        if (executorList != null) {
            for (DagNodeExecutor ex : executorList) {
                this.executors.put(ex.supportedKind(), ex);
            }
        }
        this.nodeTimeoutMs = Math.max(1000L, nodeTimeoutMs);
    }

    public DagRunResult execute(DagPlan plan, TenantContext.Ctx tenantCtx, String traceId) {
        return execute(plan, tenantCtx, traceId, new AtomicBoolean(false));
    }

    public DagRunResult execute(DagPlan plan, TenantContext.Ctx tenantCtx, String traceId, AtomicBoolean cancelFlag) {
        List<List<DagPlan.DagNode>> layers = DagPlanValidator.validateAndLayer(plan);
        AgentExecutionContext execCtx = new AgentExecutionContext();
        Map<String, NodeStatus> statuses = Collections.synchronizedMap(new LinkedHashMap<>());
        List<AgentEvidence> evidences = Collections.synchronizedList(new ArrayList<>());
        List<String> errors = Collections.synchronizedList(new ArrayList<>());

        try (ExecutorService vte = Executors.newVirtualThreadPerTaskExecutor()) {
            for (List<DagPlan.DagNode> layer : layers) {
                if (cancelFlag != null && cancelFlag.get()) {
                    for (DagPlan.DagNode node : layer) {
                        statuses.putIfAbsent(node.stepId(), NodeStatus.SKIPPED);
                    }
                    continue;
                }
                List<CompletableFuture<Void>> futures = new ArrayList<>(layer.size());
                for (DagPlan.DagNode node : layer) {
                    if (hasFailedOrSkippedDep(node, statuses) || (cancelFlag != null && cancelFlag.get())) {
                        statuses.put(node.stepId(), NodeStatus.SKIPPED);
                        continue;
                    }
                    futures.add(CompletableFuture.runAsync(
                                    AgentContextPropagator.wrap(tenantCtx, traceId, () ->
                                            runSingleNode(node, execCtx, tenantCtx, traceId, statuses, evidences, errors, cancelFlag)),
                                    vte)
                            .orTimeout(nodeTimeoutMs, TimeUnit.MILLISECONDS)
                            .exceptionally(ex -> {
                                log.warn("DAG 节点超时或异常: stepId={}, err={}", node.stepId(), ex.getMessage());
                                statuses.putIfAbsent(node.stepId(), NodeStatus.FAILED);
                                errors.add(node.stepId() + ": " + ex.getMessage());
                                return null;
                            }));
                }
                CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
            }
        }
        return new DagRunResult(Map.copyOf(statuses), List.copyOf(evidences), List.copyOf(errors), execCtx);
    }

    private static boolean hasFailedOrSkippedDep(DagPlan.DagNode node, Map<String, NodeStatus> statuses) {
        for (String dep : node.dependsOn()) {
            NodeStatus s = statuses.get(dep);
            if (s != NodeStatus.SUCCESS) {
                return true;
            }
        }
        return false;
    }

    private void runSingleNode(DagPlan.DagNode node, AgentExecutionContext execCtx, TenantContext.Ctx tenantCtx,
                               String traceId, Map<String, NodeStatus> statuses,
                               List<AgentEvidence> evidences, List<String> errors, AtomicBoolean cancelFlag) {
        if (cancelFlag != null && cancelFlag.get()) {
            statuses.put(node.stepId(), NodeStatus.SKIPPED);
            return;
        }
        try {
            DagNodeExecutor executor = executors.get(node.agent());
            if (executor == null) {
                throw new IllegalStateException("No executor registered for agent: " + node.agent());
            }
            Map<String, Object> resolvedInput = execCtx.resolveArgs(node.inputMapping());
            AgentEvidence evidence = executor.execute(node, resolvedInput, execCtx, tenantCtx, traceId);
            publishToContext(node.stepId(), evidence, execCtx);
            evidences.add(evidence);
            statuses.put(node.stepId(), NodeStatus.SUCCESS);
        } catch (Exception ex) {
            log.warn("DAG 节点执行失败: stepId={}, agent={}, err={}", node.stepId(), node.agent(), ex.getMessage());
            statuses.put(node.stepId(), NodeStatus.FAILED);
            errors.add(node.stepId() + ": " + ex.getMessage());
        }
    }

    private static void publishToContext(String stepId, AgentEvidence evidence, AgentExecutionContext execCtx) {
        if (evidence == null) {
            return;
        }
        if (evidence.summary() != null) {
            execCtx.putVariable(stepId, VAR_SUMMARY, evidence.summary());
        }
        AgentEvidence.ExtractedEntities ent = evidence.extractedEntities();
        if (ent != null) {
            execCtx.putVariable(stepId, VAR_ENTITY_TYPE, ent.entityType());
            execCtx.putVariable(stepId, VAR_ID_KIND, ent.idKind());
            execCtx.putVariable(stepId, VAR_ENTITY_IDS, ent.entityIds() == null ? List.of() : ent.entityIds());
            execCtx.putVariable(stepId, VAR_TRUNCATED, ent.truncated());
            execCtx.putVariable(stepId, VAR_TOTAL_COUNT, ent.totalCount());
        }
    }
}
