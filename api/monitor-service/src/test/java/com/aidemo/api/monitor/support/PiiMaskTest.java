//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB PiiMask 单测（PRJ-PII-04）：maskPhone/maskEmail 正常与异常格式、
//  maskRecipient 多接收人列表（逗号/分号/换行分隔）逐 token 判定，非 PII 值（中文姓名/用户名/非法串）原样返回
package com.aidemo.api.monitor.support;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * PiiMask 掩码工具单元测试（纯函数，不依赖外部环境）
 */
@DisplayName("PiiMask 通知历史 PII 掩码单元测试")
class PiiMaskTest {

    // ==================== maskPhone ====================

    @Test
    @DisplayName("maskPhone：11 位手机号保留前3后4")
    void maskPhoneNormal() {
        assertEquals("138****1234", PiiMask.maskPhone("13800001234"));
        assertEquals("139****5678", PiiMask.maskPhone("13912345678"));
        assertEquals("199****0000", PiiMask.maskPhone("19900000000"));
    }

    @Test
    @DisplayName("maskPhone：+86/86 前缀保留前缀掩码主体")
    void maskPhoneWithCountryCode() {
        assertEquals("+86138****1234", PiiMask.maskPhone("+8613800001234"));
        assertEquals("86138****1234", PiiMask.maskPhone("8613800001234"));
    }

    @Test
    @DisplayName("maskPhone：非手机号形态原样返回")
    void maskPhoneNonPhone() {
        // 位数不足 / 起始段非法 / 含字母 / 中文姓名 / 用户 ID
        assertEquals("1380001234", PiiMask.maskPhone("1380001234"));
        assertEquals("12800001234", PiiMask.maskPhone("12800001234"));
        assertEquals("1380000123a", PiiMask.maskPhone("1380000123a"));
        assertEquals("张三", PiiMask.maskPhone("张三"));
        assertEquals("10001", PiiMask.maskPhone("10001"));
        assertEquals("138 0000 1234", PiiMask.maskPhone("138 0000 1234"));
    }

    @Test
    @DisplayName("maskPhone：null/空串原样返回")
    void maskPhoneNullAndEmpty() {
        assertEquals(null, PiiMask.maskPhone(null));
        assertEquals("", PiiMask.maskPhone(""));
    }

    // ==================== maskEmail ====================

    @Test
    @DisplayName("maskEmail：保留首字符与域名")
    void maskEmailNormal() {
        assertEquals("z***@example.com", PiiMask.maskEmail("zhangsan@example.com"));
        assertEquals("a***@x.com", PiiMask.maskEmail("a@x.com"));
        assertEquals("u***@sub.example.co", PiiMask.maskEmail("user.name+tag@sub.example.co"));
        assertEquals("A***@Example.COM", PiiMask.maskEmail("Admin@Example.COM"));
    }

    @Test
    @DisplayName("maskEmail：非邮箱形态原样返回")
    void maskEmailNonEmail() {
        assertEquals("not-an-email", PiiMask.maskEmail("not-an-email"));
        assertEquals("@example.com", PiiMask.maskEmail("@example.com"));
        assertEquals("zhangsan@", PiiMask.maskEmail("zhangsan@"));
        assertEquals("zhangsan@example", PiiMask.maskEmail("zhangsan@example"));
        assertEquals("张三@example.com", PiiMask.maskEmail("张三@example.com"));
        assertEquals("13800001234", PiiMask.maskEmail("13800001234"));
    }

    @Test
    @DisplayName("maskEmail：null/空串原样返回")
    void maskEmailNullAndEmpty() {
        assertEquals(null, PiiMask.maskEmail(null));
        assertEquals("", PiiMask.maskEmail(""));
    }

    // ==================== maskRecipient ====================

    @Test
    @DisplayName("maskRecipient：逗号分隔混合列表逐 token 掩码，姓名不动")
    void maskRecipientMixedList() {
        assertEquals("138****1234,z***@example.com,张三",
                PiiMask.maskRecipient("13800001234,zhangsan@example.com,张三"));
    }

    @Test
    @DisplayName("maskRecipient：分号/换行分隔同样生效且分隔符原位保留")
    void maskRecipientSeparators() {
        assertEquals("a***@x.com;b***@y.com", PiiMask.maskRecipient("a@x.com;b@y.com"));
        assertEquals("138****1234\n139****5678", PiiMask.maskRecipient("13800001234\n13900005678"));
    }

    @Test
    @DisplayName("maskRecipient：token 前后空格不影响判定（掩码输出收紧为修剪值）")
    void maskRecipientTrimsTokens() {
        assertEquals("138****1234", PiiMask.maskRecipient(" 13800001234"));
        assertEquals("z***@example.com", PiiMask.maskRecipient("zhangsan@example.com "));
    }

    @Test
    @DisplayName("maskRecipient：纯姓名/用户名/用户 ID 原样返回")
    void maskRecipientNonPii() {
        assertEquals("张三,李四", PiiMask.maskRecipient("张三,李四"));
        assertEquals("ops-wechat-bot", PiiMask.maskRecipient("ops-wechat-bot"));
        assertEquals("10001", PiiMask.maskRecipient("10001"));
    }

    @Test
    @DisplayName("maskRecipient：null/空串原样返回")
    void maskRecipientNullAndEmpty() {
        assertEquals(null, PiiMask.maskRecipient(null));
        assertEquals("", PiiMask.maskRecipient(""));
    }
}
