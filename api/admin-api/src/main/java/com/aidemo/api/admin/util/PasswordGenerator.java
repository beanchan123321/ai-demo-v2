//@AI-GEN:2026-11-18 [NEW] by [GLM] CHB 新增统一随机密码生成器：重置密码系统生成（弹窗一次性展示）与 Excel 导入共用，
// 逻辑自 SysUserImportServiceImpl 私有实现提取（DRY）； SecureRandom + 四类字符各≥1 + 洗牌，符合等保复杂度
package com.aidemo.api.admin.util;

import java.security.SecureRandom;

/**
 * 强随机密码生成器（等保2.0口径）。
 *
 * <p>生成 12 位密码，保证大写字母、小写字母、数字、特殊字符各至少 1 个，其余位从全字符表随机，
 * 最终 Fisher-Yates 洗牌避免类别位置固定。满足 {@link PasswordValidator} 的复杂度要求。</p>
 */
public final class PasswordGenerator {

    /** 密码长度：12 位（等保复杂度上限内的高强度默认值） */
    public static final int PASSWORD_LENGTH = 12;

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final char[] UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ".toCharArray();
    private static final char[] LOWER = "abcdefghijkmnpqrstuvwxyz".toCharArray();
    private static final char[] DIGIT = "23456789".toCharArray();
    private static final char[] SPECIAL = "@$!%*?&#".toCharArray();
    private static final char[] ALL = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789@$!%*?&#".toCharArray();

    private PasswordGenerator() {
    }

    /** 生成 12 位强随机密码（大写/小写/数字/特殊字符各≥1） */
    public static String generate() {
        StringBuilder sb = new StringBuilder(PASSWORD_LENGTH);
        sb.append(UPPER[RANDOM.nextInt(UPPER.length)]);
        sb.append(LOWER[RANDOM.nextInt(LOWER.length)]);
        sb.append(DIGIT[RANDOM.nextInt(DIGIT.length)]);
        sb.append(SPECIAL[RANDOM.nextInt(SPECIAL.length)]);
        for (int i = 4; i < PASSWORD_LENGTH; i++) {
            sb.append(ALL[RANDOM.nextInt(ALL.length)]);
        }
        char[] chars = sb.toString().toCharArray();
        for (int i = chars.length - 1; i > 0; i--) {
            int j = RANDOM.nextInt(i + 1);
            char t = chars[i];
            chars[i] = chars[j];
            chars[j] = t;
        }
        return new String(chars);
    }
}
