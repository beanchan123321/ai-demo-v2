package com.aidemo.common.util;

import java.util.regex.Pattern;

/**
 * 掩码占位符识别工具。
 *
 * <p>背景：渠道/数据源配置里的密钥类字段在前端回显时会被替换成 {@code ******}。
 * 如果保存接口没有做「掩码沿用原值」处理，这个占位符会被真实落库，
 * 之后所有外部认证都会失败，但错误信息只会是 "Authentication failed"，根因被隐藏。
 * 读取配置时用本工具提前识别，给出可操作的提示。</p>
 */
public final class SecretMask {

    /** 掩码占位符形态：全部由 * 组成 */
    private static final Pattern MASKED_PATTERN = Pattern.compile("\\*+");

    /**
     * 掩码占位符统一提示语
     */
    public static final String MASKED_HINT =
            "配置中的密钥字段是掩码占位符（******），真实值已被前端回显覆盖。请重新填写真实值后保存（邮箱渠道为客户端授权码）";

    private SecretMask() {
    }

    /**
     * 判断取值是否为掩码占位符（非空且全部由 * 组成）
     */
    public static boolean isMasked(String value) {
        if (value == null) {
            return false;
        }
        String trimmed = value.trim();
        return !trimmed.isEmpty() && MASKED_PATTERN.matcher(trimmed).matches();
    }
}
