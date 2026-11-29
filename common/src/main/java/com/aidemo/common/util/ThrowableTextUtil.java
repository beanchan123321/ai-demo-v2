package com.aidemo.common.util;

import java.io.PrintWriter;
import java.io.StringWriter;

/**
 * 异常文本格式化工具：供操作日志/异常日志埋点共用
 */
public final class ThrowableTextUtil {

    /** 堆栈文本截断上限：日志埋点仅用于排障定位，不要求完整堆栈 */
    private static final int STACK_TRACE_MAX = 2000;

    private ThrowableTextUtil() {
    }

    /**
     * 截断超长文本，超出部分以 "... (truncated)" 标记
     */
    public static String truncate(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        if (value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength) + "... (truncated)";
    }

    /**
     * 堆栈转字符串，超过 2000 字符截断（日志埋点只用于排障定位，不要求完整堆栈）
     */
    public static String toStackTrace(Throwable e) {
        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        e.printStackTrace(pw);
        String stackTrace = sw.toString();
        if (stackTrace.length() > STACK_TRACE_MAX) {
            stackTrace = stackTrace.substring(0, STACK_TRACE_MAX) + "\n... (truncated)";
        }
        return stackTrace;
    }
}
