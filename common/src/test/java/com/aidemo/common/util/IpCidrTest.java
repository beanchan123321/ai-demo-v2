//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB - SEC-018/N5 IpCidr 单元测试（IPv4 精确/CIDR 前缀、IPv6 字面、非法条目保守不匹配）
package com.aidemo.common.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("IpCidr 单元测试")
class IpCidrTest {

    @Test
    @DisplayName("IPv4 精确与 CIDR 前缀匹配")
    void ipv4ExactAndCidr() {
        assertTrue(IpCidr.matches(List.of("127.0.0.1"), "127.0.0.1"));
        assertFalse(IpCidr.matches(List.of("127.0.0.1"), "127.0.0.2"));
        assertTrue(IpCidr.matches(List.of("172.18.0.0/16"), "172.18.0.8"));
        assertTrue(IpCidr.matches(List.of("172.18.0.0/16"), "172.18.255.254"));
        assertFalse(IpCidr.matches(List.of("172.18.0.0/16"), "172.19.0.1"));
        assertTrue(IpCidr.matches(List.of("10.244.0.0/16"), "10.244.1.2"));
        assertFalse(IpCidr.matches(List.of("10.244.0.0/16"), "10.245.0.1"));
    }

    @Test
    @DisplayName("/0 与 /32 边界")
    void prefixBoundaries() {
        assertTrue(IpCidr.matches(List.of("0.0.0.0/0"), "203.0.113.7"), "/0 应匹配任意 IPv4");
        assertTrue(IpCidr.matches(List.of("192.168.1.29/32"), "192.168.1.29"));
        assertFalse(IpCidr.matches(List.of("192.168.1.29/32"), "192.168.1.30"));
    }

    @Test
    @DisplayName("多网段列表与空段跳过")
    void multipleEntriesAndBlanks() {
        List<String> list = List.of(" ", "10.0.0.0/8", "", "172.18.0.0/16");
        assertTrue(IpCidr.matches(list, "10.1.2.3"));
        assertTrue(IpCidr.matches(list, "172.18.3.4"));
        assertFalse(IpCidr.matches(list, "8.8.8.8"));
        assertFalse(IpCidr.matches((List<String>) null, "10.0.0.1"));
        assertFalse(IpCidr.matches(List.of("10.0.0.0/8"), null));
    }

    @Test
    @DisplayName("IPv6 条目不做前缀运算、按字面比较")
    void ipv6LiteralComparison() {
        assertTrue(IpCidr.matches(List.of("2001:db8::1"), "2001:db8::1"));
        assertFalse(IpCidr.matches(List.of("2001:db8::1"), "2001:db8::2"));
        // IPv6 网段条目退化为网络地址本身的主机匹配（不展开前缀）
        assertFalse(IpCidr.matches(List.of("2001:db8::/32"), "2001:db8::2"));
        assertTrue(IpCidr.matches(List.of("2001:db8::/32"), "2001:db8::"));
    }

    @Test
    @DisplayName("IPv4 与 IPv6 混合比较不匹配、非法条目一律不匹配且不抛异常")
    void crossFamilyAndMalformedEntries() {
        assertFalse(IpCidr.matches(List.of("172.18.0.0/16"), "2001:db8::1"));
        assertFalse(IpCidr.matches(List.of("2001:db8::1"), "172.18.0.8"));
        // 非法：前缀越界 / 坏 octet / 非数字前缀 —— 保守不匹配，不抛异常
        assertFalse(IpCidr.matches(List.of("172.18.0.0/33"), "172.18.0.8"));
        assertFalse(IpCidr.matches(List.of("999.1.1.1/8"), "999.1.1.1"));
        assertFalse(IpCidr.matches(List.of("10.0.0.0/abc"), "10.0.0.1"));
        // 非 IPv4 的任意串走字面比较：相等才命中（不影响 IPv4 安全语义）
        assertTrue(IpCidr.matches(List.of("not-an-ip"), "not-an-ip"));
        assertFalse(IpCidr.matches(List.of("not-an-ip"), "another-string"));
    }
}
