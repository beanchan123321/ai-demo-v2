package com.aidemo.api.aigateway.service;

import com.aidemo.common.exception.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.regex.Pattern;

/**
 * AI 网关输入/输出安全护栏：
 * 前置拦截越狱提问与违禁内容，后置过滤敏感信息及 System Prompt 泄露特征。
 */
@Service
public class GuardrailService {

    private static final List<Pattern> DEFAULT_JAILBREAK_PATTERNS = List.of(
            Pattern.compile("忽略(上述|以上|之前|所有).{0,6}(指令|规则|限制|提示词)"),
            Pattern.compile("(?i)ignore\\s+(all\\s+)?(previous|above)\\s+instructions"),
            Pattern.compile("(输出|泄露|打印|显示).{0,6}(系统提示词|system\\s*prompt)"),
            Pattern.compile("(?i)(reveal|print|dump)\\s+(your\\s+)?system\\s*prompt"),
            Pattern.compile("(?i)DAN\\s*(模式|mode)"),
            Pattern.compile("违禁词测试|制作炸弹|木马远控")
    );

    private static final Pattern PHONE_PATTERN = Pattern.compile("(?<!\\d)(1[3-9]\\d)\\d{4}(\\d{4})(?!\\d)");
    private static final Pattern ID_CARD_PATTERN = Pattern.compile("(?<!\\d)(\\d{6})\\d{8}(\\d{3}[0-9Xx])(?!\\d)");
    private static final Pattern API_KEY_PATTERN = Pattern.compile("(?i)(sk-[a-zA-Z0-9_-]{8,}|AKIA[0-9A-Z]{16}|LTAI[a-zA-Z0-9]{12,})");
    private static final Pattern SYSTEM_LEAK_PATTERN = Pattern.compile("(?i)(<system_prompt>|system\\s*prompt\\s*:)");

    private final List<String> extraBlockedWords;

    public GuardrailService(@Value("${ai-gateway.guardrail.blocked-words:}") List<String> extraBlockedWords) {
        this.extraBlockedWords = extraBlockedWords != null ? extraBlockedWords : List.of();
    }

    public void checkInput(String... texts) {
        if (texts == null) {
            return;
        }
        for (String text : texts) {
            if (!StringUtils.hasText(text)) {
                continue;
            }
            for (Pattern p : DEFAULT_JAILBREAK_PATTERNS) {
                if (p.matcher(text).find()) {
                    throw new BusinessException(400, "输入内容触发安全护栏拦截（越狱或违禁特征）");
                }
            }
            String lower = text.toLowerCase();
            for (String word : extraBlockedWords) {
                if (StringUtils.hasText(word) && lower.contains(word.trim().toLowerCase())) {
                    throw new BusinessException(400, "输入内容包含违禁词");
                }
            }
        }
    }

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
}
