//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB - SEC-017 回归：访问日志查询串脱敏面钉死（token/password/passwd/pwd/passcode/secret/authorization）
package com.aidemo.gateway.filter;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("GlobalLogFilter.sanitizeQuery 脱敏单元测试")
class GlobalLogFilterSanitizeQueryTest {

    @Test
    @DisplayName("SEC-017：pwd 与 passcode 值被掩码")
    void pwdAndPasscodeMasked() {
        // "?..." 前缀由调用方拼接，sanitizeQuery 只处理裸 query
        assertEquals("pwd=***", GlobalLogFilter.sanitizeQuery("pwd=share-123"));
        assertEquals("passcode=***", GlobalLogFilter.sanitizeQuery("passcode=999999"));
        // 组合查询串：其余参数保留
        assertEquals("a=1&pwd=***&b=2", GlobalLogFilter.sanitizeQuery("a=1&pwd=share-123&b=2"));
    }

    @Test
    @DisplayName("既有掩码面不回退：token/access_token/password/passwd/secret/authorization")
    void legacyKeywordsStillMasked() {
        assertEquals("token=***", GlobalLogFilter.sanitizeQuery("token=abc.def.ghi"));
        assertEquals("access_token=***", GlobalLogFilter.sanitizeQuery("access_token=xyz"));
        assertEquals("password=***", GlobalLogFilter.sanitizeQuery("password=Secret@123"));
        assertEquals("passwd=***", GlobalLogFilter.sanitizeQuery("passwd=Secret@123"));
        assertEquals("secret=***", GlobalLogFilter.sanitizeQuery("secret=k"));
        assertEquals("authorization=***", GlobalLogFilter.sanitizeQuery("authorization=Basic dXNlcjpwYXNz"));
    }

    @Test
    @DisplayName("大小写变体同样掩码（PWD / PassCode）")
    void caseInsensitiveMatch() {
        assertEquals("PWD=***", GlobalLogFilter.sanitizeQuery("PWD=share-123"));
        assertEquals("PassCode=***", GlobalLogFilter.sanitizeQuery("PassCode=999999"));
    }

    @Test
    @DisplayName("普通参数与空值行为不变")
    void normalParamsUntouched() {
        assertEquals("pageNum=1&pageSize=20", GlobalLogFilter.sanitizeQuery("pageNum=1&pageSize=20"));
        assertNull(GlobalLogFilter.sanitizeQuery(null));
        assertNull(GlobalLogFilter.sanitizeQuery("  "));
    }
}
