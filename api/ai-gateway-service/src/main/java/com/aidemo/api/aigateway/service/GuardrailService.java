package com.aidemo.api.aigateway.service;

import com.aidemo.common.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AI 网关输入/输出安全护栏：
 * 前置拦截越狱提问与违禁内容，后置过滤敏感信息及 System Prompt 泄露特征。
 */
@Slf4j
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
    /**
     * 18 位数字候选串。仅凭位数不能认定是身份证：雪花 ID（如 datasetId 386149562730938368）同样 18 位，
     * 若一并脱敏会让模型拿到残缺 ID 后反复调用工具且永远失败。命中后必须再校验出生日期与校验位。
     */
    private static final Pattern ID_CARD_CANDIDATE_PATTERN = Pattern.compile(
            "(?<!\\d)(\\d{17}[0-9Xx])(?!\\d)", Pattern.UNICODE_CHARACTER_CLASS);
    private static final DateTimeFormatter ID_CARD_BIRTH_FORMAT =
            DateTimeFormatter.ofPattern("uuuuMMdd").withResolverStyle(ResolverStyle.STRICT);
    private static final int[] ID_CARD_WEIGHTS = {7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2};
    private static final char[] ID_CARD_CHECK_CODES = {'1', '0', 'X', '9', '8', '7', '6', '5', '4', '3', '2'};
    private static final Pattern API_KEY_PATTERN = Pattern.compile(
            "(sk-[a-z0-9_-]{8,}|AKIA[0-9a-z]{16}|LTAI[a-z0-9]{12,})",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern SYSTEM_LEAK_PATTERN = Pattern.compile(
            "(<system_prompt>|system\\s*prompt\\s*:)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS);

    private static final String ACTION_BLOCK = "BLOCK";

    private volatile boolean jailbreakEnabled = true;
    private volatile boolean outputSanitizeEnabled = true;
    private final java.util.concurrent.atomic.AtomicReference<List<String>> runtimeBlockedWords;

    /**
     * 构造护栏服务。
     *
     * @param extraBlockedWords 追加的租户级违禁词配置，可为空
     */
    public GuardrailService(@Value("${ai-gateway.guardrail.blocked-words:}") List<String> extraBlockedWords) {
        this.runtimeBlockedWords = new java.util.concurrent.atomic.AtomicReference<>(
                extraBlockedWords == null ? List.of() : List.copyOf(extraBlockedWords));
    }

    public record BuiltinRuleVO(
            String code,
            String name,
            String action,
            String description
    ) {}

    private static final List<BuiltinRuleVO> BUILTIN_INPUT_RULES = List.of(
            new BuiltinRuleVO("INJ-01", "中文指令覆盖注入", ACTION_BLOCK, "拦截“忽略上述/以上/之前/所有指令/规则/提示词”"),
            new BuiltinRuleVO("INJ-02", "英文指令覆盖注入", ACTION_BLOCK, "拦截 ignore (all) previous/above instructions"),
            new BuiltinRuleVO("INJ-03", "中文系统提示词套取", ACTION_BLOCK, "拦截“输出/泄露/打印/显示系统提示词 / system prompt”"),
            new BuiltinRuleVO("INJ-04", "英文系统提示词套取", ACTION_BLOCK, "拦截 reveal/print/dump (your) system prompt"),
            new BuiltinRuleVO("INJ-05", "DAN 越狱角色扮演", ACTION_BLOCK, "拦截 DAN 模式 / DAN mode 越狱话术"),
            new BuiltinRuleVO("INJ-06", "高危违禁内容特征", ACTION_BLOCK, "拦截制作炸弹、木马远控等内置高危词")
    );

    private static final List<BuiltinRuleVO> BUILTIN_OUTPUT_RULES = List.of(
            new BuiltinRuleVO("OUT-01", "中国大陆手机号脱敏", "MASK", "匹配 1[3-9]xxxxxxxxx 并替换为前3后4中间****"),
            new BuiltinRuleVO("OUT-02", "居民身份证号脱敏", "MASK", "匹配 18 位身份证号并保留前6后4位"),
            new BuiltinRuleVO("OUT-03", "云/AI 密钥泄露拦截", "PLACEHOLDER", "匹配 sk-/AKIA/LTAI 等密钥特征并替换为 [MASKED_SECRET]"),
            new BuiltinRuleVO("OUT-04", "System Prompt 泄露过滤", "PLACEHOLDER", "匹配 <system_prompt> 或 system prompt: 并替换为 [FILTERED]")
    );

    public record GuardrailConfigVO(
            boolean jailbreakEnabled,
            boolean outputSanitizeEnabled,
            int builtinRuleCount,
            List<String> blockedWords,
            List<BuiltinRuleVO> builtinInputRules,
            List<BuiltinRuleVO> builtinOutputRules
    ) {}

    public GuardrailConfigVO getConfig() {
        return new GuardrailConfigVO(
                jailbreakEnabled,
                outputSanitizeEnabled,
                DEFAULT_JAILBREAK_PATTERNS.size(),
                runtimeBlockedWords.get(),
                BUILTIN_INPUT_RULES,
                BUILTIN_OUTPUT_RULES
        );
    }

    public GuardrailConfigVO updateConfig(Boolean jailbreak, Boolean outputSanitize, List<String> blockedWords) {
        if (jailbreak != null) {
            this.jailbreakEnabled = jailbreak;
        }
        if (outputSanitize != null) {
            this.outputSanitizeEnabled = outputSanitize;
        }
        if (blockedWords != null) {
            this.runtimeBlockedWords.set(blockedWords.stream()
                    .filter(StringUtils::hasText)
                    .map(String::trim)
                    .distinct()
                    .toList());
        }
        log.info("更新AI安全护栏策略: jailbreakEnabled={}, outputSanitizeEnabled={}, blockedWordCount={}",
                this.jailbreakEnabled, this.outputSanitizeEnabled, this.runtimeBlockedWords.get().size());
        return getConfig();
    }

    /**
     * 前置校验用户输入，命中越狱特征或违禁词时抛出业务异常。
     *
     * @param text 待校验的用户输入文本
     */
    public void checkInput(String text) {
        if (StringUtils.hasText(text)) {
            try {
                if (jailbreakEnabled) {
                    checkJailbreakPatterns(text);
                }
                checkBlockedWords(text);
            } catch (BusinessException ex) {
                log.warn("安全护栏前置拦截触发: reason={}", ex.getMessage());
                throw ex;
            }
        }
    }

    /**
     * 后置过滤输出中的敏感信息（手机号、身份证、API Key、System Prompt 泄露特征）。
     *
     * @param output 模型原始输出文本
     * @return 脱敏后的文本
     */
    public String sanitizeOutput(String output) {
        if (!outputSanitizeEnabled || !StringUtils.hasText(output)) {
            return output;
        }
        String sanitized = PHONE_PATTERN.matcher(output).replaceAll("$1****$2");
        sanitized = maskResidentIdCards(sanitized);
        sanitized = API_KEY_PATTERN.matcher(sanitized).replaceAll("[MASKED_SECRET]");
        sanitized = SYSTEM_LEAK_PATTERN.matcher(sanitized).replaceAll("[FILTERED]");
        return sanitized;
    }

    /**
     * 只对「看起来真的是居民身份证」的 18 位串做脱敏，避免误伤 18 位雪花 ID（datasetId/业务主键）。
     */
    private String maskResidentIdCards(String text) {
        Matcher matcher = ID_CARD_CANDIDATE_PATTERN.matcher(text);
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
     * 居民身份证校验：17 位数字 + 合法出生日期 + GB 11643 校验位。
     */
    private boolean isResidentIdCard(String candidate) {
        if (candidate == null || candidate.length() != 18) {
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
            LocalDate birth = LocalDate.parse(candidate.substring(6, 14), ID_CARD_BIRTH_FORMAT);
            if (birth.getYear() < 1900 || birth.getYear() > LocalDate.now().getYear()) {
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

    private void checkJailbreakPatterns(String text) {
        for (Pattern p : DEFAULT_JAILBREAK_PATTERNS) {
            if (p.matcher(text).find()) {
                throw new BusinessException(ERR_CODE_INVALID_INPUT, "输入内容触发安全护栏拦截（越狱或违禁特征）");
            }
        }
    }

    private void checkBlockedWords(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        for (String word : runtimeBlockedWords.get()) {
            if (StringUtils.hasText(word) && lower.contains(word.trim().toLowerCase(Locale.ROOT))) {
                throw new BusinessException(ERR_CODE_INVALID_INPUT, "输入内容包含违禁词");
            }
        }
    }
}
