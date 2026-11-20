//@AI-GEN:2026-10-23 [NEW] by [GLM] CHB
package com.aidemo.common.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ThrowableTextUtil 单元测试：文本截断与堆栈格式化
 */
@DisplayName("ThrowableTextUtil 单元测试")
class ThrowableTextUtilTest {

    @Test
    @DisplayName("truncate null 返回空串")
    void truncateNull() {
        assertEquals("", ThrowableTextUtil.truncate(null, 10));
    }

    @Test
    @DisplayName("truncate 超长文本截断并带标记，短文本原样返回")
    void truncateLongAndShort() {
        assertEquals("abc", ThrowableTextUtil.truncate("abc", 5));
        String truncated = ThrowableTextUtil.truncate("abcdefghij", 5);
        assertEquals("abcde... (truncated)", truncated);
    }

    @Test
    @DisplayName("toStackTrace 包含异常类名与消息")
    void stackTraceContainsClassName() {
        IllegalStateException e = new IllegalStateException("boom-detail");
        String stack = ThrowableTextUtil.toStackTrace(e);
        assertTrue(stack.contains("IllegalStateException"));
        assertTrue(stack.contains("boom-detail"));
    }

    @Test
    @DisplayName("toStackTrace 超过 2000 字符截断并带标记")
    void stackTraceTruncatedAt2000() {
        RuntimeException e = new RuntimeException("m".repeat(3000));
        String stack = ThrowableTextUtil.toStackTrace(e);
        assertTrue(stack.length() <= 2000 + "\n... (truncated)".length(),
                "stack should be truncated near 2000 chars but was " + stack.length());
        assertTrue(stack.endsWith("\n... (truncated)"));
    }
}
