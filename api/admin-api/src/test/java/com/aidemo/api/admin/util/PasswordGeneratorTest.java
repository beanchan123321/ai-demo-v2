//@AI-GEN:2026-11-18 [NEW] by [GLM] CHB PasswordGenerator 单测：长度/四类字符/复杂度正则全过（重置密码系统生成的根基）
package com.aidemo.api.admin.util;

import com.aidemo.common.util.PasswordValidator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PasswordGeneratorTest {

    @Test
    @DisplayName("生成密码固定 12 位且满足等保复杂度正则（连续 200 轮）")
    void generatedPasswordMeetsPolicyConsistently() {
        for (int i = 0; i < 200; i++) {
            String pwd = PasswordGenerator.generate();
            assertEquals(12, pwd.length(), "长度必须为 12: " + pwd);
            assertTrue(PasswordValidator.validate(pwd).isValid(),
                    "必须通过等保复杂度校验: " + pwd);
        }
    }

    @Test
    @DisplayName("大写/小写/数字/特殊字符四类各至少 1 个")
    void containsAllFourCharacterClasses() {
        String specials = "@$!%*?&#";
        for (int i = 0; i < 100; i++) {
            String pwd = PasswordGenerator.generate();
            assertTrue(pwd.chars().anyMatch(Character::isUpperCase), "缺大写: " + pwd);
            assertTrue(pwd.chars().anyMatch(Character::isLowerCase), "缺小写: " + pwd);
            assertTrue(pwd.chars().anyMatch(Character::isDigit), "缺数字: " + pwd);
            assertTrue(pwd.chars().anyMatch(c -> specials.indexOf(c) >= 0), "缺特殊字符: " + pwd);
        }
    }
}
