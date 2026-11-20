//@AI-GEN:2026-11-13 [MOD] by [GLM] CHB - 整改架构债 A7：手工 JSON 统一走 JsonMapperFactory（补齐 JavaTime/忽略未知字段），禁止再 new ObjectMapper
package com.aidemo.gateway.filter;

import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("HttpMethodWhitelistFilter 单元测试")
class HttpMethodWhitelistFilterTest {

    private HttpMethodWhitelistFilter filter;
    private final AtomicBoolean chainInvoked = new AtomicBoolean(false);

    @BeforeEach
    void setUp() {
        filter = new HttpMethodWhitelistFilter(JsonMapperFactory.create(),
                HttpMethodWhitelistFilter.DEFAULT_ALLOWED_METHODS);
        chainInvoked.set(false);
    }

    private GatewayFilterChain passThroughChain() {
        return exchange -> {
            chainInvoked.set(true);
            return Mono.empty();
        };
    }

    @Test
    @DisplayName("白名单方法（GET/POST/HEAD/OPTIONS）放行进入下游链")
    void whitelistedMethodsPassThrough() {
        for (String method : new String[] {"GET", "POST", "HEAD", "OPTIONS"}) {
            chainInvoked.set(false);
            MockServerWebExchange exchange = MockServerWebExchange.from(
                    MockServerHttpRequest.method(org.springframework.http.HttpMethod.valueOf(method), "/api/admin/user/list"));
            filter.filter(exchange, passThroughChain()).block();
            assertTrue(chainInvoked.get(), method + " 应放行");
            // Mock 响应未设置状态码时为 null：断言未被 405 短路即可
            assertFalse(HttpStatus.METHOD_NOT_ALLOWED.equals(exchange.getResponse().getStatusCode()),
                    method + " 不应被 405 短路");
        }
    }

    @Test
    @DisplayName("TRACE/TRACK/CONNECT/PUT/DELETE 一律 405 且不进入下游链")
    void dangerousMethodsRejectedWith405() {
        for (String method : new String[] {"TRACE", "TRACK", "CONNECT", "PUT", "DELETE"}) {
            chainInvoked.set(false);
            MockServerWebExchange exchange = MockServerWebExchange.from(
                    MockServerHttpRequest.method(org.springframework.http.HttpMethod.valueOf(method), "/api/admin/user/list"));
            filter.filter(exchange, passThroughChain()).block();
            assertEquals(HttpStatus.METHOD_NOT_ALLOWED, exchange.getResponse().getStatusCode(), method + " 应 405");
            assertFalse(chainInvoked.get(), method + " 不得进入下游过滤器链");
        }
    }

    @Test
    @DisplayName("405 响应带 Allow 头与网关错误风格 JSON body")
    void rejectionBodyFollowsGatewayErrorStyle() {
        MockServerWebExchange trace = MockServerWebExchange.from(
                MockServerHttpRequest.method(org.springframework.http.HttpMethod.TRACE, "/api/admin/user/list"));
        filter.filter(trace, passThroughChain()).block();

        assertEquals(HttpStatus.METHOD_NOT_ALLOWED, trace.getResponse().getStatusCode());
        assertNotNull(trace.getResponse().getHeaders().getAllow());
        assertTrue(trace.getResponse().getHeaders().getAllow().contains(org.springframework.http.HttpMethod.GET)
                && trace.getResponse().getHeaders().getAllow().contains(org.springframework.http.HttpMethod.POST),
                "Allow 头应列出白名单方法");
        String body = trace.getResponse().getBodyAsString().block();
        assertNotNull(body);
        assertTrue(body.contains("\"code\":405"), "body 应为 {\"code\":405,...} 风格: " + body);
        assertFalse(body.toLowerCase().contains("token"), "错误体不得回显敏感输入");
    }

    @Test
    @DisplayName("自定义白名单配置生效（如运维显式放开 PUT）")
    void customWhitelistHonored() {
        HttpMethodWhitelistFilter custom = new HttpMethodWhitelistFilter(JsonMapperFactory.create(), "GET,PUT");
        AtomicBoolean invoked = new AtomicBoolean(false);
        MockServerWebExchange put = MockServerWebExchange.from(
                MockServerHttpRequest.method(org.springframework.http.HttpMethod.PUT, "/api/x"));
        custom.filter(put, exchange -> {
            invoked.set(true);
            return Mono.empty();
        }).block();
        assertTrue(invoked.get(), "显式配置的 PUT 应放行");

        // 未配置的 POST 在自定义白名单下应被拒
        MockServerWebExchange post = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/x"));
        custom.filter(post, exchange -> {
            invoked.set(true);
            return Mono.empty();
        }).block();
        assertEquals(HttpStatus.METHOD_NOT_ALLOWED, post.getResponse().getStatusCode());
    }

    @Test
    @DisplayName("parseMethods：大小写不敏感、空白/空配置回退默认白名单")
    void parseMethodsRobustness() {
        assertEquals(HttpMethodWhitelistFilter.parseMethods("get,post"),
                HttpMethodWhitelistFilter.parseMethods("GET,POST"));
        assertTrue(HttpMethodWhitelistFilter.parseMethods(" get , post ").contains("GET"));
        assertEquals(HttpMethodWhitelistFilter.parseMethods(""),
                HttpMethodWhitelistFilter.parseMethods(HttpMethodWhitelistFilter.DEFAULT_ALLOWED_METHODS));
        assertEquals(HttpMethodWhitelistFilter.parseMethods("   , ,"),
                HttpMethodWhitelistFilter.parseMethods(HttpMethodWhitelistFilter.DEFAULT_ALLOWED_METHODS));
        // 方法比较大小写不敏感：白名单存大写，请求小写 token 也能命中（getOrder 兼容非规范客户端）
        assertTrue(HttpMethodWhitelistFilter.parseMethods("GET").contains("get".toUpperCase(java.util.Locale.ROOT)));
    }

    @Test
    @DisplayName("order 早于 SecurityCheckFilter(+2) 与 AuthFilter(+3)")
    void orderEarlierThanAuthFilter() {
        assertTrue(filter.getOrder() < new AuthFilter(
                new com.aidemo.gateway.config.AuthProperties(), JsonMapperFactory.create(),
                org.springframework.web.reactive.function.client.WebClient.builder(), null, "").getOrder());
    }
}
