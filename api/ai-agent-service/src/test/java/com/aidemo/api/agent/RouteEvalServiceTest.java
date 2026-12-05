package com.aidemo.api.agent;

import com.aidemo.api.agent.client.AiGatewayClient;
import com.aidemo.api.agent.config.AgentPropertiesFixture;
import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.entity.AiAgent;
import com.aidemo.api.agent.entity.AiRouteEvalCase;
import com.aidemo.api.agent.entity.AiRouteEvalRun;
import com.aidemo.api.agent.entity.AiSkill;
import com.aidemo.api.agent.mapper.AiAgentMapper;
import com.aidemo.api.agent.mapper.AiRouteEvalMapper;
import com.aidemo.api.agent.mapper.AiSkillMapper;
import com.aidemo.api.agent.service.AgentErrorMessages;
import com.aidemo.api.agent.service.RouteEvalService;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 路由评测的配置化回归：场景、模型别名、提示词模板与目录渲染都必须来自配置，
 * Java 侧不再保留评测话术。
 */
@ExtendWith(MockitoExtension.class)
class RouteEvalServiceTest {

    private static final String ANSWER_JSON = """
            {"agentCode":"dw-data-specialist","skillCode":"dataset-field-explain"}
            """;

    @Mock
    private AiRouteEvalMapper evalMapper;
    @Mock
    private AiAgentMapper agentMapper;
    @Mock
    private AiSkillMapper skillMapper;
    @Mock
    private AiGatewayClient aiGatewayClient;

    private AiAgentProperties properties;
    private RouteEvalService service;

    @BeforeEach
    void setUp() {
        properties = AgentPropertiesFixture.fromApplicationYaml();
        service = new RouteEvalService(evalMapper, agentMapper, skillMapper, aiGatewayClient,
                new SnowflakeIdGenerator(1L, 1L), new ObjectMapper(), new AgentErrorMessages(properties),
                properties);
    }

    @Test
    void evalShouldUseConfiguredBizSceneAliasAndRenderedCatalog() {
        AiRouteEvalCase evalCase = new AiRouteEvalCase();
        evalCase.setId(10L);
        evalCase.setQuestion("这个字段是什么意思");
        evalCase.setExpectedAgentCode("dw-data-specialist");
        evalCase.setExpectedSkillCode("dataset-field-explain");

        when(evalMapper.listCases(anyLong(), eq(true))).thenReturn(List.of(evalCase));
        when(agentMapper.listEnabledSpecialists(anyLong())).thenReturn(List.of(
                agent("dw-data-specialist", "数仓与数据集专家"),
                agent("admin-ops-specialist", "账号与权限专家")));
        when(skillMapper.list(anyLong(), any(), eq("PUBLISHED"))).thenReturn(List.of(
                skill("dataset-field-explain", "解释数据集字段含义")));
        when(aiGatewayClient.chat(anyLong(), anyString(), anyString(), anyString(), anyString(),
                anyString(), anyString()))
                .thenReturn(new AiGatewayClient.ChatResult("intent-fast", ANSWER_JSON, 30, 20));

        AiRouteEvalRun run = service.runEval();

        ArgumentCaptor<String> systemPrompt = ArgumentCaptor.forClass(String.class);
        verify(aiGatewayClient).chat(eq(1L), anyString(),
                eq(properties.resolveRouteEvalBizScene()),
                eq(properties.resolveRouteEvalModelAlias()),
                systemPrompt.capture(), eq("这个字段是什么意思"), anyString());

        String rendered = systemPrompt.getValue();
        assertTrue(rendered.contains("- dw-data-specialist: 数仓与数据集专家"), rendered);
        assertTrue(rendered.contains("- admin-ops-specialist: 账号与权限专家"), rendered);
        assertTrue(rendered.contains("- dataset-field-explain: 解释数据集字段含义"), rendered);
        assertTrue(rendered.indexOf("- dw-data-specialist") < rendered.indexOf("- dataset-field-explain"),
                "Agent 目录与 Skill 目录必须渲染到各自的占位符位置");

        assertEquals(1, run.getTotalCases());
        assertEquals(new BigDecimal("1.0000"), run.getAgentAccuracy());
        assertEquals(new BigDecimal("1.0000"), run.getSkillAccuracy());
        verify(evalMapper).insertRun(any(AiRouteEvalRun.class));
    }

    @Test
    void evalShouldHonorOverriddenSceneAndAlias() {
        properties.getRouteEval().setBizScene("custom-route-scene");
        properties.getRouteEval().setModelAlias("custom-route-model");

        AiRouteEvalCase evalCase = new AiRouteEvalCase();
        evalCase.setId(11L);
        evalCase.setQuestion("谁能管账号");
        evalCase.setExpectedAgentCode("dw-data-specialist");

        when(evalMapper.listCases(anyLong(), eq(true))).thenReturn(List.of(evalCase));
        when(agentMapper.listEnabledSpecialists(anyLong())).thenReturn(List.of());
        when(skillMapper.list(anyLong(), any(), eq("PUBLISHED"))).thenReturn(List.of());
        when(aiGatewayClient.chat(anyLong(), anyString(), anyString(), anyString(), anyString(),
                anyString(), anyString()))
                .thenReturn(new AiGatewayClient.ChatResult("custom-route-model", ANSWER_JSON, 10, 10));

        service.runEval();

        verify(aiGatewayClient).chat(eq(1L), anyString(), eq("custom-route-scene"),
                eq("custom-route-model"), anyString(), anyString(), anyString());
    }

    @Test
    void missingTemplateShouldFailFastInsteadOfUsingJavaPrompt() {
        properties.getRouteEval().setSystemPromptTemplate("");

        AiRouteEvalCase evalCase = new AiRouteEvalCase();
        evalCase.setId(12L);
        evalCase.setQuestion("随便问问");
        evalCase.setExpectedAgentCode("dw-data-specialist");

        when(evalMapper.listCases(anyLong(), eq(true))).thenReturn(List.of(evalCase));
        when(agentMapper.listEnabledSpecialists(anyLong())).thenReturn(List.of());
        when(skillMapper.list(anyLong(), any(), eq("PUBLISHED"))).thenReturn(List.of());

        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> service.runEval());

        assertTrue(ex.getMessage().contains("ai-agent.route-eval.system-prompt-template"), ex.getMessage());
    }

    private static AiAgent agent(String code, String description) {
        AiAgent agent = new AiAgent();
        agent.setCode(code);
        agent.setDescription(description);
        return agent;
    }

    private static AiSkill skill(String code, String description) {
        AiSkill skill = new AiSkill();
        skill.setCode(code);
        skill.setDescription(description);
        return skill;
    }
}
