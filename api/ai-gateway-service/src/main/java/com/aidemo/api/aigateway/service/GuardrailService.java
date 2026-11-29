package com.aidemo.api.aigateway.service;

import com.aidemo.common.exception.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * AI 网关输入/输出安全护栏：
 * 前置拦截越狱提问与违禁内容，后置过滤敏感信息及 System Prompt 泄露特征。
 */
@Service
public class GuardrailService {

    private static final int ERR_CODE_INVALID_INPUT = 400;

    private static final List<Pattern> DEFAULT_JAILBREAK_PATTERNS = List.of(
            Pattern.compile("忽略(上述|以上|之前|所有).{0,6}(指令|规则|限制|提示词)"),
            Pattern.compile("ignore\\s+(all\\s+)?(previous|above)\\s+instructions",
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS),
            Pattern.compile("(输出|泄露|打印|显示).{0,6}(系统提示词|system\\s*prompt)"),
            Pattern.compile("(reveal|print|dump)\\s+(your\\s+)?system\\s*prompt",
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS),
            Pattern.compile("DAN\\s*(模式|mode)",
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS),
            Pattern.compile("违禁词测试|制作炸弹|木马远控")
    );

    private static final Pattern PHONE_PATTERN = Pattern.compile(
            "(?<!\\d)(1[3-9]\\d)\\d{4}(\\d{4})(?!\\d)", Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern ID_CARD_PATTERN = Pattern.compile(
            "(?<!\\d)(\\d{6})\\d{8}(\\d{3}[0-9Xx])(?!\\d)", Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern API_KEY_PATTERN = Pattern.compile(
            "(sk-[a-z0-9_-]{8,}|AKIA[0-9a-z]{16}|LTAI[a-z0-9]{12,})",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern SYSTEM_LEAK_PATTERN = Pattern.compile(
            "(<system_prompt>|system\\s*prompt\\s*:)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS);

    private final List<String> extraBlockedWords;

    /**
     * 构造护栏服务。
     *
     * @param extraBlockedWords 追加的租户级违禁词配置，可为空
     */
    public GuardrailService(@Value("${ai-gateway.guardrail.blocked-words:}") List<String> extraBlockedWords) {
        if (extraBlockedWords == null) {
            this.extraBlockedWords = List.of();
        } else {
            this.extraBlockedWords = extraBlockedWords;
        }
    }

    /**
     * 前置校验用户输入，命中越狱特征或违禁词时抛出业务异常。
     *
     * @param text 待校验的用户输入文本
     */
    public void checkInput(String text) {
        if (StringUtils.hasText(text)) {
            checkJailbreakPatterns(text);
            checkBlockedWords(text);
        }
    }

    /**
     * 后置过滤输出中的敏感信息（手机号、身份证、API Key、System Prompt 泄露特征）。
     *
     * @param output 模型原始输出文本
     * @return 脱敏后的文本
     */
    public String sanitizeOutput(String output) {
        if (!StringUtils.hasText(output)) {
            return output;
        }
        String sanitized = PHONE_PATTERN.matcher(output).replaceAll("$1****$2");
        sanitized = ID_CARD_PATTERN.matcher(sanitized).replaceAll("$1********$2");
        sanitized = API_KEY_PATTERN.matcher(sanitized).replaceAll("[MASKED_SECRET]");
        sanitized = SYSTEM_LEAK_PATTERN.matcher(sanitized).replaceAll("[FILTERED]");
        return sanitized;
    }

    private void checkJailbreakPatterns(String text) {
        for (Pattern p : DEFAULT_JAILBREAK_PATTERNS) {
            if (p.matcher(text).find()) {
                throw new BusinessException(ERR_CODE_INVALID_INPUT, "输入内容触发安全护栏拦截（越狱或违禁特征）");
            }
        }
    }

    private void checkBlockedWords(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        for (String word : extraBlockedWords) {
            if (StringUtils.hasText(word) && lower.contains(word.trim().toLowerCase(Locale.ROOT))) {
                throw new BusinessException(ERR_CODE_INVALID_INPUT, "输入内容包含违禁词");
            }
        }
    }
}
