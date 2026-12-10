package com.aidemo.api.agent;

import com.aidemo.api.agent.client.AiGatewayClient;
import com.aidemo.api.agent.client.PlatformToolExecutor;
import com.aidemo.api.agent.config.AgentPropertiesFixture;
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
import com.aidemo.api.agent.service.DatasetQuestionParser;
import com.aidemo.api.agent.service.PendingActionStore;
import com.aidemo.api.agent.service.ToolResultTrimmer;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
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
    private AiAgentProperties props;

    @BeforeEach
    void setUp() {
        // 用真实 application.yaml 装配：Java 侧已不再保留文案/编码/数值默认值，
        // 继续 new AiAgentProperties() 只会测到一个空配置，而不是线上行为。
        props = AgentPropertiesFixture.fromApplicationYaml();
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

    @Test
    void shouldExtractUsernameWithoutChineseTriggerWords() {
        // 触发条件由路由与提示词承担，代码只做机械提取
        assertEquals("bean2", ReflectionTestUtils.invokeMethod(service, "extractUsernameFromTask",
                "查看 bean2 的访问概览"));
    }

    @Test
    void shouldReturnNullWhenMultipleUsernameCandidates() {
        assertNull(ReflectionTestUtils.invokeMethod(service, "extractUsernameFromTask",
                "compare bean2 and bean3"));
    }

    @Test
    void accessOverviewShouldUseConfiguredTemplatesAndModuleLimit() throws Exception {
        props.getAnswerTemplates().setAccessOverviewTitle("【概览】{username}{realName}");
        props.getAnswerTemplates().setAccessOverviewListSeparator("|");
        props.getAnswerTemplates().setAccessOverviewMaxModules(2);
        JsonNode user = new ObjectMapper().readTree("{"
                + "\"username\":\"bean2\",\"realName\":\"Bean\",\"status\":\"ACTIVE\","
                + "\"departmentName\":\"平台部\",\"roles\":[\"admin\",\"ops\"],"
                + "\"roleGroups\":[\"g1\"],\"totalPermissionCount\":12,"
                + "\"permissionModules\":["
                + "{\"module\":\"monitor\",\"permissions\":[\"read\",\"write\"]},"
                + "{\"module\":\"admin\",\"permissions\":[\"read\"]},"
                + "{\"module\":\"kb\",\"permissions\":[\"read\"]}]}");

        String out = ReflectionTestUtils.invokeMethod(service, "renderUserAccessSummary", user);

        assertNotNull(out);
        assertTrue(out.startsWith("【概览】bean2（Bean）"), out);
        assertTrue(out.contains("monitor：read|write"), out);
        assertTrue(out.contains("admin：read"), out);
        assertFalse(out.contains("kb：read"), "超过配置上限的模块不应渲染: " + out);
        assertTrue(out.contains("其余 1 个模块的权限明细已省略"), out);
        assertTrue(out.contains("覆盖 3 个模块"), out);
    }

    @Test
    void accessOverviewShouldKeepAtLeastOneModuleWhenLimitMisconfigured() throws Exception {
        props.getAnswerTemplates().setAccessOverviewMaxModules(0);
        JsonNode user = new ObjectMapper().readTree("{"
                + "\"username\":\"bean2\",\"permissionModules\":["
                + "{\"module\":\"monitor\",\"permissions\":[\"read\"]},"
                + "{\"module\":\"admin\",\"permissions\":[\"read\"]}]}");

        String out = ReflectionTestUtils.invokeMethod(service, "renderUserAccessSummary", user);

        assertNotNull(out);
        assertTrue(out.contains("monitor：read"), "配置为 0 时仍应至少展示一个模块: " + out);
        assertTrue(out.contains("其余 1 个模块的权限明细已省略"), out);
    }

    @Test
    void scopeLabelShouldUseConfiguredWrapperAndSeparator() {
        props.getAnswerTemplates().setUsersScopeSeparator(" / ");
        props.getAnswerTemplates().setUsersScopeWrapper("[{scope}]");
        var conditions = new DatasetQuestionParser.FilterResolution(
                java.util.List.of(
                        new DatasetQuestionParser.ResolvedFilter("dept", "部门", java.util.Map.of("op", "=", "value", "平台部")),
                        new DatasetQuestionParser.ResolvedFilter("status", "状态", java.util.Map.of("op", "=", "value", "在职"))),
                java.util.List.of());

        String out = ReflectionTestUtils.invokeMethod(service, "describeScope", conditions, java.util.List.of());

        assertEquals("[部门=平台部 / 状态=在职]", out);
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

        // expectedStepNo 版本不一致应被乐观锁拦截
        run.setLastStepNo(2);
        assertThrows(BusinessException.class, () ->
                service.approveRun(new AgentDtos.RunApproveReq(201L, 301L, true, "ok", 1)));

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
        AiAgentProperties props = AgentPropertiesFixture.fromApplicationYaml();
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
        // 数据集发现会先探测统一认知动作，未注册时再回退旧清单动作，因此至少一次不裁剪读取
        verify(toolExecutor, atLeastOnce()).executeRaw(eq(context.dispatchTool()), any(), any(), anyString());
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
        when(toolExecutor.executeRaw(eq(context.previewTool()), any(), any(), anyString()))
                .thenReturn("{\"code\":200,\"data\":{\"total\":1,\"records\":[{\"count\":3}]}}");

        AgentDtos.ChatTurnResponse response = executeDwQuestion(context, "12月3日有多少异常数据");

        assertTrue(response.answer().contains("12月3日异常数据3条"), response.answer());
        verify(toolExecutor).executeRaw(eq(context.previewTool()), org.mockito.ArgumentMatchers.argThat(args ->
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
    void dwSpecialistShouldForwardDirectActionCodeToDispatchEntry() {
        // 模型可能直接点名动作编码而不是统一入口工具：编排层应透明改写为 actionCode+params，
        // 业务参数平铺时归入 params，审批票据保留在顶层，避免重复嵌套。
        DwTestContext context = prepareDwDelegate("列出12月3日异常日志的最近3条记录，包含IP", 4,
                "{\"code\":200,\"data\":{\"total\":1,\"records\":[{\"id\":\"42\",\"name\":\"异常日志\"}]}}", List.of());
        stubSupervisorUsingDelegateResult("列出12月3日异常日志的最近3条记录，包含IP");
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-delegate"), anyString(), anyString(), anyString(), any()))
                .thenReturn(chat("{\"thought\":\"直接按动作编码查询\",\"action\":\"CALL_TOOL\","
                        + "\"toolCode\":\"dw_dataset_query\",\"toolArgs\":{\"datasetId\":42,\"limit\":3,"
                        + "\"approvalTicketId\":\"ticket-1\"}}"))
                .thenReturn(chat("{\"thought\":\"完成\",\"action\":\"FINAL_ANSWER\",\"finalAnswer\":\"最近3条已返回\"}"));
        when(toolExecutor.execute(eq(context.dispatchTool()), any(), any(), anyString())).thenAnswer(invocation -> {
            Map<String, Object> args = invocation.getArgument(1);
            return "dw_dataset_list".equals(args.get("actionCode"))
                    ? context.datasetListResult()
                    : "{\"code\":200,\"data\":{\"total\":3,\"records\":[{\"id\":\"1\"}]}}";
        });

        AgentDtos.ChatTurnResponse response = executeDwQuestion(context,
                "列出12月3日异常日志的最近3条记录，包含IP");

        assertTrue(response.answer().contains("最近3条已返回"), response.answer());
        ArgumentCaptor<Map<String, Object>> argsCaptor = ArgumentCaptor.forClass(Map.class);
        verify(toolExecutor, atLeastOnce()).execute(eq(context.dispatchTool()), argsCaptor.capture(), any(), anyString());
        Map<String, Object> forwarded = argsCaptor.getAllValues().stream()
                .filter(args -> "dw_dataset_query".equals(args.get("actionCode"))
                        && args.containsKey("approvalTicketId"))
                .findFirst().orElseThrow();
        assertEquals("ticket-1", forwarded.get("approvalTicketId"));
        Map<String, Object> params = castMap(forwarded.get("params"));
        assertEquals(42, params.get("datasetId"));
        assertEquals(3, params.get("limit"));
        assertFalse(params.containsKey("actionCode"));
        assertFalse(params.containsKey("params"));
        assertFalse(params.containsKey("approvalTicketId"));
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
        // 预匹配后系统会先用真实 datasetId 走确定性查询；模型自造的 999 必须始终被拒绝
        verify(toolExecutor, never()).execute(eq(context.dispatchTool()), org.mockito.ArgumentMatchers.argThat(args -> {
            Object params = args.get("params");
            return params instanceof java.util.Map<?, ?> map && "999".equals(String.valueOf(map.get("datasetId")));
        }), any(), anyString());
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
        // 两个候选都含「异常」，区分词相同即视为并列，不得擅自替用户选一个
        DwTestContext context = prepareDwDelegate("12月3日有多少异常数据", 4,
                "{\"code\":200,\"data\":{\"total\":2,\"records\":["
                        + "{\"id\":\"42\",\"name\":\"异常日志\"},{\"id\":\"43\",\"name\":\"异常告警日志\"}]}}", List.of());
        stubSupervisorUsingDelegateResult("12月3日有多少异常数据");
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-delegate"), anyString(), anyString(), anyString(), any()))
                .thenReturn(chat("{\"thought\":\"尚未选定数据集\",\"action\":\"CALL_TOOL\",\"toolCode\":\"ontology_action_dispatch\","
                        + "\"toolArgs\":{\"actionCode\":\"dw_dataset_query\",\"params\":{\"metrics\":[{\"field\":\"id\",\"agg\":\"count\"}]}}}"))
                .thenReturn(chat("{\"thought\":\"请用户选择业务数据集\",\"action\":\"ASK_USER\","
                        + "\"finalAnswer\":\"请问您要统计“异常日志”还是“异常告警日志”？\"}"));
        when(toolExecutor.execute(eq(context.dispatchTool()), any(), any(), anyString())).thenReturn(context.datasetListResult());

        AgentDtos.ChatTurnResponse response = executeDwQuestion(context, "12月3日有多少异常数据");

        assertTrue(response.answer().contains("异常日志") && response.answer().contains("异常告警日志"));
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
        // 主管确定性预路由会跳过主管提示词构建，专家目录桩可能用不上，保持 lenient
        org.mockito.Mockito.lenient().when(agentMapper.listEnabledSpecialists(1L)).thenReturn(List.of(specialist));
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

    @Test
    void supervisorToolArgsShouldNotPolluteDelegatedTaskWithFabricatedDate() {
        DwTestContext context = prepareDwDelegate("12月3日有多少异常数据", 4,
                "{\"code\":200,\"data\":{\"total\":1,\"records\":[{\"id\":\"42\",\"name\":\"平台异常日志\"}]}}", List.of());
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-orchestration"), anyString(),
                anyString(), anyString(), any()))
                .thenReturn(chat("{\"thought\":\"委派数仓专家\",\"action\":\"DELEGATE\","
                        + "\"delegateAgentCode\":\"dw-data-specialist\","
                        + "\"toolArgs\":{\"action\":\"query_metrics\",\"params\":{\"date\":\"2023-12-03\"}}}"))
                .thenReturn(chat("{\"thought\":\"完成\",\"action\":\"FINAL_ANSWER\",\"finalAnswer\":\"已统计\"}"));
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-delegate"), anyString(),
                anyString(), anyString(), any()))
                .thenReturn(chat("{\"thought\":\"完成\",\"action\":\"FINAL_ANSWER\",\"finalAnswer\":\"12月3日异常数据0条\"}"));
        when(toolExecutor.execute(eq(context.dispatchTool()), any(), any(), anyString()))
                .thenReturn(context.datasetListResult());

        executeDwQuestion(context, "12月3日有多少异常数据");

        ArgumentCaptor<String> delegatedContext = ArgumentCaptor.forClass(String.class);
        verify(aiGatewayClient, atLeastOnce()).chat(eq(1L), anyString(), eq("agent-delegate"), anyString(),
                anyString(), delegatedContext.capture(), any());
        // 未取数即作答会触发纠正重试，首轮上下文才承载原始委派任务
        String contextText = delegatedContext.getAllValues().get(0);
        assertTrue(contextText.contains("Subtask: 12月3日有多少异常数据"), contextText);
        assertFalse(contextText.contains("2023-12-03"), contextText);
        assertFalse(contextText.contains("query_metrics"), contextText);
        assertTrue(contextText.contains("当前日期："), contextText);
    }

    @Test
    void dwSpecialistShouldNotBounceDatasetIdBackToUserWhenDatasetVisible() {
        String datasetList = "{\"code\":200,\"data\":{\"total\":1,\"records\":[{\"id\":\"386149559488741376\","
                + "\"name\":\"异常日志（ads_ont_exception_log）\"}]}}";
        DwTestContext context = prepareDwDelegate("12月3日有多少异常数据", 6, datasetList, List.of());
        stubSupervisorUsingDelegateResult("查询12月3日的异常数据数量");

        when(toolExecutor.execute(eq(context.dispatchTool()), any(), any(), anyString())).thenAnswer(invocation -> {
            Map<String, Object> args = invocation.getArgument(1);
            return switch (String.valueOf(args.get("actionCode"))) {
                case "dw_dataset_list" -> datasetList;
                case "dw_dataset_recommend" -> "{\"code\":200,\"data\":{\"recommendedTimeField\":\"create_time\"}}";
                case "dw_dataset_query" -> "{\"code\":200,\"data\":{\"status\":\"COMPLETED\",\"result\":{\"code\":200,"
                        + "\"data\":{\"total\":1,\"records\":[{\"cnt\":7}]}}}}";
                default -> "{\"code\":200}";
            };
        });

        AgentDtos.ChatTurnResponse resp = executeDwQuestion(context, "12月3日有多少异常数据");

        assertTrue(resp.answer().contains("7"), resp.answer());
        assertFalse(resp.answer().contains("数据集ID"), resp.answer());
        // 数据集已可见且唯一匹配时，系统直接给出真实计数，不应再把问题抛回模型或用户
        verify(aiGatewayClient, never()).chat(eq(1L), anyString(), eq("agent-delegate"), anyString(),
                anyString(), anyString(), any());
    }

    @Test
    void dwSpecialistShouldMatchDatasetFromUntrimmedListBeyondFourKb() {
        // 回归：真实清单 21 条约 7.7KB，裁剪器会截成非法 JSON 并丢掉第 13 条之后的记录
        StringBuilder records = new StringBuilder();
        for (int i = 1; i <= 60; i++) {
            records.append(i == 1 ? "" : ",")
                    .append("{\"id\":\"2026120400000002").append(String.format("%03d", i))
                    .append("\",\"name\":\"数据集主数据").append(i).append("（ads_ont_dw_dataset_").append(i).append("）\"}");
        }
        records.append(",{\"id\":\"386149559488741376\",\"name\":\"异常日志（ads_ont_exception_log）\"}");
        String fullList = "{\"code\":200,\"data\":{\"total\":61,\"records\":[" + records + "]}}";
        assertTrue(fullList.length() > 4096, "夹具必须超过 4KB 才能覆盖裁剪路径");
        String queryEnvelope = "{\"code\":200,\"data\":{\"result\":{\"result\":{\"code\":200,"
                + "\"data\":{\"data\":[{\"cnt\":\"8\"}],\"hasMore\":false}}}}}";

        DwTestContext context = prepareDwDelegate("12月3日有多少异常数据", 6, fullList, List.of());
        stubSupervisorUsingDelegateResult("12月3日有多少异常数据");
        // 数据集清单仍走不裁剪通道；认知卡片按 datasetId 精确返回（时间字段来自卡片，不再写死 create_time）
        String exceptionCard = "{\"code\":200,\"data\":{\"total\":1,\"datasets\":[{\"datasetId\":\"386149559488741376\","
                + "\"name\":\"异常日志（ads_ont_exception_log）\",\"recommendedTimeField\":\"create_time\",\"fields\":["
                + "{\"name\":\"create_time\",\"displayName\":\"发生时间\",\"type\":\"DATETIME\",\"semanticType\":\"TIME\"}]}]}}";
        when(toolExecutor.executeRaw(eq(context.dispatchTool()), any(), any(), anyString()))
                .thenAnswer(invocation -> {
                    Map<String, Object> args = castMap(invocation.getArgument(1));
                    if ("dw_dataset_query".equals(args.get("actionCode"))) {
                        return queryEnvelope;
                    }
                    if ("dw_dataset_catalog".equals(args.get("actionCode"))
                            && castMap(args.get("params")).get("datasetId") != null) {
                        return exceptionCard;
                    }
                    return fullList;
                });

        AgentDtos.ChatTurnResponse resp = executeDwQuestion(context, "12月3日有多少异常数据");

        assertTrue(resp.answer().contains("共 8 条"), resp.answer());
    }

    @Test
    void dwSpecialistShouldRefuseConditionWithoutMatchingFieldInsteadOfGuessing() {
        // 回归：数据集没有「异常等级」字段时，旧实现把问题交回模型，
        // 模型会把「高」硬套到 exception_type 上并反复空转，最终整轮超时。
        String datasetList = "{\"code\":200,\"data\":{\"total\":1,\"records\":["
                + "{\"id\":\"386149559488741376\",\"name\":\"异常日志（ads_ont_exception_log）\"}]}}";
        String exceptionCard = "{\"code\":200,\"data\":{\"total\":1,\"datasets\":[{\"datasetId\":\"386149559488741376\","
                + "\"name\":\"异常日志（ads_ont_exception_log）\",\"recommendedTimeField\":\"create_time\",\"fields\":["
                + "{\"name\":\"create_time\",\"displayName\":\"发生时间\",\"type\":\"DATETIME\",\"semanticType\":\"TIME\"},"
                + "{\"name\":\"exception_type\",\"displayName\":\"异常类型\",\"type\":\"TEXT\","
                + "\"semanticType\":\"DIMENSION\"}]}]}}";
        String question = "12月3日异常等级为高的异常数据有多少条";
        DwTestContext context = prepareDwDelegate(question, 6, datasetList, List.of());
        stubSupervisorUsingDelegateResult(question);
        when(toolExecutor.executeRaw(eq(context.dispatchTool()), any(), any(), anyString()))
                .thenAnswer(invocation -> {
                    Map<String, Object> args = castMap(invocation.getArgument(1));
                    if ("dw_dataset_catalog".equals(args.get("actionCode"))
                            && castMap(args.get("params")).get("datasetId") != null) {
                        return exceptionCard;
                    }
                    return datasetList;
                });

        AgentDtos.ChatTurnResponse resp = executeDwQuestion(context, question);

        assertTrue(resp.answer().contains("没有能匹配「异常等级」的字段"), resp.answer());
        assertTrue(resp.answer().contains("异常类型(exception_type)"), resp.answer());
        assertTrue(resp.answer().contains("本次没有生成统计结果"), resp.answer());
        // 口径不成立必须原样透传：模型转述会弱化成「未找到记录」，等于谎称查过且为 0
        assertFalse(resp.answer().contains("数仓专职 Agent 返回"), resp.answer());
        verify(aiGatewayClient, times(1)).chat(eq(1L), anyString(), eq("agent-orchestration"),
                anyString(), anyString(), anyString(), any());

        // 不能把「高」猜成某个已有字段的取值去查询
        ArgumentCaptor<Map<String, Object>> argsCaptor = ArgumentCaptor.forClass(Map.class);
        verify(toolExecutor, atLeastOnce()).executeRaw(eq(context.dispatchTool()), argsCaptor.capture(), any(), anyString());
        assertTrue(argsCaptor.getAllValues().stream()
                        .noneMatch(a -> "dw_dataset_query".equals(String.valueOf(a.get("actionCode")))),
                "条件接不住时不得发起任何数据集查询: " + argsCaptor.getAllValues());
    }

    @Test
    void dwSpecialistShouldCountFromRealDispatchEnvelopeWithStringCnt() {
        // 生产实测信封：data.result.result.data.data=[{cnt:"8"}]，无 records/total 键，计数值为字符串
        String datasetList = "{\"code\":200,\"data\":{\"total\":1,\"records\":["
                + "{\"id\":\"386149559488741376\",\"name\":\"异常日志（ads_ont_exception_log）\"}]}}";
        String queryEnvelope = "{\"code\":200,\"data\":{\"actionCode\":\"dw_dataset_query\",\"status\":\"DISPATCHED\","
                + "\"requireApproval\":false,\"executionId\":\"dw_dataset_query:test\",\"result\":{\"status\":\"COMPLETED\","
                + "\"result\":{\"code\":200,\"data\":{\"data\":[{\"cnt\":\"8\"}],"
                + "\"fields\":[{\"name\":\"id\",\"type\":\"bigint\"},{\"name\":\"create_time\",\"type\":\"datetime\"}],"
                + "\"hasMore\":false,\"sql\":\"SELECT COUNT(`id`) AS `cnt` FROM ads_ont_exception_log\"}}}}}";
        DwTestContext context = prepareDwDelegate("12月3日有多少异常数据", 6, datasetList, List.of());
        stubSupervisorUsingDelegateResult("12月3日有多少异常数据");
        when(toolExecutor.execute(eq(context.dispatchTool()), any(), any(), anyString())).thenAnswer(invocation -> {
            Map<String, Object> args = invocation.getArgument(1);
            return switch (String.valueOf(args.get("actionCode"))) {
                case "dw_dataset_list" -> datasetList;
                case "dw_dataset_recommend" -> "{\"code\":200,\"data\":{\"recommendedTimeField\":\"create_time\"}}";
                case "dw_dataset_query" -> queryEnvelope;
                default -> "{\"code\":200}";
            };
        });

        AgentDtos.ChatTurnResponse resp = executeDwQuestion(context, "12月3日有多少异常数据");

        assertTrue(resp.answer().contains("共 8 条"), resp.answer());
        verify(aiGatewayClient, never()).chat(eq(1L), anyString(), eq("agent-delegate"), anyString(),
                anyString(), anyString(), any());
    }

    @Test
    void countAnswerShouldFollowConfiguredTemplate() {
        // 回答措辞来自 ai-agent.answer-templates.*：改模板即改输出，代码不再拼中文句子
        props.getAnswerTemplates().setCountAnswer("【自定义模板】{dataset}共 {count} 条");
        String datasetList = "{\"code\":200,\"data\":{\"total\":1,\"records\":["
                + "{\"id\":\"386149559488741376\",\"name\":\"异常日志（ads_ont_exception_log）\"}]}}";
        String queryEnvelope = "{\"code\":200,\"data\":{\"actionCode\":\"dw_dataset_query\",\"status\":\"DISPATCHED\","
                + "\"requireApproval\":false,\"executionId\":\"dw_dataset_query:test\",\"result\":{\"status\":\"COMPLETED\","
                + "\"result\":{\"code\":200,\"data\":{\"data\":[{\"cnt\":\"8\"}],"
                + "\"fields\":[{\"name\":\"id\",\"type\":\"bigint\"},{\"name\":\"create_time\",\"type\":\"datetime\"}],"
                + "\"hasMore\":false,\"sql\":\"SELECT COUNT(`id`) AS `cnt` FROM ads_ont_exception_log\"}}}}}";
        DwTestContext context = prepareDwDelegate("12月3日有多少异常数据", 6, datasetList, List.of());
        stubSupervisorUsingDelegateResult("12月3日有多少异常数据");
        when(toolExecutor.execute(eq(context.dispatchTool()), any(), any(), anyString())).thenAnswer(invocation -> {
            Map<String, Object> args = invocation.getArgument(1);
            return switch (String.valueOf(args.get("actionCode"))) {
                case "dw_dataset_list" -> datasetList;
                case "dw_dataset_recommend" -> "{\"code\":200,\"data\":{\"recommendedTimeField\":\"create_time\"}}";
                case "dw_dataset_query" -> queryEnvelope;
                default -> "{\"code\":200}";
            };
        });

        AgentDtos.ChatTurnResponse resp = executeDwQuestion(context, "12月3日有多少异常数据");

        assertTrue(resp.answer().contains("【自定义模板】"), resp.answer());
        assertTrue(resp.answer().contains("共 8 条"), resp.answer());
    }

    @Test
    @SuppressWarnings("unchecked")
    void dwSpecialistShouldResolveExceptionDatasetFromListAndCountByDate() {
        // 真实清单里「数据」二字遍布多个名称，旧版二元组打分会出现并列而无法预匹配
        String datasetList = "{\"code\":200,\"data\":{\"total\":\"5\",\"records\":["
                + "{\"id\":\"2026120400000002105\",\"name\":\"数据集发布接口（ads_ont_dw_published_api）\"},"
                + "{\"id\":\"386178926830944256\",\"name\":\"智能体步骤与护栏审计（ads_obs_agent_step_audit）\"},"
                + "{\"id\":\"386149562730938368\",\"name\":\"访问审计日志（ads_ont_access_log）\"},"
                + "{\"id\":\"386149559488741376\",\"name\":\"异常日志（ads_ont_exception_log）\"},"
                + "{\"id\":\"386149550366130176\",\"name\":\"操作日志（ads_ont_operation_log）\"}]}}";
        DwTestContext context = prepareDwDelegate("12月3日有多少异常数据", 6, datasetList, List.of());
        stubSupervisorUsingDelegateResult("12月3日有多少异常数据");
        when(toolExecutor.execute(eq(context.dispatchTool()), any(), any(), anyString()))
                .thenAnswer(invocation -> {
                    Map<String, Object> args = invocation.getArgument(1);
                    return switch (String.valueOf(args.get("actionCode"))) {
                        case "dw_dataset_list" -> datasetList;
                        case "dw_dataset_recommend" -> "{\"code\":200,\"data\":{\"result\":{\"result\":{\"code\":200,"
                                + "\"data\":{\"recommendedTimeField\":\"create_time\"}}}}}";
                        case "dw_dataset_query" -> "{\"code\":200,\"data\":{\"result\":{\"result\":{\"code\":200,"
                                + "\"data\":{\"rows\":[{\"cnt\":7}],\"total\":1}}}}}";
                        default -> "{\"code\":200}";
                    };
                });

        AgentDtos.ChatTurnResponse resp = executeDwQuestion(context, "12月3日有多少异常数据");

        assertTrue(resp.answer().contains("7"), resp.answer());
        // 确定性路径不应再把问题交给模型猜测，也不需要向用户索要 datasetId
        verify(aiGatewayClient, never()).chat(eq(1L), anyString(), eq("agent-delegate"), anyString(),
                anyString(), anyString(), any());
        ArgumentCaptor<Map<String, Object>> argsCaptor = ArgumentCaptor.forClass(Map.class);
        verify(toolExecutor, atLeastOnce()).execute(eq(context.dispatchTool()), argsCaptor.capture(), any(), anyString());
        Map<String, Object> queryArgs = argsCaptor.getAllValues().stream()
                .filter(a -> "dw_dataset_query".equals(a.get("actionCode")))
                .findFirst().orElseThrow();
        Map<String, Object> params = (Map<String, Object>) queryArgs.get("params");
        assertEquals("386149559488741376", params.get("datasetId"));
        List<Map<String, Object>> filters = (List<Map<String, Object>>) params.get("filters");
        int year = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")).getYear();
        assertEquals("create_time", filters.get(0).get("field"));
        assertEquals(">=", filters.get(0).get("op"));
        assertEquals(year + "-12-03 00:00:00", filters.get(0).get("value"));
        assertEquals("<", filters.get(1).get("op"));
        assertEquals(year + "-12-04 00:00:00", filters.get(1).get("value"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void dwSpecialistShouldAnswerDailyLoginUsersWithDayScopedQueries() {
        // 动作词 -> 路径片段来自配置字典，不是代码常量
        props.setActionUriTokens(List.of(actionToken("登录", "login")));
        String datasetList = "{\"code\":200,\"data\":{\"total\":\"2\",\"records\":["
                + "{\"id\":\"386149562730938368\",\"name\":\"访问审计日志（ads_ont_access_log）\"},"
                + "{\"id\":\"386149559488741376\",\"name\":\"异常日志（ads_ont_exception_log）\"}]}}";
        String catalog = accessLogCatalog("386149562730938368", "访问审计日志（ads_ont_access_log）");
        DwTestContext context = prepareDwDelegate("今天有多少人登录过系统，他们是谁，访问过什么模块", 6,
                datasetList, List.of());
        stubSupervisorUsingDelegateResult("今天有多少人登录过系统，他们是谁，访问过什么模块");

        when(toolExecutor.executeRaw(eq(context.dispatchTool()), any(), any(), anyString()))
                .thenAnswer(invocation -> answerLoginAggregation(catalog, invocation.getArgument(1)));

        AgentDtos.ChatTurnResponse resp = executeDwQuestion(context,
                "今天有多少人登录过系统，他们是谁，访问过什么模块");

        String answer = resp.answer();
        assertTrue(answer.contains("共 1 人"), answer);
        assertTrue(answer.contains("bean2"), answer);
        assertTrue(answer.contains("登录"), answer);
        assertTrue(answer.contains("monitor：461 次"), answer);
        assertTrue(answer.contains("admin：339 次"), answer);
        // 确定性统计不应再让模型自由发挥，也不该把问题抛回用户
        verify(aiGatewayClient, never()).chat(eq(1L), anyString(), eq("agent-delegate"), anyString(),
                anyString(), anyString(), any());

        ArgumentCaptor<Map<String, Object>> argsCaptor = ArgumentCaptor.forClass(Map.class);
        verify(toolExecutor, atLeastOnce()).executeRaw(eq(context.dispatchTool()), argsCaptor.capture(),
                any(), anyString());
        List<Map<String, Object>> queryCalls = argsCaptor.getAllValues().stream()
                .filter(a -> "dw_dataset_query".equals(a.get("actionCode")))
                .toList();
        assertTrue(queryCalls.size() >= 2, "至少应有用户分组与模块分组两次查询");

        String today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")).toString();
        String tomorrow = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")).plusDays(1).toString();
        boolean sawLoginPathFilter = false;
        for (Map<String, Object> call : queryCalls) {
            Map<String, Object> params = (Map<String, Object>) call.get("params");
            assertEquals("386149562730938368", params.get("datasetId"), "必须查询访问审计日志数据集");
            List<Map<String, Object>> filters = (List<Map<String, Object>>) params.get("filters");
            // 每一次查询都必须限定「今天」，否则会把历史访问记录当成今天
            assertTrue(filters.stream().anyMatch(f -> "create_time".equals(f.get("field"))
                            && ">=".equals(f.get("op")) && (today + " 00:00:00").equals(f.get("value"))),
                    "查询缺少当天起始边界: " + filters);
            assertTrue(filters.stream().anyMatch(f -> "create_time".equals(f.get("field"))
                            && "<".equals(f.get("op")) && (tomorrow + " 00:00:00").equals(f.get("value"))),
                    "查询缺少次日开区间边界: " + filters);
            if (filters.stream().anyMatch(f -> "access_uri".equals(f.get("field")))) {
                sawLoginPathFilter = true;
                assertTrue(filters.stream().anyMatch(f -> "access_uri".equals(f.get("field"))
                                && "like".equals(f.get("op")) && "%login%".equals(f.get("value"))),
                        "人员统计必须按问句动作词限定登录路径: " + filters);
            }
        }
        assertTrue(sawLoginPathFilter, "必须有一次查询显式按登录路径过滤");
    }

    @Test
    @SuppressWarnings("unchecked")
    void dwSpecialistShouldSelectModuleCapableDatasetAndCountOnlySuccessfulLogins() {
        // 能力线索与结果标签都来自配置：人员/模块/访问路径是硬性能力，登录默认只统计成功。
        props.setActionUriTokens(List.of(actionToken("登录", "login", null, null, "成功")));
        props.setDatasetCapabilityCues(List.of(
                capabilityCue(List.of("多少人", "谁"), List.of("PERSON_ID"), List.of()),
                capabilityCue(List.of("模块"), List.of("MODULE"), List.of()),
                capabilityCue(List.of("访问过"), List.of("URI"), List.of()),
                capabilityCue(List.of("登录"), List.of(), List.of("MODULE"))));
        String operationId = "386149550366130176";
        String accessId = "386149562730938368";
        String operationCard = operationLogCard(operationId);
        String accessCard = accessLogCardWithRoles(accessId);
        String catalog = "{\"code\":200,\"data\":{\"total\":2,\"datasets\":["
                + accessCard + "," + operationCard + "]}}";
        String question = "今天有多少人登录过系统，他们是谁，访问过什么模块";
        DwTestContext context = prepareDwDelegate(question, 6, "{}", List.of());
        stubSupervisorUsingDelegateResult(question);

        when(toolExecutor.executeRaw(eq(context.dispatchTool()), any(), any(), anyString()))
                .thenAnswer(invocation -> {
                    Map<String, Object> args = castMap(invocation.getArgument(1));
                    String actionCode = String.valueOf(args.get("actionCode"));
                    if ("dw_dataset_catalog".equals(actionCode)) {
                        Map<String, Object> params = castMap(args.get("params"));
                        if (params.get("datasetId") != null) {
                            return "{\"code\":200,\"data\":{\"datasets\":[" + operationCard + "]}}";
                        }
                        return catalog;
                    }
                    if (!"dw_dataset_query".equals(actionCode)) {
                        return "{\"code\":200}";
                    }
                    Map<String, Object> params = castMap(args.get("params"));
                    List<?> groups = (List<?>) params.get("groups");
                    boolean groupedByUri = groups != null && groups.stream().anyMatch(group ->
                            "request_uri".equals(castMap(group).get("field")));
                    if (groupedByUri) {
                        return "{\"code\":200,\"data\":{\"result\":{\"result\":{\"code\":200,\"data\":{\"data\":["
                                + "{\"module\":\"monitor\",\"request_uri\":\"/api/monitor/overview\",\"cnt\":\"461\"},"
                                + "{\"module\":\"admin\",\"request_uri\":\"/api/admin/user/list\",\"cnt\":\"339\"}]}}}}}";
                    }
                    return "{\"code\":200,\"data\":{\"result\":{\"result\":{\"code\":200,\"data\":{\"data\":["
                            + "{\"operator_id\":\"378852044603129856\",\"operator_name\":\"bean2\",\"cnt\":\"1\"}]}}}}}";
                });

        AgentDtos.ChatTurnResponse resp = executeDwQuestion(context, question);

        String answer = resp.answer();
        assertTrue(answer.contains("共 1 人"), answer);
        assertTrue(answer.contains("bean2"), answer);
        assertTrue(answer.contains("monitor：461 次"), answer);

        ArgumentCaptor<Map<String, Object>> argsCaptor = ArgumentCaptor.forClass(Map.class);
        verify(toolExecutor, atLeastOnce()).executeRaw(eq(context.dispatchTool()), argsCaptor.capture(),
                any(), anyString());
        List<Map<String, Object>> queryCalls = argsCaptor.getAllValues().stream()
                .filter(a -> "dw_dataset_query".equals(a.get("actionCode")))
                .toList();
        assertTrue(queryCalls.size() >= 2, "至少应有用户分组与模块分组两次查询");

        boolean sawSuccessfulUserQuery = false;
        boolean sawModuleQueryWithoutActionFilter = false;
        for (Map<String, Object> call : queryCalls) {
            Map<String, Object> params = (Map<String, Object>) call.get("params");
            assertEquals(operationId, params.get("datasetId"), "必须查询同时具备人员/路径/模块/结果能力的数据集");
            List<Map<String, Object>> filters = (List<Map<String, Object>>) params.get("filters");
            List<Map<String, Object>> groups = (List<Map<String, Object>>) params.get("groups");
            boolean userGroup = groups.stream().anyMatch(g -> "operator_id".equals(g.get("field")));
            boolean uriGroup = groups.stream().anyMatch(g -> "request_uri".equals(g.get("field")));
            if (userGroup && !uriGroup) {
                assertTrue(filters.stream().anyMatch(f -> "request_uri".equals(f.get("field"))
                                && "like".equals(f.get("op")) && "%login%".equals(f.get("value"))),
                        "用户统计必须限定登录路径: " + filters);
                assertTrue(filters.stream().anyMatch(f -> "status".equals(f.get("field"))
                                && "=".equals(f.get("op")) && "1".equals(f.get("value"))),
                        "登录人数必须排除失败记录（status=1）: " + filters);
                sawSuccessfulUserQuery = true;
            }
            if (uriGroup) {
                assertTrue(filters.stream().noneMatch(f -> "request_uri".equals(f.get("field"))),
                        "模块展开不能被登录路径过滤，否则看不到其他模块: " + filters);
                assertTrue(filters.stream().anyMatch(f -> "operator_id".equals(f.get("field"))
                                && "=".equals(f.get("op"))),
                        "模块展开必须限定到已登录用户: " + filters);
                sawModuleQueryWithoutActionFilter = true;
            }
        }
        assertTrue(sawSuccessfulUserQuery, "必须有一次按成功结果过滤的用户统计");
        assertTrue(sawModuleQueryWithoutActionFilter, "必须有一次不被登录路径过滤的模块展开");
    }

    @SuppressWarnings("unchecked")
    @Test
    void dwSpecialistShouldDeriveModuleFromUriWhenModuleFieldHoldsPodIp() {
        // 生产数据事实：访问审计的「目标服务」字段被采集成 Pod IP。模块展示必须退回访问路径，
        // 否则用户看到的是「模块：172.30.0.15」这种不可读结果。
        props.setActionUriTokens(List.of(actionToken("登录", "login")));
        String datasetList = "{\"code\":200,\"data\":{\"total\":\"1\",\"records\":["
                + "{\"id\":\"386149562730938368\",\"name\":\"访问审计日志（ads_ont_access_log）\"}]}}";
        String catalog = "{\"code\":200,\"data\":{\"total\":1,\"datasets\":[{"
                + "\"datasetId\":\"386149562730938368\",\"name\":\"访问审计日志（ads_ont_access_log）\","
                + "\"recommendedTimeField\":\"create_time\",\"fields\":["
                + "{\"name\":\"user_id\",\"displayName\":\"用户ID\",\"type\":\"BIGINT\",\"semanticType\":\"DIMENSION\"},"
                + "{\"name\":\"username\",\"displayName\":\"用户名\",\"type\":\"STRING\",\"semanticType\":\"DIMENSION\"},"
                + "{\"name\":\"access_uri\",\"displayName\":\"访问URI\",\"type\":\"STRING\",\"semanticType\":\"DIMENSION\"},"
                + "{\"name\":\"service_name\",\"displayName\":\"目标服务\",\"type\":\"STRING\",\"semanticType\":\"DIMENSION\"},"
                + "{\"name\":\"create_time\",\"displayName\":\"访问时间\",\"type\":\"DATETIME\",\"semanticType\":\"TIME\"}"
                + "]}]}}";
        String question = "2026-12-04 有多少人访问过系统，他们是谁，访问过什么模块";
        DwTestContext context = prepareDwDelegate(question, 6, datasetList, List.of());
        stubSupervisorUsingDelegateResult(question);

        when(toolExecutor.executeRaw(eq(context.dispatchTool()), any(), any(), anyString()))
                .thenAnswer(invocation -> {
                    Map<String, Object> args = castMap(invocation.getArgument(1));
                    if ("dw_dataset_catalog".equals(String.valueOf(args.get("actionCode")))) {
                        return catalog;
                    }
                    Map<String, Object> params = castMap(args.get("params"));
                    List<?> groups = (List<?>) params.get("groups");
                    boolean groupedByUri = groups != null && groups.stream().anyMatch(group ->
                            "access_uri".equals(castMap(group).get("field")));
                    if (!groupedByUri) {
                        return "{\"code\":200,\"data\":{\"result\":{\"result\":{\"code\":200,\"data\":{\"data\":["
                                + "{\"user_id\":\"378852044603129856\",\"username\":\"bean2\",\"cnt\":\"1207\"}]}}}}}";
                    }
                    return "{\"code\":200,\"data\":{\"result\":{\"result\":{\"code\":200,\"data\":{\"data\":["
                            + "{\"service_name\":\"172.30.0.15\",\"access_uri\":\"/api/monitor/alert-event/unread\",\"cnt\":\"531\"},"
                            + "{\"service_name\":\"172.30.0.3\",\"access_uri\":\"/api/admin/message/unread-count\",\"cnt\":\"373\"}]}}}}}";
                });

        AgentDtos.ChatTurnResponse resp = executeDwQuestion(context, question);

        String answer = resp.answer();
        assertTrue(answer.contains("monitor：531 次"), answer);
        assertTrue(answer.contains("admin：373 次"), answer);
        assertFalse(answer.contains("172.30.0.15"), answer);
    }

    @Test
    void dwSpecialistShouldReportNoAuthenticatedLoginWhenOnlyAnonymousAccess() {
        props.setActionUriTokens(List.of(actionToken("登录", "login")));
        String datasetList = "{\"code\":200,\"data\":{\"total\":\"1\",\"records\":["
                + "{\"id\":\"386149562730938368\",\"name\":\"访问审计日志（ads_ont_access_log）\"}]}}";
        String catalog = accessLogCatalog("386149562730938368", "访问审计日志（ads_ont_access_log）");
        DwTestContext context = prepareDwDelegate("今天有几个人登录了", 6, datasetList, List.of());
        stubSupervisorUsingDelegateResult("今天有几个人登录了");

        when(toolExecutor.executeRaw(eq(context.dispatchTool()), any(), any(), anyString()))
                .thenAnswer(invocation -> {
                    Map<String, Object> args = castMap(invocation.getArgument(1));
                    String actionCode = String.valueOf(args.get("actionCode"));
                    if ("dw_dataset_catalog".equals(actionCode)) {
                        return catalog;
                    }
                    // 只有匿名请求：按用户分组为空
                    return "{\"code\":200,\"data\":{\"result\":{\"result\":{\"code\":200,"
                            + "\"data\":{\"data\":[]}}}}}";
                });

        AgentDtos.ChatTurnResponse resp = executeDwQuestion(context, "今天有几个人登录了");

        assertTrue(resp.answer().contains("没有匹配的访问用户"), resp.answer());
        assertTrue(resp.answer().contains("登录"), resp.answer());
    }

    @SuppressWarnings("unchecked")
    @Test
    void dwSpecialistShouldFallBackToActiveUsersWhenActionPathHasNoRecords() {
        // 回归：审计日志没有 login 路径记录（登录动作不落审计），但当天确有人在使用系统。
        // 直接回答「0 人」会与事实矛盾，必须回退到「当天有访问记录的用户」口径并披露差异。
        props.setActionUriTokens(List.of(actionToken("登录", "login", "ACTIVE_USERS",
                "审计日志未记录登录动作路径，以下按时间范围内有访问记录的用户统计")));
        String datasetList = "{\"code\":200,\"data\":{\"total\":\"1\",\"records\":["
                + "{\"id\":\"386149562730938368\",\"name\":\"访问审计日志（ads_ont_access_log）\"}]}}";
        String catalog = accessLogCatalog("386149562730938368", "访问审计日志（ads_ont_access_log）");
        String question = "2026-12-04 有多少人登录过系统，他们是谁，访问过什么模块";
        DwTestContext context = prepareDwDelegate(question, 6, datasetList, List.of());
        stubSupervisorUsingDelegateResult(question);

        when(toolExecutor.executeRaw(eq(context.dispatchTool()), any(), any(), anyString()))
                .thenAnswer(invocation -> {
                    Map<String, Object> args = castMap(invocation.getArgument(1));
                    if ("dw_dataset_catalog".equals(String.valueOf(args.get("actionCode")))) {
                        return catalog;
                    }
                    Map<String, Object> params = castMap(args.get("params"));
                    List<?> filters = (List<?>) params.get("filters");
                    boolean uriFiltered = filters != null && filters.stream().anyMatch(filter ->
                            "access_uri".equals(castMap(filter).get("field")));
                    if (uriFiltered) {
                        return "{\"code\":200,\"data\":{\"result\":{\"result\":{\"code\":200,\"data\":{\"data\":[]}}}}}";
                    }
                    List<?> groups = (List<?>) params.get("groups");
                    if (groups != null && groups.size() == 2) {
                        return "{\"code\":200,\"data\":{\"result\":{\"result\":{\"code\":200,\"data\":{\"data\":["
                                + "{\"user_id\":\"378852044603129856\",\"username\":\"bean2\",\"cnt\":\"1207\"}]}}}}}";
                    }
                    return "{\"code\":200,\"data\":{\"result\":{\"result\":{\"code\":200,\"data\":{\"data\":["
                            + "{\"access_uri\":\"/api/monitor/alert-event/unread\",\"cnt\":\"531\"},"
                            + "{\"access_uri\":\"/api/admin/message/unread-count\",\"cnt\":\"373\"}]}}}}}";
                });

        AgentDtos.ChatTurnResponse resp = executeDwQuestion(context, question);

        String answer = resp.answer();
        assertTrue(answer.contains("共 1 人"), answer);
        assertTrue(answer.contains("bean2"), answer);
        assertTrue(answer.contains("monitor：531 次"), answer);
        assertTrue(answer.contains("口径说明"), answer);
        assertTrue(answer.contains("审计日志未记录登录动作路径"), answer);
        assertFalse(answer.contains("没有匹配的访问用户"), answer);
    }

    @SuppressWarnings("unchecked")
    @Test
    void dwSpecialistShouldNotSubstituteScopeWhenFallbackNotConfigured() {
        // 未配置 fallback-when-empty 时，代码不得自行把「登录人数」换成「所有访问人数」：
        // 即使当天有访问记录，也应如实回答动作过滤没有匹配结果。
        props.setActionUriTokens(List.of(actionToken("登录", "login")));
        String datasetList = "{\"code\":200,\"data\":{\"total\":\"1\",\"records\":["
                + "{\"id\":\"386149562730938368\",\"name\":\"访问审计日志（ads_ont_access_log）\"}]}}";
        String catalog = accessLogCatalog("386149562730938368", "访问审计日志（ads_ont_access_log）");
        String question = "2026-12-04 有多少人登录过系统，他们是谁";
        DwTestContext context = prepareDwDelegate(question, 6, datasetList, List.of());
        stubSupervisorUsingDelegateResult(question);

        when(toolExecutor.executeRaw(eq(context.dispatchTool()), any(), any(), anyString()))
                .thenAnswer(invocation -> {
                    Map<String, Object> args = castMap(invocation.getArgument(1));
                    if ("dw_dataset_catalog".equals(String.valueOf(args.get("actionCode")))) {
                        return catalog;
                    }
                    Map<String, Object> params = castMap(args.get("params"));
                    List<?> filters = (List<?>) params.get("filters");
                    boolean uriFiltered = filters != null && filters.stream().anyMatch(filter ->
                            "access_uri".equals(castMap(filter).get("field")));
                    if (uriFiltered) {
                        return "{\"code\":200,\"data\":{\"result\":{\"result\":{\"code\":200,\"data\":{\"data\":[]}}}}}";
                    }
                    // 不过滤动作时确有访问用户：若代码擅自回退，会把它当成登录用户
                    return "{\"code\":200,\"data\":{\"result\":{\"result\":{\"code\":200,\"data\":{\"data\":["
                            + "{\"user_id\":\"378852044603129856\",\"username\":\"bean2\",\"cnt\":\"1207\"}]}}}}}";
                });

        AgentDtos.ChatTurnResponse resp = executeDwQuestion(context, question);

        assertTrue(resp.answer().contains("没有匹配的访问用户"), resp.answer());
        assertFalse(resp.answer().contains("口径说明"), resp.answer());
    }

    @Test
    void supervisorShouldFallBackToModelRoutingWhenCapabilityNotConfigured() {
        // 能力路由未配置时不猜测承接专家，交回主管模型自行委派。
        props.setCapabilityRoutes(List.of());
        props.setActionUriTokens(List.of(actionToken("登录", "login", "ACTIVE_USERS", null)));
        String datasetList = "{\"code\":200,\"data\":{\"total\":\"1\",\"records\":["
                + "{\"id\":\"386149562730938368\",\"name\":\"访问审计日志（ads_ont_access_log）\"}]}}";
        String catalog = accessLogCatalog("386149562730938368", "访问审计日志（ads_ont_access_log）");
        String question = "2026-12-04 有多少人登录过系统，他们是谁";
        DwTestContext context = prepareDwDelegate(question, 6, datasetList, List.of());
        stubSupervisorUsingDelegateResult(question);

        when(toolExecutor.executeRaw(eq(context.dispatchTool()), any(), any(), anyString()))
                .thenAnswer(invocation -> answerLoginAggregation(catalog, invocation.getArgument(1)));

        AgentDtos.ChatTurnResponse resp = executeDwQuestion(context, question);

        assertTrue(resp.answer().contains("bean2"), resp.answer());
        verify(aiGatewayClient, atLeastOnce()).chat(eq(1L), anyString(), eq("agent-orchestration"),
                anyString(), anyString(), anyString(), any());
    }

    private static AiAgentProperties.ActionUriToken actionToken(String token, String uri) {
        return actionToken(token, uri, null, null);
    }

    private static AiAgentProperties.ActionUriToken actionToken(String token, String uri,
                                                               String fallbackWhenEmpty, String disclosure) {
        return actionToken(token, uri, fallbackWhenEmpty, disclosure, null);
    }

    private static AiAgentProperties.ActionUriToken actionToken(String token, String uri,
                                                               String fallbackWhenEmpty, String disclosure,
                                                               String outcomeLabel) {
        AiAgentProperties.ActionUriToken item = new AiAgentProperties.ActionUriToken();
        item.setToken(token);
        item.setUri(uri);
        item.setFallbackWhenEmpty(fallbackWhenEmpty);
        item.setDisclosure(disclosure);
        item.setOutcomeLabel(outcomeLabel);
        return item;
    }

    private static AiAgentProperties.DatasetCapabilityCue capabilityCue(List<String> terms, List<String> allOf,
                                                                       List<String> prefer) {
        AiAgentProperties.DatasetCapabilityCue cue = new AiAgentProperties.DatasetCapabilityCue();
        cue.setTerms(terms);
        cue.setAllOf(allOf);
        cue.setPrefer(prefer);
        return cue;
    }

    /** 操作日志认知卡片：人员 / 路径 / 模块 / 结果四类能力齐全 */
    private static String operationLogCard(String datasetId) {
        return "{\"datasetId\":\"" + datasetId + "\",\"name\":\"操作日志（ads_ont_operation_log）\","
                + "\"physicalTable\":\"ads_ont_operation_log\",\"recommendedTimeField\":\"create_time\","
                + "\"semanticRoles\":[\"PERSON_ID\",\"PERSON_NAME\",\"URI\",\"MODULE\",\"TIME\",\"ENUM\"],"
                + "\"enumFields\":[{\"name\":\"status\",\"labels\":[\"成功\",\"失败\"]}],"
                + "\"fields\":["
                + "{\"name\":\"operator_id\",\"displayName\":\"操作人ID\",\"type\":\"BIGINT\",\"semanticType\":\"DIMENSION\",\"semanticRole\":\"PERSON_ID\"},"
                + "{\"name\":\"operator_name\",\"displayName\":\"操作人\",\"type\":\"STRING\",\"semanticType\":\"DIMENSION\",\"semanticRole\":\"PERSON_NAME\"},"
                + "{\"name\":\"request_uri\",\"displayName\":\"请求路径\",\"type\":\"STRING\",\"semanticType\":\"DIMENSION\",\"semanticRole\":\"URI\"},"
                + "{\"name\":\"module\",\"displayName\":\"模块\",\"type\":\"STRING\",\"semanticType\":\"DIMENSION\",\"semanticRole\":\"MODULE\"},"
                + "{\"name\":\"status\",\"displayName\":\"结果\",\"type\":\"STRING\",\"semanticType\":\"DIMENSION\",\"semanticRole\":\"ENUM\","
                + "\"enumValues\":\"{\\\"1\\\":\\\"成功\\\",\\\"0\\\":\\\"失败\\\"}\"},"
                + "{\"name\":\"create_time\",\"displayName\":\"操作时间\",\"type\":\"DATETIME\",\"semanticType\":\"TIME\",\"semanticRole\":\"TIME\"}"
                + "]}";
    }

    /** 访问审计日志：有人员/路径/结果，但没有模块能力 */
    private static String accessLogCardWithRoles(String datasetId) {
        return "{\"datasetId\":\"" + datasetId + "\",\"name\":\"访问审计日志（ads_ont_access_log）\","
                + "\"physicalTable\":\"ads_ont_access_log\",\"recommendedTimeField\":\"create_time\","
                + "\"semanticRoles\":[\"PERSON_ID\",\"PERSON_NAME\",\"URI\",\"TIME\",\"ENUM\"],"
                + "\"enumFields\":[{\"name\":\"success\",\"labels\":[\"成功\",\"失败\"]}],"
                + "\"fields\":["
                + "{\"name\":\"user_id\",\"displayName\":\"用户ID\",\"type\":\"BIGINT\",\"semanticType\":\"DIMENSION\",\"semanticRole\":\"PERSON_ID\"},"
                + "{\"name\":\"username\",\"displayName\":\"用户名\",\"type\":\"STRING\",\"semanticType\":\"DIMENSION\",\"semanticRole\":\"PERSON_NAME\"},"
                + "{\"name\":\"access_uri\",\"displayName\":\"访问URI\",\"type\":\"STRING\",\"semanticType\":\"DIMENSION\",\"semanticRole\":\"URI\"},"
                + "{\"name\":\"success\",\"displayName\":\"是否成功\",\"type\":\"STRING\",\"semanticType\":\"DIMENSION\",\"semanticRole\":\"ENUM\","
                + "\"enumValues\":\"{\\\"1\\\":\\\"成功\\\",\\\"0\\\":\\\"失败\\\"}\"},"
                + "{\"name\":\"create_time\",\"displayName\":\"访问时间\",\"type\":\"DATETIME\",\"semanticType\":\"TIME\",\"semanticRole\":\"TIME\"}"
                + "]}";
    }

    /** 访问审计数据集的认知卡片：列名/枚举/时间字段都由数据集声明，测试只提供事实 */
    private static String accessLogCatalog(String datasetId, String name) {
        return "{\"code\":200,\"data\":{\"total\":1,\"datasets\":[{"
                + "\"datasetId\":\"" + datasetId + "\","
                + "\"name\":\"" + name + "\","
                + "\"recommendedTimeField\":\"create_time\","
                + "\"fields\":["
                + "{\"name\":\"user_id\",\"displayName\":\"用户ID\",\"type\":\"BIGINT\",\"semanticType\":\"DIMENSION\"},"
                + "{\"name\":\"username\",\"displayName\":\"用户名\",\"type\":\"STRING\",\"semanticType\":\"DIMENSION\"},"
                + "{\"name\":\"access_uri\",\"displayName\":\"访问URI\",\"type\":\"STRING\",\"semanticType\":\"DIMENSION\"},"
                + "{\"name\":\"success\",\"displayName\":\"是否成功\",\"type\":\"STRING\",\"semanticType\":\"DIMENSION\","
                + "\"enumValues\":\"{\\\"1\\\":\\\"成功\\\",\\\"0\\\":\\\"失败\\\"}\"},"
                + "{\"name\":\"create_time\",\"displayName\":\"访问时间\",\"type\":\"DATETIME\",\"semanticType\":\"TIME\"}"
                + "]}]}}";
    }

    private String answerLoginAggregation(String catalog, Object rawArgs) {
        Map<String, Object> args = castMap(rawArgs);
        String actionCode = String.valueOf(args.get("actionCode"));
        if ("dw_dataset_catalog".equals(actionCode)) {
            return catalog;
        }
        Map<String, Object> params = castMap(args.get("params"));
        List<?> groups = (List<?>) params.get("groups");
        if (groups == null) {
            return "{\"code\":200,\"data\":{\"result\":{\"result\":{\"code\":200,"
                    + "\"data\":{\"data\":[{\"cnt\":\"5\"}]}}}}}";
        }
        if (groups.size() == 2) {
            // 当天已认证用户分组
            return "{\"code\":200,\"data\":{\"result\":{\"result\":{\"code\":200,\"data\":{\"data\":["
                    + "{\"user_id\":\"378852044603129856\",\"username\":\"bean2\",\"cnt\":\"1012\"}]}}}}}";
        }
        // 单个用户的模块分组
        return "{\"code\":200,\"data\":{\"result\":{\"result\":{\"code\":200,\"data\":{\"data\":["
                + "{\"access_uri\":\"/api/monitor/overview\",\"cnt\":\"461\"},"
                + "{\"access_uri\":\"/api/admin/user/list\",\"cnt\":\"339\"}]}}}}}";
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> castMap(Object value) {
        return (Map<String, Object>) value;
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
        // 主管确定性预路由会跳过主管提示词构建，专家目录桩可能用不上，保持 lenient
        org.mockito.Mockito.lenient().when(agentMapper.listEnabledSpecialists(1L)).thenReturn(List.of(specialist));
        when(agentMapper.listToolCodes(1L, 10L)).thenReturn(List.of());
        when(agentMapper.listToolCodes(1L, 11L)).thenReturn(List.of("ontology_action_dispatch", "ontology_preview_objects"));
        when(skillMapper.listPublishedByAgent(1L, 10L)).thenReturn(List.of());
        when(skillMapper.listPublishedByAgent(1L, 11L)).thenReturn(skills);
        when(toolMapper.listByCodes(org.mockito.ArgumentMatchers.argThat(codes -> codes != null
                && codes.contains("ontology_action_dispatch") && codes.contains("ontology_preview_objects"))))
                .thenReturn(List.of(dispatchTool, previewTool));
        // 数据集清单预检走不裁剪通道：测试中复用 execute 的既有桩，保持各用例断言不变
        org.mockito.Mockito.lenient().when(toolExecutor.executeRaw(eq(dispatchTool), any(), any(), anyString()))
                .thenAnswer(invocation -> toolExecutor.execute(
                        invocation.getArgument(0), invocation.getArgument(1),
                        invocation.getArgument(2), invocation.getArgument(3)));
        // 统一认知动作在单测里默认“未注册”，让编排回退到各用例已桩好的 dw_dataset_list 清单路径；
        // 需要覆盖认知卡片行为的用例会在自身用例内重新桩 executeRaw。
        org.mockito.Mockito.lenient().when(toolExecutor.executeRaw(eq(dispatchTool),
                        org.mockito.ArgumentMatchers.argThat(args -> args != null
                                && "dw_dataset_catalog".equals(args.get("actionCode"))), any(), anyString()))
                .thenReturn("{\"code\":200,\"data\":{\"total\":0,\"datasets\":[]}}");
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
        // 数据集类问句由主管确定性预路由直接委派，主管模型可能一次都不会被调用；
        // 这里用 lenient 保持各用例可复用同一桩，断言仍集中在子专家与最终答复上。
        // 桩的行为按历史决定：已有委派结果就直接汇总，否则先发出委派决策——这样预路由
        // 与模型路由两条链路都能得到一致的「主管转述专家结论」行为。
        lenient().when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-orchestration"), anyString(),
                anyString(), anyString(), any()))
                .thenAnswer(invocation -> {
                    String history = invocation.getArgument(5);
                    String marker = "DELEGATE[dw-data-specialist] RESULT:";
                    int markerIndex = history.lastIndexOf(marker);
                    if (markerIndex < 0) {
                        return chat(delegateDecision);
                    }
                    String delegateResult = history.substring(markerIndex + marker.length()).trim();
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
        AiAgentProperties props = AgentPropertiesFixture.fromApplicationYaml();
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
        AiAgentProperties props = AgentPropertiesFixture.fromApplicationYaml();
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

    @Test
    void cancelledReplyShouldUseConfiguredMessage() {
        PendingActionStore pendingStore = org.mockito.Mockito.mock(PendingActionStore.class);
        AiAgentProperties customProps = AgentPropertiesFixture.fromApplicationYaml();
        customProps.getMessages().setCancelled("【已取消】当前操作已停止");
        ObjectMapper om = new ObjectMapper();
        AgentOrchestratorService orch = new AgentOrchestratorService(
                agentMapper, skillMapper, toolMapper, runMapper,
                aiGatewayClient, toolExecutor, new ToolResultTrimmer(om), customProps,
                new SnowflakeIdGenerator(1, 1), om, pendingStore);

        AiAgent sup = sampleAgent(4);
        sup.setRoleType("SUPERVISOR");
        PendingAction pending = new PendingAction(
                PendingAction.Type.CONFIRM, "admin-ops-specialist", "admin_user_toggle_status", "停用账号",
                "zhangsan", java.util.Map.of("userId", 42), null, "确认停用?", "无法登录", System.currentTimeMillis());
        when(pendingStore.get("sess-cancel")).thenReturn(java.util.Optional.of(pending));

        AiAgentRun run = new AiAgentRun();
        run.setId(701L);
        run.setTenantId(1L);
        run.setUserId(100L);
        run.setAgentId(10L);
        run.setTraceId("trace-cancel");
        run.setUserMessage("取消");

        AgentDtos.ChatTurnResponse resp = orch.executeTurn(
                run, sup, null, "sess-cancel", TenantContext.require(), null, new AtomicBoolean(false));

        assertEquals("【已取消】当前操作已停止", resp.answer());
        verify(pendingStore).delete("sess-cancel");
        verify(aiGatewayClient, never()).chat(any(Long.class), anyString(), anyString(),
                anyString(), anyString(), anyString(), any());
    }

    @Test
    void interactionVocabularyShouldComeFromConfig() {
        // 识别词表与兜底项文案都来自配置：改配置后旧词不再命中，新词命中
        AiAgentProperties customProps = AgentPropertiesFixture.fromApplicationYaml();
        customProps.getInteraction().setCancelReplies(List.of("终止吧"));
        customProps.getInteraction().setConfirmReplies(List.of("就按这个执行"));
        customProps.getInteraction().setOtherOptionLabel("【其他】我来补充");
        ObjectMapper om = new ObjectMapper();
        AgentOrchestratorService orch = new AgentOrchestratorService(
                agentMapper, skillMapper, toolMapper, runMapper,
                aiGatewayClient, toolExecutor, new ToolResultTrimmer(om), customProps,
                new SnowflakeIdGenerator(1, 1), om);

        assertFalse(Boolean.TRUE.equals(ReflectionTestUtils.invokeMethod(orch, "isCancelReply", "取消")),
                "取消词表被配置替换后，默认词不应再命中");
        assertTrue(Boolean.TRUE.equals(ReflectionTestUtils.invokeMethod(orch, "isCancelReply", "终止吧")));
        assertFalse(Boolean.TRUE.equals(ReflectionTestUtils.invokeMethod(orch, "isConfirmReply", "确认")),
                "确认识别词表被配置替换后，默认词不应再命中");
        assertTrue(Boolean.TRUE.equals(ReflectionTestUtils.invokeMethod(orch, "isConfirmReply", "就按这个执行")));
        assertTrue(Boolean.TRUE.equals(ReflectionTestUtils.invokeMethod(orch, "isClarifyOtherReply", "【其他】我来补充")));
        assertFalse(Boolean.TRUE.equals(ReflectionTestUtils.invokeMethod(orch, "isClarifyOtherReply", "其他（我来补充说明）")),
                "默认兜底项文案被配置替换后，旧文案不应再命中");
        // 序号与 OTHER 属引擎协议，不受配置影响
        assertTrue(Boolean.TRUE.equals(ReflectionTestUtils.invokeMethod(orch, "isClarifyOtherReply", "3")));
        assertTrue(Boolean.TRUE.equals(ReflectionTestUtils.invokeMethod(orch, "isClarifyOtherReply", "OTHER")));
    }

    @Test
    void clarifyCardShouldUseConfiguredOtherOptionLabel() {
        PendingActionStore pendingStore = org.mockito.Mockito.mock(PendingActionStore.class);
        AgentQueryRewriteService rewriteService = org.mockito.Mockito.mock(AgentQueryRewriteService.class);
        AiAgentProperties customProps = AgentPropertiesFixture.fromApplicationYaml();
        customProps.getInteraction().setOtherOptionLabel("【其他】我来补充说明");
        ObjectMapper om = new ObjectMapper();
        AgentOrchestratorService orch = new AgentOrchestratorService(
                agentMapper, skillMapper, toolMapper, runMapper,
                aiGatewayClient, toolExecutor, new ToolResultTrimmer(om), customProps,
                new SnowflakeIdGenerator(1, 1), om, pendingStore, rewriteService);

        AiAgent sup = sampleAgent(4);
        sup.setRoleType("SUPERVISOR");
        when(pendingStore.get("sess-clarify-label")).thenReturn(java.util.Optional.empty());
        when(rewriteService.rewrite(eq("sess-clarify-label"), any(), eq("帮我处理张三账号"),
                eq(1L), eq("trace-clarify-label")))
                .thenReturn(new QueryRewriteResult(
                        "帮我处理张三账号", QueryRewriteResult.DomainIntent.AMBIGUOUS, 0.52, true,
                        List.of("停用张三账号", "办理张三离职回收")));

        AiAgentRun run = new AiAgentRun();
        run.setId(703L);
        run.setTenantId(1L);
        run.setUserId(100L);
        run.setAgentId(10L);
        run.setTraceId("trace-clarify-label");
        run.setUserMessage("帮我处理张三账号");

        AgentDtos.ChatTurnResponse resp = orch.executeTurn(
                run, sup, null, "sess-clarify-label", TenantContext.require(), null, new AtomicBoolean(false));

        assertEquals(AgentDtos.ResponseType.CLARIFY, resp.responseType());
        assertEquals(3, resp.actionPayload().options().size());
        assertEquals("OTHER", resp.actionPayload().options().get(2).id());
        assertEquals("【其他】我来补充说明", resp.actionPayload().options().get(2).label());
    }

    @Test
    void confirmCardShouldCarryConfiguredLabelsAndReplyTokens() {
        AiAgentProperties customProps = AgentPropertiesFixture.fromApplicationYaml();
        customProps.getInteraction().setConfirmReplies(List.of("就按这个执行"));
        customProps.getInteraction().setCancelReplies(List.of("先不做了"));
        customProps.getInteraction().setConfirmReplyToken("就按这个执行");
        customProps.getInteraction().setCancelReplyToken("先不做了");
        customProps.getInteraction().setConfirmButtonLabel("就按这个执行");
        customProps.getInteraction().setCancelButtonLabel("先不做了");
        ObjectMapper om = new ObjectMapper();
        AgentOrchestratorService orch = new AgentOrchestratorService(
                agentMapper, skillMapper, toolMapper, runMapper,
                aiGatewayClient, toolExecutor, new ToolResultTrimmer(om), customProps,
                new SnowflakeIdGenerator(1, 1), om);

        AiAgent supervisor = specialistAgent(10L, "enterprise-supervisor", "企业主管", 5);
        supervisor.setRoleType("SUPERVISOR");
        when(agentMapper.listToolCodes(1L, supervisor.getId())).thenReturn(List.of());
        when(skillMapper.listPublishedByAgent(1L, supervisor.getId())).thenReturn(List.of());
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-orchestration"), anyString(),
                anyString(), anyString(), any()))
                .thenReturn(chat("{\"thought\":\"需二次确认\",\"action\":\"ASK_USER\","
                        + "\"responseType\":\"CONFIRM_REQUIRED\",\"finalAnswer\":\"确认停用账号 zhangsan？\","
                        + "\"actionPayload\":{\"actionCode\":\"admin_user_toggle_status\","
                        + "\"actionName\":\"停用账号\",\"target\":\"zhangsan\","
                        + "\"params\":{\"userId\":42},\"impact\":\"无法登录\"}}"));

        AiAgentRun run = newRun(supervisor, "停用 zhangsan 账号");
        AgentDtos.ChatTurnResponse resp = orch.executeTurn(run, supervisor, null, "sess-confirm-label",
                TenantContext.require(), null, new AtomicBoolean(false));

        assertEquals(AgentDtos.ResponseType.CONFIRM_REQUIRED, resp.responseType());
        AgentDtos.ActionPayload payload = resp.actionPayload();
        assertNotNull(payload);
        assertEquals("就按这个执行", payload.confirmButtonLabel());
        assertEquals("先不做了", payload.cancelButtonLabel());
        assertEquals("就按这个执行", payload.confirmReplyToken());
        assertEquals("先不做了", payload.cancelReplyToken());
    }

    @Test
    void clarifyPromptShouldUseConfiguredMessage() {
        PendingActionStore pendingStore = org.mockito.Mockito.mock(PendingActionStore.class);
        AgentQueryRewriteService rewriteService = org.mockito.Mockito.mock(AgentQueryRewriteService.class);
        AiAgentProperties customProps = AgentPropertiesFixture.fromApplicationYaml();
        customProps.getMessages().setClarifyAmbiguous("【需要澄清】请二选一或补充说明：");
        ObjectMapper om = new ObjectMapper();
        AgentOrchestratorService orch = new AgentOrchestratorService(
                agentMapper, skillMapper, toolMapper, runMapper,
                aiGatewayClient, toolExecutor, new ToolResultTrimmer(om), customProps,
                new SnowflakeIdGenerator(1, 1), om, pendingStore, rewriteService);

        AiAgent sup = sampleAgent(4);
        sup.setRoleType("SUPERVISOR");
        when(pendingStore.get("sess-clarify")).thenReturn(java.util.Optional.empty());
        when(rewriteService.rewrite(eq("sess-clarify"), any(), eq("帮我处理张三账号"), eq(1L), eq("trace-clarify")))
                .thenReturn(new QueryRewriteResult(
                        "帮我处理张三账号", QueryRewriteResult.DomainIntent.AMBIGUOUS, 0.52, true,
                        List.of("停用张三账号", "办理张三离职回收")));

        AiAgentRun run = new AiAgentRun();
        run.setId(702L);
        run.setTenantId(1L);
        run.setUserId(100L);
        run.setAgentId(10L);
        run.setTraceId("trace-clarify");
        run.setUserMessage("帮我处理张三账号");

        AgentDtos.ChatTurnResponse resp = orch.executeTurn(
                run, sup, null, "sess-clarify", TenantContext.require(), null, new AtomicBoolean(false));

        assertEquals(AgentDtos.ResponseType.CLARIFY, resp.responseType());
        assertEquals("【需要澄清】请二选一或补充说明：", resp.answer());
        verify(aiGatewayClient, never()).chat(any(Long.class), anyString(), eq("agent-orchestration"),
                anyString(), anyString(), anyString(), any());
    }

    @Test
    void loopAbortShouldUseConfiguredReasonAndWrapper() {
        props.getMessages().setAbortUserCancelled("【人工停止】已按用户要求结束");
        props.getMessages().setAborted("【熔断】{reason}");
        AiAgent agent = sampleAgent(3);
        when(skillMapper.listPublishedByAgent(1L, 10L)).thenReturn(List.of());
        when(agentMapper.listToolCodes(1L, 10L)).thenReturn(List.of());

        AiAgentRun run = new AiAgentRun();
        run.setId(703L);
        run.setTenantId(1L);
        run.setUserId(100L);
        run.setAgentId(10L);
        run.setTraceId("trace-cancel-loop");
        run.setUserMessage("取消这条任务");
        run.setStepCount(0);
        run.setTotalTokens(0);

        service.executeLoop(run, agent, null, TenantContext.require(), null, new AtomicBoolean(true), null);

        assertEquals("ABORTED", run.getStatus());
        assertEquals("【人工停止】已按用户要求结束", run.getErrorMessage());
        assertEquals("【熔断】【人工停止】已按用户要求结束", run.getFinalAnswer());
        verify(aiGatewayClient, never()).chat(eq(1L), anyString(), eq("agent-orchestration"),
                anyString(), anyString(), anyString(), any());
    }

    @Test
    void maxStepsAbortShouldUseConfiguredReason() {
        props.getMessages().setAbortMaxSteps("已达步数上限 {steps} 步");
        AiAgent agent = sampleAgent(2);
        when(skillMapper.listPublishedByAgent(1L, 10L)).thenReturn(List.of());
        when(agentMapper.listToolCodes(1L, 10L)).thenReturn(List.of());
        when(aiGatewayClient.chat(eq(1L), anyString(), anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(new AiGatewayClient.ChatResult("qwen",
                        "{\"thought\":\"loop\",\"action\":\"load_skill\",\"skillCode\":\"none\"}", 10, 10));

        AiAgentRun run = new AiAgentRun();
        run.setId(704L);
        run.setTenantId(1L);
        run.setUserId(100L);
        run.setAgentId(10L);
        run.setTraceId("trace-max-steps");
        run.setUserMessage("死循环测试");
        run.setStepCount(0);
        run.setTotalTokens(0);

        service.executeLoop(run, agent, null, TenantContext.require(), null, new AtomicBoolean(false), null);

        assertEquals("ABORTED", run.getStatus());
        assertEquals("已达步数上限 2 步", run.getErrorMessage());
    }

    @Test
    void delegationFailureShouldSurfaceConfiguredTemplateWithRealReason() {
        props.getMessages().setDelegationFailed("【专家失败】{reason}｜本次未生成结果。");
        AiAgent supervisor = specialistAgent(10L, "enterprise-supervisor", "企业主管", 5);
        supervisor.setRoleType("SUPERVISOR");
        AiAgent specialist = specialistAgent(12L, "dw-data-specialist", "数仓分析专家", 4);

        when(agentMapper.findByCode(1L, "dw-data-specialist")).thenReturn(specialist);
        when(agentMapper.listToolCodes(1L, supervisor.getId())).thenReturn(List.of());
        // 专家没有绑定任何取数工具：子链路直接以「无数据集清单权限」失败，用于验证失败语义透传
        when(agentMapper.listToolCodes(1L, specialist.getId())).thenReturn(List.of());
        when(skillMapper.listPublishedByAgent(1L, supervisor.getId())).thenReturn(List.of());
        when(skillMapper.listPublishedByAgent(1L, specialist.getId())).thenReturn(List.of());

        String question = "12月3日有多少异常数据";
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-orchestration"), anyString(),
                anyString(), anyString(), any()))
                .thenAnswer(invocation -> {
                    String history = invocation.getArgument(5);
                    if (history.contains("DELEGATE[dw-data-specialist] RESULT:")) {
                        // 专家失败后主管想「让用户补充信息」，必须被改写成如实转述失败原因
                        return chat("{\"thought\":\"请用户补充\",\"action\":\"FINAL_ANSWER\","
                                + "\"responseType\":\"CLARIFY\",\"finalAnswer\":\"请补充查询范围\"}");
                    }
                    return chat(delegateDecision("dw-data-specialist", question));
                });

        AiAgentRun run = newRun(supervisor, question);
        AgentDtos.ChatTurnResponse resp = service.executeTurn(run, supervisor, null,
                "session-delegation-failure", TenantContext.require(), null, new AtomicBoolean(false));

        assertTrue(resp.answer().startsWith("【专家失败】"), resp.answer());
        assertTrue(resp.answer().contains("没有访问数仓数据集清单的权限"), resp.answer());
        assertFalse(resp.answer().contains("请补充查询范围"), "失败语义不能被澄清话术覆盖: " + resp.answer());
    }

    @Test
    void failureTemplatesShouldRenderRuntimeFacts() {
        // 超时链路需要真实等待 90 秒，这里只验证模板占位符能被运行时事实正确填充
        String delegation = ReflectionTestUtils.invokeMethod(AgentOrchestratorService.class, "tpl",
                props.getMessages().getDelegationFailed(), new String[]{"reason", "数据集清单读取失败"});
        assertNotNull(delegation);
        assertTrue(delegation.contains("数据集清单读取失败"), delegation);
        assertFalse(delegation.contains("{reason}"), delegation);

        String timeout = ReflectionTestUtils.invokeMethod(AgentOrchestratorService.class, "tpl",
                props.getMessages().getQueryTimeout(), new String[]{"seconds", "90"});
        assertNotNull(timeout);
        assertTrue(timeout.contains("90"), timeout);
        assertFalse(timeout.contains("{seconds}"), timeout);
    }

    // ---------------------------------------------------------------------
    // ADV-192：领域专家本体 dispatch 放行、子专家 load_skill、同参去重与失败语义
    // ---------------------------------------------------------------------

    private AiToolRegistry registryTool(String code, String riskLevel, String requiredPerm) {
        AiToolRegistry tool = new AiToolRegistry();
        tool.setCode(code);
        tool.setName(code);
        tool.setDescription(code);
        tool.setRiskLevel(riskLevel);
        tool.setRequiredPerm(requiredPerm);
        tool.setInputSchemaJson("{}");
        tool.setEnabled(true);
        return tool;
    }

    private AiAgent specialistAgent(long id, String code, String name, int maxSteps) {
        AiAgent agent = sampleAgent(maxSteps);
        agent.setId(id);
        agent.setCode(code);
        agent.setName(name);
        agent.setDescription(name);
        return agent;
    }

    private AiAgentRun newRun(AiAgent supervisor, String question) {
        AiAgentRun run = new AiAgentRun();
        run.setId(990L);
        run.setTenantId(1L);
        run.setUserId(100L);
        run.setAgentId(supervisor.getId());
        run.setAgentCode(supervisor.getCode());
        run.setTraceId("trace-adv192-" + Math.abs(question.hashCode()));
        run.setUserMessage(question);
        run.setStepCount(0);
        run.setTotalTokens(0);
        return run;
    }

    private String delegateDecision(String specialistCode, String task) {
        return "{\"thought\":\"委派\",\"action\":\"DELEGATE\",\"delegateAgentCode\":\"" + specialistCode
                + "\",\"delegateTask\":\"" + task + "\"}";
    }

    private String echoDelegateResult(String history, String specialistCode) {
        String marker = "DELEGATE[" + specialistCode + "] RESULT:";
        int markerIndex = history.lastIndexOf(marker);
        String delegateResult = markerIndex < 0 ? "未读取到专家结果"
                : history.substring(markerIndex + marker.length()).trim();
        return "{\"thought\":\"依据专家结果回答\",\"action\":\"FINAL_ANSWER\",\"finalAnswer\":"
                + toJsonString(delegateResult) + "}";
    }

    private String toJsonString(String raw) {
        try {
            return new ObjectMapper().writeValueAsString(raw);
        } catch (Exception ex) {
            return "\"\"";
        }
    }

    private void stubSupervisorDelegateThenEcho(AiAgent supervisor, String specialistCode, String task) {
        when(agentMapper.listEnabledSpecialists(1L)).thenReturn(List.of());
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-orchestration"), anyString(),
                anyString(), anyString(), any()))
                .thenReturn(chat(delegateDecision(specialistCode, task)))
                .thenAnswer(invocation -> chat(echoDelegateResult(invocation.getArgument(5), specialistCode)));
    }

    @Test
    void adminSpecialistShouldDispatchUserAccessSummaryThroughOntology() {
        AiAgent supervisor = specialistAgent(10L, "enterprise-supervisor", "企业主管", 5);
        supervisor.setRoleType("SUPERVISOR");
        AiAgent specialist = specialistAgent(12L, "admin-ops-specialist", "后台运维专家", 6);
        AiToolRegistry dispatch = registryTool("ontology_action_dispatch", "HIGH", "user:view");
        AiToolRegistry preview = registryTool("ontology_preview_objects", "READ", "user:view");

        TenantContext.set(new TenantContext.Ctx(1L, 100L, "bean", Set.of("user:view")));
        when(agentMapper.findByCode(1L, "admin-ops-specialist")).thenReturn(specialist);
        when(agentMapper.listToolCodes(1L, supervisor.getId())).thenReturn(List.of());
        when(agentMapper.listToolCodes(1L, specialist.getId()))
                .thenReturn(List.of("ontology_action_dispatch", "ontology_preview_objects"));
        when(skillMapper.listPublishedByAgent(1L, supervisor.getId())).thenReturn(List.of());
        when(skillMapper.listPublishedByAgent(1L, specialist.getId())).thenReturn(List.of());
        when(toolMapper.listByCodes(org.mockito.ArgumentMatchers.argThat(codes -> codes != null
                && codes.contains("ontology_action_dispatch")))).thenReturn(List.of(dispatch, preview));
        stubSupervisorDelegateThenEcho(supervisor, "admin-ops-specialist", "查一下 bean2 的角色和权限");
        when(toolExecutor.executeRaw(eq(dispatch), any(), any(), anyString()))
                .thenReturn("{\"code\":200,\"data\":{\"username\":\"bean2\",\"realName\":\"Bean2\","
                        + "\"status\":\"正常\",\"departmentName\":\"国网总部\","
                        + "\"roles\":[\"超级管理员\",\"系统管理员\"],\"roleGroups\":[\"平台管理组\"],"
                        + "\"totalPermissionCount\":152,\"permissionModules\":["
                        + "{\"module\":\"用户管理\",\"permissions\":[\"查看用户\",\"新增用户\"]},"
                        + "{\"module\":\"系统监控\",\"permissions\":[\"查看监控\"]}]}}");

        AiAgentRun run = newRun(supervisor, "查一下 bean2 的角色和权限");
        AgentDtos.ChatTurnResponse resp = service.executeTurn(run, supervisor, null, "session-admin",
                TenantContext.require(), null, new AtomicBoolean(false));

        assertEquals(AgentDtos.ResponseType.ANSWER, resp.responseType());
        assertTrue(resp.answer().contains("国网总部"), resp.answer());
        assertTrue(resp.answer().contains("超级管理员"), resp.answer());
        assertTrue(resp.answer().contains("系统管理员"), resp.answer());
        assertTrue(resp.answer().contains("152"), resp.answer());
        assertFalse(resp.answer().contains("[角色名称]"), resp.answer());
        ArgumentCaptor<Map<String, Object>> argsCaptor = ArgumentCaptor.forClass(Map.class);
        verify(toolExecutor).executeRaw(eq(dispatch), argsCaptor.capture(), any(), anyString());
        assertEquals("query_user_access_summary", argsCaptor.getValue().get("actionCode"));
    }

    @Test
    void subSpecialistPlaceholderAnswerShouldBeCorrectedBeforeReturning() {
        AiAgent supervisor = specialistAgent(10L, "enterprise-supervisor", "企业主管", 5);
        supervisor.setRoleType("SUPERVISOR");
        AiAgent specialist = specialistAgent(12L, "admin-ops-specialist", "后台运维专家", 6);
        AiToolRegistry dispatch = registryTool("ontology_action_dispatch", "HIGH", "user:view");
        TenantContext.set(new TenantContext.Ctx(1L, 100L, "bean", Set.of("user:view")));

        when(agentMapper.findByCode(1L, "admin-ops-specialist")).thenReturn(specialist);
        when(agentMapper.listToolCodes(1L, supervisor.getId())).thenReturn(List.of());
        when(agentMapper.listToolCodes(1L, specialist.getId())).thenReturn(List.of("ontology_action_dispatch"));
        when(skillMapper.listPublishedByAgent(1L, supervisor.getId())).thenReturn(List.of());
        when(skillMapper.listPublishedByAgent(1L, specialist.getId())).thenReturn(List.of());
        when(toolMapper.listByCodes(org.mockito.ArgumentMatchers.argThat(codes -> codes != null
                && codes.contains("ontology_action_dispatch")))).thenReturn(List.of(dispatch));
        stubSupervisorDelegateThenEcho(supervisor, "admin-ops-specialist", "查一下系统健康状态");
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-delegate"), anyString(),
                anyString(), anyString(), any()))
                .thenReturn(chat("{\"thought\":\"查健康状态\",\"action\":\"CALL_TOOL\","
                        + "\"toolCode\":\"ontology_action_dispatch\",\"toolArgs\":{\"actionCode\":"
                        + "\"query_system_health\"}}"))
                .thenReturn(chat("{\"thought\":\"先套模板\",\"action\":\"FINAL_ANSWER\","
                        + "\"finalAnswer\":\"当前[服务名称]状态为[状态值]\"}"))
                .thenReturn(chat("{\"thought\":\"引用真实结果\",\"action\":\"FINAL_ANSWER\","
                        + "\"finalAnswer\":\"当前 admin-api 状态为正常\"}"));
        when(toolExecutor.executeRaw(eq(dispatch), any(), any(), anyString()))
                .thenReturn("{\"status\":\"OK\",\"service\":\"admin-api\",\"health\":\"正常\"}");

        AiAgentRun run = newRun(supervisor, "查一下系统健康状态");
        AgentDtos.ChatTurnResponse resp = service.executeTurn(run, supervisor, null, "session-placeholder-retry",
                TenantContext.require(), null, new AtomicBoolean(false));

        assertTrue(resp.answer().contains("admin-api 状态为正常"), resp.answer());
        assertFalse(resp.answer().contains("[服务名称]"), resp.answer());
        verify(aiGatewayClient, times(3)).chat(eq(1L), anyString(), eq("agent-delegate"), anyString(),
                anyString(), anyString(), any());
    }

    @Test
    void subSpecialistPersistentPlaceholderShouldFailInsteadOfLeakingTemplate() {
        AiAgent supervisor = specialistAgent(10L, "enterprise-supervisor", "企业主管", 5);
        supervisor.setRoleType("SUPERVISOR");
        AiAgent specialist = specialistAgent(12L, "admin-ops-specialist", "后台运维专家", 6);
        AiToolRegistry dispatch = registryTool("ontology_action_dispatch", "HIGH", "user:view");
        TenantContext.set(new TenantContext.Ctx(1L, 100L, "bean", Set.of("user:view")));

        when(agentMapper.findByCode(1L, "admin-ops-specialist")).thenReturn(specialist);
        when(agentMapper.listToolCodes(1L, supervisor.getId())).thenReturn(List.of());
        when(agentMapper.listToolCodes(1L, specialist.getId())).thenReturn(List.of("ontology_action_dispatch"));
        when(skillMapper.listPublishedByAgent(1L, supervisor.getId())).thenReturn(List.of());
        when(skillMapper.listPublishedByAgent(1L, specialist.getId())).thenReturn(List.of());
        when(toolMapper.listByCodes(org.mockito.ArgumentMatchers.argThat(codes -> codes != null
                && codes.contains("ontology_action_dispatch")))).thenReturn(List.of(dispatch));
        stubSupervisorDelegateThenEcho(supervisor, "admin-ops-specialist", "查一下系统健康状态");
        String placeholderAnswer = "{\"thought\":\"套模板\",\"action\":\"FINAL_ANSWER\","
                + "\"finalAnswer\":\"当前[服务名称]状态为[状态值]\"}";
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-delegate"), anyString(),
                anyString(), anyString(), any()))
                .thenReturn(chat("{\"thought\":\"查健康状态\",\"action\":\"CALL_TOOL\","
                        + "\"toolCode\":\"ontology_action_dispatch\",\"toolArgs\":{\"actionCode\":"
                        + "\"query_system_health\"}}"))
                .thenReturn(chat(placeholderAnswer))
                .thenReturn(chat(placeholderAnswer));
        when(toolExecutor.executeRaw(eq(dispatch), any(), any(), anyString()))
                .thenReturn("{\"status\":\"OK\",\"service\":\"admin-api\",\"health\":\"正常\"}");

        AiAgentRun run = newRun(supervisor, "查一下系统健康状态");
        AgentDtos.ChatTurnResponse resp = service.executeTurn(run, supervisor, null, "session-placeholder-fail",
                TenantContext.require(), null, new AtomicBoolean(false));

        assertTrue(resp.answer().contains("未填充模板"), resp.answer());
        assertFalse(resp.answer().contains("[服务名称]"), resp.answer());
    }

    @Test
    void kbSpecialistShouldDispatchHybridSearchThroughOntology() {
        AiAgent supervisor = specialistAgent(10L, "enterprise-supervisor", "企业主管", 5);
        supervisor.setRoleType("SUPERVISOR");
        AiAgent specialist = specialistAgent(13L, "kb-qa-specialist", "知识库专家", 6);
        AiToolRegistry dispatch = registryTool("ontology_action_dispatch", "HIGH", "kb:retrieval:debug");

        when(agentMapper.findByCode(1L, "kb-qa-specialist")).thenReturn(specialist);
        when(agentMapper.listToolCodes(1L, supervisor.getId())).thenReturn(List.of());
        when(agentMapper.listToolCodes(1L, specialist.getId())).thenReturn(List.of("ontology_action_dispatch"));
        when(skillMapper.listPublishedByAgent(1L, supervisor.getId())).thenReturn(List.of());
        when(skillMapper.listPublishedByAgent(1L, specialist.getId())).thenReturn(List.of());
        when(toolMapper.listByCodes(org.mockito.ArgumentMatchers.argThat(codes -> codes != null
                && codes.contains("ontology_action_dispatch")))).thenReturn(List.of(dispatch));
        stubSupervisorDelegateThenEcho(supervisor, "kb-qa-specialist", "知识库里有哪些文档");
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-delegate"), anyString(),
                anyString(), anyString(), any()))
                .thenReturn(chat("{\"thought\":\"检索\",\"action\":\"CALL_TOOL\","
                        + "\"toolCode\":\"ontology_action_dispatch\",\"toolArgs\":{\"actionCode\":"
                        + "\"kb_hybrid_search\",\"params\":{\"query\":\"文档\"}}}"))
                .thenReturn(chat("{\"thought\":\"完成\",\"action\":\"FINAL_ANSWER\","
                        + "\"finalAnswer\":\"共找到 2 篇文档\"}"));
        when(toolExecutor.executeRaw(eq(dispatch), any(), any(), anyString()))
                .thenReturn("{\"code\":200,\"data\":{\"hits\":[\"d1\",\"d2\"]}}");

        AiAgentRun run = newRun(supervisor, "知识库里有哪些文档");
        AgentDtos.ChatTurnResponse resp = service.executeTurn(run, supervisor, null, "session-kb",
                TenantContext.require(), null, new AtomicBoolean(false));

        assertEquals(AgentDtos.ResponseType.ANSWER, resp.responseType());
        assertTrue(resp.answer().contains("2 篇文档"), resp.answer());
        assertFalse(resp.answer().contains("ontology_action_dispatch"), resp.answer());
    }

    @Test
    void subSpecialistShouldHandleLoadSkillWithoutLeakingProtocol() {
        AiAgent supervisor = specialistAgent(10L, "enterprise-supervisor", "企业主管", 5);
        supervisor.setRoleType("SUPERVISOR");
        AiAgent specialist = specialistAgent(13L, "kb-qa-specialist", "知识库专家", 6);
        AiSkill skill = new AiSkill();
        skill.setId(30L);
        skill.setCode("kb-qa-sop");
        skill.setName("知识问答SOP");
        skill.setDescription("知识检索流程");
        skill.setInstructionsMd("SECRET_SOP_CONTENT");
        AiToolRegistry dispatch = registryTool("ontology_action_dispatch", "HIGH", "kb:retrieval:debug");
        AiToolRegistry search = registryTool("kb_hybrid_search", "READ", "kb:retrieval:debug");

        when(agentMapper.findByCode(1L, "kb-qa-specialist")).thenReturn(specialist);
        when(agentMapper.listToolCodes(1L, supervisor.getId())).thenReturn(List.of());
        when(agentMapper.listToolCodes(1L, specialist.getId())).thenReturn(List.of("ontology_action_dispatch"));
        when(skillMapper.listPublishedByAgent(1L, supervisor.getId())).thenReturn(List.of());
        when(skillMapper.listPublishedByAgent(1L, specialist.getId())).thenReturn(List.of(skill));
        when(skillMapper.listToolCodes(1L, 30L)).thenReturn(List.of("kb_hybrid_search"));
        when(toolMapper.listByCodes(org.mockito.ArgumentMatchers.argThat(codes -> codes != null
                && codes.contains("ontology_action_dispatch")))).thenReturn(List.of(dispatch));
        when(toolMapper.listByCodes(org.mockito.ArgumentMatchers.argThat(codes -> codes != null
                && codes.contains("kb_hybrid_search")))).thenReturn(List.of(search));
        stubSupervisorDelegateThenEcho(supervisor, "kb-qa-specialist", "知识库里有哪些文档");
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-delegate"), anyString(),
                anyString(), anyString(), any()))
                .thenReturn(chat("{\"thought\":\"先加载SOP\",\"action\":\"load_skill\",\"skillCode\":\"kb-qa-sop\"}"))
                .thenReturn(chat("{\"thought\":\"检索\",\"action\":\"CALL_TOOL\",\"toolCode\":\"kb_hybrid_search\","
                        + "\"toolArgs\":{\"query\":\"文档\"}}"))
                .thenReturn(chat("{\"thought\":\"完成\",\"action\":\"FINAL_ANSWER\",\"finalAnswer\":\"共找到 2 篇文档\"}"));
        when(toolExecutor.executeRaw(eq(search), any(), any(), anyString()))
                .thenReturn("{\"hits\":[\"d1\",\"d2\"]}");

        AiAgentRun run = newRun(supervisor, "知识库里有哪些文档");
        AgentDtos.ChatTurnResponse resp = service.executeTurn(run, supervisor, null, "session-skill",
                TenantContext.require(), null, new AtomicBoolean(false));

        assertEquals(AgentDtos.ResponseType.ANSWER, resp.responseType());
        assertEquals("共找到 2 篇文档", resp.answer());
        ArgumentCaptor<String> contextCaptor = ArgumentCaptor.forClass(String.class);
        verify(aiGatewayClient, times(3)).chat(eq(1L), anyString(), eq("agent-delegate"), anyString(),
                anyString(), contextCaptor.capture(), any());
        assertTrue(contextCaptor.getAllValues().get(1).contains("SECRET_SOP_CONTENT"),
                "第二轮子专家上下文必须带上已加载的 SOP");
        ArgumentCaptor<AiAgentStep> stepCaptor = ArgumentCaptor.forClass(AiAgentStep.class);
        verify(runMapper, atLeastOnce()).insertStep(stepCaptor.capture());
        assertTrue(stepCaptor.getAllValues().stream().anyMatch(s -> "SKILL_LOAD".equals(s.getStepType())
                        && "kb-qa-specialist".equals(s.getAgentCode())),
                "子专家加载 Skill 必须落 ai_agent_step");
    }

    @Test
    void repeatedIdenticalDelegationShouldBeBlockedWithStructuredFailure() {
        AiAgent supervisor = specialistAgent(10L, "enterprise-supervisor", "企业主管", 6);
        supervisor.setRoleType("SUPERVISOR");
        AiAgent specialist = specialistAgent(12L, "admin-ops-specialist", "后台运维专家", 4);

        when(agentMapper.findByCode(1L, "admin-ops-specialist")).thenReturn(specialist);
        when(agentMapper.listEnabledSpecialists(1L)).thenReturn(List.of());
        when(agentMapper.listToolCodes(1L, supervisor.getId())).thenReturn(List.of());
        when(agentMapper.listToolCodes(1L, specialist.getId())).thenReturn(List.of());
        when(skillMapper.listPublishedByAgent(1L, supervisor.getId())).thenReturn(List.of());
        when(skillMapper.listPublishedByAgent(1L, specialist.getId())).thenReturn(List.of());
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-orchestration"), anyString(),
                anyString(), anyString(), any()))
                .thenReturn(chat(delegateDecision("admin-ops-specialist", "查一下 bean2 的角色和权限")))
                .thenReturn(chat(delegateDecision("admin-ops-specialist", "查一下 bean2 的角色和权限")))
                .thenReturn(chat(delegateDecision("admin-ops-specialist", "查一下 bean2 的角色和权限")))
                .thenReturn(chat("{\"thought\":\"完成\",\"action\":\"FINAL_ANSWER\",\"finalAnswer\":\"已处理\"}"));
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-delegate"), anyString(),
                anyString(), anyString(), any()))
                .thenReturn(chat("{\"thought\":\"完成\",\"action\":\"FINAL_ANSWER\",\"finalAnswer\":\"bean2 拥有运营管理员角色\"}"));

        AiAgentRun run = newRun(supervisor, "查一下 bean2 的角色和权限");
        service.executeTurn(run, supervisor, null, "session-repeat-delegate",
                TenantContext.require(), null, new AtomicBoolean(false));

        verify(aiGatewayClient, times(2)).chat(eq(1L), anyString(), eq("agent-delegate"), anyString(),
                anyString(), anyString(), any());
        ArgumentCaptor<AiAgentStep> stepCaptor = ArgumentCaptor.forClass(AiAgentStep.class);
        verify(runMapper, atLeastOnce()).insertStep(stepCaptor.capture());
        assertTrue(stepCaptor.getAllValues().stream()
                        .anyMatch(s -> s.getToolResultSummary() != null
                                && s.getToolResultSummary().contains("REPEAT_DELEGATION")),
                "同参委派超限必须留下结构化失败轨迹");
    }

    @Test
    void repeatDelegationWordingShouldComeFromConfig() {
        // 措辞属于模型可见契约：改配置即改口径，不需要改代码分支
        props.getFeedback().setRepeatDelegation(
                "{\"status\":\"REPEAT_DELEGATION\",\"message\":\"CUSTOM_LIMIT_{times}\"}");
        AiAgent supervisor = specialistAgent(10L, "enterprise-supervisor", "企业主管", 6);
        supervisor.setRoleType("SUPERVISOR");
        AiAgent specialist = specialistAgent(12L, "admin-ops-specialist", "后台运维专家", 4);

        when(agentMapper.findByCode(1L, "admin-ops-specialist")).thenReturn(specialist);
        when(agentMapper.listEnabledSpecialists(1L)).thenReturn(List.of());
        when(agentMapper.listToolCodes(1L, supervisor.getId())).thenReturn(List.of());
        when(agentMapper.listToolCodes(1L, specialist.getId())).thenReturn(List.of());
        when(skillMapper.listPublishedByAgent(1L, supervisor.getId())).thenReturn(List.of());
        when(skillMapper.listPublishedByAgent(1L, specialist.getId())).thenReturn(List.of());
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-orchestration"), anyString(),
                anyString(), anyString(), any()))
                .thenReturn(chat(delegateDecision("admin-ops-specialist", "查一下 bean2 的角色和权限")))
                .thenReturn(chat(delegateDecision("admin-ops-specialist", "查一下 bean2 的角色和权限")))
                .thenReturn(chat(delegateDecision("admin-ops-specialist", "查一下 bean2 的角色和权限")))
                .thenReturn(chat("{\"thought\":\"完成\",\"action\":\"FINAL_ANSWER\",\"finalAnswer\":\"已处理\"}"));
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-delegate"), anyString(),
                anyString(), anyString(), any()))
                .thenReturn(chat("{\"thought\":\"完成\",\"action\":\"FINAL_ANSWER\",\"finalAnswer\":\"bean2 拥有运营管理员角色\"}"));

        AiAgentRun run = newRun(supervisor, "查一下 bean2 的角色和权限");
        service.executeTurn(run, supervisor, null, "session-repeat-delegate-config",
                TenantContext.require(), null, new AtomicBoolean(false));

        ArgumentCaptor<AiAgentStep> stepCaptor = ArgumentCaptor.forClass(AiAgentStep.class);
        verify(runMapper, atLeastOnce()).insertStep(stepCaptor.capture());
        assertTrue(stepCaptor.getAllValues().stream()
                        .anyMatch(s -> s.getToolResultSummary() != null
                                && s.getToolResultSummary().contains("CUSTOM_LIMIT_2")),
                "反馈文案必须取自 ai-agent.feedback 配置");
    }

    @Test
    void datasetSpecialistIdentityShouldComeFromConfigNotLiteral() {
        // 把数仓专家编码改成别的值后，dw-data-specialist 不再享受取数链路（不注入当天日期事实），
        // 证明「谁是数仓专家」由配置决定，代码里没有写死编码。
        props.setDatasetSpecialistCode("other-dataset-agent");
        DwTestContext context = prepareDwDelegate("12月3日有多少异常数据", 4,
                "{\"code\":200,\"data\":{\"total\":1,\"records\":[{\"id\":\"42\",\"name\":\"平台异常日志\"}]}}", List.of());
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-orchestration"), anyString(),
                anyString(), anyString(), any()))
                .thenReturn(chat("{\"thought\":\"委派数仓专家\",\"action\":\"DELEGATE\","
                        + "\"delegateAgentCode\":\"dw-data-specialist\","
                        + "\"delegateTask\":\"统计12月3日异常数据\"}"))
                .thenReturn(chat("{\"thought\":\"完成\",\"action\":\"FINAL_ANSWER\",\"finalAnswer\":\"已统计\"}"));
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-delegate"), anyString(),
                anyString(), anyString(), any()))
                .thenReturn(chat("{\"thought\":\"完成\",\"action\":\"FINAL_ANSWER\",\"finalAnswer\":\"12月3日异常数据0条\"}"));

        executeDwQuestion(context, "12月3日有多少异常数据");

        ArgumentCaptor<String> delegatedContext = ArgumentCaptor.forClass(String.class);
        verify(aiGatewayClient, atLeastOnce()).chat(eq(1L), anyString(), eq("agent-delegate"), anyString(),
                anyString(), delegatedContext.capture(), any());
        String contextText = delegatedContext.getAllValues().get(0);
        assertFalse(contextText.contains("当前日期："), contextText);
    }

    @Test
    void repeatedIdenticalSubToolCallShouldStopWithStructuredFailure() {
        AiAgent supervisor = specialistAgent(10L, "enterprise-supervisor", "企业主管", 5);
        supervisor.setRoleType("SUPERVISOR");
        AiAgent specialist = specialistAgent(12L, "admin-ops-specialist", "后台运维专家", 8);
        AiToolRegistry dispatch = registryTool("ontology_action_dispatch", "HIGH", "user:view");

        TenantContext.set(new TenantContext.Ctx(1L, 100L, "bean", Set.of("user:view")));
        when(agentMapper.findByCode(1L, "admin-ops-specialist")).thenReturn(specialist);
        when(agentMapper.listToolCodes(1L, supervisor.getId())).thenReturn(List.of());
        when(agentMapper.listToolCodes(1L, specialist.getId())).thenReturn(List.of("ontology_action_dispatch"));
        when(skillMapper.listPublishedByAgent(1L, supervisor.getId())).thenReturn(List.of());
        when(skillMapper.listPublishedByAgent(1L, specialist.getId())).thenReturn(List.of());
        when(toolMapper.listByCodes(org.mockito.ArgumentMatchers.argThat(codes -> codes != null
                && codes.contains("ontology_action_dispatch")))).thenReturn(List.of(dispatch));
        stubSupervisorDelegateThenEcho(supervisor, "admin-ops-specialist", "查一下系统健康状态");
        String repeatedCall = "{\"thought\":\"再查一次\",\"action\":\"CALL_TOOL\","
                + "\"toolCode\":\"ontology_action_dispatch\",\"toolArgs\":{\"actionCode\":"
                + "\"query_system_health\"}}";
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-delegate"), anyString(),
                anyString(), anyString(), any()))
                .thenReturn(chat(repeatedCall))
                .thenReturn(chat(repeatedCall))
                .thenReturn(chat(repeatedCall))
                .thenReturn(chat("{\"thought\":\"完成\",\"action\":\"FINAL_ANSWER\",\"finalAnswer\":\"不应到达\"}"));
        when(toolExecutor.executeRaw(eq(dispatch), any(), any(), anyString()))
                .thenReturn("{\"status\":\"OK\"}");

        AiAgentRun run = newRun(supervisor, "查一下系统健康状态");
        AgentDtos.ChatTurnResponse resp = service.executeTurn(run, supervisor, null, "session-repeat-tool",
                TenantContext.require(), null, new AtomicBoolean(false));

        verify(toolExecutor, times(2)).executeRaw(eq(dispatch), any(), any(), anyString());
        assertTrue(resp.answer().contains("REPEAT_TOOL_CALL"), resp.answer());
        assertFalse(resp.answer().contains("不应到达"), resp.answer());

        // 回归：BLOCKED 步骤曾把「agent:tool:sha256」整串写进 varchar(64) 的 args_hash，
        // 触发 Data too long 并让整轮查询直接报错。
        ArgumentCaptor<AiAgentStep> stepCaptor = ArgumentCaptor.forClass(AiAgentStep.class);
        verify(runMapper, atLeastOnce()).insertStep(stepCaptor.capture());
        AiAgentStep blockedStep = stepCaptor.getAllValues().stream()
                .filter(s -> "BLOCKED".equals(s.getGuardrailAction()))
                .findFirst().orElse(null);
        assertNotNull(blockedStep, "重复调用超限必须落一条 BLOCKED 步骤");
        assertTrue(blockedStep.getArgsHash() == null || blockedStep.getArgsHash().length() <= 64,
                "args_hash 超出列宽会让整轮查询报错: " + blockedStep.getArgsHash());
    }

    @Test
    void timeContextShouldOnlyBeInjectedForDataWarehouseSpecialist() {
        AiAgent supervisor = specialistAgent(10L, "enterprise-supervisor", "企业主管", 5);
        supervisor.setRoleType("SUPERVISOR");
        AiAgent specialist = specialistAgent(13L, "kb-qa-specialist", "知识库专家", 4);

        when(agentMapper.findByCode(1L, "kb-qa-specialist")).thenReturn(specialist);
        when(agentMapper.listEnabledSpecialists(1L)).thenReturn(List.of());
        when(agentMapper.listToolCodes(1L, supervisor.getId())).thenReturn(List.of());
        when(agentMapper.listToolCodes(1L, specialist.getId())).thenReturn(List.of());
        when(skillMapper.listPublishedByAgent(1L, supervisor.getId())).thenReturn(List.of());
        when(skillMapper.listPublishedByAgent(1L, specialist.getId())).thenReturn(List.of());
        stubSupervisorDelegateThenEcho(supervisor, "kb-qa-specialist", "知识库里有哪些文档");
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-delegate"), anyString(),
                anyString(), anyString(), any()))
                .thenReturn(chat("{\"thought\":\"完成\",\"action\":\"FINAL_ANSWER\",\"finalAnswer\":\"共 2 篇文档\"}"));

        AiAgentRun run = newRun(supervisor, "知识库里有哪些文档");
        service.executeTurn(run, supervisor, null, "session-time-kb",
                TenantContext.require(), null, new AtomicBoolean(false));

        ArgumentCaptor<String> contextCaptor = ArgumentCaptor.forClass(String.class);
        verify(aiGatewayClient).chat(eq(1L), anyString(), eq("agent-delegate"), anyString(),
                anyString(), contextCaptor.capture(), any());
        assertFalse(contextCaptor.getValue().contains("当前日期"),
                "知识库专家不应收到日期示例文本: " + contextCaptor.getValue());
    }

    @Test
    void failedDelegationShouldNotBecomeClarify() {
        AiAgent supervisor = specialistAgent(10L, "enterprise-supervisor", "企业主管", 5);
        supervisor.setRoleType("SUPERVISOR");
        AiAgent specialist = specialistAgent(12L, "admin-ops-specialist", "后台运维专家", 4);
        AiToolRegistry dispatch = registryTool("ontology_action_dispatch", "HIGH", "user:view");

        TenantContext.set(new TenantContext.Ctx(1L, 100L, "bean", Set.of("user:view")));
        when(agentMapper.findByCode(1L, "admin-ops-specialist")).thenReturn(specialist);
        when(agentMapper.listEnabledSpecialists(1L)).thenReturn(List.of());
        when(agentMapper.listToolCodes(1L, supervisor.getId())).thenReturn(List.of());
        when(agentMapper.listToolCodes(1L, specialist.getId())).thenReturn(List.of("ontology_action_dispatch"));
        when(skillMapper.listPublishedByAgent(1L, supervisor.getId())).thenReturn(List.of());
        when(skillMapper.listPublishedByAgent(1L, specialist.getId())).thenReturn(List.of());
        when(toolMapper.listByCodes(org.mockito.ArgumentMatchers.argThat(codes -> codes != null
                && codes.contains("ontology_action_dispatch")))).thenReturn(List.of(dispatch));
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-orchestration"), anyString(),
                anyString(), anyString(), any()))
                .thenReturn(chat(delegateDecision("admin-ops-specialist", "查一下 bean2 的角色和权限")))
                .thenReturn(chat("{\"thought\":\"信息不足\",\"action\":\"ASK_USER\",\"responseType\":\"CLARIFY\","
                        + "\"finalAnswer\":\"请提供部门名称\"}"));
        when(toolExecutor.executeRaw(eq(dispatch), any(), any(), anyString()))
                .thenReturn("{\"status\":\"UNAVAILABLE\",\"message\":\"admin-api 连接失败\"}");

        AiAgentRun run = newRun(supervisor, "查一下 bean2 的角色和权限");
        AgentDtos.ChatTurnResponse resp = service.executeTurn(run, supervisor, null, "session-failed-delegate",
                TenantContext.require(), null, new AtomicBoolean(false));

        assertEquals(AgentDtos.ResponseType.ANSWER, resp.responseType(),
                "专家失败不得被包装成澄清");
        assertTrue(resp.answer().contains("admin-api 连接失败"), resp.answer());
    }

    @Test
    void subSpecialistToolCallsShouldBePersistedAsRunSteps() {
        AiAgent supervisor = specialistAgent(10L, "enterprise-supervisor", "企业主管", 5);
        supervisor.setRoleType("SUPERVISOR");
        AiAgent specialist = specialistAgent(12L, "admin-ops-specialist", "后台运维专家", 4);
        AiToolRegistry dispatch = registryTool("ontology_action_dispatch", "HIGH", "user:view");

        TenantContext.set(new TenantContext.Ctx(1L, 100L, "bean", Set.of("user:view")));
        when(agentMapper.findByCode(1L, "admin-ops-specialist")).thenReturn(specialist);
        when(agentMapper.listToolCodes(1L, supervisor.getId())).thenReturn(List.of());
        when(agentMapper.listToolCodes(1L, specialist.getId())).thenReturn(List.of("ontology_action_dispatch"));
        when(skillMapper.listPublishedByAgent(1L, supervisor.getId())).thenReturn(List.of());
        when(skillMapper.listPublishedByAgent(1L, specialist.getId())).thenReturn(List.of());
        when(toolMapper.listByCodes(org.mockito.ArgumentMatchers.argThat(codes -> codes != null
                && codes.contains("ontology_action_dispatch")))).thenReturn(List.of(dispatch));
        stubSupervisorDelegateThenEcho(supervisor, "admin-ops-specialist", "查一下 bean2 的角色和权限");
        when(toolExecutor.executeRaw(eq(dispatch), any(), any(), anyString()))
                .thenReturn("{\"code\":200,\"data\":{\"username\":\"bean2\",\"roles\":[\"运营管理员\"],"
                        + "\"departmentName\":\"国网总部\",\"totalPermissionCount\":152,"
                        + "\"roleGroups\":[],\"permissionModules\":[]}}");

        AiAgentRun run = newRun(supervisor, "查一下 bean2 的角色和权限");
        service.executeTurn(run, supervisor, null, "session-steps",
                TenantContext.require(), null, new AtomicBoolean(false));

        ArgumentCaptor<AiAgentStep> stepCaptor = ArgumentCaptor.forClass(AiAgentStep.class);
        verify(runMapper, atLeastOnce()).insertStep(stepCaptor.capture());
        assertTrue(stepCaptor.getAllValues().stream()
                        .anyMatch(s -> "admin-ops-specialist".equals(s.getAgentCode())
                                && "TOOL_CALL".equals(s.getStepType())
                                && "ontology_action_dispatch".equals(s.getToolCode())),
                "子专家工具调用必须落 ai_agent_step");
    }

    @Test
    void completedRunShouldSurviveDeadEmitter() {
        AiAgent supervisor = specialistAgent(10L, "enterprise-supervisor", "企业主管", 3);
        supervisor.setRoleType("SUPERVISOR");
        when(agentMapper.listToolCodes(1L, supervisor.getId())).thenReturn(List.of());
        when(skillMapper.listPublishedByAgent(1L, supervisor.getId())).thenReturn(List.of());
        when(agentMapper.listEnabledSpecialists(1L)).thenReturn(List.of());
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-orchestration"), anyString(),
                anyString(), anyString(), any()))
                .thenReturn(chat("{\"thought\":\"直接回答\",\"action\":\"FINAL_ANSWER\",\"finalAnswer\":\"已处理\"}"));
        SseEmitter deadEmitter = new SseEmitter(1L) {
            @Override
            public void send(SseEventBuilder builder) {
                throw new IllegalStateException("ResponseBodyEmitter has already completed");
            }
        };

        AiAgentRun run = newRun(supervisor, "你好");
        AgentDtos.ChatTurnResponse resp = service.executeTurn(run, supervisor, null, "session-dead-emitter",
                TenantContext.require(), deadEmitter, new AtomicBoolean(false));

        assertEquals("COMPLETED", resp.status(), "SSE 已关闭不应把成功的 run 改成 FAILED");
        assertEquals("COMPLETED", run.getStatus());
        assertFalse(String.valueOf(run.getErrorMessage()).contains("already completed"));
    }

    @Test
    void dwSpecialistShouldAnswerOpsLogDailyCountForYesterday() {
        String datasetList = "{\"code\":200,\"data\":{\"total\":\"2\",\"records\":["
                + "{\"id\":\"386149550366130176\",\"name\":\"操作日志（ads_ont_operation_log）\"},"
                + "{\"id\":\"386149559488741376\",\"name\":\"异常日志（ads_ont_exception_log）\"}]}}";
        DwTestContext context = prepareDwDelegate("昨天有多少条操作日志", 6, datasetList, List.of());
        stubSupervisorUsingDelegateResult("昨天有多少条操作日志");
        when(toolExecutor.execute(eq(context.dispatchTool()), any(), any(), anyString()))
                .thenAnswer(invocation -> {
                    Map<String, Object> args = invocation.getArgument(1);
                    return switch (String.valueOf(args.get("actionCode"))) {
                        case "dw_dataset_list" -> datasetList;
                        case "dw_dataset_recommend" -> "{\"code\":200,\"data\":{\"result\":{\"result\":{\"code\":200,"
                                + "\"data\":{\"recommendedTimeField\":\"create_time\"}}}}}";
                        case "dw_dataset_query" -> "{\"code\":200,\"data\":{\"result\":{\"result\":{\"code\":200,"
                                + "\"data\":{\"data\":[{\"cnt\":\"1181\"}]}}}}}";
                        default -> "{\"code\":200}";
                    };
                });

        AgentDtos.ChatTurnResponse resp = executeDwQuestion(context, "昨天有多少条操作日志");

        java.time.LocalDate yesterday = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")).minusDays(1);
        assertTrue(resp.answer().contains("1181"), resp.answer());
        assertTrue(resp.answer().contains(yesterday.toString()), resp.answer());
        verify(aiGatewayClient, never()).chat(eq(1L), anyString(), eq("agent-delegate"), anyString(),
                anyString(), anyString(), any());
    }

    @Test
    void dwSpecialistShouldAnswerRecentRangeDailySeries() {
        String datasetList = "{\"code\":200,\"data\":{\"total\":\"2\",\"records\":["
                + "{\"id\":\"386149550366130176\",\"name\":\"操作日志（ads_ont_operation_log）\"},"
                + "{\"id\":\"386149559488741376\",\"name\":\"异常日志（ads_ont_exception_log）\"}]}}";
        DwTestContext context = prepareDwDelegate("最近7天异常数据按天统计", 8, datasetList, List.of());
        stubSupervisorUsingDelegateResult("最近7天异常数据按天统计");
        when(toolExecutor.execute(eq(context.dispatchTool()), any(), any(), anyString()))
                .thenAnswer(invocation -> {
                    Map<String, Object> args = invocation.getArgument(1);
                    String actionCode = String.valueOf(args.get("actionCode"));
                    if ("dw_dataset_list".equals(actionCode)) {
                        return datasetList;
                    }
                    if ("dw_dataset_recommend".equals(actionCode)) {
                        return "{\"code\":200,\"data\":{\"result\":{\"result\":{\"code\":200,"
                                + "\"data\":{\"recommendedTimeField\":\"create_time\"}}}}}";
                    }
                    Map<String, Object> params = castMap(args.get("params"));
                    @SuppressWarnings("unchecked")
                    List<Map<String, Object>> filters = (List<Map<String, Object>>) params.get("filters");
                    String start = String.valueOf(filters.get(0).get("value")).substring(0, 10);
                    String count = switch (start) {
                        case "2026-12-01" -> "27";
                        case "2026-12-03" -> "8";
                        case "2026-12-04" -> "6";
                        default -> "0";
                    };
                    return "{\"code\":200,\"data\":{\"result\":{\"result\":{\"code\":200,\"data\":{\"data\":[{\"cnt\":\""
                            + count + "\"}]}}}}}";
                });

        AgentDtos.ChatTurnResponse resp = executeDwQuestion(context, "最近7天异常数据按天统计");

        assertTrue(resp.answer().contains("2026-12-01"), resp.answer());
        assertTrue(resp.answer().contains("27"), resp.answer());
        assertTrue(resp.answer().contains("2026-12-03"), resp.answer());
        assertTrue(resp.answer().contains("8"), resp.answer());
        verify(aiGatewayClient, never()).chat(eq(1L), anyString(), eq("agent-delegate"), anyString(),
                anyString(), anyString(), any());
    }

    @Test
    void dwSpecialistShouldAnswerWholeWeekRangeInsteadOfFirstDay() {
        // 回归：「上周」是整段区间，不能只统计上周一这一天
        String datasetId = "386149559488741376";
        String question = "上周有多少异常数据";
        DwTestContext context = prepareDwDelegate(question, 6, "{}", List.of());
        stubSupervisorUsingDelegateResult(question);
        when(toolExecutor.executeRaw(eq(context.dispatchTool()), org.mockito.ArgumentMatchers.argThat(args ->
                args != null && "dw_dataset_catalog".equals(args.get("actionCode"))), any(), anyString()))
                .thenAnswer(invocation -> {
                    Map<String, Object> params = castMap(invocation.<Map<String, Object>>getArgument(1).get("params"));
                    String fields = "\"fields\":[{\"name\":\"create_time\",\"displayName\":\"创建时间\","
                            + "\"type\":\"DATETIME\",\"semanticType\":\"TIME\"}]";
                    if (params.get("datasetId") != null) {
                        return "{\"code\":200,\"data\":{\"datasets\":[{\"datasetId\":\"" + datasetId
                                + "\",\"name\":\"异常日志\",\"recommendedTimeField\":\"create_time\","
                                + fields + "}]}}";
                    }
                    return "{\"code\":200,\"data\":{\"total\":1,\"datasets\":[{\"datasetId\":\"" + datasetId
                            + "\",\"name\":\"异常日志\"}]}}";
                });
        when(toolExecutor.execute(eq(context.dispatchTool()), any(), any(), anyString()))
                .thenReturn("{\"code\":200,\"data\":{\"result\":{\"result\":{\"code\":200,"
                        + "\"data\":{\"data\":[{\"cnt\":\"23\"}]}}}}}");

        AgentDtos.ChatTurnResponse resp = executeDwQuestion(context, question);

        java.time.LocalDate today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"));
        java.time.LocalDate thisMonday = today.with(
                java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY));
        java.time.LocalDate lastMonday = thisMonday.minusWeeks(1);
        java.time.LocalDate lastSunday = thisMonday.minusDays(1);
        assertTrue(resp.answer().contains(lastMonday + " 至 " + lastSunday), resp.answer());
        assertTrue(resp.answer().contains("共 23 条"), resp.answer());
        verify(toolExecutor, atLeastOnce()).execute(eq(context.dispatchTool()),
                org.mockito.ArgumentMatchers.argThat(args -> {
                    if (args == null || !"dw_dataset_query".equals(args.get("actionCode"))) {
                        return false;
                    }
                    Map<String, Object> params = castMap(args.get("params"));
                    Object rawFilters = params.get("filters");
                    if (!(rawFilters instanceof List<?> filters) || filters.size() < 2) {
                        return false;
                    }
                    String from = String.valueOf(((Map<?, ?>) filters.get(0)).get("value"));
                    String to = String.valueOf(((Map<?, ?>) filters.get(1)).get("value"));
                    return (lastMonday + " 00:00:00").equals(from)
                            && (lastSunday.plusDays(1) + " 00:00:00").equals(to);
                }), any(), anyString());
    }

    @Test
    void dwSpecialistShouldAnswerFieldExplanationFromCognitionCardWithoutQueryingRows() {
        // 回归：字段解释必须直接读认知卡片，不能去预览对象数据行并反复重试
        String datasetId = "386149559488741376";
        String question = "异常日志有哪些字段，分别是什么意思";
        DwTestContext context = prepareDwDelegate(question, 6, "{}", List.of());
        stubSupervisorUsingDelegateResult(question);
        when(toolExecutor.executeRaw(eq(context.dispatchTool()), org.mockito.ArgumentMatchers.argThat(args ->
                args != null && "dw_dataset_catalog".equals(args.get("actionCode"))), any(), anyString()))
                .thenAnswer(invocation -> {
                    Map<String, Object> params = castMap(invocation.<Map<String, Object>>getArgument(1).get("params"));
                    String fields = "\"fields\":["
                            + "{\"name\":\"exception_level\",\"displayName\":\"异常等级\",\"type\":\"STRING\","
                            + "\"semanticType\":\"DIMENSION\",\"description\":\"异常的严重级别\","
                            + "\"enumValues\":\"{\\\"1\\\":\\\"高\\\",\\\"2\\\":\\\"中\\\",\\\"3\\\":\\\"低\\\"}\"},"
                            + "{\"name\":\"create_time\",\"displayName\":\"创建时间\",\"type\":\"DATETIME\","
                            + "\"semanticType\":\"TIME\",\"description\":\"异常发生时间\"}]";
                    if (params.get("datasetId") != null) {
                        return "{\"code\":200,\"data\":{\"datasets\":[{\"datasetId\":\"" + datasetId
                                + "\",\"name\":\"异常日志\",\"recommendedTimeField\":\"create_time\","
                                + fields + "}]}}";
                    }
                    return "{\"code\":200,\"data\":{\"total\":1,\"datasets\":[{\"datasetId\":\"" + datasetId
                            + "\",\"name\":\"异常日志\"}]}}";
                });

        AgentDtos.ChatTurnResponse resp = executeDwQuestion(context, question);

        assertTrue(resp.answer().contains("共 2 个字段"), resp.answer());
        assertTrue(resp.answer().contains("异常等级"), resp.answer());
        assertTrue(resp.answer().contains("异常的严重级别"), resp.answer());
        assertTrue(resp.answer().contains("1=高"), resp.answer());
        assertTrue(resp.answer().contains("异常发生时间"), resp.answer());
        verify(toolExecutor, never()).execute(eq(context.dispatchTool()),
                org.mockito.ArgumentMatchers.argThat(args -> args != null
                        && "dw_dataset_query".equals(args.get("actionCode"))), any(), anyString());
        // 字段解释属于「主管答不了」的能力边界：必须确定性委派，不消耗主管模型的路由判断
        verify(aiGatewayClient, never()).chat(eq(1L), anyString(), eq("agent-orchestration"),
                anyString(), anyString(), anyString(), any());
    }

    @Test
    void dwSpecialistShouldReadAllDatasetCatalogPagesAndMatchDatasetBeyondFirstPage() {
        // 回归：数据集超过单页上限时必须按 total 翻页读完，否则第二页的异常日志永远匹配不到
        int total = 250;
        String targetId = "386149559488741376";
        DwTestContext context = prepareDwDelegate("12月3日有多少异常数据", 6, "{}", List.of());
        stubSupervisorUsingDelegateResult("12月3日有多少异常数据");
        when(toolExecutor.executeRaw(eq(context.dispatchTool()), org.mockito.ArgumentMatchers.argThat(args ->
                args != null && "dw_dataset_catalog".equals(args.get("actionCode"))), any(), anyString()))
                .thenAnswer(invocation -> {
                    Map<String, Object> params = castMap(invocation.<Map<String, Object>>getArgument(1).get("params"));
                    if (params.get("datasetId") != null) {
                        return "{\"code\":200,\"data\":{\"datasets\":[{\"datasetId\":\"" + targetId
                                + "\",\"name\":\"异常日志\",\"physicalTable\":\"ads_ont_exception_log\","
                                + "\"summary\":\"记录系统异常\",\"recommendedTimeField\":\"create_time\","
                                + "\"fields\":[{\"name\":\"exception_level\",\"displayName\":\"异常等级\","
                                + "\"type\":\"STRING\",\"semanticType\":\"DIMENSION\",\"description\":\"异常的严重级别\"}]}]}}";
                    }
                    int pageNum = Integer.parseInt(String.valueOf(params.get("pageNum")));
                    int pageSize = Integer.parseInt(String.valueOf(params.get("pageSize")));
                    int from = (pageNum - 1) * pageSize + 1;
                    int to = Math.min(total, from + pageSize - 1);
                    StringBuilder datasets = new StringBuilder();
                    for (int i = from; i <= to; i++) {
                        if (datasets.length() > 0) {
                            datasets.append(',');
                        }
                        if (i == total) {
                            datasets.append("{\"datasetId\":\"").append(targetId)
                                    .append("\",\"name\":\"异常日志\",\"physicalTable\":\"ads_ont_exception_log\",")
                                    .append("\"summary\":\"记录系统异常\",\"recommendedTimeField\":\"create_time\"}");
                        } else {
                            datasets.append("{\"datasetId\":\"2026120400000009").append(String.format("%03d", i))
                                    .append("\",\"name\":\"数据集主数据").append(i)
                                    .append("\",\"physicalTable\":\"ads_ont_dw_dataset_").append(i).append("\"}");
                        }
                    }
                    return "{\"code\":200,\"data\":{\"total\":" + total + ",\"pageNum\":" + pageNum
                            + ",\"pageSize\":" + pageSize + ",\"datasets\":[" + datasets + "]}}";
                });
        when(toolExecutor.execute(eq(context.dispatchTool()), any(), any(), anyString())).thenAnswer(invocation -> {
            Map<String, Object> args = invocation.getArgument(1);
            return "dw_dataset_query".equals(args.get("actionCode"))
                    ? "{\"code\":200,\"data\":{\"result\":{\"result\":{\"code\":200,\"data\":{\"data\":[{\"cnt\":\"8\"}]}}}}}"
                    : "{\"code\":200}";
        });

        AgentDtos.ChatTurnResponse resp = executeDwQuestion(context, "12月3日有多少异常数据");

        assertTrue(resp.answer().contains("共 8 条"), resp.answer());
        verify(toolExecutor, atLeastOnce()).executeRaw(eq(context.dispatchTool()),
                org.mockito.ArgumentMatchers.argThat(args -> {
                    if (args == null || !"dw_dataset_catalog".equals(args.get("actionCode"))) {
                        return false;
                    }
                    Map<String, Object> params = castMap(args.get("params"));
                    return "2".equals(String.valueOf(params.get("pageNum")));
                }), any(), anyString());
    }

    @Test
    void dwSpecialistShouldMatchDatasetByAiFieldSemantics() {
        // 名称里没有「异常」，只有字段 AI 语义（异常等级）能区分：匹配必须用到字段解释
        DwTestContext context = prepareDwDelegate("12月3日异常等级为高的异常数据有多少条", 6, "{}", List.of());
        stubSupervisorUsingDelegateResult("12月3日异常等级为高的异常数据有多少条");
        String eventCard = "{\"datasetId\":\"386149559488741376\",\"name\":\"系统事件记录\","
                + "\"physicalTable\":\"ads_ont_event_log\",\"summary\":\"记录系统运行事件\","
                + "\"recommendedTimeField\":\"create_time\",\"fields\":["
                + "{\"name\":\"event_level\",\"displayName\":\"异常等级\",\"type\":\"STRING\","
                + "\"semanticType\":\"DIMENSION\",\"description\":\"事件的严重级别\","
                + "\"enumValues\":\"{\\\"HIGH\\\":\\\"高\\\",\\\"MEDIUM\\\":\\\"中\\\",\\\"LOW\\\":\\\"低\\\"}\"}]}";
        String accessCard = "{\"datasetId\":\"386149562730938368\",\"name\":\"访问审计日志\","
                + "\"physicalTable\":\"ads_ont_access_log\",\"summary\":\"记录用户访问行为\","
                + "\"recommendedTimeField\":\"create_time\"}";
        when(toolExecutor.executeRaw(eq(context.dispatchTool()), org.mockito.ArgumentMatchers.argThat(args ->
                args != null && "dw_dataset_catalog".equals(args.get("actionCode"))), any(), anyString()))
                .thenAnswer(invocation -> {
                    Map<String, Object> params = castMap(invocation.<Map<String, Object>>getArgument(1).get("params"));
                    if (params.get("datasetId") != null) {
                        return "{\"code\":200,\"data\":{\"datasets\":[" + eventCard + "]}}";
                    }
                    return "{\"code\":200,\"data\":{\"total\":2,\"datasets\":[" + accessCard + "," + eventCard + "]}}";
                });
        when(toolExecutor.execute(eq(context.dispatchTool()), any(), any(), anyString())).thenAnswer(invocation -> {
            Map<String, Object> args = invocation.getArgument(1);
            return "dw_dataset_query".equals(args.get("actionCode"))
                    ? "{\"code\":200,\"data\":{\"result\":{\"result\":{\"code\":200,\"data\":{\"data\":[{\"cnt\":\"5\"}]}}}}}"
                    : "{\"code\":200}";
        });

        AgentDtos.ChatTurnResponse resp = executeDwQuestion(context, "12月3日异常等级为高的异常数据有多少条");

        assertTrue(resp.answer().contains("共 5 条"), resp.answer());
        // 「异常等级为高」必须真的变成过滤条件，而不是只按日期统计全部异常
        assertTrue(resp.answer().contains("异常等级=HIGH"), resp.answer());
        assertTrue(resp.answer().contains("过滤字段：event_level"), resp.answer());
        verify(toolExecutor, atLeastOnce()).execute(eq(context.dispatchTool()),
                org.mockito.ArgumentMatchers.argThat(args -> {
                    if (args == null || !"dw_dataset_query".equals(args.get("actionCode"))) {
                        return false;
                    }
                    Map<String, Object> params = castMap(args.get("params"));
                    Object filters = params.get("filters");
                    if (!(filters instanceof List<?> list)) {
                        return false;
                    }
                    return list.stream().anyMatch(item -> item instanceof Map<?, ?> map
                            && "event_level".equals(String.valueOf(map.get("field")))
                            && "=".equals(String.valueOf(map.get("op")))
                            && "HIGH".equals(String.valueOf(map.get("value"))));
                }), any(), anyString());
        // 匹配后必须读取带字段语义的完整认知卡片（includeFields=true），而不是只有名称的轻量清单
        verify(toolExecutor, atLeastOnce()).executeRaw(eq(context.dispatchTool()),
                org.mockito.ArgumentMatchers.argThat(args -> {
                    if (args == null || !"dw_dataset_catalog".equals(args.get("actionCode"))) {
                        return false;
                    }
                    Map<String, Object> params = castMap(args.get("params"));
                    return "386149559488741376".equals(String.valueOf(params.get("datasetId")))
                            && Boolean.TRUE.equals(params.get("includeFields"));
                }), any(), anyString());
    }

    @Test
    void dwSpecialistShouldNotSilentlyDropUnresolvableBusinessCondition() {
        // 「致命」不在数据集声明的枚举里：宁可如实说明查不到，也不能退化成「全部异常」的计数
        String question = "12月3日异常等级为致命的异常数据有多少条";
        DwTestContext context = prepareDwDelegate(question, 4, "{}", List.of());
        stubSupervisorUsingDelegateResult(question);
        String eventCard = "{\"datasetId\":\"386149559488741376\",\"name\":\"系统事件记录\","
                + "\"physicalTable\":\"ads_ont_event_log\",\"summary\":\"记录系统运行事件\","
                + "\"recommendedTimeField\":\"create_time\",\"fields\":["
                + "{\"name\":\"event_level\",\"displayName\":\"异常等级\",\"type\":\"STRING\","
                + "\"semanticType\":\"DIMENSION\",\"enumValues\":\"HIGH,MEDIUM,LOW\"}]}";
        when(toolExecutor.executeRaw(eq(context.dispatchTool()), org.mockito.ArgumentMatchers.argThat(args ->
                args != null && "dw_dataset_catalog".equals(args.get("actionCode"))), any(), anyString()))
                .thenAnswer(invocation -> "{\"code\":200,\"data\":{\"total\":1,\"datasets\":[" + eventCard + "]}}");

        AgentDtos.ChatTurnResponse resp = executeDwQuestion(context, question);

        assertFalse(resp.answer() != null && resp.answer().contains("共 8 条"), resp.answer());
        assertTrue(resp.answer().contains("不支持取值「致命」"), resp.answer());
        assertTrue(resp.answer().contains("可选值：HIGH、MEDIUM、LOW"), resp.answer());
        // 条件接不住时必须由编排给出确定性结论，不能再让模型猜一个取值
        verify(aiGatewayClient, never()).chat(eq(1L), anyString(), eq("agent-delegate"),
                anyString(), anyString(), anyString(), any());
        // 绝不允许发出「只有时间条件」的查询：那等于把条件丢掉后统计全部异常
        verify(toolExecutor, never()).execute(eq(context.dispatchTool()),
                org.mockito.ArgumentMatchers.argThat(args -> {
                    if (args == null || !"dw_dataset_query".equals(args.get("actionCode"))) {
                        return false;
                    }
                    Map<String, Object> params = castMap(args.get("params"));
                    if (!(params.get("filters") instanceof List<?> filters)) {
                        return false;
                    }
                    return filters.stream().noneMatch(item -> item instanceof Map<?, ?> map
                            && !"create_time".equals(String.valueOf(map.get("field"))));
                }), any(), anyString());
    }

    @Test
    void dwSpecialistShouldMatchDatasetByEnglishPhysicalTable() {
        DwTestContext context = prepareDwDelegate("12月3日 ads_ont_exception_log 有多少条异常数据", 6, "{}", List.of());
        stubSupervisorUsingDelegateResult("12月3日 ads_ont_exception_log 有多少条异常数据");
        String exceptionCard = "{\"datasetId\":\"386149559488741376\",\"name\":\"平台故障记录\","
                + "\"physicalTable\":\"ads_ont_exception_log\",\"summary\":\"记录平台故障\","
                + "\"recommendedTimeField\":\"create_time\"}";
        String otherCard = "{\"datasetId\":\"386149562730938368\",\"name\":\"访问审计日志\","
                + "\"physicalTable\":\"ads_ont_access_log\",\"recommendedTimeField\":\"create_time\"}";
        when(toolExecutor.executeRaw(eq(context.dispatchTool()), org.mockito.ArgumentMatchers.argThat(args ->
                args != null && "dw_dataset_catalog".equals(args.get("actionCode"))), any(), anyString()))
                .thenAnswer(invocation -> {
                    Map<String, Object> params = castMap(invocation.<Map<String, Object>>getArgument(1).get("params"));
                    if (params.get("datasetId") != null) {
                        return "{\"code\":200,\"data\":{\"datasets\":[" + exceptionCard + "]}}";
                    }
                    return "{\"code\":200,\"data\":{\"total\":2,\"datasets\":[" + otherCard + "," + exceptionCard + "]}}";
                });
        when(toolExecutor.execute(eq(context.dispatchTool()), any(), any(), anyString())).thenAnswer(invocation -> {
            Map<String, Object> args = invocation.getArgument(1);
            return "dw_dataset_query".equals(args.get("actionCode"))
                    ? "{\"code\":200,\"data\":{\"result\":{\"result\":{\"code\":200,\"data\":{\"data\":[{\"cnt\":\"8\"}]}}}}}"
                    : "{\"code\":200}";
        });

        AgentDtos.ChatTurnResponse resp = executeDwQuestion(context, "12月3日 ads_ont_exception_log 有多少条异常数据");

        assertTrue(resp.answer().contains("共 8 条"), resp.answer());
    }

    @Test
    void dwSpecialistShouldNotPickDatasetWhenOnlyGenericWordsOverlap() {
        // 仅共享「数据/日志」这类通用词时不得擅自绑定数据集，更不能编造统计结果
        DwTestContext context = prepareDwDelegate("12月3日有多少异常数据", 4,
                "{\"code\":200,\"data\":{\"total\":2,\"records\":["
                        + "{\"id\":\"42\",\"name\":\"数据集主数据1（ads_ont_dw_dataset_1）\"},"
                        + "{\"id\":\"43\",\"name\":\"业务日志（ads_ont_biz_log）\"}]}}", List.of());
        stubSupervisorUsingDelegateResult("12月3日有多少异常数据");
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-delegate"), anyString(), anyString(), anyString(), any()))
                .thenReturn(chat("{\"thought\":\"猜测\",\"action\":\"FINAL_ANSWER\",\"finalAnswer\":\"3条\"}"));
        when(toolExecutor.execute(eq(context.dispatchTool()), any(), any(), anyString()))
                .thenReturn(context.datasetListResult());

        AgentDtos.ChatTurnResponse resp = executeDwQuestion(context, "12月3日有多少异常数据");

        assertFalse(resp.answer() != null && resp.answer().contains("3条"), resp.answer());
        verify(toolExecutor, never()).execute(eq(context.dispatchTool()), org.mockito.ArgumentMatchers.argThat(args ->
                "dw_dataset_query".equals(args.get("actionCode"))), any(), anyString());
    }

    @Test
    void runNotFoundMessageComesFromConfigWhileCodeStays404() {
        // 同一语义「运行记录不存在」只在配置里保留一份；改文案不影响错误码契约
        props.getErrorMessages().setRunNotFound("找不到这次运行");
        ObjectMapper om = new ObjectMapper();
        AgentOrchestratorService configured = new AgentOrchestratorService(
                agentMapper, skillMapper, toolMapper, runMapper,
                aiGatewayClient, toolExecutor, new ToolResultTrimmer(om), props,
                new SnowflakeIdGenerator(1, 1), om);
        when(runMapper.findRunById(eq(1L), eq(999L))).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class, () -> configured.listSteps(999L));

        assertEquals(404, ex.getCode());
        assertEquals("找不到这次运行", ex.getMessage());
    }

    @Test
    void dwSpecialistShouldUseSemanticMqlForRatioQuestion() throws Exception {
        com.aidemo.api.agent.dag.InternalServiceClient internalClient =
                org.mockito.Mockito.mock(com.aidemo.api.agent.dag.InternalServiceClient.class);
        service.setInternalServiceClient(internalClient);
        ObjectMapper om = new ObjectMapper();
        JsonNode metricsList = om.readTree(
                "[{\"code\":\"op_fail_cnt\",\"name\":\"失败操作次数\",\"metricType\":\"DERIVED\","
                        + "\"unit\":\"次\",\"modelId\":\"388662610003755008\",\"timeDimCode\":\"op_time\"},"
                        + "{\"code\":\"op_fail_rate\",\"name\":\"操作失败率\",\"metricType\":\"RATIO\","
                        + "\"unit\":\"%\",\"modelId\":\"388662610003755008\",\"timeDimCode\":\"op_time\"}]");
        JsonNode mqlResp = om.readTree("{\"data\":[{\"op_fail_rate\":1.83}],\"querySource\":\"SEMANTIC\"}");
        when(internalClient.postJson(
                eq(com.aidemo.api.agent.dag.InternalServiceClient.SVC_DW),
                eq("/api/warehouse/semantic/metrics/list"), any(), any(), any()))
                .thenReturn(metricsList);
        when(internalClient.postJson(
                eq(com.aidemo.api.agent.dag.InternalServiceClient.SVC_DW),
                eq("/internal/warehouse/semantic/mql"), any(), any(), any()))
                .thenReturn(mqlResp);

        String datasetList = "{\"code\":200,\"data\":{\"total\":1,\"records\":[{"
                + "\"id\":\"386149550366130176\",\"name\":\"操作日志（ads_ont_operation_log）\"}]}}";
        DwTestContext context = prepareDwDelegate("今日操作日志失败的比例是多少？", 4, datasetList, List.of());
        stubSupervisorUsingDelegateResult("今日操作日志失败的比例是多少？");
        when(toolExecutor.execute(eq(context.dispatchTool()), any(), any(), anyString()))
                .thenReturn(datasetList);

        AgentDtos.ChatTurnResponse resp = executeDwQuestion(context, "今日操作日志失败的比例是多少？");

        assertTrue(resp.answer().contains("1.83%"), resp.answer());
        assertTrue(resp.answer().contains("op_fail_rate"), resp.answer());
        verify(toolExecutor, never()).execute(eq(context.dispatchTool()), org.mockito.ArgumentMatchers.argThat(args ->
                "dw_dataset_query".equals(args.get("actionCode"))), any(), anyString());
    }

}
