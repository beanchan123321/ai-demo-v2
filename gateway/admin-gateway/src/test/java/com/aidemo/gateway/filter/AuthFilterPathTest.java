//@AI-GEN:2026-11-15 [NEW] by [GLM] CHB AuthFilter.isSuspiciousPath 段参数消除/编码穿越回归测试（COD-INPUT-01）
package com.aidemo.gateway.filter;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 【2026-11-15 FIX】{@link AuthFilter#isSuspiciousPath} 静态判定回归集：
 * 点段、Tomcat 分号路径参数变体（..;jsessionid=xxx）、百分号编码还原、
 * 双斜杠与反斜杠必须全部判可疑；正常业务路径必须放行。
 */
@DisplayName("AuthFilter.isSuspiciousPath 路径规范化判定")
class AuthFilterPathTest {

    @Test
    @DisplayName("../ 点段目录穿越必须判可疑")
    void mustFlagDotDotSegments() {
        assertTrue(AuthFilter.isSuspiciousPath("/api/admin/user/../user/list"),
                "../ 点段必须判可疑");
        assertTrue(AuthFilter.isSuspiciousPath("../"),
                "根相对 ../ 必须判可疑");
        assertTrue(AuthFilter.isSuspiciousPath("/.."),
                "/.. 必须判可疑");
        assertTrue(AuthFilter.isSuspiciousPath("/api/admin/./list"),
                "./ 点段必须判可疑");
    }

    @Test
    @DisplayName("..;jsessionid=x 分号路径参数变体必须判可疑（Tomcat 参数消除）")
    void mustFlagTomcatParamTraversal() {
        assertTrue(AuthFilter.isSuspiciousPath("/api/admin/user/list/..;jsessionid=x"),
                "..;jsessionid=x 段（截断后为 ..）必须判可疑");
        assertTrue(AuthFilter.isSuspiciousPath("/api/admin/user/..;/secret"),
                "..; 段必须判可疑");
        assertTrue(AuthFilter.isSuspiciousPath("/api/admin/user/.;jsessionid=x/list"),
                ".;jsessionid=x 段（截断后为 .）必须判可疑");
    }

    @Test
    @DisplayName("%2e%2e 解码还原后必须判可疑（含双重编码 %252e%252e）")
    void mustFlagDecodedDotDot() {
        assertEquals("..", AuthFilter.decodePath("%2e%2e"),
                "%2e%2e 解码后应为 ..");
        assertTrue(AuthFilter.isSuspiciousPath(AuthFilter.decodePath("/api/admin/user/%2e%2e/list")),
                "%2e%2e 解码还原后的 .. 段必须判可疑");
        assertTrue(AuthFilter.isSuspiciousPath(AuthFilter.decodePath("/api/admin/user/%252e%252e/list")),
                "%252e%252e 双重编码还原后的 .. 段必须判可疑");
    }

    @Test
    @DisplayName("// 与 \\\\ 必须判可疑")
    void mustFlagDoubleSlashAndBackslash() {
        assertTrue(AuthFilter.isSuspiciousPath("/api/admin/user//list"),
                "// 必须判可疑");
        assertTrue(AuthFilter.isSuspiciousPath("//api/admin/user/list"),
                "前导 // 必须判可疑");
        assertTrue(AuthFilter.isSuspiciousPath("/api/admin\\user\\list"),
                "反斜杠必须判可疑");
        assertTrue(AuthFilter.isSuspiciousPath("/api/admin/user/list\\..\\secret"),
                "反斜杠点段必须判可疑");
    }

    @Test
    @DisplayName("正常业务路径必须放行")
    void mustAllowNormalPaths() {
        assertFalse(AuthFilter.isSuspiciousPath("/api/admin/user/list"),
                "正常路径必须放行");
        assertFalse(AuthFilter.isSuspiciousPath("/api/admin/user/login"),
                "登录路径必须放行");
        assertFalse(AuthFilter.isSuspiciousPath("/api/terminal-monitoring/alarmAnalysis/overview"),
                "正常多段路径必须放行");
        assertFalse(AuthFilter.isSuspiciousPath("/.well-known/assetlinks.json"),
                "点前缀合法目录（.well-known）不是点段，必须放行");
        assertFalse(AuthFilter.isSuspiciousPath(null),
                "null 输入按原语义返回 false（调用方已判空）");
    }
}
