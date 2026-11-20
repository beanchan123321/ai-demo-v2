package com.aidemo.common.logging;

import java.util.regex.Pattern;

/**
 * SQL 日志敏感信息脱敏器。
 *
 * <p>MyBatis DEBUG 日志会把 SQL 参数值原样打印，渠道配置（config JSON）里的
 * 邮箱授权码、短信 AccessKey、Webhook token 等凭据会因此泄露到 docker logs。
 * 本类在日志输出前对敏感键值做掩码，保留 SQL 语句与参数结构，仅遮蔽凭据值。</p>
 *
 * @author Bolt
 */
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S5869：BEARER 字符类在 (?i) 下 A-Z/a-z 两段范围互为重复，保留单段（大小写不敏感匹配集不变）
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S8786/S5998：JSON/Map 正则改原子组+占有量词线性安全形式（70万条模糊对比零差异）；URL 规则词表与 JSON/Map 键名族对齐补 AccessKey/apiKey
//@AI-GEN:2026-10-22 [NEW] by [GLM] CHB - 新增 SQL 日志脱敏器，避免凭据明文进入日志
public final class SqlLogDesensitizer {

    /** 掩码占位符 */
    private static final String MASK = "\"******\"";

    /**
     * JSON 形态的敏感键：键名<b>包含</b>敏感词即命中（password/secret/token/key 族）——
     * 精确键名枚举曾漏掉仓库真实使用的 secretKey/webhookSecret 等（2026-11-15 评审）。
     * 捕获组1 保留键名与冒号，仅替换值。
     * <p>线性安全（Sonar S8786/S5998）：键名搜索包在原子组 {@code (?>\w*(?:…))} 内，
     * 首个（最右）命中即锁定、不再与外层 {@code \w*+} 交互回溯——语义与原贪婪式完全等价
     * （"=" 紧跟词尾时任一切分均成功，词尾无 "=" 时任一切分均失败）；字符串值改展开式
     * {@code [^"\\]*+(?:\\.[^"\\]*+)*+}，两支首字符不相交且占有量词，无递归回溯。
     * //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB（P2修脱敏：键名包含式匹配，COD-DATA-02）
     */
    private static final Pattern JSON_SECRET = Pattern.compile(
            "(?i)(\"(?>\\w*(?:password|passwd|pwd|secret|token|apikey|api_key|accesskey"
                    + "|authorization|privatekey))\\w*+\"\\s*:\\s*)"
                    + "\"[^\"\\\\]*+(?:\\\\.[^\"\\\\]*+)*+\"");

    /**
     * Map.toString() 形态：{password=xxx, secretKey=yyy}（无引号值）
     * <p>线性安全（Sonar S8786）：键名搜索同 {@link #JSON_SECRET} 用原子组包裹，
     * 消除 {@code \w*(?:…)\w*=} 的二次方回溯面，行为等价。
     * //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB
     */
    private static final Pattern MAP_TOSTRING_SECRET = Pattern.compile(
            "(?i)(\\b(?>\\w*(?:password|passwd|pwd|secret|token|apikey|api_key|accesskey"
                    + "|authorization|privatekey))\\w*+=)[^,}\\s]{4,}");

    /** URL 查询参数形态的敏感值：?access_token=xxx&key=xxx（词表与 JSON/Map 键名族对齐，AccessKey/apiKey 均命中） */
    private static final Pattern URL_SECRET = Pattern.compile(
            "(?i)([?&](?:access_token|accesskey|apikey|api_key|token|key|secret|password|passwd|pwd|sign)=)[^&\\s\"']+");

    /** Authorization 头形态：Bearer xxx / Basic xxx（(?i) 下 [a-z] 已等价覆盖 A-Z，无需双段范围） */
    private static final Pattern BEARER_SECRET = Pattern.compile(
            "(?i)\\b(Bearer|Basic)\\s+[a-z0-9._~+/=-]{8,}");

    private SqlLogDesensitizer() {
    }

    /**
     * 对单条日志文本做脱敏，null 直接返回。
     */
    public static String desensitize(String message) {
        if (message == null || message.isEmpty()) {
            return message;
        }
        String result = JSON_SECRET.matcher(message).replaceAll("$1" + MASK);
        result = MAP_TOSTRING_SECRET.matcher(result).replaceAll("$1******");
        result = URL_SECRET.matcher(result).replaceAll("$1******");
        result = BEARER_SECRET.matcher(result).replaceAll("$1 ******");
        return result;
    }
}
