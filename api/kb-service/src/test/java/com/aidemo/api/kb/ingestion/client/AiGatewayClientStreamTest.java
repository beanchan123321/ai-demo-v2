package com.aidemo.api.kb.ingestion.client;

import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.common.exception.BusinessException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AiGatewayClient.streamChat 行为测试：守卫 S3776 重构后的 SSE 解析、错误状态码与边界行。
 */
class AiGatewayClientStreamTest {

    private HttpServer server;
    private AiGatewayClient client;
    private volatile int status = 200;
    private volatile String body = "";

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/ai/v1/chat/stream", exchange -> {
            exchange.getRequestBody().readAllBytes();
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
            exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();
        IngestionProperties properties = new IngestionProperties();
        properties.getAiGateway().setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        client = new AiGatewayClient(properties, "");
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    void shouldDispatchOnlyNonEmptyDataPayloads() {
        body = "event: delta\ndata: hello\n\ndata: world\n\ndata:\n: keepalive\n";
        List<String> deltas = new ArrayList<>();

        client.streamChat(1L, "kb", "logic", "sys", "user", 0.1, deltas::add);

        assertEquals(List.of("hello", "world"), deltas);
    }

    @Test
    void shouldThrowBusinessExceptionOnErrorStatus() {
        status = 502;
        body = "gateway down";

        BusinessException ex = assertThrows(BusinessException.class,
                () -> client.streamChat(1L, "kb", "logic", "sys", "user", 0.1, d -> { }));

        assertEquals(502, ex.getCode());
        assertTrue(ex.getMessage().contains("HTTP 502"));
    }

    @Test
    void shouldEmitNothingWhenStreamHasNoDataLines() {
        body = "event: ping\n: keepalive\n";
        List<String> deltas = new ArrayList<>();

        client.streamChat(1L, "kb", "logic", "sys", "user", 0.1, deltas::add);

        assertTrue(deltas.isEmpty());
    }
}
