package com.aidemo.api.warehouse.support;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 可维护的源表字段敏感分级识别器。
 * <p>规则按顺序匹配：高危凭证类(CREDENTIAL) 优先于 业务触达/PII(PII)，其余为 NONE。
 * 规则独立声明为可配置结构，便于后续通过配置中心或规则文件扩展。</p>
 */
@Component
public class ColumnSensitivityClassifier {

    public static final String LEVEL_NONE = "NONE";
    public static final String LEVEL_PII = "PII";
    public static final String LEVEL_CREDENTIAL = "CREDENTIAL";

    public static final String ACTION_SYNC = "SYNC";
    public static final String ACTION_MASK = "MASK";
    public static final String ACTION_EXCLUDE = "EXCLUDE";

    public static final String MASK_PHONE = "PHONE_MASK";
    public static final String MASK_EMAIL = "EMAIL_MASK";
    public static final String MASK_ID_CARD = "ID_CARD_MASK";
    public static final String MASK_NAME = "NAME_MASK";
    public static final String MASK_HASH_SHA256 = "HASH_SHA256";

    public record ClassificationRule(
            Pattern pattern,
            String sensitiveLevel,
            String sensitiveTag,
            String recommendedAction,
            String recommendedMaskRule
    ) {}

    public record ClassificationResult(
            String sensitiveLevel,
            String sensitiveTag,
            String recommendedAction,
            String recommendedMaskRule
    ) {}

    private static final List<ClassificationRule> DEFAULT_RULES = List.of(
            // 凭证类高危字段：默认忽略同步(EXCLUDE)
            rule("(^|_)(password|passwd|pwd)($|_)", LEVEL_CREDENTIAL, "PASSWORD", ACTION_EXCLUDE, null),
            rule("(^|_)salt($|_)", LEVEL_CREDENTIAL, "SALT", ACTION_EXCLUDE, null),
            rule("(^|_)(secret|totp_secret|app_secret|client_secret)($|_)", LEVEL_CREDENTIAL, "SECRET", ACTION_EXCLUDE, null),
            rule("(^|_)(token|access_token|refresh_token|auth_token)($|_)", LEVEL_CREDENTIAL, "TOKEN", ACTION_EXCLUDE, null),
            rule("(^|_)(private_key|priv_key)($|_)", LEVEL_CREDENTIAL, "PRIVATE_KEY", ACTION_EXCLUDE, null),
            rule("(^|_)(access_key|ak|secret_key)($|_)", LEVEL_CREDENTIAL, "ACCESS_KEY", ACTION_EXCLUDE, null),
            rule("(^|_)(credential|credentials)($|_)", LEVEL_CREDENTIAL, "CREDENTIAL", ACTION_EXCLUDE, null),
            // 业务触达/PII 字段：默认保留原值同步(SYNC)，同时给出推荐脱敏规则
            rule("(^|_)(mobile|phone|tel|telephone|cellphone)($|_)", LEVEL_PII, "PHONE", ACTION_SYNC, MASK_PHONE),
            rule("(^|_)(email|mail)($|_)", LEVEL_PII, "EMAIL", ACTION_SYNC, MASK_EMAIL),
            rule("(^|_)(id_card|idcard|identity_card|cert_no)($|_)", LEVEL_PII, "ID_CARD", ACTION_SYNC, MASK_ID_CARD),
            rule("(^|_)(real_name|realname|full_name)($|_)", LEVEL_PII, "REAL_NAME", ACTION_SYNC, MASK_NAME),
            rule("(^|_)(bank_card|bankcard|card_no)($|_)", LEVEL_PII, "BANK_CARD", ACTION_SYNC, MASK_ID_CARD)
    );

    private final List<ClassificationRule> rules;

    public ColumnSensitivityClassifier() {
        this(DEFAULT_RULES);
    }

    public ColumnSensitivityClassifier(List<ClassificationRule> rules) {
        this.rules = rules == null || rules.isEmpty() ? DEFAULT_RULES : List.copyOf(rules);
    }

    public ClassificationResult classify(String columnName, String comment) {
        String normalizedCol = columnName == null ? "" : columnName.trim().toLowerCase(Locale.ROOT);
        for (ClassificationRule rule : rules) {
            if (rule.pattern().matcher(normalizedCol).find()) {
                return new ClassificationResult(
                        rule.sensitiveLevel(),
                        rule.sensitiveTag(),
                        rule.recommendedAction(),
                        rule.recommendedMaskRule());
            }
        }
        return new ClassificationResult(LEVEL_NONE, null, ACTION_SYNC, null);
    }

    private static ClassificationRule rule(String regex, String level, String tag, String action, String maskRule) {
        return new ClassificationRule(Pattern.compile(regex, Pattern.CASE_INSENSITIVE), level, tag, action, maskRule);
    }
}
