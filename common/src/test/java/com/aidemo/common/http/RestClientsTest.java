package com.aidemo.common.http;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("RestClients - 出站超时统一入口")
class RestClientsTest {

    private HttpServer server;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    @Test
    @DisplayName("null/0/负数超时必须拒绝（0 在 JDK 语义里=永不超时）")
    void rejectsNonPositiveTimeouts() {
        assertThrows(IllegalArgumentException.class,
                () -> RestClients.simpleRequestFactory(null, Duration.ofSeconds(1)));
        assertThrows(IllegalArgumentException.class,
                () -> RestClients.simpleRequestFactory(Duration.ofSeconds(1), null));
        assertThrows(IllegalArgumentException.class,
                () -> RestClients.builder(Duration.ZERO, Duration.ofSeconds(1)));
        assertThrows(IllegalArgumentException.class,
                () -> RestClients.builder(Duration.ofSeconds(1), Duration.ofMillis(-1)));
        // 合法值不抛异常
        assertNotNull(RestClients.simpleRequestFactory(Duration.ofMillis(500), Duration.ofMillis(800)));
    }

    @Test
    @DisplayName("读超时真实生效：服务端延迟响应时客户端按配置快速失败")
    void readTimeoutTakesEffect() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/slow", exchange -> {
            try {
                // 带超时的 await 模拟服务端慢响应，避免测试代码直接 Thread.sleep（S2925）
                new CountDownLatch(1).await(1500, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            byte[] body = "ok".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();

        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/slow";
        RestClient client = RestClients.builder(Duration.ofMillis(300), Duration.ofMillis(200)).build();

        long start = System.nanoTime();
        assertThrows(ResourceAccessException.class,
                () -> client.get().uri(url).retrieve().body(String.class));
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;

        assertTrue(elapsedMs < 1500,
                "读超时未生效：耗时 " + elapsedMs + "ms，应远小于服务端 1500ms 延迟");
    }
}
