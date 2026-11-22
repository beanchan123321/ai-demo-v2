//@AI-GEN:2026-10-28 [NEW] by [GLM] ZR 密钥轮换工具回归测试
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S1659：多变量声明分行
package com.aidemo.api.warehouse.tools;

import com.aidemo.common.util.SecretCrypto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 重加密工具的核心逻辑验证：不连库，只验证「旧密钥解密 → 新密钥加密」的正确性。 */
class SecretReencryptToolTest {

    private static final String OLD_KEY = "00112233445566778899aabbccddeeff";
    private static final String NEW_KEY = "ffeeddccbbaa99887766554433221100";

    private SecretReencryptTool.Runner runner(String mode) {
        return new SecretReencryptTool.Runner(new SecretReencryptTool.Args(
                "jdbc:mysql://127.0.0.1:3306/x", "u", "p",
                "dw_datasource", "id", "configuration",
                OLD_KEY, NEW_KEY, mode, null, false));
    }

    @Test
    @DisplayName("JSON 列：仅敏感字段被重加密，其余字段保持不变")
    void rotateJsonKeepsOtherFields() {
        SecretCrypto oldCrypto = new SecretCrypto(OLD_KEY, "t");
        SecretCrypto newCrypto = new SecretCrypto(NEW_KEY, "t");

        String encrypted = oldCrypto.encrypt("p@ssw0rd");
        String json = "{\"host\":\"db.example.com\",\"password\":\"" + encrypted + "\"}";

        Object rotated = ReflectionTestUtils.invokeMethod(runner("json"), "rotateJson", json);

        assertTrue(String.valueOf(rotated).contains("db.example.com"), "非敏感字段应原样保留");
        assertEquals(1, countPrefix(String.valueOf(rotated)), "密文前缀不应重复叠加");

        // 用新密钥能解出原文，证明重加密生效
        String newCipher = extractPassword(String.valueOf(rotated));
        assertEquals("p@ssw0rd", newCrypto.decrypt(newCipher));
        assertThrows(IllegalStateException.class, () -> oldCrypto.decrypt(newCipher),
                "旧密钥必须已无法解密新密文");
    }

    @Test
    @DisplayName("JSON 列：嵌套对象内的敏感字段也能被重加密")
    void rotateJsonNested() {
        SecretCrypto oldCrypto = new SecretCrypto(OLD_KEY, "t");
        SecretCrypto newCrypto = new SecretCrypto(NEW_KEY, "t");

        String secret = oldCrypto.encrypt("nested-secret");
        String json = "{\"ssh\":{\"user\":\"root\",\"password\":\"" + secret + "\"}}";

        Object rotated = ReflectionTestUtils.invokeMethod(runner("json"), "rotateJson", json);
        String value = extractPassword(String.valueOf(rotated));

        assertEquals("nested-secret", newCrypto.decrypt(value));
    }

    @Test
    @DisplayName("text 模式：整列密文按单值重加密")
    void rotateTextMode() {
        SecretCrypto oldCrypto = new SecretCrypto(OLD_KEY, "t");
        SecretCrypto newCrypto = new SecretCrypto(NEW_KEY, "t");

        String encrypted = oldCrypto.encrypt("single-value");
        Object rotated = ReflectionTestUtils.invokeMethod(runner("text"), "rotateText", encrypted);

        assertEquals("single-value", newCrypto.decrypt(String.valueOf(rotated)));
    }

    @Test
    @DisplayName("参数校验：新旧密钥相同必须拒绝")
    void rejectSameKeys() {
        String[] argv = {"--url", "jdbc:mysql://h:3306/d", "--user", "u", "--table", "t",
                "--pk", "id", "--column", "c", "--old-key", OLD_KEY, "--new-key", OLD_KEY};
        assertThrows(IllegalArgumentException.class, () -> SecretReencryptTool.Args.parse(argv));
    }

    @Test
    @DisplayName("参数校验：表名/列名不得含反引号或空格")
    void rejectUnsafeIdentifiers() {
        String[] argv = {"--url", "jdbc:mysql://h:3306/d", "--user", "u", "--table", "t;drop",
                "--pk", "id", "--column", "c", "--old-key", OLD_KEY, "--new-key", NEW_KEY};
        assertThrows(IllegalArgumentException.class, () -> SecretReencryptTool.Args.parse(argv));
    }

    @Test
    @DisplayName("非敏感字段即使带密文前缀也不会被改动")
    void ignoreNonSecretField() {
        SecretCrypto oldCrypto = new SecretCrypto(OLD_KEY, "t");
        String encrypted = oldCrypto.encrypt("keep-me");
        String json = "{\"remark\":\"" + encrypted + "\"}";

        Object rotated = ReflectionTestUtils.invokeMethod(runner("json"), "rotateJson", json);
        assertTrue(String.valueOf(rotated).contains(encrypted), "非敏感字段不应被改写");
    }

    private int countPrefix(String text) {
        int count = 0;
        int idx = 0;
        while ((idx = text.indexOf(SecretCrypto.PREFIX, idx)) >= 0) {
            count++;
            idx += SecretCrypto.PREFIX.length();
        }
        return count;
    }

    private String extractPassword(String json) {
        int start = json.indexOf("\"password\":\"") + "\"password\":\"".length();
        int end = json.indexOf('"', start);
        assertFalse(start < 0 || end < 0, "未找到 password 字段");
        return json.substring(start, end);
    }
}
