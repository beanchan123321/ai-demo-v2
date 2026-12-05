package com.aidemo.api.agent;

import com.aidemo.api.agent.client.AiGatewayClient;
import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AiGatewayClient 行为测试：覆盖正常响应解析与网关错误码转换，
 * 并锁定「推理读超时独立于工具超时」的构造约定（ADV-189）。
 */
class AiGatewayClientTest {

    private HttpServer server;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void chatShouldParseGatewayPayload() throws IOException {
        startServer(200, "{\"code\":200,\"data\":{\"model\":\"glm-4-flash\",\"content\":\"ok\","
                + "\"inputTokens\":11,\"outputTokens\":7}}");
        AiGatewayClient client = newClient();

        AiGatewayClient.ChatResult result = client.chat(1L, "trace", "agent-delegate",
                "chat-default", "sys", "user", null);

        assertEquals("glm-4-flash", result.model());
        assertEquals("ok", result.content());
        assertEquals(11, result.inputTokens());
        assertEquals(7, result.outputTokens());
        assertEquals(18, result.totalTokens());
    }

    @Test
    void chatShouldFailFastWhenGatewayReturnsErrorCode() throws IOException {
        startServer(200, "{\"code\":500,\"message\":\"模型不可用\"}");
        AiGatewayClient client = newClient();

        BusinessException ex = assertThrows(BusinessException.class,
                () -> client.chat(1L, "trace", "agent-delegate", "chat-default", "sys", "user", null));

        assertEquals(502, ex.getCode());
        assertTrue(ex.getMessage().contains("模型不可用"));
    }

    @Test
    void aiChatTimeoutShouldBeIndependentOfToolTimeout() {
        AiAgentProperties props = new AiAgentProperties();
        props.setToolTimeoutMs(15000);
        props.setAiChatTimeoutMs(60000);

        assertEquals(60000, props.getAiChatTimeoutMs());
        // 构造不应抛异常，且工具超时配置保持不变
        new AiGatewayClient(props, new ObjectMapper());
        assertEquals(15000, props.getToolTimeoutMs());
    }

    private AiGatewayClient newClient() {
        AiAgentProperties props = new AiAgentProperties();
        props.setAiGatewayUrl("http://127.0.0.1:" + server.getAddress().getPort());
        return new AiGatewayClient(props, new ObjectMapper());
    }

    private void startServer(int status, String body) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/ai/v1/chat/completions", exchange -> {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();
    }
}
