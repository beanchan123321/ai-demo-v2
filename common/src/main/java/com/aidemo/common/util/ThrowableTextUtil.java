//@AI-GEN:2026-10-23 [NEW] by [GLM] CHB
package com.aidemo.common.util;

import java.io.PrintWriter;
import java.io.StringWriter;

/**
 * 异常文本格式化工具：供操作日志/异常日志埋点共用
 */
public final class ThrowableTextUtil {

    private ThrowableTextUtil() {
    }

    /**
     * 截断超长文本，超出部分以 "... (truncated)" 标记
     */
    public static String truncate(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength) + "... (truncated)";
    }

    /**
     * 堆栈转字符串，超过 2000 字符截断（日志埋点只用于排障定位，不要求完整堆栈）
     */
    public static String toStackTrace(Throwable e) {
        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        e.printStackTrace(pw);
        String stackTrace = sw.toString();
        if (stackTrace.length() > 2000) {
            stackTrace = stackTrace.substring(0, 2000) + "\n... (truncated)";
        }
        return stackTrace;
    }
}
