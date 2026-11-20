//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S8491 悬空 Javadoc 合并入字段注释；S1192 编译正则复用 PASSWORD_REGEX；S5869 去除字符类中的重复 '?'（字符集不变）
package com.aidemo.common.util;

import java.util.regex.Pattern;

/**
 * 密码强度校验工具类
 * 等保2.0三级 - 身份鉴别要求：密码必须包含大写字母、小写字母、数字和特殊字符，且长度不少于8位
 */
public class PasswordValidator {

    /**
     * 密码强度正则：至少8位，包含大写字母、小写字母、数字、特殊字符；
     * 与 PASSWORD_PATTERN 同源的注解用正则常量（供 DTO @Pattern 引用） //@AI-GEN:2026-10-27 [NEW] by [GLM] ZR
     */
    public static final String PASSWORD_REGEX =
            "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[@$!%*?&#^()_+\\-=\\[\\]{};':\"\\\\|,.<>\\/]).{8,}$";

    private static final Pattern PASSWORD_PATTERN = Pattern.compile(PASSWORD_REGEX);

    /** 最小密码长度 */
    private static final int MIN_LENGTH = 8;

    /** 最大密码长度 */
    private static final int MAX_LENGTH = 128;

    private PasswordValidator() {}

    /**
     * 校验密码强度
     *
     * @param password 待校验的密码
     * @return 校验结果，success为true表示密码符合要求
     */
    public static ValidationResult validate(String password) {
        if (password == null || password.isEmpty()) {
            return ValidationResult.fail("密码不能为空");
        }

        if (password.length() < MIN_LENGTH) {
            return ValidationResult.fail("密码长度不能少于" + MIN_LENGTH + "位");
        }

        if (password.length() > MAX_LENGTH) {
            return ValidationResult.fail("密码长度不能超过" + MAX_LENGTH + "位");
        }

        if (!containsLowerCase(password)) {
            return ValidationResult.fail("密码必须包含小写字母");
        }

        if (!containsUpperCase(password)) {
            return ValidationResult.fail("密码必须包含大写字母");
        }

        if (!containsDigit(password)) {
            return ValidationResult.fail("密码必须包含数字");
        }

        if (!containsSpecialChar(password)) {
            return ValidationResult.fail("密码必须包含特殊字符（如 @$!%*?&#^()_+-=[]{};':\"\\|,.<>/?）");
        }

        if (!PASSWORD_PATTERN.matcher(password).matches()) {
            return ValidationResult.fail("密码不符合安全要求，必须包含大写字母、小写字母、数字和特殊字符，且长度不少于8位");
        }

        return ValidationResult.success();
    }

    /**
     * 快速检查密码是否符合要求
     */
    public static boolean isValid(String password) {
        return validate(password).isValid();
    }

    /**
     * 校验失败时抛出异常
     */
    public static void validateOrThrow(String password) {
        ValidationResult result = validate(password);
        if (!result.isValid()) {
            throw new IllegalArgumentException(result.getMessage());
        }
    }

    private static boolean containsLowerCase(String password) {
        for (char c : password.toCharArray()) {
            if (Character.isLowerCase(c)) return true;
        }
        return false;
    }

    private static boolean containsUpperCase(String password) {
        for (char c : password.toCharArray()) {
            if (Character.isUpperCase(c)) return true;
        }
        return false;
    }

    private static boolean containsDigit(String password) {
        for (char c : password.toCharArray()) {
            if (Character.isDigit(c)) return true;
        }
        return false;
    }

    private static boolean containsSpecialChar(String password) {
        String specialChars = "@$!%*?&#^()_+-=[]{};':\"\\|,.<>/?";
        for (char c : password.toCharArray()) {
            if (specialChars.indexOf(c) >= 0) return true;
        }
        return false;
    }

    /**
     * 校验结果封装
     */
    public static class ValidationResult {
        private final boolean valid;
        private final String message;

        private ValidationResult(boolean valid, String message) {
            this.valid = valid;
            this.message = message;
        }

        static ValidationResult success() {
            return new ValidationResult(true, "密码符合要求");
        }

        static ValidationResult fail(String message) {
            return new ValidationResult(false, message);
        }

        public boolean isValid() { return valid; }
        public String getMessage() { return message; }
    }
}