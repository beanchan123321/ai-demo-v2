package com.aidemo.api.kb.ingestion.clean;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

/**
 * PII 敏感信息脱敏清洗器：在入库和向量化前掩码手机号、身份证号、银行卡号、明文密码及 API Key/AK-SK。
 */
@Order(20)
@Component
public class PiiMaskingCleaner implements TextCleaner {

    private static final Pattern ID_CARD = Pattern.compile("(?<!\\d)[1-9]\\d{5}(?:19|20)\\d{2}(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\\d|3[01])\\d{3}[0-9Xx](?!\\d)");
    private static final Pattern BANK_CARD = Pattern.compile("(?<!\\d)(?:4\\d{15}|5[1-5]\\d{14}|62\\d{14,17})(?!\\d)");
    private static final Pattern PHONE = Pattern.compile("(?<!\\d)(1[3-9]\\d)\\d{4}(\\d{4})(?!\\d)");
    private static final Pattern PLAINTEXT_PASSWORD = Pattern.compile("(?i)(password|passwd|pwd|密码)\\s*([:=])\\s*['\"]?([^\\s,'\";]{3,})['\"]?");
    private static final Pattern API_KEY_PREFIX = Pattern.compile("\\b(?:sk|ak|rk)-[A-Za-z0-9_-]{16,}\\b|\\bAKIA[0-9A-Z]{16}\\b");
    private static final Pattern NAMED_SECRET = Pattern.compile("(?i)(api[_-]?key|secret[_-]?key|access[_-]?token|app[_-]?secret)\\s*([:=])\\s*['\"]?[A-Za-z0-9_\\-]{10,}['\"]?");

    @Override
    public String clean(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String s = ID_CARD.matcher(text).replaceAll("[ID_CARD_MASKED]");
        s = BANK_CARD.matcher(s).replaceAll("[BANK_CARD_MASKED]");
        s = PHONE.matcher(s).replaceAll("$1****$2");
        s = PLAINTEXT_PASSWORD.matcher(s).replaceAll("$1$2[PASSWORD_MASKED]");
        s = API_KEY_PREFIX.matcher(s).replaceAll("[API_KEY_MASKED]");
        s = NAMED_SECRET.matcher(s).replaceAll("$1$2[SECRET_MASKED]");
        return s;
    }
}
