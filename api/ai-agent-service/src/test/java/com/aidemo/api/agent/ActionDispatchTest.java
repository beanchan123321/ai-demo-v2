package com.aidemo.api.agent;

import com.aidemo.api.agent.client.AiGatewayClient;
import com.aidemo.api.agent.client.PlatformToolExecutor;
import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.config.TenantContext;
import com.aidemo.api.agent.controller.InternalAgentController;
import com.aidemo.api.agent.dto.AgentDtos;
import com.aidemo.api.agent.entity.AiAgentStep;
import com.aidemo.api.agent.entity.AiToolRegistry;
import com.aidemo.api.agent.mapper.AiAgentMapper;
import com.aidemo.api.agent.mapper.AiAgentRunMapper;
import com.aidemo.api.agent.mapper.AiSkillMapper;
import com.aidemo.api.agent.mapper.AiToolRegistryMapper;
import com.aidemo.api.agent.service.AgentErrorMessages;
import com.aidemo.api.agent.service.AgentOrchestratorService;
import com.aidemo.api.agent.service.McpSyncService;
import com.aidemo.api.agent.service.ToolResultTrimmer;
import com.aidemo.common.auth.InternalAuthToken;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.aidemo.common.result.Result;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestClient;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ActionDispatchTest {

    private static final String TOKEN = "unit-test-internal-token-32bytes!";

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
    private McpSyncService mcpSyncService;

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        InternalAuthToken.configure("", false);
    }

    @Test
    void targetEnabledChecksToolStatusAndInternalToken() {
        InternalAuthToken.configure(TOKEN, false);
        AiAgentProperties props = new AiAgentProperties();
        InternalAgentController controller = new InternalAgentController(
                toolMapper, skillMapper, props, new AgentErrorMessages(props));

        AiToolRegistry tool = new AiToolRegistry();
        tool.setCode("admin_user_detail");
        tool.setEnabled(true);
        when(toolMapper.findByCode("admin_user_detail")).thenReturn(tool);

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader("X-Internal-Token", TOKEN);
        Result<Boolean> res = controller.targetEnabled(req, Map.of("targetType", "TOOL", "targetCode", "admin_user_detail"));
        assertTrue(Boolean.TRUE.equals(res.getData()));

        MockHttpServletRequest badReq = new MockHttpServletRequest();
        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.targetEnabled(badReq, Map.of("targetType", "TOOL", "targetCode", "admin_user_detail")));
        assertEquals(403, ex.getCode());
    }

    @Test
    void dispatchActionSupportsIdempotentReplayAndPermCheck() {
        AiAgentProperties props = new AiAgentProperties();
        ObjectMapper objectMapper = new ObjectMapper();
        AgentOrchestratorService service = new AgentOrchestratorService(
                agentMapper, skillMapper, toolMapper, runMapper, aiGatewayClient,
                toolExecutor, new ToolResultTrimmer(objectMapper), props, new SnowflakeIdGenerator(1, 1), objectMapper);

        TenantContext.set(new TenantContext.Ctx(1L, 100L, "tester", Set.of("user:view")));

        AiAgentStep existing = new AiAgentStep();
        existing.setId(9001L);
        existing.setRunId(8001L);
        existing.setToolResultSummary("{\"ok\":true}");
        when(runMapper.findByIdempotencyKey(1L, "idem-1")).thenReturn(existing);

        Map<String, Object> replay = service.dispatchAction(
                new AgentDtos.DispatchActionReq("TOOL", "admin_user_detail", Map.of("id", 1L)), "idem-1");
        assertEquals(8001L, replay.get("runId"));
        assertEquals(true, replay.get("idempotentReplay"));
        verify(toolExecutor, never()).executeWithOutcome(any(), any(), any(), any(), any());

        AiToolRegistry highTool = new AiToolRegistry();
        highTool.setCode("admin_user_toggle_status");
        highTool.setEnabled(true);
        highTool.setRequiredPerm("user:status");
        when(toolMapper.findByCode("admin_user_toggle_status")).thenReturn(highTool);

        BusinessException forbidden = assertThrows(BusinessException.class, () -> service.dispatchAction(
                new AgentDtos.DispatchActionReq("TOOL", "admin_user_toggle_status", Map.of("id", 1L, "status", 0)),
                "idem-2"));
        assertEquals(403, forbidden.getCode());

        TenantContext.set(new TenantContext.Ctx(1L, 100L, "tester", Set.of("user:status")));
        when(toolExecutor.executeWithOutcome(eq(highTool), any(), any(), any(), eq("idem-2")))
                .thenReturn(new PlatformToolExecutor.ExecutionOutcome("{\"code\":200}", false, false));

        Map<String, Object> ok = service.dispatchAction(
                new AgentDtos.DispatchActionReq("TOOL", "admin_user_toggle_status", Map.of("id", 1L, "status", 0)),
                "idem-2");
        assertEquals("COMPLETED", ok.get("status"));
        assertFalse((Boolean) ok.get("idempotentReplay"));
    }

    @Test
    void platformToolExecutorResolvesAdminApiUrl() {
        AiAgentProperties props = new AiAgentProperties();
        props.setAdminApiUrl("http://admin-api:8082");
        ObjectMapper objectMapper = new ObjectMapper();
        PlatformToolExecutor executor = new PlatformToolExecutor(
                RestClient.builder().build(), props, objectMapper, new ToolResultTrimmer(objectMapper),
                mcpSyncService, new AgentErrorMessages(props));
        String resolved = ReflectionTestUtils.invokeMethod(executor, "resolveBaseUrl", "admin-api");
        assertEquals("http://admin-api:8082", resolved);
    }
}
