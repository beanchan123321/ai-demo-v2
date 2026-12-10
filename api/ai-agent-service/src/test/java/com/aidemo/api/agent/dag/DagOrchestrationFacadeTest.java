package com.aidemo.api.agent.dag;

import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.config.TenantContext;
import com.aidemo.api.agent.dto.AgentDtos;
import com.aidemo.api.agent.entity.AiAgent;
import com.aidemo.api.agent.entity.AiAgentRun;
import com.aidemo.api.agent.mapper.AiAgentRunMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DagOrchestrationFacadeTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Mock
    private DagPlanner planner;

    @Mock
    private SynthesizerService synthesizerService;

    @Mock
    private AiAgentRunMapper runMapper;

    @Test
    void tryExecuteShouldEmitTokenDeltaAndEvidenceEvents() throws Exception {
        DagNodeExecutor kbExec = new DagNodeExecutor() {
            @Override
            public DagPlan.AgentKind supportedKind() {
                return DagPlan.AgentKind.KB;
            }

            @Override
            public AgentEvidence execute(DagPlan.DagNode node, Map<String, Object> resolvedInput,
                                         AgentExecutionContext execCtx, TenantContext.Ctx tenantCtx, String traceId) {
                return new AgentEvidence(node.stepId(), AgentEvidence.SourceType.KNOWLEDGE_BASE,
                        "命中 1 条规范", JSON.createObjectNode(),
                        List.of(new AgentEvidence.CitationRef("WIKI", "1", "安全规范", List.of())),
                        null);
            }
        };

        AiAgentProperties props = new AiAgentProperties();
        props.getDag().setEnabled(true);
        DagOrchestrationFacade facade = new DagOrchestrationFacade(
                planner, List.of(kbExec), synthesizerService, runMapper, props);

        DagPlan plan = new DagPlan("检索规范", DagPlan.ExecutionMode.PARALLEL, List.of(
                new DagPlan.DagNode("step1", DagPlan.AgentKind.KB, DagPlan.ExecutionMode.PARALLEL,
                        List.of(), Map.of(), Map.of("query", "安全规范"))));
        TenantContext.Ctx ctx = new TenantContext.Ctx(1L, 100L, "bean", Set.of("USER"));
        when(planner.plan(anyLong(), anyString(), anyString(), any(), any())).thenReturn(Optional.of(plan));

        SynthesizerService.SynthesizedAnswer synth = new SynthesizerService.SynthesizedAnswer(
                "最终结论[KB-1]",
                List.of(new SynthesizerService.IndexedCitation("[KB-1]", "KNOWLEDGE_BASE", "WIKI", "1", "安全规范")),
                Map.of("KNOWLEDGE_BASE", List.of()),
                new EvidenceAligner.AlignedView(false, 0, 0, 0, 0, false, List.of()),
                42);
        when(synthesizerService.synthesize(anyLong(), anyString(), anyString(), any())).thenReturn(synth);

        AiAgentRun run = new AiAgentRun();
        run.setId(99L);
        run.setTraceId("trace-dag-1");
        AiAgent agent = new AiAgent();
        agent.setCode("supervisor");

        List<String> sentPayloads = new ArrayList<>();
        SseEmitter emitter = new SseEmitter(5000L) {
            @Override
            public void send(SseEventBuilder builder) {
                builder.build().forEach(part -> sentPayloads.add(String.valueOf(part.getData())));
            }
        };

        AgentDtos.ChatTurnResponse resp = facade.tryExecute(run, agent, 10L, "安全规范是什么", ctx, emitter);

        assertNotNull(resp);
        assertEquals("COMPLETED", resp.status());
        assertEquals("最终结论[KB-1]", resp.answer());
        assertTrue(sentPayloads.stream().anyMatch(p -> p.contains("delta=最终结论[KB-1]")),
                "token 事件应使用 delta 字段以对齐前端工作台");
        assertTrue(sentPayloads.stream().anyMatch(p -> p.contains("citations=")),
                "evidence 事件应包含 citations");
        verify(runMapper).updateRun(run);
    }

    @Test
    void tryExecuteShouldReturnNullWhenPlannerReturnsEmpty() {
        AiAgentProperties props = new AiAgentProperties();
        props.getDag().setEnabled(true);
        DagOrchestrationFacade facade = new DagOrchestrationFacade(
                planner, List.of(), synthesizerService, runMapper, props);
        TenantContext.Ctx ctx = new TenantContext.Ctx(1L, 100L, "bean", Set.of("USER"));
        when(planner.plan(anyLong(), anyString(), anyString(), any(), any())).thenReturn(Optional.empty());

        AiAgentRun run = new AiAgentRun();
        run.setId(100L);
        run.setTraceId("trace-dag-2");
        AiAgent agent = new AiAgent();
        agent.setCode("supervisor");

        assertNull(facade.tryExecute(run, agent, null, "普通问题", ctx, null));
    }

    @Test
    void tryExecuteShouldStreamTokensAndMarkDegradedWhenTrackFails() {
        DagNodeExecutor kbFail = new DagNodeExecutor() {
            @Override
            public DagPlan.AgentKind supportedKind() {
                return DagPlan.AgentKind.KB;
            }

            @Override
            public AgentEvidence execute(DagPlan.DagNode node, Map<String, Object> resolvedInput,
                                         AgentExecutionContext execCtx, TenantContext.Ctx tenantCtx, String traceId) {
                throw new RuntimeException("KB timeout");
            }
        };
        DagNodeExecutor dwOk = new DagNodeExecutor() {
            @Override
            public DagPlan.AgentKind supportedKind() {
                return DagPlan.AgentKind.DW;
            }

            @Override
            public AgentEvidence execute(DagPlan.DagNode node, Map<String, Object> resolvedInput,
                                         AgentExecutionContext execCtx, TenantContext.Ctx tenantCtx, String traceId) {
                return new AgentEvidence(node.stepId(), AgentEvidence.SourceType.DATA_WAREHOUSE,
                        "DW 正常返回", JSON.createObjectNode(), List.of(), null);
            }
        };

        AiAgentProperties props = new AiAgentProperties();
        props.getDag().setEnabled(true);
        DagOrchestrationFacade facade = new DagOrchestrationFacade(
                planner, List.of(kbFail, dwOk), synthesizerService, runMapper, props);
        com.aidemo.api.agent.service.ChatInterruptManager interruptMgr =
                org.mockito.Mockito.mock(com.aidemo.api.agent.service.ChatInterruptManager.class);
        when(interruptMgr.drainSupplements("sess-dag")).thenReturn(List.of("补充：只看近7天"));
        facade.setInterruptManager(interruptMgr);

        DagPlan plan = new DagPlan("双路降级", DagPlan.ExecutionMode.PARALLEL, List.of(
                new DagPlan.DagNode("kb_1", DagPlan.AgentKind.KB, DagPlan.ExecutionMode.PARALLEL,
                        List.of(), Map.of(), Map.of("query", "q")),
                new DagPlan.DagNode("dw_1", DagPlan.AgentKind.DW, DagPlan.ExecutionMode.PARALLEL,
                        List.of(), Map.of(), Map.of("query", "q"))));
        TenantContext.Ctx ctx = new TenantContext.Ctx(1L, 100L, "bean", Set.of("USER"));
        when(planner.plan(anyLong(), anyString(), anyString(), any(), any())).thenReturn(Optional.of(plan));

        when(synthesizerService.synthesizeStream(
                anyLong(), anyString(), anyString(), any(), any(), any(), any(), any(), any()))
                .thenAnswer(inv -> {
                    @SuppressWarnings("unchecked")
                    java.util.function.Consumer<String> onDelta = inv.getArgument(7);
                    onDelta.accept("部分成功");
                    onDelta.accept("结论");
                    return new SynthesizerService.SynthesizedAnswer(
                            "部分成功结论", List.of(), Map.of(),
                            new EvidenceAligner.AlignedView(false, 0, 0, 0, 0, false, List.of()), 12);
                });

        AiAgentRun run = new AiAgentRun();
        run.setId(101L);
        run.setTraceId("trace-dag-3");
        AiAgent agent = new AiAgent();
        agent.setCode("supervisor");

        List<String> sentPayloads = new ArrayList<>();
        SseEmitter emitter = new SseEmitter(5000L) {
            @Override
            public void send(SseEventBuilder builder) {
                builder.build().forEach(part -> sentPayloads.add(String.valueOf(part.getData())));
            }
        };

        AgentDtos.ChatTurnResponse resp = facade.tryExecute(
                run, agent, null, "双路问题", ctx, emitter,
                new java.util.concurrent.atomic.AtomicBoolean(false), "sess-dag");

        assertNotNull(resp);
        assertEquals("COMPLETED", resp.status());
        assertEquals("部分成功结论", resp.answer());
        assertTrue(sentPayloads.stream().anyMatch(p -> p.contains("stage=PRE_FINAL")));
        assertTrue(sentPayloads.stream().anyMatch(p -> p.contains("delta=部分成功")));
        assertTrue(sentPayloads.stream().anyMatch(p -> p.contains("degraded=true")));
        assertTrue(sentPayloads.stream().anyMatch(p -> p.contains("gaps=")));
    }
}
