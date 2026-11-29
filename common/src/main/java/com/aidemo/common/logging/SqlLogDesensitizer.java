package com.aidemo.common.logging;

import java.util.regex.Pattern;
import java.util.regex.Matcher;
import java.util.Locale;
import java.util.List;

/**
 * SQL 日志敏感信息脱敏器。
 *
 * <p>MyBatis DEBUG 日志会把 SQL 参数值原样打印，渠道配置（config JSON）里的
 * 邮箱授权码、短信 AccessKey、Webhook token 等凭据会因此泄露到 docker logs。
 * 本类在日志输出前对敏感键值做掩码，保留 SQL 语句与参数结构，仅遮蔽凭据值。</p>
 */
public final class SqlLogDesensitizer {

    /** 掩码占位符 */
    private static final String MASK = "\"******\"";

    /**
     * JSON 形态的敏感键：键名<b>包含</b>敏感词即命中（password/secret/token/key 族）。
     * <p>Sonar S8786 重构（超线性正则）：正则只捕获「引号包住的完整键名 + 冒号」，
     * 敏感词包含判定改到 Java 端 {@link #isSensitiveKeyName(String)} 完成——彻底消除
     * {@code \w*(?:alternation)\w*} 形式的指数级回溯面（任意切分 × 交替词两段歧义）。
     * 值部分保持展开式占有量词，线性匹配。语义与原版等价：只要键名包含敏感词即脱敏。
     */
    private static final Pattern JSON_SECRET = Pattern.compile(
            "(?i)(\"([A-Za-z0-9_]*+)\"\\s*:\\s*)"
                    + "\"[^\"\\\\]*+(?:\\\\.[^\"\\\\]*+)*+\"");

    /**
     * Map.toString() 形态：{password=xxx, secretKey=yyy}（无引号值）。
     * <p>Sonar S8786 重构：与 {@link #JSON_SECRET} 同思路——正则只抓「词+等号」，
     * 敏感词包含判定移到 {@link #isSensitiveKeyName(String)}，消除键名交替歧义回溯。
     */
    private static final Pattern MAP_TOSTRING_SECRET = Pattern.compile(
            "(?i)(\\b([A-Za-z0-9_]*+)=)[^,}\\s]{4,}+");

    /** URL 查询参数形态的敏感值：?access_token=xxx&key=xxx（词表与 JSON/Map 键名族对齐，AccessKey/apiKey 均命中） */
    private static final Pattern URL_SECRET = Pattern.compile(
            "(?i)([?&](?:access_token|accesskey|apikey|api_key|token|key|secret|password|passwd|pwd|sign)=)[^&\\s\"']+");

    /** Authorization 头形态：Bearer xxx / Basic xxx（(?i) 下 [a-z] 已等价覆盖 A-Z，无需双段范围） */
    private static final Pattern BEARER_SECRET = Pattern.compile(
            "(?i)\\b(Bearer|Basic)\\s+[a-z0-9._~+/=-]{8,}");

    /**
     * 敏感键名词表（大小写不敏感，键名包含任一项即命中）。
     * 词表化收口 S1541/S1067：判定逻辑由 10 段 || 表达式改为循环遍历，语义不变。
     */
    private static final List<String> SENSITIVE_KEY_WORDS = List.of(
            "password", "passwd", "pwd", "secret", "token", "apikey",
            "api_key", "accesskey", "authorization", "privatekey");

    private SqlLogDesensitizer() {
    }

    /**
     * 对单条日志文本做脱敏，null 直接返回。
     */
    public static String desensitize(String message) {
        if (message == null || message.isEmpty()) {
            return message;
        }
        String result = replaceIfSensitive(message, JSON_SECRET, 2, MASK);
        result = replaceIfSensitive(result, MAP_TOSTRING_SECRET, 2, "******");
        result = URL_SECRET.matcher(result).replaceAll("$1******");
        result = BEARER_SECRET.matcher(result).replaceAll("$1 ******");
        return result;
    }

    /**
     * 敏感词判定：键名包含词表任一项即命中（大小写不敏感）。
     * 与原正则键名族一致：password/passwd/pwd/secret/token/apikey/api_key/accesskey/
     * authorization/privatekey。
     */
    private static boolean isSensitiveKeyName(String key) {
        if (key == null || key.isEmpty()) {
            return false;
        }
        String lower = key.toLowerCase(Locale.ROOT);
        for (String word : SENSITIVE_KEY_WORDS) {
            if (lower.contains(word)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 按 groupIndex 取出键名，敏感才替换。非敏感命中（如 a=1&access_token=xxx 中先命中的 a）
     * 不能整段跳过：值内部可能嵌套敏感键，需对值子串递归处理（值长度严格递减，递归必终止）。
     */
    private static String replaceIfSensitive(String input, Pattern pattern, int groupIndex, String replacement) {
        StringBuilder sb = new StringBuilder(input.length());
        Matcher matcher = pattern.matcher(input);
        int last = 0;
        while (matcher.find()) {
            String key = matcher.group(groupIndex);
            if (isSensitiveKeyName(key)) {
                sb.append(input, last, matcher.start(1));
                sb.append(matcher.group(1));
                sb.append(replacement);
                // 整个匹配（含原值）已被 group1 + replacement 覆盖，游标推进到匹配末尾
                last = matcher.end();
            } else {
                // 非敏感键：保留 key 分隔符，值内部递归扫描嵌套敏感键
                sb.append(input, last, matcher.start(1));
                sb.append(matcher.group(1));
                String value = input.substring(matcher.end(1), matcher.end());
                sb.append(replaceIfSensitive(value, pattern, groupIndex, replacement));
                last = matcher.end();
            }
        }
        sb.append(input, last, input.length());
        return sb.toString();
    }
}
