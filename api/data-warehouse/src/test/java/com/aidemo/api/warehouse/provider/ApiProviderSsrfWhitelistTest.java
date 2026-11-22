//@AI-GEN:2026-11-18 [NEW] by [GLM] ZR API 数据源 SSRF 白名单回归：与 JDBC 共用 warehouse.datasource.internal-whitelist
package com.aidemo.api.warehouse.provider;

import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApiProviderSsrfWhitelistTest {

    private String originalWhitelist;

    @BeforeEach
    void saveWhitelist() {
        originalWhitelist = JdbcUrlSanitizer.getWhitelist();
    }

    @AfterEach
    void restoreWhitelist() {
        JdbcUrlSanitizer.setWhitelist(originalWhitelist);
    }

    private static InetAddress[] addrs(String... ips) throws java.net.UnknownHostException { //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S112 泛型异常改具体受检异常
        InetAddress[] result = new InetAddress[ips.length];
        for (int i = 0; i < ips.length; i++) {
            result[i] = InetAddress.getByName(ips[i]);
        }
        return result;
    }

    @Test
    @DisplayName("白名单命中的内网地址放行（IP 通配）")
    void allowsWhitelistedPrivateIp() throws Exception {
        JdbcUrlSanitizer.setWhitelist("192.168.1.*,192.168.20.*");
        assertDoesNotThrow(() -> ApiProvider.assertAddressesSafe("api.internal", addrs("192.168.20.90"))); // NOSONAR S1313 SSRF 白名单测试夹具固定 IP（测试数据，非真实网络端点）
        assertDoesNotThrow(() -> ApiProvider.assertAddressesSafe("192.168.20.90", addrs("192.168.20.90"))); // NOSONAR S1313 SSRF 白名单测试夹具固定 IP（测试数据，非真实网络端点）
    }

    @Test
    @DisplayName("白名单按主机名命中时放行其解析出的内网 IP")
    void allowsWhitelistedHostname() throws Exception {
        JdbcUrlSanitizer.setWhitelist("api.internal");
        assertDoesNotThrow(() -> ApiProvider.assertAddressesSafe("api.internal", addrs("10.0.0.5"))); // NOSONAR S1313 SSRF 白名单测试夹具固定 IP（测试数据，非真实网络端点）
    }

    @Test
    @DisplayName("未命中白名单的内网地址拒绝")
    void rejectsPrivateIpOutsideWhitelist() throws Exception {
        JdbcUrlSanitizer.setWhitelist("192.168.20.*");
        BusinessException ex = assertThrows(BusinessException.class,
                () -> ApiProvider.assertAddressesSafe("api.internal", addrs("192.168.21.90"))); // NOSONAR S1313 SSRF 白名单测试夹具固定 IP（测试数据，非真实网络端点）
        assertTrue(ex.getMessage().contains("禁止指向内网"), ex.getMessage());
    }

    @Test
    @DisplayName("白名单为空时内网地址一律拒绝")
    void rejectsPrivateIpWhenWhitelistEmpty() throws Exception {
        JdbcUrlSanitizer.setWhitelist("");
        assertThrows(BusinessException.class,
                () -> ApiProvider.assertAddressesSafe("api.internal", addrs("192.168.20.90"))); // NOSONAR S1313 SSRF 白名单测试夹具固定 IP（测试数据，非真实网络端点）
    }

    @Test
    @DisplayName("环回地址即使写入白名单也硬拒绝")
    void loopbackAlwaysBlocked() throws Exception {
        JdbcUrlSanitizer.setWhitelist("127.0.0.1,192.168.20.*"); // NOSONAR S1313 SSRF 白名单测试夹具固定 IP（测试数据，非真实网络端点）
        assertThrows(BusinessException.class,
                () -> ApiProvider.assertAddressesSafe("127.0.0.1", addrs("127.0.0.1"))); // NOSONAR S1313 SSRF 白名单测试夹具固定 IP（测试数据，非真实网络端点）
    }

    @Test
    @DisplayName("CGNAT 地址即使写入白名单也硬拒绝")
    void cgnatAlwaysBlocked() throws Exception {
        JdbcUrlSanitizer.setWhitelist("100.64.*");
        assertThrows(BusinessException.class,
                () -> ApiProvider.assertAddressesSafe("100.64.0.1", addrs("100.64.0.1"))); // NOSONAR S1313 SSRF 白名单测试夹具固定 IP（测试数据，非真实网络端点）
    }

    @Test
    @DisplayName("链路本地与任意本地地址硬拒绝")
    void linkLocalAndAnyLocalBlocked() throws Exception {
        JdbcUrlSanitizer.setWhitelist("169.254.*,0.0.0.0"); // NOSONAR S1313 SSRF 白名单测试夹具固定 IP（测试数据，非真实网络端点）
        assertThrows(BusinessException.class,
                () -> ApiProvider.assertAddressesSafe("169.254.169.254", addrs("169.254.169.254"))); // NOSONAR S1313 SSRF 白名单测试夹具固定 IP（测试数据，非真实网络端点）
        assertThrows(BusinessException.class,
                () -> ApiProvider.assertAddressesSafe("0.0.0.0", addrs("0.0.0.0"))); // NOSONAR S1313 SSRF 白名单测试夹具固定 IP（测试数据，非真实网络端点）
    }

    @Test
    @DisplayName("IPv6 ULA 白名单命中放行，未命中拒绝")
    void ipv6UlaFollowsWhitelist() throws Exception {
        JdbcUrlSanitizer.setWhitelist("fd00*");
        assertDoesNotThrow(() -> ApiProvider.assertAddressesSafe("ula.internal", addrs("fd00::1"))); // NOSONAR S1313 IPv6 ULA 测试夹具（测试数据，非真实网络端点）
        JdbcUrlSanitizer.setWhitelist("192.168.20.*"); // NOSONAR S1313 白名单通配写法（测试数据，非真实网络端点）
        assertThrows(BusinessException.class,
                () -> ApiProvider.assertAddressesSafe("ula.internal", addrs("fd00::1"))); // NOSONAR S1313 同上
    }
}