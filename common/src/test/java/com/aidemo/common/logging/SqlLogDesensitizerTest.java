//@AI-GEN:2026-11-18 [NEW] by [GLM] CHB - SQL 日志脱敏器行为回归：JSON/Map/URL/Bearer 四形态掩码、键名包含式命中、转义引号/超长输入线性安全（S8786/S5998 重写后防回归）
package com.aidemo.common.logging;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * SqlLogDesensitizer 行为回归：四种敏感形态的掩码输出、非敏感内容不误伤、
 * 转义引号等边界的值边界识别、超长输入不回溯爆炸（S8786/S5998 线性化后防回归）。
 */
class SqlLogDesensitizerTest {

    @Test
    @DisplayName("null 与空串原样返回")
    void passesThroughNullAndEmpty() {
        assertNull(SqlLogDesensitizer.desensitize(null));
        assertEquals("", SqlLogDesensitizer.desensitize(""));
    }

    @Test
    @DisplayName("JSON 形态：敏感键的字符串值整体掩码为 \"******\"")
    void masksJsonSecretValue() {
        assertEquals("{\"password\":\"******\"}",
                SqlLogDesensitizer.desensitize("{\"password\":\"abc123\"}"));
        assertEquals("{\"smtpPassword\" : \"******\"}",
                SqlLogDesensitizer.desensitize("{\"smtpPassword\" : \"p@ss word\"}"));
    }

    @Test
    @DisplayName("JSON 形态：键名包含敏感词即命中（webhookSecret/secretKey/apiKey 族）")
    void masksJsonByKeywordContains() {
        assertEquals("{\"webhookSecret\":\"******\"}",
                SqlLogDesensitizer.desensitize("{\"webhookSecret\":\"tok123456\"}"));
        assertEquals("{\"mail_secretKey\":\"******\"}",
                SqlLogDesensitizer.desensitize("{\"mail_secretKey\":\"abcd-1234\"}"));
        assertEquals("{\"myApiKey\":\"******\"}",
                SqlLogDesensitizer.desensitize("{\"myApiKey\":\"AKIAIOSFODNN7\"}"));
    }

    @Test
    @DisplayName("JSON 形态：值内含转义引号/冒号/花括号不破坏掩码边界")
    void masksJsonWithEscapesAndSpecials() {
        assertEquals("{\"password\":\"******\", \"size\":2}",
                SqlLogDesensitizer.desensitize("{\"password\":\"a\\\"b:c}\", \"size\":2}"));
        assertEquals("{\"token\":\"******\"}",
                SqlLogDesensitizer.desensitize("{\"token\":\"x=y&z\"}"));
    }

    @Test
    @DisplayName("JSON 形态：非敏感键不误伤，SQL 结构保留")
    void keepsNonSensitiveJson() {
        String sql = "==>  Preparing: SELECT * FROM dw_user WHERE name = ? \n"
                + "==> Parameters: alice(String)";
        assertEquals(sql, SqlLogDesensitizer.desensitize(sql));
        assertEquals("{\"userName\":\"alice\"}",
                SqlLogDesensitizer.desensitize("{\"userName\":\"alice\"}"));
    }

    @Test
    @DisplayName("Map.toString 形态：敏感键值掩码，短值（<4字符）与非敏感键保留")
    void masksMapToStringSecrets() {
        assertEquals("{password=******, size=3}",
                SqlLogDesensitizer.desensitize("{password=abcd, size=3}"));
        // 值短于 4 字符不命中（MAP 规则 {4,} 下限），与历史行为一致
        assertEquals("{pwd=x}", SqlLogDesensitizer.desensitize("{pwd=x}"));
        assertEquals("{userName=alice}", SqlLogDesensitizer.desensitize("{userName=alice}"));
    }

    @Test
    @DisplayName("URL 查询参数形态：access_token/token/key/sign 等掩码")
    void masksUrlSecrets() {
        // MAP 规则的值字符集 [^,}\s]{4,} 含 &：token= 后吞到空格/逗号/花括号为止（历史行为，掩码方向安全），
        // 故 URL 尾部的 &b=2 一并吞入；URL 规则随后再命中纯 ****** 值无变化。
        assertEquals("https://x/api?a=1&access_token=******",
                SqlLogDesensitizer.desensitize("https://x/api?a=1&access_token=abcdef&b=2"));
        assertEquals("https://x/api?token=******",
                SqlLogDesensitizer.desensitize("https://x/api?token=zzz999"));
        assertEquals("https://x/api?normal=abcdef",
                SqlLogDesensitizer.desensitize("https://x/api?normal=abcdef"));
    }

    @Test
    @DisplayName("Authorization 头形态：Bearer/Basic 令牌掩码，短令牌保留")
    void masksAuthorizationHeader() {
        assertEquals("Authorization: Bearer ******",
                SqlLogDesensitizer.desensitize("Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.xxx"));
        assertEquals("Authorization: Basic ******",
                SqlLogDesensitizer.desensitize("Authorization: Basic dXNlcjpwYXNzd29yZA=="));
        // 不足 8 字符不命中
        assertEquals("Bearer abc", SqlLogDesensitizer.desensitize("Bearer abc"));
    }

    @Test
    @DisplayName("混合形态一次脱敏：渠道配置 JSON + SQL 参数日志真实样例")
    void masksMixedRealWorldLog() {
        String log = "==> Parameters: config(String) = {\"smtpPassword\":\"p@ss1234\",\"user\":\"monitor\"}, "
                + "url(String) = https://smsgw/api?AccessKey=AKIA123&sign=xyz";
        String out = SqlLogDesensitizer.desensitize(log);
        // AccessKey 命中 MAP 规则（词表含 accesskey）后值吞到 ", " 空格为止，&sign=xyz 一并掩码消失（历史行为）
        assertEquals("==> Parameters: config(String) = {\"smtpPassword\":\"******\",\"user\":\"monitor\"}, "
                + "url(String) = https://smsgw/api?AccessKey=******", out);
    }

    @Test
    @DisplayName("中文与普通日志内容不受影响")
    void keepsChineseContent() {
        String msg = "终端告警：会议室 323 的终端 302 离线，持续时间 120 秒";
        assertEquals(msg, SqlLogDesensitizer.desensitize(msg));
    }

    @Test
    @DisplayName("超长输入（20 万字符 × 密集敏感键）线性完成且全部掩码")
    void linearOnHugeInput() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 5000; i++) {
            sb.append("{\"password\":\"value").append(i).append("\",\"note\":\"ok\"}");
        }
        String out = SqlLogDesensitizer.desensitize(sb.toString());
        org.junit.jupiter.api.Assertions.assertFalse(out.contains("value1"));
        assertEquals(5000, out.split("\\\"\\*\\*\\*\\*\\*\\*\\\"").length - 1);
    }
}
