//@AI-GEN:2026-10-23 [NEW] by [GLM] CHB
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB - SEC-003 回归：128 字符边界（MAC 剥离 >= 条件）、127/160 字符行为与 mac=false 兼容
package com.aidemo.common.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * SM4 + HMAC-SM3（Encrypt-then-MAC）跨语言一致性测试。
 *
 * 固定向量与 ai-admin/src/utils/sm4.js 中注释的向量一一对应，用于保证
 * Java（BouncyCastle HMac-SM3）与前端（sm-crypto sm3({mode:'hmac'})）的 HMAC 构造 bit 级一致。
 */
class Sm4UtilMacTest {

    /** 测试用 SM4 主密钥（32 hex = 16 字节），与前端向量注释一致 */
    private static final String TEST_KEY = "0123456789abcdeffedcba9876543210";

    @Test
    void deriveMacKeyKnownVector() {
        // 向量A：MAC密钥派生（前端：sm3('0123...3210' + 'aidemo-sm4-mac')）
        // 与 ai-admin/src/utils/sm4.js 的跨语言向量注释一致（2026-10-23 Node sm-crypto 0.4.0 实算）
        String macKey = Sm4Util.deriveMacKeyHex(TEST_KEY);
        assertEquals("219cc76ae23b54d7dabfd8ce3ce2eb88764dd955a13f383415d15090400fb56f", macKey);
    }

    @Test
    void hmacSm3KnownVector() {
        // 向量B：HMAC-SM3（前端：sm3('0123...cdef', {mode:'hmac', key: macKey})）
        // MAC 输入统一为 hex 串的 ASCII/UTF-8 字节，两侧必须同语义
        String macKey = Sm4Util.deriveMacKeyHex(TEST_KEY);
        String data = "0123456789abcdef0123456789abcdef";
        assertEquals("ef43b9c6b4b34f458d95ef05c08791c9aa2728ac1c0f7cf4a059f94eef5b0bb0",
                Sm4Util.hmacSm3Hex(macKey, data));
    }

    @Test
    void decryptFrontendGeneratedMessage() {
        // 向量C：前端 sm-crypto 0.4.0 生成的完整报文（ivHex+cipherHex+mac，Node 实算 2026-10-23），
        // 后端必须可验 MAC 并解出原文——钉死跨语言端到端互通
        String e2eVector = "11223344556677889900aabbccddeeff"
                + "75cdabfbdb73dd417cf65ccfb3bb51d7d08e7724a24a74d791c22b983b41d"
                + "1a849e6e049c58919997cc5f046dd774adbd2bd0d3306e4c94050c1a8b7037b8165";
        assertEquals("cross-language-e2e",
                Sm4Util.decryptWithIvPrefix(e2eVector, TEST_KEY, true));
    }

    @Test
    void encryptDecryptWithMacRoundTrip() {
        String plain = "{\"username\":\"test\",\"password\":\"Secret@123\"}";
        String cipher = Sm4Util.encryptToIvPrefixedHex(plain, TEST_KEY, true);
        // IV(32) + 至少一个分组(32) + MAC(64)
        assertTrue(cipher.length() >= 32 + 32 + 64, "带MAC密文长度不足");
        assertEquals(plain, Sm4Util.decryptWithIvPrefix(cipher, TEST_KEY, true));
    }

    @Test
    void tamperedCiphertextRejected() {
        String plain = "integrity-check";
        String cipher = Sm4Util.encryptToIvPrefixedHex(plain, TEST_KEY, true);
        // 篡改密文中段一个 hex 字符
        char flipped = cipher.charAt(40) == '0' ? '1' : '0';
        String tampered = cipher.substring(0, 40) + flipped + cipher.substring(41);
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> Sm4Util.decryptWithIvPrefix(tampered, TEST_KEY, true));
        assertTrue(ex.getMessage().contains("完整性校验失败") || ex.getMessage().contains("SM4解密失败"),
                "篡改应被MAC校验拒绝: " + ex.getMessage());
    }

    @Test
    void legacyFormatOnlyAcceptedWhenMacDisabled() {
        String plain = "legacy-format";
        String legacyCipher = Sm4Util.encryptToIvPrefixedHex(plain, TEST_KEY, false);
        // 开关关闭时老格式可解
        assertEquals(plain, Sm4Util.decryptWithIvPrefix(legacyCipher, TEST_KEY, false));
        // 开关开启时老格式（无MAC）被拒绝
        assertThrows(RuntimeException.class,
                () -> Sm4Util.decryptWithIvPrefix(legacyCipher, TEST_KEY, true));
    }

    // ---- SEC-003 回归：requireMac=false 时尾部 MAC 剥离边界（>= 128 字符） ----

    /** 15 字节明文：PKCS5 补齐后密文恰 16 字节（32 hex），EtM 报文总长恰 128 字符 = 最小合法报文 */
    private static final String MIN_PLAIN = "0123456789abcde";

    @Test
    void minimalEtMMessageMacStrippedWhenMacSwitchOff() {
        String cipher = Sm4Util.encryptToIvPrefixedHex(MIN_PLAIN, TEST_KEY, true);
        // IV(32) + 单分组密文(32) + MAC(64) 恰为 128 字符——原 `>128` 条件下该报文无法剥离 MAC
        assertEquals(32 + 32 + 64, cipher.length(), "最小合法 EtM 报文应恰为 128 字符");
        // SEC-003 主断言：开关为 false 时也必须识别并剥离合法 MAC 后解密成功
        assertEquals(MIN_PLAIN, Sm4Util.decryptWithIvPrefix(cipher, TEST_KEY, false));
        // 开关为 true 时走正常验签路径，同样成功
        assertEquals(MIN_PLAIN, Sm4Util.decryptWithIvPrefix(cipher, TEST_KEY, true));
    }

    @Test
    void subMinimalLengthRejectedBothSwitchStates() {
        String cipher = Sm4Util.encryptToIvPrefixedHex(MIN_PLAIN, TEST_KEY, true);
        // 127 字符：尾位被截掉的残报文
        String truncated = cipher.substring(0, cipher.length() - 1);
        assertEquals(127, truncated.length());
        // MAC 开关开启：长度不足，按「缺少完整性认证码」拒绝
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> Sm4Util.decryptWithIvPrefix(truncated, TEST_KEY, true));
        assertTrue(ex.getMessage().contains("缺少完整性认证码"),
                "requireMac=true 时 127 字符应按长度不足拒绝: " + ex.getMessage());
        // MAC 开关关闭：残 MAC 无法通过尾部校验，不得被剥离，解密同样失败
        assertThrows(RuntimeException.class,
                () -> Sm4Util.decryptWithIvPrefix(truncated, TEST_KEY, false));
    }

    @Test
    void oversizedEtMMessageStillStripsMacWhenSwitchOff() {
        // 16 字节明文 → 密文 32 字节（64 hex），报文总长 160 字符 > 128
        String plain = "0123456789abcdef";
        String cipher = Sm4Util.encryptToIvPrefixedHex(plain, TEST_KEY, true);
        assertEquals(32 + 64 + 64, cipher.length());
        assertEquals(plain, Sm4Util.decryptWithIvPrefix(cipher, TEST_KEY, false));
    }

    @Test
    void macFreeRoundTripUnaffectedByBoundaryFix() {
        // mac=false 老格式：报文无 MAC，128+ 边界语义变化不得影响其解密
        String plain = MIN_PLAIN;
        String legacy = Sm4Util.encryptToIvPrefixedHex(plain, TEST_KEY, false);
        assertEquals(64, legacy.length());
        assertEquals(plain, Sm4Util.decryptWithIvPrefix(legacy, TEST_KEY, false));
        // 且老格式报文恰好不含合法尾部 MAC（64 字符密文不足 128 边界，不进入剥离分支）
    }
}
