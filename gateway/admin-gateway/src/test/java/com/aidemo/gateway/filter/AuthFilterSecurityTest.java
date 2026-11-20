//@AI-GEN:2026-11-13 [MOD] by [GLM] CHB - 整改架构债 A7：手工 JSON 统一走 JsonMapperFactory（补齐 JavaTime/忽略未知字段），禁止再 new ObjectMapper
//@AI-GEN:2026-11-15 [MOD] by [GLM] CHB - 鉴权 fail-closed 回归：/check 响应缺 code 缺 userId 一律 401（COD-AUTH-01）；exchange 属性写入身份
package com.aidemo.gateway.filter;

import com.aidemo.gateway.config.AuthProperties;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpHeaders;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 【等保2.0 B4-4】网关鉴权回归集：身份头伪造 / 白名单前缀绕过 / 未登录兜底。
 *
 * <p>这些断言守护的是"外部请求不得自带身份"这一前提：下游服务（ServletRequestUtil）
 * 完全信任 X-User-Id 等头做数据权限，一旦网关漏剥离，白名单路径就能伪造任意用户。
 * 用例不发起真实 HTTP 调用，只校验放行前请求头状态与拒绝响应状态码。
 */
class AuthFilterSecurityTest {

    private static final String INTERNAL_TOKEN = "test-internal-token";

    private AuthFilter authFilter;
    private final AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();

    @BeforeEach
    void setUp() {
        AuthProperties properties = new AuthProperties();
        authFilter = new AuthFilter(properties, JsonMapperFactory.create(), WebClient.builder(), null, INTERNAL_TOKEN);
        forwarded.set(null);
    }

    private GatewayFilterChain captureChain() {
        return exchange -> {
            forwarded.set(exchange);
            return Mono.empty();
        };
    }

    private void assertRejected(MockServerWebExchange exchange, HttpStatus expected) {
        authFilter.filter(exchange, captureChain()).block();
        assertEquals(expected, exchange.getResponse().getStatusCode());
        assertNull(forwarded.get(), "被拒绝的请求不应进入下游过滤器链");
    }

    @Test
    @DisplayName("白名单路径也必须剥离外部伪造的身份头")
    void shouldStripForgedIdentityHeadersOnWhitelistPath() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/admin/user/login")
                        .header("X-User-Id", "1")
                        .header("X-Operator-Id", "1")
                        .header("X-Username", "admin")
                        .header("X-Operator-Name", "admin")
                        .header("X-User-Ts", "1700000000")
                        .header("X-User-Sig", "deadbeef")
                        .header("X-Forwarded-For", "10.0.0.9"));

        authFilter.filter(exchange, captureChain()).block();

        ServerWebExchange passed = forwarded.get();
        assertNotNull(passed, "白名单路径应放行");
        assertNull(passed.getRequest().getHeaders().getFirst("X-User-Id"));
        assertNull(passed.getRequest().getHeaders().getFirst("X-Operator-Id"));
        assertNull(passed.getRequest().getHeaders().getFirst("X-Username"));
        assertNull(passed.getRequest().getHeaders().getFirst("X-Operator-Name"));
        assertNull(passed.getRequest().getHeaders().getFirst("X-User-Ts"));
        assertNull(passed.getRequest().getHeaders().getFirst("X-User-Sig"));
    }

    @Test
    @DisplayName("X-User-Sig 伪造：身份头在入口即被清空，下游拿不到任何签名材料")
    void shouldNotTrustClientSuppliedSignature() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/admin/user/captcha")
                        .header("X-User-Id", "1024")
                        .header("X-User-Ts", String.valueOf(System.currentTimeMillis() / 1000))
                        .header("X-User-Sig", "0123456789abcdef0123456789abcdef"));

        authFilter.filter(exchange, captureChain()).block();

        ServerWebExchange passed = forwarded.get();
        assertNotNull(passed);
        assertNull(passed.getRequest().getHeaders().getFirst("X-User-Id"));
        assertNull(passed.getRequest().getHeaders().getFirst("X-User-Sig"));
    }

    @Test
    @DisplayName("非白名单路径无 token：直接 401，不进入下游")
    void shouldRejectMissingToken() {
        assertRejected(MockServerWebExchange.from(MockServerHttpRequest.get("/api/admin/user/list")),
                HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("Bearer 后为空串：401，不得当作已认证")
    void shouldRejectBlankBearerToken() {
        assertRejected(MockServerWebExchange.from(
                        MockServerHttpRequest.get("/api/admin/user/list").header("Authorization", "Bearer ")),
                HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("非 Bearer 认证头：401")
    void shouldRejectNonBearerScheme() {
        assertRejected(MockServerWebExchange.from(
                        MockServerHttpRequest.get("/api/admin/user/list").header("Authorization", "Basic YTpi")),
                HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("白名单前缀绕过：/api/admin/user/loginAttack 不等于 /login，须拦截")
    void shouldNotWhitelistPrefixedPath() {
        assertRejected(MockServerWebExchange.from(MockServerHttpRequest.post("/api/admin/user/loginAttack")),
                HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("路径穿越：编码后的点段必须被还原并判为可疑，避免命中 /login 白名单")
    void shouldRejectEncodedTraversalPath() {
        assertRejected(MockServerWebExchange.from(
                        MockServerHttpRequest.post("/api/admin/user/login/%2e%2e/list")),
                HttpStatus.BAD_REQUEST);
    }

    @Test
    @DisplayName("路径规范化：双斜杠 / 反斜杠 / 点段 / 双重编码都判为可疑")
    void shouldFlagSuspiciousPathPatterns() {
        // MockServerHttpRequest 会在构造时归一化 "//" 与 "../"，故直接校验判定函数
        assertTrue(AuthFilter.isSuspiciousPath("/api/admin/user//list"));
        assertTrue(AuthFilter.isSuspiciousPath("/api/admin\\user\\list"));
        assertTrue(AuthFilter.isSuspiciousPath("/api/admin/user/./list"));
        assertTrue(AuthFilter.isSuspiciousPath("/api/admin/user/../list"));
        assertFalse(AuthFilter.isSuspiciousPath("/api/admin/user/list"));
        assertFalse(AuthFilter.isSuspiciousPath("/api/admin/user/login"));
    }

    @Test
    @DisplayName("路径解码：%2e%2e 与 %252e 双重编码都要还原成 ..")
    void shouldDecodeRepeatedly() {
        assertEquals("..", AuthFilter.decodePath("%2e%2e"));
        assertEquals("..", AuthFilter.decodePath("%252e%252e"));
        assertEquals("/api/admin/user/login/../list",
                AuthFilter.decodePath("/api/admin/user/login/%2e%2e/list"));
    }

    @Test
    @DisplayName("favicon 等静态白名单命中后放行，其余未登录请求不放行")
    void shouldAllowFaviconButNotArbitraryStatic() {
        MockServerWebExchange favicon = MockServerWebExchange.from(MockServerHttpRequest.get("/favicon.ico"));
        authFilter.filter(favicon, captureChain()).block();
        assertNotNull(forwarded.get());

        forwarded.set(null);
        assertRejected(MockServerWebExchange.from(MockServerHttpRequest.get("/doc.html")),
                HttpStatus.UNAUTHORIZED);
    }

    // ==================== 2026-11-15 fail-closed 回归（COD-AUTH-01）====================

    /**
     * 构造以 stub 响应回放 /check 应答的 AuthFilter：exchangeFunction 直接返回给定 JSON，
     * 不发起真实 HTTP（AuthFilter 构造器设置的 clientConnector 在 exchangeFunction 存在时被忽略）。
     */
    private AuthFilter authFilterRespondingWith(String checkResponseJson) {
        WebClient.Builder stubBuilder = WebClient.builder().exchangeFunction(request ->
                Mono.just(org.springframework.web.reactive.function.client.ClientResponse
                        .create(HttpStatus.OK)
                        .header("Content-Type", "application/json")
                        .body(checkResponseJson)
                        .build()));
        return new AuthFilter(new AuthProperties(), JsonMapperFactory.create(), stubBuilder, null, INTERNAL_TOKEN);
    }

    @Test
    @DisplayName("fail-closed：/check 响应缺 code 字段不得默认放行，必须 401")
    void shouldRejectCheckResponseWithoutCode() {
        AuthFilter stubbed = authFilterRespondingWith("{\"data\":{\"userId\":1,\"username\":\"admin\"}}");
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/admin/user/list")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer token-x"));
        stubbed.filter(exchange, captureChain()).block();
        assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode(),
                "缺 code 的 /check 响应必须 401");
        assertNull(forwarded.get(), "鉴权失败的请求不得进入下游过滤器链");
    }

    @Test
    @DisplayName("fail-closed：code=200 但缺 data.userId 不得放行，必须 401")
    void shouldRejectSuccessResponseWithoutUserId() {
        AuthFilter stubbed = authFilterRespondingWith(
                "{\"code\":200,\"message\":\"ok\",\"data\":{\"username\":\"admin\"}}");
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/admin/user/list")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer token-x"));
        stubbed.filter(exchange, captureChain()).block();
        assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode(),
                "code=200 但缺 userId 必须 401");
        assertNull(forwarded.get(), "无可信身份不得放行转发");
    }

    @Test
    @DisplayName("code=200 且含 userId：放行并回写身份头 + exchange 身份属性（限流唯一来源）")
    void shouldForwardWhenUserIdPresentAndExposeIdentityAttribute() {
        AuthFilter stubbed = authFilterRespondingWith(
                "{\"code\":200,\"message\":\"ok\",\"data\":{\"userId\":42,\"username\":\"admin\"}}");
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/admin/user/list")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer token-x"));
        stubbed.filter(exchange, captureChain()).block();

        ServerWebExchange passed = forwarded.get();
        assertNotNull(passed, "合法鉴权应放行");
        // 注：capture chain 为空实现不设置响应状态，此处只校验放行与身份写入
        assertEquals("42", passed.getRequest().getHeaders().getFirst("X-User-Id"),
                "身份头应回写校验结果");
        assertEquals("42", passed.getAttribute(AuthFilter.AUTH_USER_ID_ATTR),
                "exchange 身份属性应写入（限流键唯一可信来源）");
        assertNotNull(passed.getRequest().getHeaders().getFirst("X-User-Sig"),
                "身份签名头应回写");
    }
}
