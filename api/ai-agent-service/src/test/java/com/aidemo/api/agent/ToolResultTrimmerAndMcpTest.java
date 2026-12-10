package com.aidemo.api.agent;

import com.aidemo.api.agent.config.TenantContext;
import com.aidemo.api.agent.entity.AiMcpServer;
import com.aidemo.api.agent.entity.AiToolRegistry;
import com.aidemo.api.agent.mapper.AiMcpServerMapper;
import com.aidemo.api.agent.mapper.AiToolRegistryMapper;
import com.aidemo.api.agent.service.AgentErrorMessages;
import com.aidemo.api.agent.service.McpSyncService;
import com.aidemo.api.agent.service.ToolResultTrimmer;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ToolResultTrimmerAndMcpTest {

    @Mock
    private AiMcpServerMapper mcpMapper;
    @Mock
    private AiToolRegistryMapper toolMapper;
    @Mock
    private RestClient restClient;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        TenantContext.set(new TenantContext.Ctx(1L, 100L, "bean", Set.of()));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void shouldTrimLargePayloadWithin4KbAndStripNoisyFields() throws Exception {
        ToolResultTrimmer trimmer = new ToolResultTrimmer(objectMapper);
        String big = "{\"embedding\":[0.1,0.2],\"content\":\"" + "A".repeat(6000) + "\"}";
        ToolResultTrimmer.TrimResult res = trimmer.trim(big);
        assertTrue(res.trimmed());
        assertFalse(res.content().contains("embedding"));
        assertTrue(res.content().getBytes(StandardCharsets.UTF_8).length <= ToolResultTrimmer.MAX_BYTES);
        JsonNode parsed = objectMapper.readTree(res.content());
        assertTrue(parsed.path("truncated").asBoolean());
    }

    @Test
    void shouldSyncMcpToolsDisabledAndWriteByDefaultWithTenantIsolation() {
        AiMcpServer server = new AiMcpServer();
        server.setId(55L);
        server.setTenantId(1L);
        server.setCode("crm-mcp");
        server.setEndpointUrl("http://localhost:9000/mcp");

        McpSyncService svc = new McpSyncService(mcpMapper, toolMapper, restClient,
                new SnowflakeIdGenerator(1, 1), objectMapper,
                new AgentErrorMessages(new com.aidemo.api.agent.config.AiAgentProperties())) {
            @Override
            protected JsonNode fetchMcpToolsList(AiMcpServer s) {
                try {
                    return objectMapper.readTree("[{\"name\":\"create_ticket\",\"description\":\"创建工单\"}]");
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }
        };

        when(mcpMapper.findById(1L, 55L)).thenReturn(server);
        List<AiToolRegistry> synced = svc.syncTools(55L);
        assertEquals(1, synced.size());
        assertFalse(synced.get(0).getEnabled());
        assertEquals("WRITE", synced.get(0).getRiskLevel());
        assertEquals("MCP", synced.get(0).getSourceType());
        verify(toolMapper).upsertMcpTool(any());

        // 跨租户隔离：租户 2 访问租户 1 的 server 返回 404
        TenantContext.set(new TenantContext.Ctx(2L, 200L, "other", Set.of()));
        when(mcpMapper.findById(2L, 55L)).thenReturn(null);
        assertThrows(BusinessException.class, () -> svc.syncTools(55L));
    }
}
