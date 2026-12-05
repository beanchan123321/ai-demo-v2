package com.aidemo.api.ontology;

import com.aidemo.api.ontology.client.OntologyDownstreamClient;
import com.aidemo.api.ontology.config.OntologyProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OntologyMaskingTest {

    private static OntologyDownstreamClient client() {
        return client(2, 2);
    }

    private static OntologyDownstreamClient client(int keepSegmentsV4, int keepSegmentsV6) {
        OntologyProperties properties = new OntologyProperties();
        properties.getMasking().getIp().setKeepSegmentsV4(keepSegmentsV4);
        properties.getMasking().getIp().setKeepSegmentsV6(keepSegmentsV6);
        return new OntologyDownstreamClient(properties);
    }

    @Test
    @DisplayName("IP 规则：IPv4 默认保留前两段，主机段掩码")
    void masksIpv4WithDefaultSegments() {
        Map<String, Object> masked = client().maskRow(Map.of("ip", "172.20.0.7"), List.of("IP"));

        assertEquals("172.20.*.*", masked.get("ip"));
    }

    @Test
    @DisplayName("IP 规则：IPv6 默认保留前两段，其余掩码")
    void masksIpv6WithDefaultSegments() {
        Map<String, Object> masked = client().maskRow(
                Map.of("ip", "2001:db8:85a3::8a2e:370:7334"), List.of("IP"));

        assertEquals("2001:db8:*:*:*:*:*:*", masked.get("ip"));
    }

    @Test
    @DisplayName("IP 规则：保留段数由配置驱动，改配置即可改变结果")
    void respectsConfigurableSegmentCounts() {
        Map<String, Object> masked = client(1, 1).maskRow(
                Map.of("ipv4", "10.1.2.3", "ipv6", "fe80::1"), List.of("IP"));

        assertEquals("10.*.*.*", masked.get("ipv4"));
        assertEquals("fe80:*:*:*:*:*:*:*", masked.get("ipv6"));
    }

    @Test
    @DisplayName("无 IP 规则且字段名与 IP 无关时，版本号等文本保持原值")
    void keepsVersionLikeTextWithoutIpRule() {
        Map<String, Object> masked = client().maskRow(
                Map.of("version", "1.2.3.4", "description", "客户端 1.2.3.4 版本"), List.of());

        assertEquals("1.2.3.4", masked.get("version"));
        assertEquals("客户端 1.2.3.4 版本", masked.get("description"));
    }

    @Test
    @DisplayName("IP 规则不误伤 MAC、时间与非 IPv4 数字串")
    void doesNotMaskNonIpText() {
        Map<String, Object> masked = client().maskRow(
                Map.of("mac", "aa:bb:cc:dd:ee:ff", "time", "12:34:56", "code", "999.1.1.1"),
                List.of("IP"));

        assertEquals("aa:bb:cc:dd:ee:ff", masked.get("mac"));
        assertEquals("12:34:56", masked.get("time"));
        assertEquals("999.1.1.1", masked.get("code"));
    }

    @Test
    @DisplayName("嵌套 Map / List 递归脱敏")
    void masksNestedStructures() {
        Map<String, Object> row = Map.of(
                "client", Map.of("ip", "192.168.1.20"),
                "events", List.of(Map.of("ip", "10.0.0.9"), Map.of("note", "1.1.1.1")));

        Map<String, Object> masked = client().maskRow(row, List.of("IP"));

        @SuppressWarnings("unchecked")
        Map<String, Object> client = (Map<String, Object>) masked.get("client");
        assertEquals("192.168.*.*", client.get("ip"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> events = (List<Map<String, Object>>) masked.get("events");
        assertEquals("10.0.*.*", events.get(0).get("ip"));
        assertEquals("1.1.*.*", events.get(1).get("note"));
    }

    @Test
    @DisplayName("null / 空串 / 非字符串值保持原样，不抛异常")
    void keepsNullOrNonStringValues() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("ip", "");
        row.put("count", 3);

        Map<String, Object> masked = client().maskRow(row, List.of("IP"));

        assertEquals("", masked.get("ip"));
        assertEquals(3, masked.get("count"));
        assertTrue(client().maskRow(null, List.of("IP")).isEmpty());
    }

    @Test
    @DisplayName("字段名明确为 IP 时即使规则缺失也兜底脱敏")
    void masksIpNamedFieldWithoutRule() {
        Map<String, Object> masked = client().maskRow(Map.of("login_ip", "172.16.5.6"), List.of());

        assertEquals("172.16.*.*", masked.get("login_ip"));
    }
}
