//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB - N16 可信代理门控单测：可信对端采信 X-Real-IP、不可信对端忽略头、IPv4 CIDR 匹配边界
package com.aidemo.api.auth.support;

import com.aidemo.api.auth.config.ClientIpProperties;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

/**
 * N16 TrustedClientIpResolver 单元测试。
 */
@ExtendWith(MockitoExtension.class)
class TrustedClientIpResolverTest {

    @Mock private HttpServletRequest request;

    //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S1450：@BeforeEach 装配的被测对象按测试生命周期判为局部变量模式，JUnit 标准写法保留字段（跨 @Test 复用），误报豁免
    @SuppressWarnings("java:S1450") // JUnit @BeforeEach 装配 + 跨 @Test 复用为标准测试写法，Sonar 按每测生命周期判误报
    private ClientIpProperties properties;
    private TrustedClientIpResolver resolver;

    @BeforeEach
    void setUp() {
        properties = new ClientIpProperties();
        resolver = new TrustedClientIpResolver(properties);
    }

    private void stubRequest(String remoteAddr, String realIp) {
        lenient().when(request.getRemoteAddr()).thenReturn(remoteAddr);
        lenient().when(request.getHeader("X-Real-IP")).thenReturn(realIp);
    }

    @Test
    @DisplayName("网关调用（对端=内网可信代理）→ 采信 X-Real-IP")
    void shouldTrustRealIpFromTrustedProxy() {
        stubRequest("172.18.0.8", "10.10.1.55");
        assertEquals("10.10.1.55", resolver.resolve(request));
    }

    @Test
    @DisplayName("直连伪造（对端=公网不可信）→ 忽略 X-Real-IP，用 remoteAddr")
    void shouldIgnoreRealIpFromUntrustedPeer() {
        stubRequest("100.64.9.9", "1.2.3.4");
        assertEquals("100.64.9.9", resolver.resolve(request));
    }

    @Test
    @DisplayName("loopback 对端可信（本机联调直连 8083 属正常路径）")
    void shouldTrustLoopbackPeer() {
        stubRequest("127.0.0.1", "192.168.31.77");
        assertEquals("192.168.31.77", resolver.resolve(request));
    }

    @Test
    @DisplayName("无 X-Real-IP 头 → 回退 remoteAddr")
    void shouldFallbackToRemoteAddrWithoutHeader() {
        stubRequest("192.168.1.26", null);
        assertEquals("192.168.1.26", resolver.resolve(request));
    }

    @Test
    @DisplayName("X-Real-IP 为 unknown/空白 → 回退 remoteAddr")
    void shouldFallbackWhenHeaderUnknown() {
        stubRequest("10.0.0.2", "unknown");
        assertEquals("10.0.0.2", resolver.resolve(request));
        stubRequest("10.0.0.2", "  ");
        assertEquals("10.0.0.2", resolver.resolve(request));
    }

    @Test
    @DisplayName("X-Real-IP 多段 → 取第一段")
    void shouldTakeFirstSegmentOfChain() {
        stubRequest("172.16.0.9", "10.10.1.55, 172.16.0.9");
        assertEquals("10.10.1.55", resolver.resolve(request));
    }

    @Test
    @DisplayName("IPv4 CIDR 匹配：默认组 loopback+RFC1918 边界")
    void shouldMatchDefaultTrustedRanges() {
        assertTrue(resolver.isTrustedProxy("127.0.0.1"));
        assertTrue(resolver.isTrustedProxy("10.255.255.255"));
        assertTrue(resolver.isTrustedProxy("172.16.0.0"));
        assertTrue(resolver.isTrustedProxy("172.31.255.255"));
        assertTrue(resolver.isTrustedProxy("192.168.0.0"));
        assertTrue(resolver.isTrustedProxy("192.168.255.255"));
        assertFalse(resolver.isTrustedProxy("172.32.0.1"));
        assertFalse(resolver.isTrustedProxy("11.0.0.1"));
        assertFalse(resolver.isTrustedProxy("8.8.8.8"));
    }

    @Test
    @DisplayName("IPv6 精确匹配支持，IPv6 CIDR 不支持")
    void shouldHandleIpv6ExactOnly() {
        assertTrue(resolver.isTrustedProxy("::1"));
        assertFalse(resolver.isTrustedProxy("fe80::1"));
    }

    @Test
    @DisplayName("非法输入 → 不可信")
    void shouldRejectInvalidInput() {
        assertFalse(resolver.isTrustedProxy(null));
        assertFalse(resolver.isTrustedProxy("  "));
        assertNull(resolver.resolve(null));
    }
}
