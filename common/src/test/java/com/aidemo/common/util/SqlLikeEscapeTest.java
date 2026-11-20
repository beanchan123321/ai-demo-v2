//@AI-GEN:2026-11-19 [NEW] by [GLM] CHB - SqlLikeEscape 公共工具单测（口径对齐 vqa 同名实现：\ % _ 转义，null/空串原样）
package com.aidemo.common.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class SqlLikeEscapeTest {

    @Test
    @DisplayName("三个特殊字符各自转义为字面量")
    void shouldEscapeWildcards() {
        assertEquals("100\\%", SqlLikeEscape.escape("100%"));
        assertEquals("a\\_b", SqlLikeEscape.escape("a_b"));
        assertEquals("C:\\\\path", SqlLikeEscape.escape("C:\\path"));
    }

    @Test
    @DisplayName("普通关键字原样返回")
    void shouldKeepPlainKeyword() {
        assertEquals("会议终端", SqlLikeEscape.escape("会议终端"));
        assertEquals("abc-123", SqlLikeEscape.escape("abc-123"));
    }

    @Test
    @DisplayName("null 与空串原样返回（Mapper <if> 自行跳过）")
    void shouldPassThroughNullAndEmpty() {
        assertNull(SqlLikeEscape.escape(null));
        assertEquals("", SqlLikeEscape.escape(""));
    }

    @Test
    @DisplayName("混合输入全量转义")
    void shouldEscapeMixed() {
        assertEquals("\\%100\\%\\_\\\\", SqlLikeEscape.escape("%100%_\\"));
    }
}
