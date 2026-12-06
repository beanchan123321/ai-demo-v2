package com.aidemo.api.agent;

import com.aidemo.api.agent.dto.AgentDtos;
import com.aidemo.api.agent.entity.AiToolRegistry;
import com.aidemo.api.agent.mapper.AiToolRegistryMapper;
import com.aidemo.api.agent.service.AgentErrorMessages;
import com.aidemo.api.agent.service.ToolRegistryService;
import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ToolRegistryServiceTest {

    @Mock
    private AiToolRegistryMapper toolMapper;

    private ToolRegistryService service;
    private AiAgentProperties props;

    @BeforeEach
    void setUp() throws Exception {
        // 文案权威源是 application.yaml / Nacos，Java 侧不留默认副本，测试也从真实 YAML 取文案
        props = propertiesFromYaml();
        service = new ToolRegistryService(toolMapper, new SnowflakeIdGenerator(1, 1), new ObjectMapper(),
                new AgentErrorMessages(props), props, null);
    }

    private static AiAgentProperties propertiesFromYaml() throws Exception {
        StandardEnvironment environment = new StandardEnvironment();
        List<PropertySource<?>> sources =
                new YamlPropertySourceLoader().load("application", new ClassPathResource("application.yaml"));
        sources.forEach(source -> environment.getPropertySources().addLast(source));
        return Binder.get(environment)
                .bind("ai-agent", Bindable.of(AiAgentProperties.class))
                .orElseThrow(() -> new IllegalStateException("ai-agent 配置绑定失败"));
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
                "{\"keyword\": {{keyword}}}",
                "READ", "user:view", "User", true);

        AiToolRegistry saved = service.save(req);
        assertEquals("custom_user_query", saved.getCode());
        verify(toolMapper).insertRestTool(any());
        verify(toolMapper).insertRestTool(argThat(t ->
                "{\"keyword\": {{keyword}}}".equals(t.getRequestBodyTemplate())));
    }

    @Test
    void save_unlistedService_rejectedForSsrf() {
        AgentDtos.ToolSaveReq req = new AgentDtos.ToolSaveReq(
                null, "evil_tool", "恶意工具", "SSRF测试",
                "169.254.169.254", "GET", "/api/meta", null, null, "READ", null, null, true);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.save(req));
        assertTrue(ex.getMessage().contains("白名单"));
    }

    @Test
    void save_builtinOntologyTool_rejected() {
        AgentDtos.ToolSaveReq req = new AgentDtos.ToolSaveReq(
                1L, "ontology_preview_objects", "篡改本体工具", "desc",
                "ontology-service", "POST", "/api/ontology/preview", null, null, "READ", null, null, true);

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
                "admin-api", "POST", "/api/admin/user/status", null, null,
                "READ", "user:status", "User", true);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.save(req));
        assertTrue(ex.getMessage().contains("不允许降级"));
    }

    @Test
    void save_invalidSchemaJson_rejected() {
        AgentDtos.ToolSaveReq req = new AgentDtos.ToolSaveReq(
                null, "bad_schema_tool", "坏Schema", "desc",
                "admin-api", "POST", "/api/admin/user/detail", "{not-json", null,
                "READ", null, null, true);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.save(req));
        assertTrue(ex.getMessage().contains("JSON"));
    }

    @Test
    void save_invalidRequestBodyTemplate_rejected() {
        AgentDtos.ToolSaveReq req = new AgentDtos.ToolSaveReq(
                null, "bad_template_tool", "坏模板", "desc",
                "admin-api", "POST", "/api/admin/user/detail", null, "{not-json",
                "READ", null, null, true);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.save(req));
        assertTrue(ex.getMessage().contains("requestBodyTemplate"));
    }

    @Test
    void save_nonObjectRequestBodyTemplate_rejected() {
        AgentDtos.ToolSaveReq req = new AgentDtos.ToolSaveReq(
                null, "array_template_tool", "数组模板", "desc",
                "admin-api", "POST", "/api/admin/user/detail", null, "[{{rest}}]",
                "READ", null, null, true);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.save(req));
        assertTrue(ex.getMessage().contains("JSON 对象"));
    }

    @Test
    @DisplayName("风险等级白名单来自配置：默认词表外的取值被拒绝")
    void save_riskLevelOutsideConfiguredWhitelist_rejected() {
        AgentDtos.ToolSaveReq req = new AgentDtos.ToolSaveReq(
                null, "legacy_risk_tool", "旧词表工具", "desc",
                "admin-api", "POST", "/api/admin/user/detail", null, null,
                "WRITE", null, null, true);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.save(req));
        assertTrue(ex.getMessage().contains("风险等级"));
    }

    @Test
    @DisplayName("风险等级白名单来自配置：配置追加取值后无需改代码即可写入")
    void save_riskLevelAddedByConfiguration_accepted() {
        props.getToolGovernance().setAllowedToolRiskLevels(List.of("READ", "MEDIUM", "HIGH", "WRITE"));
        when(toolMapper.findByCode("write_risk_tool")).thenReturn(null);
        when(toolMapper.findById(anyLong())).thenAnswer(inv -> {
            AiToolRegistry t = new AiToolRegistry();
            t.setId(inv.getArgument(0));
            t.setCode("write_risk_tool");
            t.setRiskLevel("WRITE");
            return t;
        });

        AgentDtos.ToolSaveReq req = new AgentDtos.ToolSaveReq(
                null, "write_risk_tool", "写风险工具", "desc",
                "admin-api", "POST", "/api/admin/user/detail", null, null,
                "WRITE", null, null, true);

        AiToolRegistry saved = service.save(req);
        assertEquals("WRITE", saved.getRiskLevel());
    }
}
