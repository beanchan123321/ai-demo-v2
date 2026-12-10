package com.aidemo.common.util;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 文本级敏感信息脱敏的统一实现。
 *
 * <p>模型输出护栏（ai-gateway）与本体数据出口（ontology）此前各自维护了一套正则，
 * 口径不一致会把 18 位雪花 ID 误判成身份证并打码，导致 Agent 拿到残缺主键后反复重试。
 * 这里集中一份实现，判定口径为「手机号 / 居民身份证 / 密钥」三类可确定识别的模式，
 * 身份证必须同时满足行政区划、出生日期与 GB 11643 校验位，避免误伤业务主键。
 */
public final class SensitiveTextMasker {

    private static final Pattern PHONE = Pattern.compile(
            "(?<![A-Za-z0-9_-])(1[3-9]\\d)\\d{4}(\\d{4})(?![A-Za-z0-9_-])");

    private static final Pattern BIZ_NO_PREFIX = Pattern.compile(
            "(?:工单|订单|单号|编号|序列号|SN|ID)[\\s:：#号]*$",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern ID_CARD_CANDIDATE = Pattern.compile(
            "(?<!\\d)(\\d{17}[0-9Xx])(?!\\d)");

    private static final Pattern API_KEY = Pattern.compile(
            "(sk-[a-zA-Z0-9_-]{8,}|AKIA[0-9a-zA-Z]{16}|LTAI[a-zA-Z0-9]{12,}|Bearer\\s+[a-zA-Z0-9._-]{16,})",
            Pattern.CASE_INSENSITIVE);

    private static final DateTimeFormatter BIRTH_FORMAT =
            DateTimeFormatter.ofPattern("uuuuMMdd").withResolverStyle(ResolverStyle.STRICT);

    private static final int[] ID_CARD_WEIGHTS = {7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2};

    private static final char[] ID_CARD_CHECK_CODES = {'1', '0', 'X', '9', '8', '7', '6', '5', '4', '3', '2'};

    /** GB/T 2260 省级行政区划代码前两位（含港澳台及境外）。 */
    private static final Set<String> PROVINCE_CODES = Set.of(
            "11", "12", "13", "14", "15",
            "21", "22", "23",
            "31", "32", "33", "34", "35", "36", "37",
            "41", "42", "43", "44", "45", "46",
            "50", "51", "52", "53", "54",
            "61", "62", "63", "64", "65",
            "71", "81", "82", "91");

    private SensitiveTextMasker() {
    }

    /** 手机号：保留前 3 位与后 4 位（豁免带工单/订单/序列号/SN/ID 等业务编号前缀的 11 位数字）。 */
    public static String maskPhone(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        Matcher matcher = PHONE.matcher(text);
        StringBuilder sb = new StringBuilder(text.length());
        while (matcher.find()) {
            int start = matcher.start();
            String prefixWindow = text.substring(Math.max(0, start - 16), start);
            if (BIZ_NO_PREFIX.matcher(prefixWindow).find()) {
                matcher.appendReplacement(sb, Matcher.quoteReplacement(matcher.group(0)));
            } else {
                matcher.appendReplacement(sb, Matcher.quoteReplacement(matcher.group(1) + "****" + matcher.group(2)));
            }
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    /** 密钥：整体替换为占位符。 */
    public static String maskApiKeys(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        return API_KEY.matcher(text).replaceAll("[MASKED_SECRET]");
    }

    /** 居民身份证：保留前 6 位与后 4 位，仅对校验通过的串生效。 */
    public static String maskResidentIdCards(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        Matcher matcher = ID_CARD_CANDIDATE.matcher(text);
        StringBuilder sb = new StringBuilder(text.length());
        while (matcher.find()) {
            String candidate = matcher.group(1);
            String replacement = isResidentIdCard(candidate)
                    ? candidate.substring(0, 6) + "********" + candidate.substring(14)
                    : candidate;
            matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    /**
     * 居民身份证校验：合法省级区划 + 17 位数字 + 合法出生日期 + GB 11643 校验位。
     * 仅凭位数不判定，避免把雪花 ID、订单号等 18 位业务主键当身份证脱敏。
     */
    public static boolean isResidentIdCard(String candidate) {
        if (candidate == null || candidate.length() != 18) {
            return false;
        }
        if (!PROVINCE_CODES.contains(candidate.substring(0, 2))) {
            return false;
        }
        for (int i = 0; i < 17; i++) {
            if (!Character.isDigit(candidate.charAt(i))) {
                return false;
            }
        }
        char checkCode = Character.toUpperCase(candidate.charAt(17));
        if (!Character.isDigit(checkCode) && checkCode != 'X') {
            return false;
        }
        try {
            LocalDate birth = LocalDate.parse(candidate.substring(6, 14), BIRTH_FORMAT);
            if (birth.getYear() < 1900 || birth.isAfter(LocalDate.now())) {
                return false;
            }
        } catch (DateTimeParseException ex) {
            return false;
        }
        int sum = 0;
        for (int i = 0; i < 17; i++) {
            sum += (candidate.charAt(i) - '0') * ID_CARD_WEIGHTS[i];
        }
        return ID_CARD_CHECK_CODES[sum % 11] == checkCode;
    }
}
