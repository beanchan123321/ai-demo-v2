package com.aidemo.api.agent;

import com.aidemo.api.agent.client.OntologyChangedConsumer;
import com.aidemo.api.agent.client.OntologyToolClient;
import com.aidemo.api.agent.client.PlatformToolExecutor;
import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.config.TenantContext;
import com.aidemo.api.agent.entity.AiToolRegistry;
import com.aidemo.api.agent.service.AgentErrorMessages;
import com.aidemo.api.agent.service.McpSyncService;
import com.aidemo.api.agent.service.ToolResultTrimmer;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.client.RestClient;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OntologyToolIntegrationTest {

    @Mock
    private RestClient restClient;
    @Mock
    private McpSyncService mcpSyncService;
    @Mock
    private OntologyToolClient ontologyToolClient;

    @Test
    void platformToolExecutorShouldRouteBuiltinOntologyTools() {
        ObjectMapper mapper = new ObjectMapper();
        AiAgentProperties props = new AiAgentProperties();
        PlatformToolExecutor executor = new PlatformToolExecutor(
                restClient, props, mapper, new ToolResultTrimmer(mapper), mcpSyncService,
                new AgentErrorMessages(props));
        executor.setOntologyToolClient(ontologyToolClient);

        TenantContext.Ctx ctx = new TenantContext.Ctx(1L, 1001L, "bean", Set.of("kb:ontology:view"));
        AiToolRegistry resolveTool = new AiToolRegistry();
        resolveTool.setCode("ontology_resolve_context");
        resolveTool.setSourceType("REST");

        when(ontologyToolClient.resolveContext(any(), any())).thenReturn("{\"classCode\":\"order\"}");
        PlatformToolExecutor.ExecutionOutcome out1 = executor.executeWithOutcome(
                resolveTool, Map.of("classCode", "order"), ctx, "trace-1", null);
        assertFalse(out1.unavailable());
        assertEquals("{\"classCode\":\"order\"}", out1.summary());

        AiToolRegistry listTool = new AiToolRegistry();
        listTool.setCode("ontology_list_actions");
        listTool.setSourceType("REST");
        when(ontologyToolClient.listActions(any(), any())).thenReturn("[{\"actionCode\":\"restart_node\"}]");
        PlatformToolExecutor.ExecutionOutcome out2 = executor.executeWithOutcome(
                listTool, Map.of(), ctx, "trace-2", null);
        assertFalse(out2.unavailable());
        assertEquals("[{\"actionCode\":\"restart_node\"}]", out2.summary());
    }

    @Test
    void consumerShouldEvictAgentOntologyCache() {
        OntologyChangedConsumer consumer = new OntologyChangedConsumer(ontologyToolClient, new ObjectMapper());
        consumer.onMessage("{\"tenantId\":1,\"eventType\":\"ROLLED_BACK\"}");
        verify(ontologyToolClient).evictTenant(1L);
    }
}
