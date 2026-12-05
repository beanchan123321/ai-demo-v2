package com.aidemo.api.agent;

import com.aidemo.api.agent.client.AiGatewayClient;
import com.aidemo.api.agent.config.AgentPropertiesFixture;
import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.dto.QueryRewriteResult;
import com.aidemo.api.agent.dto.QueryRewriteResult.DomainIntent;
import com.aidemo.api.agent.service.AgentQueryRewriteService;
import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AgentQueryRewriteServiceTest {

    private static final String KB_QA_JSON = """
            {"rewrittenQuery":"查询员工张三的报销审批规范","domainIntent":"KB_QA","confidence":0.92,"ambiguous":false,"candidateOptions":[]}
            """;

    @Mock
    private AiGatewayClient aiGatewayClient;

    private AiAgentProperties properties;
    private AgentQueryRewriteService service;
    private String bizScene;

    @BeforeEach
    void setUp() {
        // 提示词模板、阈值与模型别名都在 application.yaml：必须按真实配置装配
        properties = AgentPropertiesFixture.fromApplicationYaml();
        properties.getIntent().setRewriteModelAliases(new ArrayList<>(List.of("intent-fast")));
        service = new AgentQueryRewriteService(aiGatewayClient, properties, new ObjectMapper());
        bizScene = properties.resolveIntentBizScene();
    }

    @Test
    void multiTurnCoreferenceShouldRewriteQuery() {
        when(aiGatewayClient.chat(eq(1L), anyString(), eq(bizScene), eq("intent-fast"),
                anyString(), anyString(), anyString()))
                .thenReturn(new AiGatewayClient.ChatResult("intent-fast", KB_QA_JSON, 20, 15));

        QueryRewriteResult res = service.rewrite(
                "sess-1",
                List.of("USER: 张三是研发部员工吗？", "ASSISTANT: 是的，张三属于研发部。"),
                "他的报销审批规范是什么？",
                1L, "trace-1");

        assertEquals("查询员工张三的报销审批规范", res.rewrittenQuery());
        assertEquals(DomainIntent.KB_QA, res.domainIntent());
        assertEquals(0.92, res.confidence());
        assertFalse(res.ambiguous());
        assertTrue(res.candidateOptions().isEmpty());
    }

    @Test
    void configuredGreetingShouldShortCircuitWithoutCallingModel() {
        properties.getIntent().setQuickGreetings(List.of("你好", "Hello"));

        QueryRewriteResult res = service.rewrite("sess-g", List.of(), "HELLO", 1L, "trace-g");

        assertEquals(DomainIntent.CHITCHAT, res.domainIntent());
        assertTrue(res.skipOntologyTools());
        verify(aiGatewayClient, never()).chat(anyLong(), anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString());
    }

    @Test
    void emptyGreetingConfigShouldRouteThroughModel() {
        assertTrue(properties.getIntent().getQuickGreetings().isEmpty(), "默认问候语集合必须为空，意图识别以模型为准");
        when(aiGatewayClient.chat(eq(1L), eq("trace-h"), eq(bizScene), eq("intent-fast"),
                anyString(), anyString(), anyString()))
                .thenReturn(new AiGatewayClient.ChatResult("intent-fast", """
                        {"rewrittenQuery":"你好","domainIntent":"CHITCHAT","confidence":0.9,"ambiguous":false,"candidateOptions":[]}
                        """, 5, 5));

        QueryRewriteResult res = service.rewrite("sess-h", List.of(), "你好", 1L, "trace-h");

        assertEquals(DomainIntent.CHITCHAT, res.domainIntent());
        verify(aiGatewayClient).chat(eq(1L), eq("trace-h"), eq(bizScene), eq("intent-fast"),
                anyString(), anyString(), anyString());
    }

    @Test
    void primaryModelFailureShouldFallBackToBackupAlias() {
        properties.getIntent().setRewriteModelAliases(new ArrayList<>(List.of("intent-primary", "intent-backup")));
        when(aiGatewayClient.chat(eq(1L), anyString(), anyString(), eq("intent-primary"),
                anyString(), anyString(), anyString()))
                .thenThrow(new BusinessException(502, "Gateway timeout"));
        when(aiGatewayClient.chat(eq(1L), anyString(), anyString(), eq("intent-backup"),
                anyString(), anyString(), anyString()))
                .thenReturn(new AiGatewayClient.ChatResult("intent-backup", KB_QA_JSON, 10, 10));

        QueryRewriteResult res = service.rewrite("sess-b", List.of("USER: 上一轮"), "他的报销规范呢", 1L, "trace-b");

        assertEquals(DomainIntent.KB_QA, res.domainIntent());
        assertEquals(0.92, res.confidence());
        verify(aiGatewayClient).chat(eq(1L), anyString(), anyString(), eq("intent-primary"),
                anyString(), anyString(), anyString());
        verify(aiGatewayClient).chat(eq(1L), anyString(), anyString(), eq("intent-backup"),
                anyString(), anyString(), anyString());
    }

    @Test
    void emptyModelResponseShouldFallBackToBackupAlias() {
        properties.getIntent().setRewriteModelAliases(new ArrayList<>(List.of("intent-primary", "intent-backup")));
        when(aiGatewayClient.chat(eq(1L), anyString(), anyString(), eq("intent-primary"),
                anyString(), anyString(), anyString()))
                .thenReturn(new AiGatewayClient.ChatResult("intent-primary", "   ", 0, 0));
        when(aiGatewayClient.chat(eq(1L), anyString(), anyString(), eq("intent-backup"),
                anyString(), anyString(), anyString()))
                .thenReturn(new AiGatewayClient.ChatResult("intent-backup", KB_QA_JSON, 10, 10));

        QueryRewriteResult res = service.rewrite("sess-e", List.of(), "报销规范", 1L, "trace-e");

        assertEquals(DomainIntent.KB_QA, res.domainIntent());
        verify(aiGatewayClient, times(2)).chat(anyLong(), anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString());
    }

    @Test
    void allModelsFailingShouldFallBackToRawQueryWithoutBlocking() {
        properties.getIntent().setRewriteModelAliases(new ArrayList<>(List.of("intent-a", "intent-b")));
        when(aiGatewayClient.chat(eq(1L), anyString(), anyString(), eq("intent-a"),
                anyString(), anyString(), anyString()))
                .thenThrow(new BusinessException(502, "Gateway timeout"));
        when(aiGatewayClient.chat(eq(1L), anyString(), anyString(), eq("intent-b"),
                anyString(), anyString(), anyString()))
                .thenThrow(new BusinessException(503, "Model unavailable"));

        QueryRewriteResult res = service.rewrite("sess-f", List.of("USER: 上一轮"), "查一下", 1L, "trace-f");

        assertEquals("查一下", res.rewrittenQuery());
        assertEquals(DomainIntent.AMBIGUOUS, res.domainIntent());
        assertFalse(res.ambiguous());
        assertEquals(1.0, res.confidence());
        assertFalse(res.skipOntologyTools());
    }

    @Test
    void emptyAliasChainShouldSkipModelAndFallBackExplicitly() {
        properties.getIntent().setRewriteModelAliases(new ArrayList<>());
        properties.setRewriteModelAlias("");

        QueryRewriteResult res = service.rewrite("sess-n", List.of(), "今天告警多吗", 1L, "trace-n");

        assertEquals("今天告警多吗", res.rewrittenQuery());
        assertEquals(DomainIntent.AMBIGUOUS, res.domainIntent());
        verify(aiGatewayClient, never()).chat(anyLong(), anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString());
    }

    @Test
    void promptTemplatesAndThresholdShouldComeFromConfiguration() {
        properties.getIntent().setRewriteSystemPrompt("SYS-PROMPT threshold={threshold}");
        properties.getIntent().setUserPromptWithHistoryTemplate("HISTORY<<{history}>>\nQUESTION<<{question}>>");
        properties.getIntent().setUserPromptWithoutHistoryTemplate("QUESTION<<{question}>>");
        when(aiGatewayClient.chat(eq(1L), eq("trace-p"), eq(bizScene), eq("intent-fast"),
                anyString(), anyString(), anyString()))
                .thenReturn(new AiGatewayClient.ChatResult("intent-fast", """
                        {"rewrittenQuery":"帮我处理张三账号","domainIntent":"AMBIGUOUS","confidence":0.55,"ambiguous":true,"candidateOptions":["停用张三账号","办理张三离职回收","多余第三项"]}
                        """, 15, 15));

        QueryRewriteResult res = service.rewrite("sess-p", List.of(), "帮我处理张三账号", 1L, "trace-p");

        ArgumentCaptor<String> systemCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> userCaptor = ArgumentCaptor.forClass(String.class);
        verify(aiGatewayClient).chat(eq(1L), eq("trace-p"), eq(bizScene), eq("intent-fast"),
                systemCaptor.capture(), userCaptor.capture(), anyString());
        assertEquals("SYS-PROMPT threshold=0.7", systemCaptor.getValue());
        assertEquals("QUESTION<<帮我处理张三账号>>", userCaptor.getValue());
        assertTrue(res.ambiguous());
        assertEquals(List.of("停用张三账号", "办理张三离职回收"), res.candidateOptions());
    }

    @Test
    void historyTemplateShouldOnlyApplyWhenHistoryExists() {
        properties.getIntent().setUserPromptWithHistoryTemplate("【历史对话】\n{history}\n\n【最新问题】\n{question}");
        properties.getIntent().setUserPromptWithoutHistoryTemplate("【最新问题】\n{question}");
        when(aiGatewayClient.chat(eq(1L), anyString(), eq(bizScene), eq("intent-fast"),
                anyString(), anyString(), anyString()))
                .thenReturn(new AiGatewayClient.ChatResult("intent-fast", KB_QA_JSON, 5, 5));

        service.rewrite("sess-t", List.of(), "报销规范", 1L, "trace-t");
        ArgumentCaptor<String> firstTurn = ArgumentCaptor.forClass(String.class);
        verify(aiGatewayClient).chat(eq(1L), eq("trace-t"), eq(bizScene), eq("intent-fast"),
                anyString(), firstTurn.capture(), anyString());
        assertFalse(firstTurn.getValue().contains("【历史对话】"));
        assertTrue(firstTurn.getValue().contains("【最新问题】"));

        service.rewrite("sess-t2", List.of("USER: 张三在研发部"), "他的报销规范", 1L, "trace-t2");
        ArgumentCaptor<String> withHistory = ArgumentCaptor.forClass(String.class);
        verify(aiGatewayClient).chat(eq(1L), eq("trace-t2"), eq(bizScene), eq("intent-fast"),
                anyString(), withHistory.capture(), anyString());
        assertTrue(withHistory.getValue().contains("【历史对话】"));
        assertTrue(withHistory.getValue().contains("USER: 张三在研发部"));
    }

    @Test
    void invalidJsonShouldFallBackToRawQuery() {
        when(aiGatewayClient.chat(eq(1L), anyString(), eq(bizScene), eq("intent-fast"),
                anyString(), anyString(), anyString()))
                .thenReturn(new AiGatewayClient.ChatResult("intent-fast", "not-json", 5, 5));

        QueryRewriteResult res = service.rewrite("sess-j", List.of(), "今天告警多吗", 1L, "trace-j");

        assertEquals("今天告警多吗", res.rewrittenQuery());
        assertEquals(DomainIntent.AMBIGUOUS, res.domainIntent());
        assertFalse(res.ambiguous());
        assertEquals(1.0, res.confidence());
    }

    @Test
    void blankQueryShouldFallBackWithoutCallingModel() {
        QueryRewriteResult res = service.rewrite("sess-blank", List.of(), "   ", 1L, "trace-blank");

        assertEquals("   ", res.rewrittenQuery());
        assertEquals(DomainIntent.AMBIGUOUS, res.domainIntent());
        verify(aiGatewayClient, never()).chat(anyLong(), anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString());
    }

    @Test
    void maxCandidateOptionsShouldComeFromConfiguration() {
        properties.getIntent().setMaxCandidateOptions(1);
        when(aiGatewayClient.chat(eq(1L), anyString(), eq(bizScene), eq("intent-fast"),
                anyString(), anyString(), anyString()))
                .thenReturn(new AiGatewayClient.ChatResult("intent-fast", """
                        {"rewrittenQuery":"帮我处理张三账号","domainIntent":"AMBIGUOUS","confidence":0.5,"ambiguous":true,"candidateOptions":["停用张三账号","办理离职回收","重置密码"]}
                        """, 10, 10));

        QueryRewriteResult res = service.rewrite("sess-max", List.of(), "帮我处理张三账号", 1L, "trace-max");

        assertEquals(List.of("停用张三账号"), res.candidateOptions(),
                "截断条数必须与 ai-agent.intent.max-candidate-options 一致");
    }

    @Test
    void missingSystemPromptShouldFailFastInsteadOfUsingJavaFallback() {
        properties.getIntent().setRewriteSystemPrompt("");

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> service.rewrite("sess-sys", List.of(), "今天告警多吗", 1L, "trace-sys"));

        assertTrue(ex.getMessage().contains("ai-agent.intent.rewrite-system-prompt"), ex.getMessage());
        verify(aiGatewayClient, never()).chat(anyLong(), anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString());
    }

    @Test
    void missingUserPromptTemplateShouldFailFast() {
        properties.getIntent().setUserPromptWithoutHistoryTemplate("");

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> service.rewrite("sess-user", List.of(), "今天告警多吗", 1L, "trace-user"));

        assertTrue(ex.getMessage().contains("ai-agent.intent.user-prompt"), ex.getMessage());
    }
}
