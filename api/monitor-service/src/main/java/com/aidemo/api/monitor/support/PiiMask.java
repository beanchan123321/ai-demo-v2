//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - EMAIL 正则改占有量词展开式 seg(.seg)++，消除 (\.[\w-]+)+ 嵌套量词的栈溢出/灾难回溯（Sonar S5998），
//  样例+70万条模糊对比判定等价
//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB 通知历史 PII 展示层脱敏工具（PRJ-PII-04）：maskPhone 保留前 3 后 4
//  （138****1234），maskEmail 保留首字符与域名（z***@example.com）；非手机号/邮箱形态的值（中文姓名、
//  用户名、用户 ID 等）原样返回；maskRecipient 兼容逗号/分号/换行分隔的多接收人列表（与
//  NotificationService 落库 join(",")、NotificationRetryService split("[,;\\n]+") 口径一致），逐个 token 判定掩码。
//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S1213 构造器后置 / S5867 Unicode 等价字符类 /
// S109 常量化 / S1774 三元拆解 / S1176 Javadoc 补齐
package com.aidemo.api.monitor.support;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PII 掩码工具（monitor-service 展示层专用，PRJ-PII-04）。
 * <p>仅对"手机号/邮箱形态"的值做掩码，姓名/用户名等原样返回——recipient 可能是中文姓名，
 * 不得破坏非 PII 值。只做展示层脱敏：库内原始值不动（NotificationRetryService 重发依赖明文）。
 */
public final class PiiMask {

    /** 中国手机号（可选 +86/86 前缀）整体形态，全串匹配才判定为手机号 */
    private static final Pattern CN_MOBILE = Pattern.compile("^(\\+?86)?(1[3-9]\\d{9})$");

    /**
     * 邮箱整体形态：本地部分@域名（全串匹配才判定为邮箱）。
     * <p>线性安全（Sonar S5998）：域名写成展开式 {@code seg(.seg)++}——段字符类与 "." 首字符
     * 不相交、全占有量词，替代 {@code (\\.[A-Za-z0-9-]+)+} 嵌套量词（长输入递归回溯可栈溢出）。
     * 分段解析唯一（点分隔、段非空），possessive 不改变判定结果，样例+70 万条模糊对比等价。
     */
    private static final Pattern EMAIL = Pattern.compile(
            "^[\\p{Alpha}\\p{Digit}._%+'-]+@[\\p{Alpha}\\p{Digit}-]++(?:\\.[\\p{Alpha}\\p{Digit}-]++)++$");

    /** 多接收人分隔符：与 NotificationRetryService 的 split("[,;\\n]+") 同口径 */
    private static final Pattern RECIPIENT_TOKEN = Pattern.compile("[^,;\\n]+");

    /** 手机号保留的前缀位数（13800001234 → 138****1234） */
    private static final int PHONE_KEEP_PREFIX = 3;

    /** 手机号保留的后缀位数（13800001234 → 138****1234） */
    private static final int PHONE_KEEP_SUFFIX = 4;

    private PiiMask() {
    }

    /**
     * 手机号掩码：保留前 3 后 4，中间 4 位固定 ****（如 13800001234 → 138****1234）；
     * 带 +86/86 前缀的保留前缀（如 +8613800001234 → +86138****1234）。
     * 非手机号形态的值原样返回。
     *
     * @param value 原始手机号或任意字符串
     * @return 掩码后的手机号；非手机号形态原样返回
     */
    public static String maskPhone(String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        Matcher matcher = CN_MOBILE.matcher(value.trim());
        if (!matcher.matches()) {
            return value;
        }
        String prefix;
        if (matcher.group(1) == null) {
            prefix = "";
        } else {
            prefix = matcher.group(1);
        }
        String number = matcher.group(2);
        return prefix + number.substring(0, PHONE_KEEP_PREFIX) + "****"
                + number.substring(number.length() - PHONE_KEEP_SUFFIX);
    }

    /**
     * 邮箱掩码：保留本地部分首字符与域名（如 zhangsan@example.com → z***@example.com；
     * 单字符本地部分 a@x.com → a***@x.com）。非邮箱形态的值原样返回。
     *
     * @param value 原始邮箱或任意字符串
     * @return 掩码后的邮箱；非邮箱形态原样返回
     */
    public static String maskEmail(String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        String trimmed = value.trim();
        if (!EMAIL.matcher(trimmed).matches()) {
            return value;
        }
        int at = trimmed.indexOf('@');
        return trimmed.charAt(0) + "***" + trimmed.substring(at);
    }

    /**
     * recipient 整体掩码：按逗号/分号/换行拆分逐个 token 判定——
     * 邮箱形态走 maskEmail、手机号形态走 maskPhone，其余（中文姓名/用户名/用户 ID）原样保留；
     * 分隔符原位保留。null/空串原样返回。
     *
     * @param value 多接收人原始串
     * @return 逐 token 掩码后的接收人串；无 PII 形态原样返回
     */
    public static String maskRecipient(String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        Matcher matcher = RECIPIENT_TOKEN.matcher(value);
        StringBuilder masked = new StringBuilder(value.length());
        while (matcher.find()) {
            String token = matcher.group();
            String replacement = maskSingle(token.trim());
            matcher.appendReplacement(masked, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(masked);
        return masked.toString();
    }

    /** 单个 token 的掩码判定：邮箱优先（邮箱本地部分可能形如数字串），其次手机号，否则原样 */
    private static String maskSingle(String token) {
        if (EMAIL.matcher(token).matches()) {
            int at = token.indexOf('@');
            return token.charAt(0) + "***" + token.substring(at);
        }
        return maskPhone(token);
    }
}
