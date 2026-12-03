package com.aidemo.api.agent;

import com.aidemo.api.agent.client.AiGatewayClient;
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

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AgentQueryRewriteServiceTest {

    @Mock
    private AiGatewayClient aiGatewayClient;

    private AgentQueryRewriteService service;

    @BeforeEach
    void setUp() {
        service = new AgentQueryRewriteService(aiGatewayClient, new AiAgentProperties(), new ObjectMapper());
    }

    @Test
    void multiTurnCoreferenceShouldRewriteQuery() {
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-query-rewrite"), eq("intent-fast"),
                anyString(), anyString(), anyString()))
                .thenReturn(new AiGatewayClient.ChatResult("intent-fast", """
                        {"rewrittenQuery":"查询员工张三的报销审批规范","domainIntent":"KB_QA","confidence":0.92,"ambiguous":false,"candidateOptions":[]}
                        """, 20, 15));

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
    void firstTurnEmptyHistoryShouldAvoidHistoryBlockAndHandleSimpleGreetingFast() {
        // 1. 简单问候直接快速放行，无需调用网关
        QueryRewriteResult greeting = service.rewrite("sess-2", List.of(), "你好", 1L, "trace-2");
        assertEquals(DomainIntent.CHITCHAT, greeting.domainIntent());
        assertTrue(greeting.skipOntologyTools());
        verify(aiGatewayClient, never()).chat(any(Long.class), anyString(), anyString(), anyString(), anyString(), anyString(), anyString());

        // 2. 首轮完整指令不应拼接【历史对话】
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-query-rewrite"), eq("intent-fast"),
                anyString(), anyString(), anyString()))
                .thenReturn(new AiGatewayClient.ChatResult("intent-fast", """
                        {"rewrittenQuery":"帮我处理张三账号","domainIntent":"AMBIGUOUS","confidence":0.55,"ambiguous":true,"candidateOptions":["停用张三账号","办理张三离职回收","多余第三项"]}
                        """, 15, 15));

        QueryRewriteResult res = service.rewrite("sess-3", List.of(), "帮我处理张三账号", 1L, "trace-3");
        ArgumentCaptor<String> userPromptCaptor = ArgumentCaptor.forClass(String.class);
        verify(aiGatewayClient).chat(eq(1L), eq("trace-3"), eq("agent-query-rewrite"), eq("intent-fast"),
                anyString(), userPromptCaptor.capture(), anyString());
        assertFalse(userPromptCaptor.getValue().contains("【历史对话】"));
        assertTrue(res.ambiguous());
        assertEquals(List.of("停用张三账号", "办理张三离职回收"), res.candidateOptions());
    }

    @Test
    void gatewayTimeoutOrInvalidJsonShouldFallbackToRawQuery() {
        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-query-rewrite"), eq("intent-fast"),
                anyString(), anyString(), anyString()))
                .thenThrow(new BusinessException(502, "Gateway timeout"));

        QueryRewriteResult timeoutRes = service.rewrite("sess-4", List.of("USER: 上一轮"), "查一下", 1L, "trace-4");
        assertEquals("查一下", timeoutRes.rewrittenQuery());
        assertFalse(timeoutRes.ambiguous());
        assertEquals(1.0, timeoutRes.confidence());

        when(aiGatewayClient.chat(eq(1L), anyString(), eq("agent-query-rewrite"), eq("intent-fast"),
                anyString(), anyString(), anyString()))
                .thenReturn(new AiGatewayClient.ChatResult("intent-fast", "not-json", 5, 5));

        QueryRewriteResult badJsonRes = service.rewrite("sess-5", List.of(), "今天告警多吗", 1L, "trace-5");
        assertEquals("今天告警多吗", badJsonRes.rewrittenQuery());
        assertFalse(badJsonRes.ambiguous());
        assertEquals(1.0, badJsonRes.confidence());
    }
}
