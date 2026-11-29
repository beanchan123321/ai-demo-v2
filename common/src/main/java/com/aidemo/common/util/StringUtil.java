package com.aidemo.common.util;

import java.util.Objects;

/**
 * 字符串工具类
 */
public final class StringUtil {

    private StringUtil() {
    }

    /**
     * 判断字符串是否为空
     */
    public static boolean isEmpty(CharSequence str) {
        return str == null || str.length() == 0;
    }

    /**
     * 判断字符串是否不为空
     */
    public static boolean isNotEmpty(CharSequence str) {
        return !isEmpty(str);
    }

    /**
     * 判断字符串是否为空白
     */
    public static boolean isBlank(CharSequence str) {
        if (str == null || str.length() == 0) {
            return true;
        }
        for (int i = 0; i < str.length(); i++) {
            if (!Character.isWhitespace(str.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /**
     * 判断字符串是否不为空白
     */
    public static boolean isNotBlank(CharSequence str) {
        return !isBlank(str);
    }

    /**
     * 去除字符串首尾空白
     */
    public static String trim(CharSequence str) {
        if (str == null) {
            return null;
        }
        return str.toString().trim();
    }

    /**
     * 安全获取字符串，避免空指针
     */
    public static String safeToString(Object obj) {
        return Objects.toString(obj, "");
    }

    /**
     * 默认字符串，如果为空则返回默认值
     */
    public static String defaultIfEmpty(CharSequence str, String defaultStr) {
        if (isEmpty(str)) {
            return defaultStr;
        }
        return str.toString();
    }
}
