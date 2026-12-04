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
    void dwDatasetCountShouldUseVisibleDatasetTotalWithoutRequestingDatasetId() {
        DwTestContext context = prepareDwDelegate("总共有多少个数据集", 4,
                "{\"code\":200,\"data\":{\"total\":3,\"records\":["
                        + "{\"id\":\"42\",\"name\":\"异常日志\"},"
                        + "{\"id\":\"43\",\"name\":\"业务记录\"},"
                        + "{\"id\":\"44\",\"name\":\"指标汇总\"}]}}", List.of());
        stubSupervisorUsingDelegateResult("总共有多少个数据集");
        when(toolExecutor.execute(any(), any(), any(), anyString()))
                .thenReturn(context.datasetListResult());

        AgentDtos.ChatTurnResponse response = executeDwQuestion(context, "总共有多少个数据集");

        assertTrue(response.answer().contains("当前可见的数据集共 3 个"), response.answer());
        verify(toolExecutor).execute(eq(context.dispatchTool()), any(), any(), anyString());
        verify(aiGatewayClient, never()).chat(eq(1L), anyString(), eq("agent-delegate"), anyString(), anyString(), anyString(), any());
        verify(toolExecutor, never()).execute(eq(context.dispatchTool()), org.mockito.ArgumentMatchers.argThat(args ->
                "dw_dataset_query".equals(args.get("actionCode"))), any(), anyString());
    }

    @Test
    void dwSpecialistShouldInjectSkillAndFeedToolResultsIntoLaterModelTurns() {
        AiSkill skill = new AiSkill();
        skill.setId(21L);
        skill.setCode("dw-dataset-analytics-sop");
        skill.setDescription("先发现数据集，再读取字段语义并执行统计");
        skill.setInstructionsMd("SOP_SENTINEL: 先查推荐字段，再执行聚合。");
        DwTestContext context = prepareDwDelegate("12月3日有多少异常数据", 5,
                "{\"code\":200,\"data\":{\"total\":1,\"records\":[{\"id\":\"42\",\"name\":\"异常日志\"}]}}",
                List.of(skill));
        when(skillMapper.listToolCodes(1L, 21L)).thenReturn(List.of("ontology_action_dispatch"));
        stubSupervisorUsingDelegateResult("12月3日有多少异常数据");
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-delegate"), anyString(), anyString(), anyString(), any()))
                .thenReturn(chat("{\"thought\":\"读取推荐字段\",\"action\":\"CALL_TOOL\",\"toolCode\":\"ontology_action_dispatch\","
                        + "\"toolArgs\":{\"actionCode\":\"dw_dataset_recommend\",\"params\":{\"datasetId\":42}}}"))
                .thenReturn(chat("{\"thought\":\"按推荐字段统计\",\"action\":\"CALL_TOOL\",\"toolCode\":\"ontology_action_dispatch\","
                        + "\"toolArgs\":{\"actionCode\":\"dw_dataset_query\",\"params\":{\"datasetId\":42,\"metrics\":[{\"field\":\"id\",\"agg\":\"count\"}],\"filters\":[{\"field\":\"log_date\",\"op\":\"=\",\"value\":\"2026-12-03\"}]}}}"))
                .thenReturn(chat("{\"thought\":\"完成\",\"action\":\"FINAL_ANSWER\",\"finalAnswer\":\"12月3日异常数据3条\"}"));
        when(toolExecutor.execute(eq(context.dispatchTool()), any(), any(), anyString())).thenAnswer(invocation -> {
            java.util.Map<String, Object> args = invocation.getArgument(1);
            String actionCode = String.valueOf(args.get("actionCode"));
            return switch (actionCode) {
                case "dw_dataset_list" -> context.datasetListResult();
                case "dw_dataset_recommend" -> "{\"code\":200,\"data\":{\"recommendedMetrics\":[\"id\"],\"dateField\":\"log_date\"}}";
                case "dw_dataset_query" -> "{\"code\":200,\"data\":{\"total\":3,\"records\":[{\"count\":3}]}}";
                default -> "{\"code\":400,\"message\":\"unexpected action\"}";
            };
        });

        AgentDtos.ChatTurnResponse response = executeDwQuestion(context, "12月3日有多少异常数据");

        assertTrue(response.answer().contains("12月3日异常数据3条"), response.answer());
        ArgumentCaptor<String> systemPrompts = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> userPrompts = ArgumentCaptor.forClass(String.class);
        verify(aiGatewayClient, org.mockito.Mockito.times(3)).chat(eq(1L), anyString(), eq("agent-delegate"),
                anyString(), systemPrompts.capture(), userPrompts.capture(), any());
        ArgumentCaptor<String> supervisorPrompts = ArgumentCaptor.forClass(String.class);
        verify(aiGatewayClient, org.mockito.Mockito.times(2)).chat(eq(1L), anyString(),
                eq("agent-orchestration"), anyString(), anyString(), supervisorPrompts.capture(), any());
        assertTrue(supervisorPrompts.getAllValues().get(1).contains("DELEGATE[dw-data-specialist] RESULT:"));
        assertTrue(supervisorPrompts.getAllValues().get(1).contains("12月3日异常数据3条"));
        assertTrue(systemPrompts.getAllValues().get(0).contains("dw-dataset-analytics-sop"));
        assertTrue(systemPrompts.getAllValues().get(0).contains(skill.getDescription()));
        assertTrue(systemPrompts.getAllValues().get(0).contains(skill.getInstructionsMd()));
        assertTrue(userPrompts.getAllValues().get(1).contains("recommendedMetrics"));
        assertTrue(userPrompts.getAllValues().get(2).contains("\"count\":3"));
    }

    @Test
    void dwSpecialistShouldAcceptSuccessfulOntologyAggregatePreviewAsCountEvidence() {
        DwTestContext context = prepareDwDelegate("12月3日有多少异常数据", 4,
                "{\"code\":200,\"data\":{\"total\":1,\"records\":[{\"id\":\"42\",\"name\":\"异常日志\"}]}}", List.of());
        stubSupervisorUsingDelegateResult("12月3日有多少异常数据");
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-delegate"), anyString(), anyString(), anyString(), any()))
                .thenReturn(chat("{\"thought\":\"按本体语义聚合\",\"action\":\"CALL_TOOL\",\"toolCode\":\"ontology_preview_objects\","
                        + "\"toolArgs\":{\"classCode\":\"DwDataset\",\"groups\":[],\"metrics\":[{\"field\":\"id\",\"agg\":\"count\"}],"
                        + "\"filterSpecs\":[{\"field\":\"log_date\",\"operator\":\"=\",\"value\":\"2026-12-03\"}]}}"))
                .thenReturn(chat("{\"thought\":\"完成\",\"action\":\"FINAL_ANSWER\",\"finalAnswer\":\"12月3日异常数据3条\"}"));
        when(toolExecutor.execute(eq(context.dispatchTool()), any(), any(), anyString())).thenReturn(context.datasetListResult());
        when(toolExecutor.execute(eq(context.previewTool()), any(), any(), anyString()))
                .thenReturn("{\"code\":200,\"data\":{\"total\":1,\"records\":[{\"count\":3}]}}");

        AgentDtos.ChatTurnResponse response = executeDwQuestion(context, "12月3日有多少异常数据");

        assertTrue(response.answer().contains("12月3日异常数据3条"), response.answer());
        verify(toolExecutor).execute(eq(context.previewTool()), org.mockito.ArgumentMatchers.argThat(args ->
                args.containsKey("metrics") && args.containsKey("filterSpecs")), any(), anyString());
        ArgumentCaptor<String> supervisorPrompts = ArgumentCaptor.forClass(String.class);
        verify(aiGatewayClient, org.mockito.Mockito.times(2)).chat(eq(1L), anyString(),
                eq("agent-orchestration"), anyString(), anyString(), supervisorPrompts.capture(), any());
        assertTrue(supervisorPrompts.getAllValues().get(1).contains("12月3日异常数据3条"));
    }

    @Test
    void dwSpecialistShouldNotReturnModelZeroWhenNoAggregateQuerySucceeded() {
        DwTestContext context = prepareDwDelegate("12月3日有多少异常数据", 4,
                "{\"code\":200,\"data\":{\"total\":1,\"records\":[{\"id\":\"42\",\"name\":\"异常日志\"}]}}", List.of());
        stubSupervisorUsingDelegateResult("12月3日有多少异常数据");
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-delegate"), anyString(), anyString(), anyString(), any()))
                .thenReturn(chat("{\"thought\":\"查询异常日志\",\"action\":\"CALL_TOOL\",\"toolCode\":\"ontology_action_dispatch\","
                        + "\"toolArgs\":{\"actionCode\":\"dw_dataset_query\",\"params\":{\"datasetId\":42,\"metrics\":[{\"field\":\"id\",\"agg\":\"count\"}]}}}"))
                .thenReturn(chat("{\"thought\":\"返回模型猜测\",\"action\":\"FINAL_ANSWER\",\"finalAnswer\":\"0条\"}"));
        when(toolExecutor.execute(eq(context.dispatchTool()), any(), any(), anyString())).thenAnswer(invocation -> {
            java.util.Map<String, Object> args = invocation.getArgument(1);
            return "dw_dataset_list".equals(args.get("actionCode"))
                    ? context.datasetListResult()
                    : "{\"code\":500,\"message\":\"查询服务暂不可用\"}";
        });

        AgentDtos.ChatTurnResponse response = executeDwQuestion(context, "12月3日有多少异常数据");

        assertFalse(response.answer().contains("0条"));
        assertTrue(response.answer().contains("未成功") || response.answer().contains("不能确认数量"));
    }

    @Test
    void dwSpecialistShouldRejectDatasetIdOutsideVisibleDatasetList() {
        DwTestContext context = prepareDwDelegate("12月3日有多少异常数据", 4,
                "{\"code\":200,\"data\":{\"total\":1,\"records\":[{\"id\":\"42\",\"name\":\"异常日志\"}]}}", List.of());
        stubSupervisorUsingDelegateResult("12月3日有多少异常数据");
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-delegate"), anyString(), anyString(), anyString(), any()))
                .thenReturn(chat("{\"thought\":\"尝试统计\",\"action\":\"CALL_TOOL\",\"toolCode\":\"ontology_action_dispatch\""
                        + ",\"toolArgs\":{\"actionCode\":\"dw_dataset_query\",\"params\":{\"datasetId\":999,"
                        + "\"metrics\":[{\"field\":\"id\",\"agg\":\"count\"}]}}}"))
                .thenReturn(chat("{\"thought\":\"给出模型推测\",\"action\":\"FINAL_ANSWER\",\"finalAnswer\":\"3条\"}"));
        when(toolExecutor.execute(eq(context.dispatchTool()), any(), any(), anyString()))
                .thenReturn(context.datasetListResult());

        AgentDtos.ChatTurnResponse response = executeDwQuestion(context, "12月3日有多少异常数据");

        assertFalse(response.answer().contains("3条"));
        assertTrue(response.answer().contains("未成功") || response.answer().contains("不能确认数量"));
        verify(toolExecutor, org.mockito.Mockito.times(1)).execute(eq(context.dispatchTool()), any(), any(), anyString());
    }

    @Test
    void dwSpecialistShouldRejectPreviewWithoutClassCodeAndNotReportZero() {
        DwTestContext context = prepareDwDelegate("12月3日有多少异常数据", 4,
                "{\"code\":200,\"data\":{\"total\":1,\"records\":[{\"id\":\"42\",\"name\":\"异常日志\"}]}}", List.of());
        stubSupervisorUsingDelegateResult("12月3日有多少异常数据");
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-delegate"), anyString(), anyString(), anyString(), any()))
                .thenReturn(chat("{\"thought\":\"缺少本体类参数\",\"action\":\"CALL_TOOL\",\"toolCode\":\"ontology_preview_objects\","
                        + "\"toolArgs\":{\"metrics\":[{\"field\":\"id\",\"agg\":\"count\"}],"
                        + "\"filterSpecs\":[{\"field\":\"log_date\",\"operator\":\"=\",\"value\":\"2026-12-03\"}]}}"))
                .thenReturn(chat("{\"thought\":\"猜测无记录\",\"action\":\"FINAL_ANSWER\",\"finalAnswer\":\"0条\"}"));
        when(toolExecutor.execute(eq(context.dispatchTool()), any(), any(), anyString())).thenReturn(context.datasetListResult());

        AgentDtos.ChatTurnResponse response = executeDwQuestion(context, "12月3日有多少异常数据");

        assertFalse(response.answer().contains("0条"));
        assertTrue(response.answer().contains("未成功") || response.answer().contains("不能确认数量"));
        verify(toolExecutor, never()).execute(eq(context.previewTool()), any(), any(), anyString());
    }

    @Test
    void dwSpecialistShouldClarifyWhenQueryDoesNotSelectAVisibleDataset() {
        DwTestContext context = prepareDwDelegate("12月3日有多少异常数据", 4,
                "{\"code\":200,\"data\":{\"total\":2,\"records\":["
                        + "{\"id\":\"42\",\"name\":\"异常日志\"},{\"id\":\"43\",\"name\":\"告警日志\"}]}}", List.of());
        stubSupervisorUsingDelegateResult("12月3日有多少异常数据");
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-delegate"), anyString(), anyString(), anyString(), any()))
                .thenReturn(chat("{\"thought\":\"尚未选定数据集\",\"action\":\"CALL_TOOL\",\"toolCode\":\"ontology_action_dispatch\","
                        + "\"toolArgs\":{\"actionCode\":\"dw_dataset_query\",\"params\":{\"metrics\":[{\"field\":\"id\",\"agg\":\"count\"}]}}}"))
                .thenReturn(chat("{\"thought\":\"请用户选择业务数据集\",\"action\":\"ASK_USER\","
                        + "\"finalAnswer\":\"请问您要统计“异常日志”还是“告警日志”？\"}"));
        when(toolExecutor.execute(eq(context.dispatchTool()), any(), any(), anyString())).thenReturn(context.datasetListResult());

        AgentDtos.ChatTurnResponse response = executeDwQuestion(context, "12月3日有多少异常数据");

        assertTrue(response.answer().contains("异常日志") && response.answer().contains("告警日志"));
        verify(toolExecutor, never()).execute(eq(context.dispatchTool()), org.mockito.ArgumentMatchers.argThat(args ->
                "dw_dataset_query".equals(args.get("actionCode"))), any(), anyString());
    }

    @Test
    void dwSpecialistShouldNotTrustSummaryModelAfterToolCallLimit() {
        DwTestContext context = prepareDwDelegate("12月3日有多少异常数据", 1,
                "{\"code\":200,\"data\":{\"total\":1,\"records\":[{\"id\":\"42\",\"name\":\"异常日志\"}]}}", List.of());
        stubSupervisorUsingDelegateResult("12月3日有多少异常数据");
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-delegate"), anyString(), anyString(), anyString(), any()))
                .thenReturn(chat("{\"thought\":\"读取字段推荐\",\"action\":\"CALL_TOOL\",\"toolCode\":\"ontology_action_dispatch\","
                        + "\"toolArgs\":{\"actionCode\":\"dw_dataset_recommend\",\"params\":{\"datasetId\":42}}}"))
                .thenReturn(chat("{\"thought\":\"还要继续查询\",\"action\":\"CALL_TOOL\",\"toolCode\":\"ontology_action_dispatch\","
                        + "\"toolArgs\":{\"actionCode\":\"dw_dataset_query\",\"params\":{\"datasetId\":42,\"metrics\":[{\"field\":\"id\",\"agg\":\"count\"}]}}}"));
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-delegate-summary"), anyString(), anyString(), anyString(), any()))
                .thenReturn(chat("{\"thought\":\"猜测\",\"action\":\"FINAL_ANSWER\",\"finalAnswer\":\"0条\"}"));
        when(toolExecutor.execute(eq(context.dispatchTool()), any(), any(), anyString())).thenAnswer(invocation -> {
            java.util.Map<String, Object> args = invocation.getArgument(1);
            return "dw_dataset_list".equals(args.get("actionCode"))
                    ? context.datasetListResult()
                    : "{\"code\":200,\"data\":{\"recommendedMetrics\":[\"id\"]}}";
        });

        AgentDtos.ChatTurnResponse response = executeDwQuestion(context, "12月3日有多少异常数据");

        assertFalse(response.answer().contains("0条"));
        assertTrue(response.answer().contains("不能确认数量") || response.answer().contains("尚无法"));
    }

    @Test
    void ordinarySpecialistShouldNotReceiveHighRiskOntologyDispatchTool() {
        AiAgent supervisor = sampleAgent(5);
        supervisor.setCode("enterprise-supervisor");
        supervisor.setRoleType("SUPERVISOR");
        AiAgent specialist = sampleAgent(4);
        specialist.setId(11L);
        specialist.setCode("kb-qa");

        AiToolRegistry dispatchTool = new AiToolRegistry();
        dispatchTool.setCode("ontology_action_dispatch");
        dispatchTool.setName("本体动作执行");
        dispatchTool.setDescription("执行经授权的本体动作");
        dispatchTool.setRiskLevel("HIGH");
        dispatchTool.setRequiredPerm("kb:ontology:view");
        dispatchTool.setInputSchemaJson("{}");
        dispatchTool.setEnabled(true);

        TenantContext.set(new TenantContext.Ctx(1L, 100L, "bean", Set.of("kb:ontology:view")));
        when(agentMapper.findByCode(1L, "kb-qa")).thenReturn(specialist);
        when(agentMapper.listEnabledSpecialists(1L)).thenReturn(List.of(specialist));
        when(agentMapper.listToolCodes(1L, supervisor.getId())).thenReturn(List.of());
        when(agentMapper.listToolCodes(1L, specialist.getId())).thenReturn(List.of("ontology_action_dispatch"));
        when(skillMapper.listPublishedByAgent(1L, supervisor.getId())).thenReturn(List.of());
        when(skillMapper.listPublishedByAgent(1L, specialist.getId())).thenReturn(List.of());
        when(toolMapper.listByCodes(List.of("ontology_action_dispatch"))).thenReturn(List.of(dispatchTool));
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-orchestration"), anyString(),
                anyString(), anyString(), any()))
                .thenReturn(chat("{\"thought\":\"委派知识专家\",\"action\":\"DELEGATE\","
                        + "\"delegateAgentCode\":\"kb-qa\",\"delegateTask\":\"查询知识\"}"))
                .thenAnswer(invocation -> {
                    String history = invocation.getArgument(5);
                    assertTrue(history.contains("当前专职智能体没有已授权的只读工具"), history);
                    return chat("{\"thought\":\"完成\",\"action\":\"FINAL_ANSWER\",\"finalAnswer\":\"已完成\"}");
                });
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-delegate"), anyString(),
                anyString(), anyString(), any()))
                .thenReturn(chat("{\"thought\":\"没有可用只读工具\",\"action\":\"FINAL_ANSWER\","
                        + "\"finalAnswer\":\"当前专职智能体没有已授权的只读工具\"}"));

        AiAgentRun run = new AiAgentRun();
        run.setId(891L);
        run.setTenantId(1L);
        run.setUserId(100L);
        run.setAgentId(supervisor.getId());
        run.setAgentCode(supervisor.getCode());
        run.setTraceId("trace-high-risk-delegate");
        run.setUserMessage("查询知识");
        run.setStepCount(0);
        run.setTotalTokens(0);

        AgentDtos.ChatTurnResponse response = service.executeTurn(run, supervisor, null, "session-high-risk-delegate",
                TenantContext.require(), null, new AtomicBoolean(false));

        assertEquals(AgentDtos.ResponseType.ANSWER, response.responseType());
        assertEquals("已完成", response.answer());
        verify(toolExecutor, never()).execute(eq(dispatchTool), any(), any(), anyString());
        ArgumentCaptor<String> delegatedSystemPrompt = ArgumentCaptor.forClass(String.class);
        verify(aiGatewayClient).chat(eq(1L), anyString(), eq("agent-delegate"), anyString(),
                delegatedSystemPrompt.capture(), anyString(), any());
        assertFalse(delegatedSystemPrompt.getValue().contains("ontology_action_dispatch"));
    }

    private DwTestContext prepareDwDelegate(String question, int maxSteps, String datasetListResult, List<AiSkill> skills) {
        AiAgent supervisor = sampleAgent(5);
        supervisor.setCode("enterprise-supervisor");
        supervisor.setRoleType("SUPERVISOR");
        AiAgent specialist = sampleAgent(maxSteps);
        specialist.setId(11L);
        specialist.setCode("dw-data-specialist");
        specialist.setName("数仓分析专家");
        specialist.setDescription("查询数仓数据");
        AiToolRegistry dispatchTool = new AiToolRegistry();
        dispatchTool.setCode("ontology_action_dispatch");
        dispatchTool.setName("本体动作执行");
        dispatchTool.setDescription("执行经授权的本体动作");
        dispatchTool.setRiskLevel("READ");
        dispatchTool.setInputSchemaJson("{}");
        dispatchTool.setEnabled(true);
        AiToolRegistry previewTool = new AiToolRegistry();
        previewTool.setCode("ontology_preview_objects");
        previewTool.setName("本体对象查询");
        previewTool.setDescription("按字段语义执行受控聚合查询");
        previewTool.setRiskLevel("READ");
        previewTool.setInputSchemaJson("{}");
        previewTool.setEnabled(true);

        when(agentMapper.findByCode(1L, "dw-data-specialist")).thenReturn(specialist);
        when(agentMapper.listEnabledSpecialists(1L)).thenReturn(List.of(specialist));
        when(agentMapper.listToolCodes(1L, 10L)).thenReturn(List.of());
        when(agentMapper.listToolCodes(1L, 11L)).thenReturn(List.of("ontology_action_dispatch", "ontology_preview_objects"));
        when(skillMapper.listPublishedByAgent(1L, 10L)).thenReturn(List.of());
        when(skillMapper.listPublishedByAgent(1L, 11L)).thenReturn(skills);
        when(toolMapper.listByCodes(org.mockito.ArgumentMatchers.argThat(codes -> codes != null
                && codes.contains("ontology_action_dispatch") && codes.contains("ontology_preview_objects"))))
                .thenReturn(List.of(dispatchTool, previewTool));
        return new DwTestContext(supervisor, specialist, dispatchTool, previewTool, datasetListResult, question);
    }

    private AgentDtos.ChatTurnResponse executeDwQuestion(DwTestContext context, String question) {
        AiAgentRun run = new AiAgentRun();
        run.setId(890L);
        run.setTenantId(1L);
        run.setUserId(100L);
        run.setAgentId(context.supervisor().getId());
        run.setAgentCode(context.supervisor().getCode());
        run.setTraceId("trace-dw-" + Math.abs(question.hashCode()));
        run.setUserMessage(question);
        run.setStepCount(0);
        run.setTotalTokens(0);
        return service.executeTurn(run, context.supervisor(), null, "session-dw", TenantContext.require(), null,
                new AtomicBoolean(false));
    }

    private void stubSupervisorUsingDelegateResult(String task) {
        String delegateDecision = "{\"thought\":\"委派数仓专家\",\"action\":\"DELEGATE\","
                + "\"delegateAgentCode\":\"dw-data-specialist\",\"delegateTask\":\"" + task + "\"}";
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-orchestration"), anyString(),
                anyString(), anyString(), any()))
                .thenReturn(chat(delegateDecision))
                .thenAnswer(invocation -> {
                    String history = invocation.getArgument(5);
                    String marker = "DELEGATE[dw-data-specialist] RESULT:";
                    int markerIndex = history.lastIndexOf(marker);
                    String delegateResult = markerIndex < 0
                            ? "未读取到数仓专职 Agent 的结果。"
                            : history.substring(markerIndex + marker.length()).trim();
                    var decision = new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode();
                    decision.put("thought", "依据数仓专职 Agent 的结果回答");
                    decision.put("action", "FINAL_ANSWER");
                    decision.put("finalAnswer", "数仓专职 Agent 返回：" + delegateResult);
                    return chat(decision.toString());
                });
    }

    private AiGatewayClient.ChatResult chat(String content) {
        return new AiGatewayClient.ChatResult("qwen", content, 10, 10);
    }

    private record DwTestContext(AiAgent supervisor, AiAgent specialist, AiToolRegistry dispatchTool,
                                 AiToolRegistry previewTool, String datasetListResult, String question) {}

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
