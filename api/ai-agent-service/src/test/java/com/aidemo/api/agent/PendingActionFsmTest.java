package com.aidemo.api.agent;

import com.aidemo.api.agent.client.AiGatewayClient;
import com.aidemo.api.agent.client.PlatformToolExecutor;
import com.aidemo.api.agent.config.AgentPropertiesFixture;
import com.aidemo.api.agent.config.TenantContext;
import com.aidemo.api.agent.dto.AgentDtos;
import com.aidemo.api.agent.dto.PendingAction;
import com.aidemo.api.agent.entity.AiAgent;
import com.aidemo.api.agent.entity.AiAgentRun;
import com.aidemo.api.agent.mapper.AiAgentMapper;
import com.aidemo.api.agent.mapper.AiAgentRunMapper;
import com.aidemo.api.agent.mapper.AiSkillMapper;
import com.aidemo.api.agent.mapper.AiToolRegistryMapper;
import com.aidemo.api.agent.service.AgentOrchestratorService;
import com.aidemo.api.agent.service.PendingActionStore;
import com.aidemo.api.agent.service.ToolResultTrimmer;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PendingActionFsmTest {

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
    @Mock
    private StringRedisTemplate redisTemplate;
    @Mock
    private ValueOperations<String, String> valueOps;

    private final Map<String, String> redisMem = new ConcurrentHashMap<>();
    private final Map<String, Duration> redisTtl = new ConcurrentHashMap<>();
    private PendingActionStore store;
    private AgentOrchestratorService service;

    @BeforeEach
    void setUp() {
        ObjectMapper om = new ObjectMapper();
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOps);
        lenient().doAnswer(inv -> {
            String k = inv.getArgument(0);
            String v = inv.getArgument(1);
            Duration d = inv.getArgument(2);
            redisMem.put(k, v);
            redisTtl.put(k, d);
            return null;
        }).when(valueOps).set(anyString(), anyString(), any(Duration.class));
        lenient().when(valueOps.get(anyString())).thenAnswer(inv -> redisMem.get(inv.<String>getArgument(0)));
        lenient().when(redisTemplate.delete(anyString())).thenAnswer(inv -> redisMem.remove(inv.<String>getArgument(0)) != null);

        store = new PendingActionStore(redisTemplate, om);
        service = new AgentOrchestratorService(
                agentMapper, skillMapper, toolMapper, runMapper,
                aiGatewayClient, toolExecutor, new ToolResultTrimmer(om), AgentPropertiesFixture.fromApplicationYaml(),
                new SnowflakeIdGenerator(1, 1), om, store);

        TenantContext.set(new TenantContext.Ctx(1L, 100L, "bean", Set.of("user:status")));
        lenient().when(runMapper.insertStep(any())).thenReturn(1);
        lenient().when(runMapper.updateRun(any())).thenReturn(1);
        lenient().when(skillMapper.listPublishedByAgent(any(Long.class), any(Long.class))).thenReturn(List.of());
        lenient().when(agentMapper.listToolCodes(any(Long.class), any(Long.class))).thenReturn(List.of());
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        redisMem.clear();
        redisTtl.clear();
    }

    private AiAgent supervisor() {
        AiAgent sup = new AiAgent();
        sup.setId(1L);
        sup.setTenantId(1L);
        sup.setCode("enterprise-supervisor");
        sup.setName("企业主控");
        sup.setRoleType("SUPERVISOR");
        sup.setSystemPrompt("Supervisor");
        sup.setModelAlias("chat-default");
        sup.setMaxSteps(6);
        sup.setEnabled(true);
        return sup;
    }

    private AiAgent specialist() {
        AiAgent sp = new AiAgent();
        sp.setId(2L);
        sp.setTenantId(1L);
        sp.setCode("admin-ops-specialist");
        sp.setName("组织运维专家");
        sp.setRoleType("SPECIALIST");
        sp.setSystemPrompt("Admin Ops");
        sp.setModelAlias("chat-default");
        sp.setMaxSteps(6);
        sp.setEnabled(true);
        return sp;
    }

    private AiAgentRun newRun(long id, String message) {
        AiAgentRun run = new AiAgentRun();
        run.setId(id);
        run.setTenantId(1L);
        run.setUserId(100L);
        run.setAgentId(1L);
        run.setAgentCode("enterprise-supervisor");
        run.setTraceId("trace-" + id);
        run.setUserMessage(message);
        run.setStepCount(0);
        run.setTotalTokens(0);
        return run;
    }

    @Test
    void highRiskSuspendAndConfirmShouldRouteDirectlyToTargetAgent() {
        String sessionId = "sess-confirm";
        AiAgent sup = supervisor();
        AiAgent sp = specialist();

        when(aiGatewayClient.chat(eq(1L), eq("trace-10"), anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(new AiGatewayClient.ChatResult("qwen", """
                        {"thought":"高危动作需确认","action":"ASK_USER","responseType":"CONFIRM_REQUIRED",
                         "finalAnswer":"请确认是否停用账号 zhangsan？",
                         "actionPayload":{"actionCode":"admin_user_toggle_status","actionName":"停用账号",
                         "target":"zhangsan","params":{"userId":42,"status":0},"impact":"账号将立即无法登录",
                         "targetAgent":"admin-ops-specialist"}}
                        """, 10, 10));

        AgentDtos.ChatTurnResponse first = service.executeTurn(
                newRun(10L, "停用账号 zhangsan"), sup, null, sessionId,
                TenantContext.require(), null, new AtomicBoolean(false));
        assertEquals(AgentDtos.ResponseType.CONFIRM_REQUIRED, first.responseType());
        assertNotNull(first.actionPayload());
        assertEquals("admin_user_toggle_status", first.actionPayload().actionCode());
        assertEquals("停用账号", first.actionPayload().actionName());
        assertEquals("zhangsan", first.actionPayload().target());
        assertEquals(Duration.ofMinutes(15), redisTtl.get("chat:pending:" + sessionId));

        when(agentMapper.findByCode(1L, "admin-ops-specialist")).thenReturn(sp);
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-delegate"), anyString(), anyString(), anyString(), any()))
                .thenReturn(new AiGatewayClient.ChatResult("qwen",
                        "{\"thought\":\"已确认\",\"action\":\"FINAL_ANSWER\",\"finalAnswer\":\"已停用账号 zhangsan\"}", 8, 8));

        AgentDtos.ChatTurnResponse confirmed = service.executeTurn(
                newRun(11L, "确认"), sup, null, sessionId,
                TenantContext.require(), null, new AtomicBoolean(false));
        assertEquals(AgentDtos.ResponseType.ANSWER, confirmed.responseType());
        assertEquals("已停用账号 zhangsan", confirmed.answer());
        assertTrue(store.get(sessionId).isEmpty());
        verify(aiGatewayClient, never()).chat(eq(1L), eq("trace-11"), eq("agent-orchestration"), anyString(), anyString(), anyString(), any());
    }

    @Test
    void pendingCancelShouldClearKeyAndReturnCancelledWithoutCallingSupervisor() {
        String sessionId = "sess-cancel";
        store.save(sessionId, new PendingAction(
                PendingAction.Type.CONFIRM, "admin-ops-specialist", "admin_user_toggle_status", "停用账号",
                "zhangsan", Map.of("userId", 42), null, "确认停用?", "无法登录", System.currentTimeMillis()));

        AgentDtos.ChatTurnResponse resp = service.executeTurn(
                newRun(20L, "取消"), supervisor(), null, sessionId,
                TenantContext.require(), null, new AtomicBoolean(false));

        assertEquals(AgentDtos.ResponseType.ANSWER, resp.responseType());
        assertEquals("已取消当前操作", resp.answer());
        assertTrue(store.get(sessionId).isEmpty());
        verify(aiGatewayClient, never()).chat(any(Long.class), anyString(), anyString(), anyString(), anyString(), anyString(), any());
    }

    @Test
    void clarifySelectBusinessOptionShouldResumeIntoSupervisorAndChainToConfirm() {
        String sessionId = "sess-clarify-biz";
        AiAgent sup = supervisor();

        when(aiGatewayClient.chat(eq(1L), eq("trace-30"), anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(new AiGatewayClient.ChatResult("qwen", """
                        {"thought":"易混动作","action":"ASK_USER","responseType":"CLARIFY",
                         "finalAnswer":"请问您要对张三执行哪项操作？",
                         "actionPayload":{"options":[
                           {"id":"1","label":"停用账号","actionCode":"admin_user_toggle_status","targetAgent":"admin-ops-specialist","slots":{"userId":42}},
                           {"id":"2","label":"离职回收","actionCode":"user_offboarding","targetAgent":"admin-ops-specialist","slots":{"userId":42}},
                           {"id":"3","label":"多余选项应被截断","actionCode":"extra","targetAgent":"admin-ops-specialist"}
                         ]}}
                        """, 10, 10));

        AgentDtos.ChatTurnResponse clarify = service.executeTurn(
                newRun(30L, "帮我处理张三账号"), sup, null, sessionId,
                TenantContext.require(), null, new AtomicBoolean(false));
        assertEquals(AgentDtos.ResponseType.CLARIFY, clarify.responseType());
        assertEquals(3, clarify.actionPayload().options().size());
        assertEquals("OTHER", clarify.actionPayload().options().get(2).id());
        assertEquals("其他（我来补充说明）", clarify.actionPayload().options().get(2).label());

        when(aiGatewayClient.chat(eq(1L), eq("trace-31"), anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(new AiGatewayClient.ChatResult("qwen", """
                        {"thought":"选定离职回收，需二次确认","action":"ASK_USER","responseType":"CONFIRM_REQUIRED",
                         "finalAnswer":"请确认执行离职回收",
                         "actionPayload":{"actionCode":"user_offboarding","actionName":"离职回收",
                         "target":"zhangsan","params":{"userId":42},"impact":"回收全部权限并禁用账号",
                         "targetAgent":"admin-ops-specialist"}}
                        """, 10, 10));

        AgentDtos.ChatTurnResponse next = service.executeTurn(
                newRun(31L, "2"), sup, null, sessionId,
                TenantContext.require(), null, new AtomicBoolean(false));
        assertEquals(AgentDtos.ResponseType.CONFIRM_REQUIRED, next.responseType());
        assertEquals("user_offboarding", next.actionPayload().actionCode());
        assertEquals(PendingAction.Type.CONFIRM, store.get(sessionId).orElseThrow().type());
    }

    @Test
    void clarifySelectOtherShouldClearKeyAndReturnPromptWithoutCallingSupervisor() {
        String sessionId = "sess-clarify-other";
        store.save(sessionId, new PendingAction(
                PendingAction.Type.CLARIFY, null, null, null, null, null,
                List.of(new PendingAction.ClarifyCandidate("1", "停用账号", "admin_user_toggle_status", "admin-ops-specialist", Map.of())),
                "处理账号", null, System.currentTimeMillis()));

        AgentDtos.ChatTurnResponse resp = service.executeTurn(
                newRun(40L, "其他"), supervisor(), null, sessionId,
                TenantContext.require(), null, new AtomicBoolean(false));

        assertEquals(AgentDtos.ResponseType.ANSWER, resp.responseType());
        assertEquals("好的，请用一句话补充您具体想查什么或执行什么操作，我来为您处理。", resp.answer());
        assertTrue(store.get(sessionId).isEmpty());
        verify(aiGatewayClient, never()).chat(any(Long.class), anyString(), anyString(), anyString(), anyString(), anyString(), any());
    }

    @Test
    void switchNewTopicShouldClearOldPendingAndRunNormalSupervisor() {
        String sessionId = "sess-new-topic";
        store.save(sessionId, new PendingAction(
                PendingAction.Type.CLARIFY, null, null, null, null, null,
                List.of(new PendingAction.ClarifyCandidate("1", "停用账号", "admin_user_toggle_status", "admin-ops-specialist", Map.of())),
                "处理账号", null, System.currentTimeMillis()));

        when(aiGatewayClient.chat(eq(1L), eq("trace-50"), anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(new AiGatewayClient.ChatResult("qwen",
                        "{\"thought\":\"新话题\",\"action\":\"FINAL_ANSWER\",\"finalAnswer\":\"今天没有 CRITICAL 告警\"}", 10, 10));

        AgentDtos.ChatTurnResponse resp = service.executeTurn(
                newRun(50L, "今天有什么监控告警？"), supervisor(), null, sessionId,
                TenantContext.require(), null, new AtomicBoolean(false));

        assertEquals(AgentDtos.ResponseType.ANSWER, resp.responseType());
        assertEquals("今天没有 CRITICAL 告警", resp.answer());
        assertTrue(store.get(sessionId).isEmpty());
        verify(aiGatewayClient, times(1)).chat(eq(1L), eq("trace-50"), anyString(), anyString(), anyString(), anyString(), any());
    }

    @Test
    void expiredTtlShouldFallbackToNormalSupervisorFlow() {
        String sessionId = "sess-expired";
        store.save(sessionId, new PendingAction(
                PendingAction.Type.CONFIRM, "admin-ops-specialist", "admin_user_toggle_status", "停用账号",
                "zhangsan", Map.of("userId", 42), null, "确认停用?", "无法登录", System.currentTimeMillis()));
        // 模拟 Redis TTL 过期被驱逐
        redisMem.remove("chat:pending:" + sessionId);

        when(aiGatewayClient.chat(eq(1L), eq("trace-60"), anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(new AiGatewayClient.ChatResult("qwen",
                        "{\"thought\":\"无挂起状态\",\"action\":\"FINAL_ANSWER\",\"finalAnswer\":\"请先说明您要确认的操作\"}", 10, 10));

        AgentDtos.ChatTurnResponse resp = service.executeTurn(
                newRun(60L, "确认"), supervisor(), null, sessionId,
                TenantContext.require(), null, new AtomicBoolean(false));

        assertEquals(AgentDtos.ResponseType.ANSWER, resp.responseType());
        assertNull(resp.actionPayload());
        verify(aiGatewayClient, times(1)).chat(eq(1L), eq("trace-60"), anyString(), anyString(), anyString(), anyString(), any());
    }
}
