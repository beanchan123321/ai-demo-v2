package com.aidemo.api.agent.dag;

import com.aidemo.api.agent.config.TenantContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DagExecutorTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private TenantContext.Ctx ctx() {
        return new TenantContext.Ctx(1L, 100L, "tester", Set.of("USER"));
    }

    @Test
    void parallelNodesShouldRunConcurrentlyInVirtualThreads() {
        CountDownLatch bothEntered = new CountDownLatch(2);
        DagNodeExecutor kb = new DagNodeExecutor() {
            @Override
            public DagPlan.AgentKind supportedKind() {
                return DagPlan.AgentKind.KB;
            }

            @Override
            public AgentEvidence execute(DagPlan.DagNode node, Map<String, Object> resolvedInput,
                                         AgentExecutionContext execCtx, TenantContext.Ctx tenantCtx, String traceId) {
                bothEntered.countDown();
                try {
                    assertTrue(bothEntered.await(2, TimeUnit.SECONDS), "并行节点未同时进入执行");
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return new AgentEvidence(node.stepId(), AgentEvidence.SourceType.KNOWLEDGE_BASE,
                        "kb-ok", JSON.createObjectNode(), List.of(), null);
            }
        };
        DagNodeExecutor dw = new DagNodeExecutor() {
            @Override
            public DagPlan.AgentKind supportedKind() {
                return DagPlan.AgentKind.DW;
            }

            @Override
            public AgentEvidence execute(DagPlan.DagNode node, Map<String, Object> resolvedInput,
                                         AgentExecutionContext execCtx, TenantContext.Ctx tenantCtx, String traceId) {
                bothEntered.countDown();
                try {
                    assertTrue(bothEntered.await(2, TimeUnit.SECONDS), "并行节点未同时进入执行");
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return new AgentEvidence(node.stepId(), AgentEvidence.SourceType.DATA_WAREHOUSE,
                        "dw-ok", JSON.createObjectNode(), List.of(), null);
            }
        };

        DagPlan plan = new DagPlan("parallel", DagPlan.ExecutionMode.PARALLEL, List.of(
                new DagPlan.DagNode("kb1", DagPlan.AgentKind.KB, DagPlan.ExecutionMode.PARALLEL, List.of(), Map.of(), Map.of()),
                new DagPlan.DagNode("dw1", DagPlan.AgentKind.DW, DagPlan.ExecutionMode.PARALLEL, List.of(), Map.of(), Map.of())
        ));
        DagExecutor.DagRunResult res = new DagExecutor(List.of(kb, dw), 5000L).execute(plan, ctx(), "t-1");
        assertEquals(DagExecutor.NodeStatus.SUCCESS, res.statuses().get("kb1"));
        assertEquals(DagExecutor.NodeStatus.SUCCESS, res.statuses().get("dw1"));
        assertEquals(2, res.evidences().size());
    }

    @Test
    void chainedExecutionShouldInjectEntityIdsWithoutPuttingThemInSummary() {
        AtomicReference<Object> capturedIds = new AtomicReference<>();
        DagNodeExecutor kb = new DagNodeExecutor() {
            @Override
            public DagPlan.AgentKind supportedKind() {
                return DagPlan.AgentKind.KB;
            }

            @Override
            public AgentEvidence execute(DagPlan.DagNode node, Map<String, Object> resolvedInput,
                                         AgentExecutionContext execCtx, TenantContext.Ctx tenantCtx, String traceId) {
                return new AgentEvidence(node.stepId(), AgentEvidence.SourceType.KNOWLEDGE_BASE,
                        "召回 2 个实体", JSON.createObjectNode(), List.of(),
                        new AgentEvidence.ExtractedEntities("Product", "PRIMARY_KEY", List.of("SKU-1", "SKU-2"), true, false, 2));
            }
        };
        DagNodeExecutor dw = new DagNodeExecutor() {
            @Override
            public DagPlan.AgentKind supportedKind() {
                return DagPlan.AgentKind.DW;
            }

            @Override
            public AgentEvidence execute(DagPlan.DagNode node, Map<String, Object> resolvedInput,
                                         AgentExecutionContext execCtx, TenantContext.Ctx tenantCtx, String traceId) {
                capturedIds.set(resolvedInput.get("entity_ids"));
                return new AgentEvidence(node.stepId(), AgentEvidence.SourceType.DATA_WAREHOUSE,
                        "库存合计 10", JSON.createObjectNode(), List.of(), null);
            }
        };

        DagPlan plan = new DagPlan("chained", DagPlan.ExecutionMode.CHAINED, List.of(
                new DagPlan.DagNode("step1", DagPlan.AgentKind.KB, DagPlan.ExecutionMode.PARALLEL, List.of(), Map.of(), Map.of()),
                new DagPlan.DagNode("step2", DagPlan.AgentKind.DW, DagPlan.ExecutionMode.CHAINED, List.of("step1"),
                        Map.of("entity_ids", "{{step1.entity_ids}}", "entity_type", "{{step1.entity_type}}"), Map.of())
        ));
        DagExecutor.DagRunResult res = new DagExecutor(List.of(kb, dw), 5000L).execute(plan, ctx(), "t-2");
        assertEquals(List.of("SKU-1", "SKU-2"), capturedIds.get());
        assertEquals(DagExecutor.NodeStatus.SUCCESS, res.statuses().get("step2"));
    }

    @Test
    void failedUpstreamShouldSkipDownstreamWithoutAffectingSibling() {
        DagNodeExecutor kb = new DagNodeExecutor() {
            @Override
            public DagPlan.AgentKind supportedKind() {
                return DagPlan.AgentKind.KB;
            }

            @Override
            public AgentEvidence execute(DagPlan.DagNode node, Map<String, Object> resolvedInput,
                                         AgentExecutionContext execCtx, TenantContext.Ctx tenantCtx, String traceId) {
                if ("kb_fail".equals(node.stepId())) {
                    throw new RuntimeException("boom");
                }
                return new AgentEvidence(node.stepId(), AgentEvidence.SourceType.KNOWLEDGE_BASE,
                        "ok", JSON.createObjectNode(), List.of(), null);
            }
        };
        DagNodeExecutor dw = new DagNodeExecutor() {
            @Override
            public DagPlan.AgentKind supportedKind() {
                return DagPlan.AgentKind.DW;
            }

            @Override
            public AgentEvidence execute(DagPlan.DagNode node, Map<String, Object> resolvedInput,
                                         AgentExecutionContext execCtx, TenantContext.Ctx tenantCtx, String traceId) {
                return new AgentEvidence(node.stepId(), AgentEvidence.SourceType.DATA_WAREHOUSE,
                        "dw", JSON.createObjectNode(), List.of(), null);
            }
        };

        DagPlan plan = new DagPlan("partial-fail", DagPlan.ExecutionMode.CHAINED, List.of(
                new DagPlan.DagNode("kb_fail", DagPlan.AgentKind.KB, DagPlan.ExecutionMode.PARALLEL, List.of(), Map.of(), Map.of()),
                new DagPlan.DagNode("kb_ok", DagPlan.AgentKind.KB, DagPlan.ExecutionMode.PARALLEL, List.of(), Map.of(), Map.of()),
                new DagPlan.DagNode("dw_dep", DagPlan.AgentKind.DW, DagPlan.ExecutionMode.CHAINED, List.of("kb_fail"),
                        Map.of("entity_ids", "{{kb_fail.entity_ids}}"), Map.of())
        ));
        DagExecutor.DagRunResult res = new DagExecutor(List.of(kb, dw), 5000L).execute(plan, ctx(), "t-3");
        assertEquals(DagExecutor.NodeStatus.FAILED, res.statuses().get("kb_fail"));
        assertEquals(DagExecutor.NodeStatus.SUCCESS, res.statuses().get("kb_ok"));
        assertEquals(DagExecutor.NodeStatus.SKIPPED, res.statuses().get("dw_dep"));
    }

    @Test
    void cancelledFlagShouldSkipRemainingNodes() {
        DagNodeExecutor kb = new DagNodeExecutor() {
            @Override
            public DagPlan.AgentKind supportedKind() {
                return DagPlan.AgentKind.KB;
            }

            @Override
            public AgentEvidence execute(DagPlan.DagNode node, Map<String, Object> resolvedInput,
                                         AgentExecutionContext execCtx, TenantContext.Ctx tenantCtx, String traceId) {
                return new AgentEvidence(node.stepId(), AgentEvidence.SourceType.KNOWLEDGE_BASE,
                        "ok", JSON.createObjectNode(), List.of(), null);
            }
        };
        DagPlan plan = new DagPlan("cancel-test", DagPlan.ExecutionMode.PARALLEL, List.of(
                new DagPlan.DagNode("kb_1", DagPlan.AgentKind.KB, DagPlan.ExecutionMode.PARALLEL, List.of(), Map.of(), Map.of())
        ));
        java.util.concurrent.atomic.AtomicBoolean cancelFlag = new java.util.concurrent.atomic.AtomicBoolean(true);
        DagExecutor.DagRunResult res = new DagExecutor(List.of(kb), 5000L).execute(plan, ctx(), "t-cancel", cancelFlag);
        assertEquals(DagExecutor.NodeStatus.SKIPPED, res.statuses().get("kb_1"));
        assertTrue(res.evidences().isEmpty());
    }
}
