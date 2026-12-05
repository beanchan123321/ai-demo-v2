package com.aidemo.common.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SensitiveTextMaskerTest {

    @Test
    @DisplayName("18 位雪花 ID 不按身份证脱敏")
    void shouldKeepSnowflakeIdUntouched() {
        String text = "id=386744079657992192";

        assertEquals(text, SensitiveTextMasker.maskResidentIdCards(text));
        assertFalse(SensitiveTextMasker.isResidentIdCard("386744079657992192"));
    }

    @Test
    @DisplayName("合法身份证按前 6 后 4 脱敏")
    void shouldMaskValidResidentIdCard() {
        // 110101 1990-01-01 顺序码 001，校验位 5 按 GB 11643 计算
        String idCard = "110101199001010015";
        assertTrue(SensitiveTextMasker.isResidentIdCard(idCard));
        assertEquals("证件号 110101********0015", SensitiveTextMasker.maskResidentIdCards("证件号 " + idCard));
    }

    @Test
    @DisplayName("校验位错误或出生日期非法时不脱敏")
    void shouldKeepInvalidCandidateUntouched() {
        assertFalse(SensitiveTextMasker.isResidentIdCard("110101199001010018"));
        assertFalse(SensitiveTextMasker.isResidentIdCard("110101199013010019"));
    }

    @Test
    @DisplayName("手机号与密钥按统一口径脱敏")
    void shouldMaskPhoneAndApiKey() {
        assertEquals("手机 138****8000", SensitiveTextMasker.maskPhone("手机 13800138000"));
        assertEquals("key=[MASKED_SECRET]", SensitiveTextMasker.maskApiKeys("key=sk-abcdefgh12345678"));
    }
}
