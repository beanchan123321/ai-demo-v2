package com.aidemo.gateway.filter;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.URI;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

@DisplayName("GlobalLogFilter 审计服务标识解析")
class GlobalLogFilterServiceNameTest {

    @Test
    @DisplayName("优先使用路由逻辑服务名，而不是负载均衡后的实例 IP")
    void prefersLogicalRouteService() {
        assertEquals("admin-api", GlobalLogFilter.resolveServiceName(
                URI.create("lb://admin-api"), URI.create("http://172.30.0.24:8080")));
        assertEquals("monitor-service", GlobalLogFilter.resolveServiceName(
                URI.create("lb://monitor-service"), URI.create("http://10.244.0.120:8091")));
    }

    @Test
    @DisplayName("路由缺失时回退到实际目标主机")
    void fallsBackToRoutedHost() {
        assertEquals("172.30.0.24", GlobalLogFilter.resolveServiceName(
                null, URI.create("http://172.30.0.24:8080")));
    }

    @Test
    @DisplayName("两者都缺失时返回 null")
    void returnsNullWhenUnknown() {
        assertNull(GlobalLogFilter.resolveServiceName(null, null));
    }
}
