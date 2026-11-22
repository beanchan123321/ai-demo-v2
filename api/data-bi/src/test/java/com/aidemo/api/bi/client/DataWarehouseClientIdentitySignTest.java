//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S112：throws Exception 收窄为 GeneralSecurityException
package com.aidemo.api.bi.client;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.ClientHttpRequest;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.client.RestClient;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * DataWarehouseClient 出站身份头签名测试（等保 B2-A3 配套）
 *
 * <p>下游 identityHeaderGuardFilter 对携带 X-Operator-Id/X-User-Id 但缺
 * X-User-Ts/X-User-Sig 签名的请求一律 401（生产 2026-11-04 BI 看板全挂的根因）。
 * 本测试锁定：转发身份头必须补签、subject 优先 X-Operator-Id（与守卫一致）、
 * 显式 set 的身份头同样被签、匿名请求不签、令牌缺失剥离身份头降级。
 */
@DisplayName("DataWarehouseClient - 出站身份头补签")
class DataWarehouseClientIdentitySignTest {

    private static final String INTERNAL_TOKEN = "unit-test-internal-token";

    /** 捕获出站请求，返回 200 以便调用方正常完成 */
    private HttpRequest captured;

    /** 生产同一拦截器 + 捕获桩工厂：只验证拦截器行为，不发起真实网络调用 */
    private RestClient newStubClient(String internalToken) {
        ClientHttpRequestFactory capturingFactory = (uri, httpMethod) -> {
            MockClientHttpRequest request = new MockClientHttpRequest(httpMethod, uri);
            request.setResponse(new MockClientHttpResponse(
                    "{\"code\":200,\"message\":\"ok\",\"data\":{},\"success\":true}".getBytes(StandardCharsets.UTF_8),
                    HttpStatus.OK));
            captured = request;
            return request;
        };
        return RestClient.builder()
                .baseUrl("http://data-warehouse:9087")
                .requestInterceptor(DataWarehouseClient.identityInterceptor(internalToken))
                .requestFactory(capturingFactory)
                .build();
    }

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    @DisplayName("转发身份头时必须补签 X-User-Ts/X-User-Sig")
    void forwardsAndSignsIdentityHeaders() throws Exception {
        MockHttpServletRequest inbound = new MockHttpServletRequest();
        inbound.addHeader("X-User-Id", "42");
        inbound.addHeader("X-Operator-Id", "42");
        inbound.addHeader("X-Operator-Name", "admin");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(inbound));

        newStubClient(INTERNAL_TOKEN).get().uri("/api/warehouse/ai/datasets/fields?id=1").retrieve().body(String.class);

        assertNotNull(captured.getHeaders().getFirst("X-User-Sig"), "缺签名头必被下游守卫 401");
        String ts = captured.getHeaders().getFirst("X-User-Ts");
        assertNotNull(ts);
        assertEquals("42", captured.getHeaders().getFirst("X-User-Id"));
        assertEquals("admin", captured.getHeaders().getFirst("X-Operator-Name"));
        assertEquals(expectedSig("42", ts, INTERNAL_TOKEN), captured.getHeaders().getFirst("X-User-Sig"));
    }

    @Test
    @DisplayName("subject 与守卫一致：优先 X-Operator-Id")
    void prefersOperatorIdAsSubject() throws Exception {
        MockHttpServletRequest inbound = new MockHttpServletRequest();
        inbound.addHeader("X-User-Id", "7");
        inbound.addHeader("X-Operator-Id", "99");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(inbound));

        newStubClient(INTERNAL_TOKEN).get().uri("/api/warehouse/ai/datasets/fields?id=1").retrieve().body(String.class);

        String ts = captured.getHeaders().getFirst("X-User-Ts");
        assertEquals(expectedSig("99", ts, INTERNAL_TOKEN), captured.getHeaders().getFirst("X-User-Sig"));
    }

    @Test
    @DisplayName("无入站上下文时显式 set 的 X-User-Id 也必须被签（看板主路径）")
    void signsExplicitHeaderWithoutInboundContext() throws Exception {
        // 不设置 RequestContextHolder：复刻 executeChartDataQuery 显式 h.set("X-User-Id") 的路径
        Map<String, Object> body = new HashMap<>(Map.of(
                "datasetId", "123", "xAxis", "[]", "yAxis", "[]", "resultCount", 200));

        newStubClient(INTERNAL_TOKEN).post()
                .uri("/api/warehouse/chart/data")
                .headers(h -> h.set("X-User-Id", "42"))
                .body(body)
                .retrieve()
                .body(String.class);

        assertNotNull(captured.getHeaders().getFirst("X-User-Sig"), "看板主路径必须补签");
        String ts = captured.getHeaders().getFirst("X-User-Ts");
        assertEquals(expectedSig("42", ts, INTERNAL_TOKEN), captured.getHeaders().getFirst("X-User-Sig"));
    }

    @Test
    @DisplayName("匿名请求不产生签名头")
    void anonymousRequestNotSigned() {
        newStubClient(INTERNAL_TOKEN).get().uri("/api/warehouse/ai/datasets/fields?id=1").retrieve().body(String.class);

        assertNull(captured.getHeaders().getFirst("X-User-Sig"));
        assertNull(captured.getHeaders().getFirst("X-User-Ts"));
        assertNull(captured.getHeaders().getFirst("X-User-Id"));
    }

    @Test
    @DisplayName("令牌缺失：剥离身份头降级为匿名，避免下游守卫必然 401")
    void blankTokenStripsIdentityHeaders() {
        MockHttpServletRequest inbound = new MockHttpServletRequest();
        inbound.addHeader("X-User-Id", "42");
        inbound.addHeader("X-Operator-Name", "admin");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(inbound));

        newStubClient("").get().uri("/api/warehouse/ai/datasets/fields?id=1").retrieve().body(String.class);

        assertNull(captured.getHeaders().getFirst("X-User-Id"));
        assertNull(captured.getHeaders().getFirst("X-Operator-Name"));
        assertNull(captured.getHeaders().getFirst("X-User-Sig"));
    }

    private static String expectedSig(String subject, String ts, String token) throws java.security.GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(token.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(
                mac.doFinal((subject + ":" + ts).getBytes(StandardCharsets.UTF_8)));
    }
}
