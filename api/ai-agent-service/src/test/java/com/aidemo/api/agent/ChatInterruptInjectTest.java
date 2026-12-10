package com.aidemo.api.agent;

import com.aidemo.api.agent.client.AiGatewayClient;
import com.aidemo.api.agent.client.PlatformToolExecutor;
import com.aidemo.api.agent.config.AgentPropertiesFixture;
import com.aidemo.api.agent.config.TenantContext;
import com.aidemo.api.agent.dto.AgentDtos;
import com.aidemo.api.agent.entity.AiAgent;
import com.aidemo.api.agent.entity.AiAgentRun;
import com.aidemo.api.agent.entity.AiToolRegistry;
import com.aidemo.api.agent.mapper.AiAgentMapper;
import com.aidemo.api.agent.mapper.AiAgentRunMapper;
import com.aidemo.api.agent.mapper.AiSkillMapper;
import com.aidemo.api.agent.mapper.AiToolRegistryMapper;
import com.aidemo.api.agent.service.AgentOrchestratorService;
import com.aidemo.api.agent.service.ChatInterruptManager;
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
import org.springframework.data.redis.core.ListOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChatInterruptInjectTest {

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
    @Mock
    private ListOperations<String, String> listOps;

    private final Map<String, String> kvMem = new ConcurrentHashMap<>();
    private final Map<String, Deque<String>> listMem = new ConcurrentHashMap<>();
    private ChatInterruptManager interruptManager;
    private AgentOrchestratorService service;

    @BeforeEach
    void setUp() {
        ObjectMapper om = new ObjectMapper();
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOps);
        lenient().when(redisTemplate.opsForList()).thenReturn(listOps);
        lenient().doAnswer(inv -> {
            kvMem.put(inv.getArgument(0), inv.getArgument(1));
            return null;
        }).when(valueOps).set(anyString(), anyString(), any(Duration.class));
        lenient().when(valueOps.setIfAbsent(anyString(), anyString(), any(Duration.class)))
                .thenAnswer(inv -> kvMem.putIfAbsent(inv.getArgument(0), inv.getArgument(1)) == null);
        lenient().when(valueOps.get(anyString()))
                .thenAnswer(inv -> kvMem.get(inv.<String>getArgument(0)));
        lenient().when(redisTemplate.hasKey(anyString())).thenAnswer(inv -> kvMem.containsKey(inv.<String>getArgument(0)));
        lenient().when(redisTemplate.delete(anyString())).thenAnswer(inv -> kvMem.remove(inv.<String>getArgument(0)) != null);
        lenient().when(listOps.rightPush(anyString(), anyString())).thenAnswer(inv -> {
            Deque<String> q = listMem.computeIfAbsent(inv.getArgument(0), k -> new ConcurrentLinkedDeque<>());
            q.addLast(inv.getArgument(1));
            return (long) q.size();
        });
        lenient().when(listOps.leftPop(anyString())).thenAnswer(inv -> {
            Deque<String> q = listMem.get(inv.<String>getArgument(0));
            return q == null ? null : q.pollFirst();
        });

        interruptManager = new ChatInterruptManager(redisTemplate);
        service = new AgentOrchestratorService(
                agentMapper, skillMapper, toolMapper, runMapper,
                aiGatewayClient, toolExecutor, new ToolResultTrimmer(om), AgentPropertiesFixture.fromApplicationYaml(),
                new SnowflakeIdGenerator(1, 1), om, null, null, interruptManager);

        TenantContext.set(new TenantContext.Ctx(1L, 100L, "bean", Set.of("kb:retrieval:debug")));
        lenient().when(runMapper.insertStep(any())).thenReturn(1);
        lenient().when(runMapper.updateRun(any())).thenReturn(1);
        lenient().when(skillMapper.listPublishedByAgent(any(Long.class), any(Long.class))).thenReturn(List.of());
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        kvMem.clear();
        listMem.clear();
    }

    private AiAgent sampleSupervisor() {
        AiAgent agent = new AiAgent();
        agent.setId(1L);
        agent.setTenantId(1L);
        agent.setCode("enterprise-supervisor");
        agent.setName("主控");
        agent.setRoleType("SUPERVISOR");
        agent.setSystemPrompt("Supervisor");
        agent.setModelAlias("chat-default");
        agent.setMaxSteps(10);
        agent.setEnabled(true);
        return agent;
    }

    @Test
    void concurrentSupplementDuringToolExecutionShouldInjectAndTriggerSecondaryReasoning() throws Exception {
        String sessionId = "sess-int-1";
        AiAgent sup = sampleSupervisor();

        AiToolRegistry readTool = new AiToolRegistry();
        readTool.setCode("kb_hybrid_search");
        readTool.setName("知识检索");
        readTool.setDescription("检索");
        readTool.setRiskLevel("READ");
        readTool.setRequiredPerm("kb:retrieval:debug");
        readTool.setInputSchemaJson("{}");
        readTool.setEnabled(true);

        when(agentMapper.listToolCodes(1L, 1L)).thenReturn(List.of("kb_hybrid_search"));
        when(toolMapper.listByCodes(List.of("kb_hybrid_search"))).thenReturn(List.of(readTool));

        CountDownLatch toolStarted = new CountDownLatch(1);
        CountDownLatch supplementPushed = new CountDownLatch(1);

        when(toolExecutor.executeWithOutcome(eq(readTool), any(), any(), anyString(), any()))
                .thenAnswer(inv -> {
                    toolStarted.countDown();
                    supplementPushed.await(3, TimeUnit.SECONDS);
                    return new PlatformToolExecutor.ExecutionOutcome("{\"hits\":[\"doc-base\"]}", false, false);
                });

        when(aiGatewayClient.chat(eq(1L), eq("trace-701"), eq("agent-orchestration"), anyString(), anyString(), anyString(), any()))
                .thenReturn(new AiGatewayClient.ChatResult("qwen",
                        "{\"thought\":\"先查知识\",\"action\":\"call_tool\",\"toolCode\":\"kb_hybrid_search\",\"toolArgs\":{\"query\":\"报销\"}}", 10, 10))
                .thenReturn(new AiGatewayClient.ChatResult("qwen",
                        "{\"thought\":\"结合补充说明再答复\",\"action\":\"FINAL_ANSWER\",\"finalAnswer\":\"已结合研发部口径补充回答\"}", 15, 15));

        AiAgentRun mainRun = new AiAgentRun();
        mainRun.setId(701L);
        mainRun.setTenantId(1L);
        mainRun.setUserId(100L);
        mainRun.setAgentId(1L);
        mainRun.setTraceId("trace-701");
        mainRun.setUserMessage("查报销规范");

        Thread worker = new Thread(() -> {
            TenantContext.set(new TenantContext.Ctx(1L, 100L, "bean", Set.of("kb:retrieval:debug")));
            try {
                service.executeTurn(mainRun, sup, 1L, sessionId, TenantContext.require(), null, new AtomicBoolean(false));
            } finally {
                TenantContext.clear();
            }
        });
        worker.start();

        assertTrue(toolStarted.await(3, TimeUnit.SECONDS));
        assertTrue(interruptManager.isRunning(sessionId));

        // 工具执行期间并发发送补充输入 -> 入口分流返回 QUEUED_SUPPLEMENT
        AiAgentRun supRun1 = new AiAgentRun();
        supRun1.setUserMessage("只看研发部");
        AgentDtos.ChatTurnResponse queued1 = service.executeTurn(
                supRun1, sup, 1L, sessionId, TenantContext.require(), null, new AtomicBoolean(false));
        assertEquals("QUEUED_SUPPLEMENT", queued1.status());

        interruptManager.pushSupplement(sessionId, "重点看差旅部分");
        supplementPushed.countDown();

        worker.join(5000);
        assertFalse(worker.isAlive());
        assertFalse(interruptManager.isRunning(sessionId));
        assertEquals("COMPLETED", mainRun.getStatus());
        assertEquals("已结合研发部口径补充回答", mainRun.getFinalAnswer());

        ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
        verify(aiGatewayClient, times(2)).chat(eq(1L), eq("trace-701"), eq("agent-orchestration"),
                anyString(), anyString(), promptCaptor.capture(), any());
        String secondPrompt = promptCaptor.getAllValues().get(1);
        assertTrue(secondPrompt.contains("[用户在工具执行期间的补充输入]：只看研发部\n重点看差旅部分"));
    }

    @Test
    void preFinalSupplementShouldCapAtMaxRerunsAndFinallyAlwaysClearsRunning() {
        String sessionId = "sess-int-2";
        AiAgent sup = sampleSupervisor();
        when(agentMapper.listToolCodes(1L, 1L)).thenReturn(List.of());

        // 模拟每次 FINAL_ANSWER 前都有补充，最多重推理 3 次后必须结束
        when(aiGatewayClient.chat(eq(1L), eq("trace-702"), eq("agent-orchestration"), anyString(), anyString(), anyString(), any()))
                .thenAnswer(inv -> {
                    interruptManager.pushSupplement(sessionId, "继续补充");
                    return new AiGatewayClient.ChatResult("qwen",
                            "{\"thought\":\"完成\",\"action\":\"FINAL_ANSWER\",\"finalAnswer\":\"最终答复\"}", 5, 5);
                });

        AiAgentRun run = new AiAgentRun();
        run.setId(702L);
        run.setTenantId(1L);
        run.setUserId(100L);
        run.setAgentId(1L);
        run.setTraceId("trace-702");
        run.setUserMessage("测试上限");

        AgentDtos.ChatTurnResponse resp = service.executeTurn(
                run, sup, null, sessionId, TenantContext.require(), null, new AtomicBoolean(false));
        assertEquals("最终答复", resp.answer());
        verify(aiGatewayClient, times(4)).chat(eq(1L), eq("trace-702"), eq("agent-orchestration"),
                anyString(), anyString(), anyString(), any());
        assertFalse(interruptManager.isRunning(sessionId));

        // 异常场景下 finally 仍释放运行态标记
        when(aiGatewayClient.chat(eq(1L), eq("trace-703"), eq("agent-orchestration"), anyString(), anyString(), anyString(), any()))
                .thenThrow(new BusinessException(502, "LLM error"));
        AiAgentRun errRun = new AiAgentRun();
        errRun.setId(703L);
        errRun.setTenantId(1L);
        errRun.setUserId(100L);
        errRun.setAgentId(1L);
        errRun.setTraceId("trace-703");
        errRun.setUserMessage("异常测试");
        service.executeTurn(errRun, sup, null, sessionId, TenantContext.require(), null, new AtomicBoolean(false));
        assertFalse(interruptManager.isRunning(sessionId));
    }

    @Test
    void shouldEnforceSessionLockClientIdempotencyDistributedCancelAndSupplementRun() {
        String sessionId = "s-lock-1";
        assertTrue(interruptManager.tryAcquireSessionLock(sessionId, "owner-1", Duration.ofSeconds(30)));
        assertFalse(interruptManager.tryAcquireSessionLock(sessionId, "owner-2", Duration.ofSeconds(30)));
        interruptManager.releaseSessionLock(sessionId, "owner-2");
        assertFalse(interruptManager.tryAcquireSessionLock(sessionId, "owner-2", Duration.ofSeconds(30)));
        interruptManager.releaseSessionLock(sessionId, "owner-1");
        assertTrue(interruptManager.tryAcquireSessionLock(sessionId, "owner-2", Duration.ofSeconds(30)));

        assertTrue(interruptManager.tryClaimClientRequest(1L, 100L, "req-1"));
        assertFalse(interruptManager.tryClaimClientRequest(1L, 100L, "req-1"));

        AtomicBoolean localFlag = new AtomicBoolean(false);
        interruptManager.registerLocalCancelFlag(901L, localFlag);
        interruptManager.markCancelled(901L);
        assertTrue(localFlag.get());
        assertTrue(interruptManager.isCancelled(901L));
        interruptManager.clearCancelled(901L);
        assertFalse(interruptManager.isCancelled(901L));

        AiAgentRun runningRun = new AiAgentRun();
        runningRun.setId(902L);
        runningRun.setTenantId(1L);
        runningRun.setUserId(100L);
        runningRun.setAgentId(1L);
        runningRun.setStatus("RUNNING");
        when(runMapper.findRunById(1L, 902L)).thenReturn(runningRun);
        interruptManager.markRunning("s-sup-1");

        AgentDtos.RunSupplementResp accepted = service.supplementRun(
                902L, new AgentDtos.RunSupplementReq("补充条件", "s-sup-1"));
        assertTrue(accepted.accepted());
        assertEquals(List.of("补充条件"), interruptManager.drainSupplements("s-sup-1"));

        runningRun.setStatus("COMPLETED");
        AgentDtos.RunSupplementResp rejected = service.supplementRun(
                902L, new AgentDtos.RunSupplementReq("晚了", "s-sup-1"));
        assertFalse(rejected.accepted());
        assertEquals("RUN_NOT_RUNNING", rejected.reason());
    }
}
