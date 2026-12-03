package com.aidemo.api.agent;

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
import com.aidemo.api.agent.service.AgentOrchestratorService;
import com.aidemo.api.agent.service.AgentQueryRewriteService;
import com.aidemo.api.agent.service.PendingActionStore;
import com.aidemo.api.agent.service.ToolResultTrimmer;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AgentOrchestratorServiceTest {

    @Mock
    private AiAgentMapper agentMapper;
    @Mock
    private AiSkillMapper skillMapper;
    @Mock
    private AiToolRegistryMapper toolMapper;
    @Mock
    private AiAgentRunMapper runMapper;
    @Mock
    private AiGatewayClient aiGatewayClient;
    @Mock
    private PlatformToolExecutor toolExecutor;

    private AgentOrchestratorService service;

    @BeforeEach
    void setUp() {
        AiAgentProperties props = new AiAgentProperties();
        ObjectMapper om = new ObjectMapper();
        service = new AgentOrchestratorService(
                agentMapper, skillMapper, toolMapper, runMapper,
                aiGatewayClient, toolExecutor, new ToolResultTrimmer(om), props,
                new SnowflakeIdGenerator(1, 1), om);
        TenantContext.set(new TenantContext.Ctx(1L, 100L, "bean", Set.of("kb:retrieval:debug")));
        lenient().when(runMapper.insertStep(any())).thenReturn(1);
        lenient().when(runMapper.updateRun(any())).thenReturn(1);
        lenient().when(toolExecutor.executeWithOutcome(any(), any(), any(), anyString(), any()))
                .thenAnswer(inv -> new PlatformToolExecutor.ExecutionOutcome(
                        toolExecutor.execute(inv.getArgument(0), inv.getArgument(1), inv.getArgument(2), inv.getArgument(3)),
                        false, false));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private AiAgent sampleAgent(int maxSteps) {
        AiAgent agent = new AiAgent();
        agent.setId(10L);
        agent.setTenantId(1L);
        agent.setCode("kb-qa");
        agent.setName("知识问答专家");
        agent.setRoleType("SPECIALIST");
        agent.setSystemPrompt("你是知识问答专家");
        agent.setModelAlias("chat-default");
        agent.setMaxSteps(maxSteps);
        agent.setEnabled(true);
        return agent;
    }

    @Test
    void shouldLoadSkillProgressivelyAndComplete() {
        AiAgent agent = sampleAgent(6);
        AiSkill skill = new AiSkill();
        skill.setId(20L);
        skill.setCode("kb-qa-sop");
        skill.setName("知识问答SOP");
        skill.setDescription("查知识库时触发");
        skill.setInstructionsMd("SECRET_SOP_CONTENT");

        AiToolRegistry searchTool = new AiToolRegistry();
        searchTool.setCode("kb_hybrid_search");
        searchTool.setName("知识检索");
        searchTool.setDescription("混合检索");
        searchTool.setRiskLevel("READ");
        searchTool.setRequiredPerm("kb:retrieval:debug");
        searchTool.setInputSchemaJson("{}");
        searchTool.setEnabled(true);

        when(skillMapper.listPublishedByAgent(1L, 10L)).thenReturn(List.of(skill));
        when(agentMapper.listToolCodes(1L, 10L)).thenReturn(List.of());
        when(skillMapper.listToolCodes(1L, 20L)).thenReturn(List.of("kb_hybrid_search"));
        when(toolMapper.listByCodes(List.of("kb_hybrid_search"))).thenReturn(List.of(searchTool));
        when(toolExecutor.execute(eq(searchTool), any(), any(), anyString())).thenReturn("{\"hits\":[\"doc1\"]}");

        when(aiGatewayClient.chat(eq(1L), anyString(), anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(new AiGatewayClient.ChatResult("qwen", "{\"thought\":\"先加载SOP\",\"action\":\"load_skill\",\"skillCode\":\"kb-qa-sop\"}", 10, 10))
                .thenReturn(new AiGatewayClient.ChatResult("qwen", "{\"thought\":\"调用检索\",\"action\":\"call_tool\",\"toolCode\":\"kb_hybrid_search\",\"toolArgs\":{\"query\":\"规范\"}}", 15, 15))
                .thenReturn(new AiGatewayClient.ChatResult("qwen", "{\"thought\":\"完成\",\"action\":\"final_answer\",\"finalAnswer\":\"已查到规范 doc1\"}", 20, 20));

        AiAgentRun run = new AiAgentRun();
        run.setId(99L);
        run.setTenantId(1L);
        run.setUserId(100L);
        run.setTraceId("trace-1");
        run.setUserMessage("规范是什么");
        run.setStepCount(0);
        run.setTotalTokens(0);

        service.executeLoop(run, agent, 1L, TenantContext.require(), null, new AtomicBoolean(false), null);

        ArgumentCaptor<String> sysPromptCaptor = ArgumentCaptor.forClass(String.class);
        verify(aiGatewayClient, org.mockito.Mockito.times(3)).chat(eq(1L), anyString(), anyString(), anyString(), sysPromptCaptor.capture(), anyString(), any());
        assertFalse(sysPromptCaptor.getAllValues().get(0).contains("SECRET_SOP_CONTENT"));
        assertEquals("COMPLETED", run.getStatus());
        assertEquals("已查到规范 doc1", run.getFinalAnswer());
        assertEquals(3, run.getStepCount());
    }

    @Test
    void shouldAbortWhenExceedingMaxSteps() {
        AiAgent agent = sampleAgent(2);
        when(skillMapper.listPublishedByAgent(1L, 10L)).thenReturn(List.of());
        when(agentMapper.listToolCodes(1L, 10L)).thenReturn(List.of());
        when(aiGatewayClient.chat(eq(1L), anyString(), anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(new AiGatewayClient.ChatResult("qwen", "{\"thought\":\"loop\",\"action\":\"load_skill\",\"skillCode\":\"none\"}", 10, 10));

        AiAgentRun run = new AiAgentRun();
        run.setId(101L);
        run.setTenantId(1L);
        run.setUserId(100L);
        run.setTraceId("trace-2");
        run.setUserMessage("死循环测试");
        run.setStepCount(0);
        run.setTotalTokens(0);

        service.executeLoop(run, agent, null, TenantContext.require(), null, new AtomicBoolean(false), null);

        assertEquals("ABORTED", run.getStatus());
        assertEquals(2, run.getStepCount());
        assertTrue(run.getErrorMessage().contains("最大执行步数上限(2)"));
    }

    @Test
    void shouldSuspendOnWriteToolAndResumeAfterApproval() {
        AiAgent agent = sampleAgent(5);
        AiToolRegistry writeTool = new AiToolRegistry();
        writeTool.setCode("kb_wiki_resynthesize");
        writeTool.setName("Wiki重合成");
        writeTool.setDescription("写操作");
        writeTool.setRiskLevel("WRITE");
        writeTool.setRequiredPerm("kb:wiki:edit");
        writeTool.setInputSchemaJson("{}");
        writeTool.setEnabled(true);

        TenantContext.set(new TenantContext.Ctx(1L, 100L, "bean", Set.of("kb:wiki:edit")));
        when(skillMapper.listPublishedByAgent(1L, 10L)).thenReturn(List.of());
        when(agentMapper.listToolCodes(1L, 10L)).thenReturn(List.of("kb_wiki_resynthesize"));
        when(toolMapper.listByCodes(List.of("kb_wiki_resynthesize"))).thenReturn(List.of(writeTool));
        when(aiGatewayClient.chat(eq(1L), anyString(), anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(new AiGatewayClient.ChatResult("qwen", "{\"thought\":\"触发写操作\",\"action\":\"call_tool\",\"toolCode\":\"kb_wiki_resynthesize\",\"toolArgs\":{\"id\":88}}", 10, 10));

        AiAgentRun run = new AiAgentRun();
        run.setId(102L);
        run.setTenantId(1L);
        run.setUserId(100L);
        run.setAgentId(10L);
        run.setTraceId("trace-3");
        run.setUserMessage("重合成词条");
        run.setStepCount(0);
        run.setTotalTokens(0);

        service.executeLoop(run, agent, null, TenantContext.require(), null, new AtomicBoolean(false), null);

        assertEquals("WAITING_APPROVAL", run.getStatus());
        verify(toolExecutor, never()).execute(any(), any(), any(), anyString());

        // 模拟用户拒绝审批
        AiAgentStep pending = new AiAgentStep();
        pending.setId(500L);
        pending.setToolCode("kb_wiki_resynthesize");
        pending.setApprovalStatus("PENDING");
        when(runMapper.findRunById(1L, 102L)).thenReturn(run);
        when(runMapper.findPendingStep(1L, 102L, 500L)).thenReturn(pending);

        AiAgentRun rejected = service.approveRun(new AgentDtos.RunApproveReq(102L, 500L, false, "风险过高"));
        assertEquals("ABORTED", rejected.getStatus());
        verify(toolExecutor, never()).execute(any(), any(), any(), anyString());
    }

    @Test
    void shouldEnforcePermissionIntersectionAndCrossTenantIsolation() {
        AiAgent agent = sampleAgent(4);
        AiToolRegistry restricted = new AiToolRegistry();
        restricted.setCode("kb_wiki_resynthesize");
        restricted.setRiskLevel("WRITE");
        restricted.setRequiredPerm("kb:wiki:edit");
        restricted.setEnabled(true);

        // 当前用户只有 kb:retrieval:debug，没有 kb:wiki:edit
        when(skillMapper.listPublishedByAgent(1L, 10L)).thenReturn(List.of());
        when(agentMapper.listToolCodes(1L, 10L)).thenReturn(List.of("kb_wiki_resynthesize"));
        when(toolMapper.listByCodes(List.of("kb_wiki_resynthesize"))).thenReturn(List.of(restricted));
        when(aiGatewayClient.chat(eq(1L), anyString(), anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(new AiGatewayClient.ChatResult("qwen", "{\"thought\":\"越权尝试\",\"action\":\"call_tool\",\"toolCode\":\"kb_wiki_resynthesize\",\"toolArgs\":{\"id\":1}}", 10, 10))
                .thenReturn(new AiGatewayClient.ChatResult("qwen", "{\"thought\":\"无权限\",\"action\":\"final_answer\",\"finalAnswer\":\"无权限\"}", 10, 10));

        AiAgentRun run = new AiAgentRun();
        run.setId(103L);
        run.setTenantId(1L);
        run.setUserId(100L);
        run.setTraceId("trace-4");
        run.setUserMessage("越权测试");
        run.setStepCount(0);
        run.setTotalTokens(0);

        service.executeLoop(run, agent, null, TenantContext.require(), null, new AtomicBoolean(false), null);
        verify(toolExecutor, never()).execute(any(), any(), any(), anyString());
        assertEquals("COMPLETED", run.getStatus());

        // 跨租户/跨用户访问 Run 轨迹拦截
        when(runMapper.findRunById(eq(1L), anyLong())).thenReturn(null);
        assertThrows(BusinessException.class, () -> service.listSteps(999L));
    }

    @Test
    void shouldRunReadToolsConcurrentlyInVirtualThreadsAndDetectRepeatLoop() {
        AiAgent agent = sampleAgent(8);
        AiToolRegistry t1 = new AiToolRegistry();
        t1.setCode("kb_hybrid_search");
        t1.setName("检索");
        t1.setDescription("d1");
        t1.setRiskLevel("READ");
        t1.setInputSchemaJson("{}");
        t1.setEnabled(true);

        AiToolRegistry t2 = new AiToolRegistry();
        t2.setCode("kb_wiki_lookup");
        t2.setName("Wiki");
        t2.setDescription("d2");
        t2.setRiskLevel("READ");
        t2.setInputSchemaJson("{}");
        t2.setEnabled(true);

        when(skillMapper.listPublishedByAgent(1L, 10L)).thenReturn(List.of());
        when(agentMapper.listToolCodes(1L, 10L)).thenReturn(List.of("kb_hybrid_search", "kb_wiki_lookup"));
        when(toolMapper.listByCodes(any())).thenReturn(List.of(t1, t2));
        when(toolExecutor.executeWithOutcome(any(), any(), any(), any(), any()))
                .thenAnswer(inv -> {
                    TenantContext.Ctx ctxInThread = TenantContext.get();
                    return new PlatformToolExecutor.ExecutionOutcome(
                            "{\"tenant\":" + (ctxInThread != null ? ctxInThread.tenantId() : -1) + "}",
                            false, false);
                });

        when(aiGatewayClient.chat(eq(1L), anyString(), anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(new AiGatewayClient.ChatResult("qwen",
                        "{\"thought\":\"并发读\",\"action\":\"CALL_TOOL\",\"toolCalls\":[{\"toolCode\":\"kb_hybrid_search\",\"toolArgs\":{\"query\":\"a\"}},{\"toolCode\":\"kb_wiki_lookup\",\"toolArgs\":{\"keyword\":\"b\"}}]}", 10, 10))
                .thenReturn(new AiGatewayClient.ChatResult("qwen",
                        "{\"thought\":\"重复1\",\"action\":\"CALL_TOOL\",\"toolCode\":\"kb_hybrid_search\",\"toolArgs\":{\"query\":\"same\"}}", 10, 10))
                .thenReturn(new AiGatewayClient.ChatResult("qwen",
                        "{\"thought\":\"重复2\",\"action\":\"CALL_TOOL\",\"toolCode\":\"kb_hybrid_search\",\"toolArgs\":{\"query\":\"same\"}}", 10, 10))
                .thenReturn(new AiGatewayClient.ChatResult("qwen",
                        "{\"thought\":\"重复3\",\"action\":\"CALL_TOOL\",\"toolCode\":\"kb_hybrid_search\",\"toolArgs\":{\"query\":\"same\"}}", 10, 10));

        AiAgentRun run = new AiAgentRun();
        run.setId(104L);
        run.setTenantId(1L);
        run.setUserId(100L);
        run.setAgentCode("kb-qa");
        run.setTraceId("trace-5");
        run.setUserMessage("并发与死循环测试");
        run.setStepCount(0);
        run.setTotalTokens(0);

        service.executeLoop(run, agent, null, TenantContext.require(), null, new AtomicBoolean(false), null);

        assertEquals("ABORTED", run.getStatus());
        assertTrue(run.getErrorMessage().contains("同参死循环"));
    }

    @Test
    void shouldEnforceWriteIdempotencyAndSupportBranchReplay() {
        AiAgentRun run = new AiAgentRun();
        run.setId(201L);
        run.setTenantId(1L);
        run.setUserId(100L);
        run.setAgentId(10L);
        run.setStatus("WAITING_APPROVAL");
        run.setUserMessage("重合成");

        AiAgentStep pending = new AiAgentStep();
        pending.setId(301L);
        pending.setStepNo(1);
        pending.setToolCode("kb_wiki_resynthesize");
        pending.setApprovalStatus("PENDING");

        AiAgentStep alreadyApproved = new AiAgentStep();
        alreadyApproved.setApprovalStatus("APPROVED");

        when(runMapper.findRunById(1L, 201L)).thenReturn(run);
        when(runMapper.findPendingStep(1L, 201L, 301L)).thenReturn(pending);
        when(runMapper.findByIdempotencyKey(1L, "201:1")).thenReturn(alreadyApproved);

        AiAgentRun res = service.approveRun(new AgentDtos.RunApproveReq(201L, 301L, true, "ok"));
        assertEquals(201L, res.getId());
        verify(toolExecutor, never()).executeWithOutcome(any(), any(), any(), anyString(), anyString());

        // 分支重跑测试（不污染原记录 201）
        AiAgent agent = sampleAgent(4);
        when(agentMapper.findById(1L, 10L)).thenReturn(agent);
        when(runMapper.listStepsByRunId(1L, 201L)).thenReturn(List.of());
        when(skillMapper.listPublishedByAgent(1L, 10L)).thenReturn(List.of());
        when(agentMapper.listToolCodes(1L, 10L)).thenReturn(List.of());
        when(aiGatewayClient.chat(eq(1L), anyString(), anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(new AiGatewayClient.ChatResult("qwen", "{\"thought\":\"ok\",\"action\":\"FINAL_ANSWER\",\"finalAnswer\":\"replayed\"}", 10, 10));
        when(runMapper.findRunById(eq(1L), org.mockito.AdditionalMatchers.not(eq(201L)))).thenAnswer(inv -> {
            AiAgentRun r = new AiAgentRun();
            r.setId(inv.getArgument(1));
            r.setStatus("COMPLETED");
            return r;
        });

        AiAgentRun branch = service.replayRun(201L, 1);
        assertEquals("COMPLETED", branch.getStatus());
        assertFalse(branch.getId().equals(201L));
    }

    @Test
    void dispatchSkillActionShouldEnforcePublishedSkillAndToolPermissions() {
        AiSkill skill = new AiSkill();
        skill.setId(88L);
        skill.setCode("admin-role-audit-sop");
        skill.setName("角色合规巡检 SOP");
        skill.setStatus("PUBLISHED");
        skill.setInstructionsMd("# 巡检步骤\n1. 查询角色详情");

        AiToolRegistry readTool = new AiToolRegistry();
        readTool.setCode("admin_role_detail");
        readTool.setRiskLevel("READ");
        readTool.setRequiredPerm("kb:retrieval:debug");
        readTool.setEnabled(true);

        when(skillMapper.findByCode(1L, "admin-role-audit-sop")).thenReturn(skill);
        when(skillMapper.listToolCodes(1L, 88L)).thenReturn(List.of("admin_role_detail"));
        when(toolMapper.listByCodes(List.of("admin_role_detail"))).thenReturn(List.of(readTool));
        org.mockito.Mockito.doReturn(new PlatformToolExecutor.ExecutionOutcome("{\"role\":\"SYS_ADMIN\"}", false, false))
                .when(toolExecutor).executeWithOutcome(eq(readTool), any(), any(), anyString(), eq("skill-idem-1"));

        java.util.Map<String, Object> res = service.dispatchAction(
                new AgentDtos.DispatchActionReq("SKILL", "admin-role-audit-sop", java.util.Map.of("id", 1L)),
                "skill-idem-1");

        assertEquals("COMPLETED", res.get("status"));
        assertEquals("admin-role-audit-sop", res.get("skillCode"));

        // 未绑定到 Skill 的 toolCode 禁止调用
        BusinessException ex = assertThrows(BusinessException.class, () ->
                service.dispatchAction(
                        new AgentDtos.DispatchActionReq("SKILL", "admin-role-audit-sop", java.util.Map.of("toolCode", "unbound_tool")),
                        "skill-idem-2"));
        assertEquals(403, ex.getCode());
    }

    @Test
    void finalAnswerObjectNodeShouldNotLeakRawReactEnvelope() {
        AiAgent agent = sampleAgent(4);
        when(skillMapper.listPublishedByAgent(1L, 10L)).thenReturn(List.of());
        when(agentMapper.listToolCodes(1L, 10L)).thenReturn(List.of());
        when(aiGatewayClient.chat(eq(1L), anyString(), anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(new AiGatewayClient.ChatResult(
                        "qwen",
                        "{\"thought\":\"查询完成\",\"action\":\"FINAL_ANSWER\",\"finalAnswer\":{\"count\":2,\"status\":\"ok\"}}",
                        10, 12));

        AiAgentRun run = new AiAgentRun();
        run.setId(501L);
        run.setTenantId(1L);
        run.setUserId(100L);
        run.setAgentId(10L);
        run.setTraceId("trace-501");
        run.setUserMessage("统计状态");

        service.executeLoop(run, agent, null, TenantContext.require(), null, new AtomicBoolean(false), null);

        assertEquals("COMPLETED", run.getStatus());
        assertFalse(run.getFinalAnswer().contains("\"thought\""));
        assertTrue(run.getFinalAnswer().contains("\"count\" : 2") || run.getFinalAnswer().contains("\"count\": 2"));
    }

    @Test
    void missingFinalAnswerShouldFallbackToThoughtInsteadOfRawJson() {
        AiAgent agent = sampleAgent(4);
        when(skillMapper.listPublishedByAgent(1L, 10L)).thenReturn(List.of());
        when(agentMapper.listToolCodes(1L, 10L)).thenReturn(List.of());
        when(aiGatewayClient.chat(eq(1L), anyString(), anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(new AiGatewayClient.ChatResult(
                        "qwen",
                        "{\"thought\":\"请先指定需要查询的知识库名称\",\"action\":\"ASK_USER\"}",
                        8, 10));

        AiAgentRun run = new AiAgentRun();
        run.setId(502L);
        run.setTenantId(1L);
        run.setUserId(100L);
        run.setAgentId(10L);
        run.setTraceId("trace-502");
        run.setUserMessage("帮我查一下");

        service.executeLoop(run, agent, null, TenantContext.require(), null, new AtomicBoolean(false), null);

        assertEquals("COMPLETED", run.getStatus());
        assertEquals("请先指定需要查询的知识库名称", run.getFinalAnswer());
    }

    @Test
    void shouldPassRewrittenQueryToSupervisorWhilePreservingRawQuery() {
        PendingActionStore pendingStore = org.mockito.Mockito.mock(PendingActionStore.class);
        AgentQueryRewriteService rewriteService = org.mockito.Mockito.mock(AgentQueryRewriteService.class);
        AiAgentProperties props = new AiAgentProperties();
        ObjectMapper om = new ObjectMapper();
        AgentOrchestratorService orchWithRewrite = new AgentOrchestratorService(
                agentMapper, skillMapper, toolMapper, runMapper,
                aiGatewayClient, toolExecutor, new ToolResultTrimmer(om), props,
                new SnowflakeIdGenerator(1, 1), om, pendingStore, rewriteService);

        AiAgent sup = sampleAgent(4);
        sup.setRoleType("SUPERVISOR");
        sup.setCode("enterprise-supervisor");

        when(pendingStore.get("sess-rw-1")).thenReturn(java.util.Optional.empty());
        when(skillMapper.listPublishedByAgent(1L, 10L)).thenReturn(List.of());
        when(agentMapper.listToolCodes(1L, 10L)).thenReturn(List.of());
        when(rewriteService.rewrite(eq("sess-rw-1"), any(), eq("他的报销规范是什么？"), eq(1L), eq("trace-601")))
                .thenReturn(new QueryRewriteResult(
                        "查询研发部员工张三的报销审批规范", QueryRewriteResult.DomainIntent.KB_QA, 0.93, false, List.of()));
        when(aiGatewayClient.chat(eq(1L), eq("trace-601"), eq("agent-orchestration"), anyString(), anyString(), anyString(), any()))
                .thenReturn(new AiGatewayClient.ChatResult("qwen", "{\"thought\":\"ok\",\"action\":\"FINAL_ANSWER\",\"finalAnswer\":\"已查到张三报销规范\"}", 10, 10));

        AiAgentRun run = new AiAgentRun();
        run.setId(601L);
        run.setTenantId(1L);
        run.setUserId(100L);
        run.setAgentId(10L);
        run.setTraceId("trace-601");
        run.setUserMessage("他的报销规范是什么？");

        AgentDtos.ChatTurnResponse resp = orchWithRewrite.executeTurn(
                run, sup, 1L, "sess-rw-1", TenantContext.require(), null, new AtomicBoolean(false));

        assertEquals(AgentDtos.ResponseType.ANSWER, resp.responseType());
        assertEquals("他的报销规范是什么？", run.getUserMessage());
        ArgumentCaptor<String> userMsgCaptor = ArgumentCaptor.forClass(String.class);
        verify(aiGatewayClient).chat(eq(1L), eq("trace-601"), eq("agent-orchestration"), anyString(), anyString(), userMsgCaptor.capture(), any());
        assertTrue(userMsgCaptor.getValue().contains("查询研发部员工张三的报销审批规范"));
    }

    @Test
    void lowConfidenceRewriteShouldTriggerClarifyAndSkipSupervisor() {
        PendingActionStore pendingStore = org.mockito.Mockito.mock(PendingActionStore.class);
        AgentQueryRewriteService rewriteService = org.mockito.Mockito.mock(AgentQueryRewriteService.class);
        AiAgentProperties props = new AiAgentProperties();
        ObjectMapper om = new ObjectMapper();
        AgentOrchestratorService orchWithRewrite = new AgentOrchestratorService(
                agentMapper, skillMapper, toolMapper, runMapper,
                aiGatewayClient, toolExecutor, new ToolResultTrimmer(om), props,
                new SnowflakeIdGenerator(1, 1), om, pendingStore, rewriteService);

        AiAgent sup = sampleAgent(4);
        sup.setRoleType("SUPERVISOR");

        when(pendingStore.get("sess-rw-2")).thenReturn(java.util.Optional.empty());
        when(rewriteService.rewrite(eq("sess-rw-2"), any(), eq("帮我处理张三账号"), eq(1L), eq("trace-602")))
                .thenReturn(new QueryRewriteResult(
                        "帮我处理张三账号", QueryRewriteResult.DomainIntent.AMBIGUOUS, 0.52, true,
                        List.of("停用张三账号", "办理张三离职回收")));

        AiAgentRun run = new AiAgentRun();
        run.setId(602L);
        run.setTenantId(1L);
        run.setUserId(100L);
        run.setAgentId(10L);
        run.setTraceId("trace-602");
        run.setUserMessage("帮我处理张三账号");

        AgentDtos.ChatTurnResponse resp = orchWithRewrite.executeTurn(
                run, sup, null, "sess-rw-2", TenantContext.require(), null, new AtomicBoolean(false));

        assertEquals(AgentDtos.ResponseType.CLARIFY, resp.responseType());
        assertEquals(3, resp.actionPayload().options().size());
        assertEquals("OTHER", resp.actionPayload().options().get(2).id());
        verify(pendingStore).save(eq("sess-rw-2"), any(PendingAction.class));
        verify(aiGatewayClient, never()).chat(any(Long.class), anyString(), eq("agent-orchestration"), anyString(), anyString(), anyString(), any());
    }

    @Test
    void pendingConfirmShouldBypassQueryRewriteAndResumeDirectly() {
        PendingActionStore pendingStore = org.mockito.Mockito.mock(PendingActionStore.class);
        AgentQueryRewriteService rewriteService = org.mockito.Mockito.mock(AgentQueryRewriteService.class);
        AiAgentProperties props = new AiAgentProperties();
        ObjectMapper om = new ObjectMapper();
        AgentOrchestratorService orchWithRewrite = new AgentOrchestratorService(
                agentMapper, skillMapper, toolMapper, runMapper,
                aiGatewayClient, toolExecutor, new ToolResultTrimmer(om), props,
                new SnowflakeIdGenerator(1, 1), om, pendingStore, rewriteService);

        AiAgent sup = sampleAgent(4);
        sup.setRoleType("SUPERVISOR");
        PendingAction pending = new PendingAction(
                PendingAction.Type.CONFIRM, "admin-ops-specialist", "admin_user_toggle_status", "停用账号",
                "zhangsan", java.util.Map.of("userId", 42), null, "确认停用?", "无法登录", System.currentTimeMillis());

        when(pendingStore.get("sess-rw-3")).thenReturn(java.util.Optional.of(pending));
        AiAgent sp = sampleAgent(4);
        sp.setCode("admin-ops-specialist");
        when(agentMapper.findByCode(1L, "admin-ops-specialist")).thenReturn(sp);
        when(skillMapper.listPublishedByAgent(1L, 10L)).thenReturn(List.of());
        when(agentMapper.listToolCodes(1L, 10L)).thenReturn(List.of());
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-delegate"), anyString(), anyString(), anyString(), any()))
                .thenReturn(new AiGatewayClient.ChatResult("qwen", "{\"thought\":\"ok\",\"action\":\"FINAL_ANSWER\",\"finalAnswer\":\"已执行停用\"}", 8, 8));

        AiAgentRun run = new AiAgentRun();
        run.setId(603L);
        run.setTenantId(1L);
        run.setUserId(100L);
        run.setAgentId(10L);
        run.setTraceId("trace-603");
        run.setUserMessage("确认");

        AgentDtos.ChatTurnResponse resp = orchWithRewrite.executeTurn(
                run, sup, null, "sess-rw-3", TenantContext.require(), null, new AtomicBoolean(false));

        assertEquals(AgentDtos.ResponseType.ANSWER, resp.responseType());
        assertEquals("已执行停用", resp.answer());
        verify(pendingStore).delete("sess-rw-3");
        verify(rewriteService, never()).rewrite(anyString(), any(), anyString(), any(Long.class), anyString());
    }
}
