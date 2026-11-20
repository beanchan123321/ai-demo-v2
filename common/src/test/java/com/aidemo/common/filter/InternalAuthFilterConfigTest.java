//@AI-GEN:2026-11-10 [NEW] by [GLM] CHB internal-auth放行匹配语义单测（COD-AUTH-01：精确路径或目录前缀，防前缀超集匿名豁免）
package com.aidemo.common.filter;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InternalAuthFilterConfigTest {

    private static final List<String> ALLOW =
            List.of("/actuator", "/error", "/api/video-detection/alarms/receive");

    @Test
    void exactEntryItselfIsAllowed() {
        assertTrue(InternalAuthFilterConfig.pathAllowed("/actuator", ALLOW));
        assertTrue(InternalAuthFilterConfig.pathAllowed("/error", ALLOW));
        assertTrue(InternalAuthFilterConfig.pathAllowed("/api/video-detection/alarms/receive", ALLOW));
    }

    @Test
    void directorySubPathIsAllowed() {
        assertTrue(InternalAuthFilterConfig.pathAllowed("/actuator/health", ALLOW));
        assertTrue(InternalAuthFilterConfig.pathAllowed("/actuator/prometheus", ALLOW));
        assertTrue(InternalAuthFilterConfig.pathAllowed("/api/video-detection/alarms/receive/", ALLOW));
    }

    @Test
    void prefixSupersetIsRejected() {
        // 旧 startsWith 语义下的潜伏炸弹：前缀超集端点不再匿名放行
        assertFalse(InternalAuthFilterConfig.pathAllowed("/actuatorX", ALLOW));
        assertFalse(InternalAuthFilterConfig.pathAllowed("/actuator-admin", ALLOW));
        assertFalse(InternalAuthFilterConfig.pathAllowed("/api/video-detection/alarms/receiveXXX", ALLOW));
        assertFalse(InternalAuthFilterConfig.pathAllowed("/api/video-detection/alarms/receive2", ALLOW));
    }

    @Test
    void unrelatedPathsAreRejected() {
        assertFalse(InternalAuthFilterConfig.pathAllowed("/api/admin/users", ALLOW));
        assertFalse(InternalAuthFilterConfig.pathAllowed("/", ALLOW));
        assertFalse(InternalAuthFilterConfig.pathAllowed("", ALLOW));
    }

    @Test
    void trailingSlashEntryDoesNotDoubleSlash() {
        assertTrue(InternalAuthFilterConfig.pathAllowed("/actuator/health", List.of("/actuator/")));
        assertTrue(InternalAuthFilterConfig.pathAllowed("/actuator/", List.of("/actuator/")));
    }
}
