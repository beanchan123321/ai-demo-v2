//@AI-GEN:2026-11-15 [NEW] by [GLM] CHB ClientIpUtil trusted-walk 与 InetAddress null 守卫回归测试（COD-LOG-IP 口径对齐 common ServletRequestUtil）
package com.aidemo.gateway.filter;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;

import java.net.InetSocketAddress;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("ClientIpUtil 客户端 IP 解析（trusted-walk 口径）")
class ClientIpUtilTest {

    private static final List<String> TRUSTED = List.of("172.18.0.0/16", "127.0.0.1");

    @Test
    @DisplayName("直连方不可信：无论携带何种 XFF 都返回 TCP 对端地址（防伪造）")
    void untrustedPeerIgnoresForwardedHeaders() {
        ServerHttpRequest request = MockServerHttpRequest.get("/api/x")
                .remoteAddress(new InetSocketAddress("203.0.113.9", 12345))
                .header("X-Forwarded-For", "1.1.1.1")
                .build();
        assertEquals("203.0.113.9", ClientIpUtil.resolveClientIp(request, TRUSTED));
    }

    @Test
    @DisplayName("可信直连 + XFF 链：自右向左 trusted-walk，第一个不可信跳点即客户端")
    void trustedWalkReturnsFirstUntrustedHopFromRight() {
        // 旧实现取最左段会记成 1.1.1.1（直连方可伪造）；对齐 common 后应记 198.51.100.7
        ServerHttpRequest request = MockServerHttpRequest.get("/api/x")
                .remoteAddress(new InetSocketAddress("172.18.0.5", 80))
                .header("X-Forwarded-For", "1.1.1.1, 198.51.100.7")
                .build();
        assertEquals("198.51.100.7", ClientIpUtil.resolveClientIp(request, TRUSTED));
    }

    @Test
    @DisplayName("可信直连 + 全可信链：保守回退 TCP 对端地址")
    void fullyTrustedChainFallsBackToRemote() {
        ServerHttpRequest request = MockServerHttpRequest.get("/api/x")
                .remoteAddress(new InetSocketAddress("172.18.0.5", 80))
                .header("X-Forwarded-For", "172.18.0.9")
                .build();
        assertEquals("172.18.0.5", ClientIpUtil.resolveClientIp(request, TRUSTED));
    }

    @Test
    @DisplayName("可信直连 + 无 XFF：回退 X-Real-IP（njet 部署形态）")
    void trustedPeerFallsBackToRealIp() {
        ServerHttpRequest request = MockServerHttpRequest.get("/api/x")
                .remoteAddress(new InetSocketAddress("172.18.0.5", 80))
                .header("X-Real-IP", "203.0.113.77")
                .build();
        assertEquals("203.0.113.77", ClientIpUtil.resolveClientIp(request, TRUSTED));
    }

    @Test
    @DisplayName("未解析的 InetSocketAddress（getAddress()==null）：回退 hostString，不得 NPE")
    void unresolvedRemoteAddressMustNotNpe() {
        ServerHttpRequest request = MockServerHttpRequest.get("/api/x")
                .remoteAddress(InetSocketAddress.createUnresolved("proxy.local", 8080))
                .header("X-Forwarded-For", "1.1.1.1")
                .build();
        assertEquals("proxy.local", ClientIpUtil.resolveClientIp(request, TRUSTED));
    }

    @Test
    @DisplayName("isTrustedProxy 委托 common IpCidr：精确与 CIDR 命中、非法条目不匹配")
    void isTrustedProxyDelegatesToCommonIpCidr() {
        assertTrue(ClientIpUtil.isTrustedProxy(TRUSTED, "127.0.0.1"));
        assertTrue(ClientIpUtil.isTrustedProxy(TRUSTED, "172.18.3.9"));
        assertFalse(ClientIpUtil.isTrustedProxy(TRUSTED, "203.0.113.9"));
        assertFalse(ClientIpUtil.isTrustedProxy(TRUSTED, "172.18.999.1"));
        assertFalse(ClientIpUtil.isTrustedProxy(null, "127.0.0.1"));
        assertFalse(ClientIpUtil.isTrustedProxy(TRUSTED, null));
    }
}
