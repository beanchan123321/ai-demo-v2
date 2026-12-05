package com.aidemo.api.agent.client;

import com.aidemo.api.agent.config.TenantContext;
import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.entity.AiToolRegistry;
import com.aidemo.api.agent.mapper.AiToolRegistryMapper;
import com.aidemo.api.agent.service.AgentErrorMessages;
import com.aidemo.api.agent.service.ToolResponseCache;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 兼容门面测试：{@link OntologyToolClient} 只按工具编码查注册表，然后交给
 * {@link PlatformToolExecutor}，自身不再持有业务路径或请求体结构。
 */
@ExtendWith(MockitoExtension.class)
class OntologyToolClientTest {

    @Mock
    private AiToolRegistryMapper toolMapper;
    @Mock
    private PlatformToolExecutor toolExecutor;
    @Mock
    private ToolResponseCache toolResponseCache;

    @Test
    void executeResolvesToolFromRegistryAndDelegates() {
        AiToolRegistry tool = new AiToolRegistry();
        tool.setCode("ontology_preview_objects");
        tool.setSourceType("REST");
        when(toolMapper.findByCode("ontology_preview_objects")).thenReturn(tool);
        when(toolExecutor.executeWithOutcome(eq(tool), any(), any(), isNull(), eq("idem-1")))
                .thenReturn(new PlatformToolExecutor.ExecutionOutcome("{\"ok\":true}", false, false));

        OntologyToolClient client = newClient();
        TenantContext.Ctx ctx = new TenantContext.Ctx(1L, 100L, "bean", Set.of("kb:ontology:view"));
        String result = client.execute("ontology_preview_objects", Map.of("classCode", "User"), ctx, "idem-1");

        assertEquals("{\"ok\":true}", result);
    }

    @Test
    void executeUnknownToolReturnsStructuredErrorWithoutGuessingEndpoint() {
        when(toolMapper.findByCode("ghost_tool")).thenReturn(null);

        OntologyToolClient client = newClient();
        String result = client.execute("ghost_tool", Map.of(), ctx(), null);

        assertTrue(result.contains("UNAVAILABLE"));
        assertTrue(result.contains("ghost_tool"));
        assertTrue(result.contains("tool-not-registered"), "提示文案应来自配置，而不是 Java 字面量");
        verifyNoInteractions(toolExecutor);
    }

    @Test
    void evictTenantDelegatesToTenantScopedCache() {
        OntologyToolClient client = newClient();
        client.evictTenant(9L);
        verify(toolResponseCache).evictTenant(9L);
    }

    private OntologyToolClient newClient() {
        AiAgentProperties props = new AiAgentProperties();
        props.getErrorMessages().setToolNotRegistered("tool-not-registered: {tool}");
        return new OntologyToolClient(toolMapper, toolExecutor, toolResponseCache,
                new AgentErrorMessages(props), new ObjectMapper());
    }

    private static TenantContext.Ctx ctx() {
        return new TenantContext.Ctx(1L, 100L, "bean", Set.of("kb:ontology:view"));
    }
}
