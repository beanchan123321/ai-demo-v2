//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S100：测试方法名下划线改驼峰
package com.aidemo.api.log.support;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("TruncateUtil 截断工具单元测试")
class TruncateUtilTest {

    // ---- D1: ACCESS_URI_MAX ----

    @Test
    @DisplayName("D1: ACCESS_URI_MAX=500 与 access_audit_log.access_uri varchar(500) 列宽一致")
    void accessUriMaxMatchesColumnWidth() {
        assertEquals(500, TruncateUtil.ACCESS_URI_MAX);
        // request_uri（varchar 255）与 access_uri（varchar 500）是两个不同上限，不得混用
        assertEquals(255, TruncateUtil.URI_MAX);
    }

    // ---- D2: 代理对回退 ----

    @Test
    @DisplayName("D2: 截断点落在高代理上时回退一位，结果不含孤立代理")
    void truncateSurrogatePairBacksOff() {
        // "ab" + emoji(U+1F600, 占 2 个 char) + "cd"
        String value = "ab" + "\uD83D\uDE00" + "cd";
        // maxLength=3 正好落在高代理（index 2）上 → 回退到 2
        String truncated = TruncateUtil.truncate(value, 3);
        assertEquals("ab", truncated);
        assertEquals(0, countOrphanSurrogates(truncated));
    }

    @Test
    @DisplayName("D2: 截断点在增补字符之后时正常截断，不误伤")
    void truncateSurrogatePairKeptWhenBoundaryAfter() {
        String value = "ab" + "\uD83D\uDE00" + "cd";
        // maxLength=4 = 高代理+低代理整体保留
        assertEquals("ab" + "\uD83D\uDE00", TruncateUtil.truncate(value, 4));
    }

    @Test
    @DisplayName("D2: maxLength=1 且首字符为高代理 → 截为空串")
    void truncateHighSurrogateAtStart() {
        String value = "\uD83D\uDE00ab";
        assertEquals("", TruncateUtil.truncate(value, 1));
    }

    @Test
    @DisplayName("truncate: null 透传、未超长原样返回、超长截断")
    void truncateBasicSemantics() {
        assertNull(TruncateUtil.truncate(null, 10));
        assertEquals("abc", TruncateUtil.truncate("abc", 10));
        assertEquals("ab", TruncateUtil.truncate("abc", 2));
        assertEquals("", TruncateUtil.truncate("abc", 0));
    }

    // ---- D3: UTF-8 字节截断 ----

    @Test
    @DisplayName("D3: 全 CJK 长文按字节截断到上限内（原 60000 字符全 CJK 超 text 65535 字节列宽）")
    void truncateUtf8BytesCjkUnderByteLimit() {
        String value = "审".repeat(30000); // 90000 字节 > 60000
        String truncated = TruncateUtil.truncateUtf8Bytes(value, 60_000);
        assertTrue(truncated.getBytes(StandardCharsets.UTF_8).length <= 60_000);
        // 60000 / 3 = 20000 个汉字完整保留
        assertEquals(20000, truncated.length());
        assertEquals(value.substring(0, 20000), truncated);
    }

    @Test
    @DisplayName("D3: 截断点落在多字节序列中间时回退到字符边界")
    void truncateUtf8BytesMultibyteBoundary() {
        // "中" = 3 字节；60000 % 3 == 0 边界正好，改用 2 字节余数场景：50 字节 → 16 个汉字(48字节) 回退 1 字节
        String value = "中".repeat(20); // 60 字节
        String truncated = TruncateUtil.truncateUtf8Bytes(value, 50);
        assertEquals(48, truncated.getBytes(StandardCharsets.UTF_8).length);
        assertEquals("中".repeat(16), truncated);
    }

    @Test
    @DisplayName("D3: 增补字符（4 字节 UTF-8）截断不产生孤立代理")
    void truncateUtf8BytesAstralPlaneCharacter() {
        String value = "\uD83D\uDE00".repeat(10); // 每个码点 4 字节 / 2 个 char
        String truncated = TruncateUtil.truncateUtf8Bytes(value, 10);
        // 10 字节 = 2 个完整 emoji（8 字节），第 3 个的 2 字节回退；2 个 emoji 是 4 个 char（代理对）
        assertEquals(8, truncated.getBytes(StandardCharsets.UTF_8).length);
        assertEquals(4, truncated.length());
        assertEquals(0, countOrphanSurrogates(truncated));
    }

    @Test
    @DisplayName("D3: ASCII 不受影响；null/未超长原样返回；上限 0 返回空串")
    void truncateUtf8BytesBasicSemantics() {
        // 未超长：原样返回
        assertEquals("abcdef", TruncateUtil.truncateUtf8Bytes("abcdef", 100));
        assertEquals("abc", TruncateUtil.truncateUtf8Bytes("abcdef", 3));
        assertNull(TruncateUtil.truncateUtf8Bytes(null, 100));
        assertEquals("", TruncateUtil.truncateUtf8Bytes("abc", 0));
        // 恰好等于上限：原样返回
        assertEquals("abc", TruncateUtil.truncateUtf8Bytes("abc", 3));
    }

    /** 结果串中孤立代理（未成对的高/低代理）计数，应为 0 */
    private static int countOrphanSurrogates(String value) {
        int count = 0;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isHighSurrogate(c)) {
                if (i + 1 >= value.length() || !Character.isLowSurrogate(value.charAt(i + 1))) {
                    count++;
                }
            } else if (Character.isLowSurrogate(c) && (i == 0 || !Character.isHighSurrogate(value.charAt(i - 1)))) {
                count++;
            }
        }
        return count;
    }
}
