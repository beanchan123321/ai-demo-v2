package com.aidemo.gateway.filter;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuditLogSenderMaskTest {

    @Test
    void shouldMaskPhoneIdAndApiKeyBeforeSendingToRocketMq() {
        String raw = "{\"phone\":\"13812345678\",\"idCard\":\"110101199001011237\",\"key\":\"sk-1234567890abcdef1234567890\"}";
        String masked = AuditLogSender.maskAuditPayload(raw);
        assertFalse(masked.contains("13812345678"));
        assertFalse(masked.contains("110101199001011237"));
        assertFalse(masked.contains("sk-1234567890abcdef1234567890"));
        assertTrue(masked.contains("138****5678"));
    }
}
