package com.aidemo.api.agent;

import com.aidemo.api.agent.dto.AgentDtos;
import com.aidemo.api.agent.entity.AiToolRegistry;
import com.aidemo.api.agent.mapper.AiToolRegistryMapper;
import com.aidemo.api.agent.service.ToolRegistryService;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ToolRegistryServiceTest {

    @Mock
    private AiToolRegistryMapper toolMapper;

    private ToolRegistryService service;

    @BeforeEach
    void setUp() {
        service = new ToolRegistryService(toolMapper, new SnowflakeIdGenerator(1, 1), new ObjectMapper());
    }

    @Test
    void save_createRestTool_succeeds() {
        when(toolMapper.findByCode("custom_user_query")).thenReturn(null);
        when(toolMapper.findById(anyLong())).thenAnswer(inv -> {
            AiToolRegistry t = new AiToolRegistry();
            t.setId(inv.getArgument(0));
            t.setCode("custom_user_query");
            t.setSourceType("REST");
            return t;
        });

        AgentDtos.ToolSaveReq req = new AgentDtos.ToolSaveReq(
                null, "custom_user_query", "自定义用户查询", "查询用户信息",
                "admin-api", "POST", "/api/admin/user/page",
                "{\"type\":\"object\",\"properties\":{\"keyword\":{\"type\":\"string\"}}}",
                "READ", "user:view", "User", true);

        AiToolRegistry saved = service.save(req);
        assertEquals("custom_user_query", saved.getCode());
        verify(toolMapper).insertRestTool(any());
    }

    @Test
    void save_unlistedService_rejectedForSsrf() {
        AgentDtos.ToolSaveReq req = new AgentDtos.ToolSaveReq(
                null, "evil_tool", "恶意工具", "SSRF测试",
                "169.254.169.254", "GET", "/api/meta", null, "READ", null, null, true);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.save(req));
        assertTrue(ex.getMessage().contains("白名单"));
    }

    @Test
    void save_builtinOntologyTool_rejected() {
        AgentDtos.ToolSaveReq req = new AgentDtos.ToolSaveReq(
                1L, "ontology_preview_objects", "篡改本体工具", "desc",
                "ontology-service", "POST", "/api/ontology/preview", null, "READ", null, null, true);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.save(req));
        assertTrue(ex.getMessage().contains("内置本体工具"));
    }

    @Test
    void save_downgradeHighRisk_rejected() {
        AiToolRegistry existing = new AiToolRegistry();
        existing.setId(100L);
        existing.setCode("admin_user_toggle_status");
        existing.setSourceType("REST");
        existing.setRiskLevel("HIGH");
        when(toolMapper.findById(100L)).thenReturn(existing);

        AgentDtos.ToolSaveReq req = new AgentDtos.ToolSaveReq(
                100L, "admin_user_toggle_status", "启停用户", "desc",
                "admin-api", "POST", "/api/admin/user/status", null, "READ", "user:status", "User", true);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.save(req));
        assertTrue(ex.getMessage().contains("不允许降级"));
    }

    @Test
    void save_invalidSchemaJson_rejected() {
        AgentDtos.ToolSaveReq req = new AgentDtos.ToolSaveReq(
                null, "bad_schema_tool", "坏Schema", "desc",
                "admin-api", "POST", "/api/admin/user/detail", "{not-json", "READ", null, null, true);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.save(req));
        assertTrue(ex.getMessage().contains("JSON"));
    }
}
