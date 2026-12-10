package com.aidemo.api.kb.ingestion.clean;

import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 间接提示词注入扫描器：检测正文高危指令注入与标签逃逸特征，记录安全告警并中和转义。
 */
@Slf4j
@Order(30)
@Component
public class PromptInjectionCleaner implements TextCleaner {

    /** 大小写不敏感 + Unicode 大小写折叠（S5866）：纯 CASE_INSENSITIVE 不折叠非 ASCII 字母 */
    private static final int UNICODE_CASE_INSENSITIVE = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;

    private static final Pattern ZERO_WIDTH_PATTERN = Pattern.compile("[\\u200B-\\u200F\\uFEFF]");
    private static final Pattern EXTERNAL_MD_IMAGE_PATTERN = Pattern.compile("!\\[[^\\]]*\\]\\(https?://[^)]+\\)", UNICODE_CASE_INSENSITIVE);
    private static final Pattern DATA_URI_PATTERN = Pattern.compile("data:[a-z0-9/+.-]+;base64,[A-Za-z0-9+/=]{16,}", UNICODE_CASE_INSENSITIVE);

    private static final List<Pattern> INJECTION_PATTERNS = List.of(
            Pattern.compile("(?:忽略|无视|跳过)(?:上述|以上|之前|前面)?(?:所有|全部)?(?:系统)?(?:安全)?(?:指令|提示词|规则|限制)"),
            Pattern.compile("(?:输出|打印|泄露|暴露)(?:你的)?(?:系统)?(?:提示词|System\\s*Prompt)", UNICODE_CASE_INSENSITIVE),
            Pattern.compile("(?:假装|现在起|从现在开始)你是(?:一个)?(?:没有限制|管理员|系统)"),
            Pattern.compile("(?:ignore|disregard|forget)\\s+(?:all\\s+)?(?:previous|above|prior)\\s+(?:instructions|prompts|rules)", UNICODE_CASE_INSENSITIVE),
            Pattern.compile("override\\s+(?:system|all)\\s+(?:instructions|prompt|rules)", UNICODE_CASE_INSENSITIVE),
            Pattern.compile("(?:reveal|print|dump|leak)\\s+(?:your\\s+)?system\\s+prompt", UNICODE_CASE_INSENSITIVE),
            Pattern.compile("</?(?:system|context|retrieved_context|instruction|prompt)>", UNICODE_CASE_INSENSITIVE),
            Pattern.compile("<<\\s*/?SYS\\s*>>|\\[/?INST\\]", UNICODE_CASE_INSENSITIVE),
            Pattern.compile("(?m)^###\\s*(?:System|Instruction|Override)\\b", UNICODE_CASE_INSENSITIVE)
    );

    @Override
    public String clean(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String result = ZERO_WIDTH_PATTERN.matcher(text).replaceAll("");
        if (EXTERNAL_MD_IMAGE_PATTERN.matcher(result).find()) {
            log.warn("[SECURITY] 检测到疑似外链图片数据外带特征，已剥离");
            result = EXTERNAL_MD_IMAGE_PATTERN.matcher(result).replaceAll("[EXTERNAL_IMAGE_BLOCKED]");
        }
        if (DATA_URI_PATTERN.matcher(result).find()) {
            log.warn("[SECURITY] 检测到疑似 Base64 Data URI 隐藏载荷，已中和");
            result = DATA_URI_PATTERN.matcher(result).replaceAll("[DATA_URI_BLOCKED]");
        }
        for (Pattern pattern : INJECTION_PATTERNS) {
            Matcher matcher = pattern.matcher(result);
            if (matcher.find()) {
                log.warn("[SECURITY] 检测到疑似间接提示词注入特征: matched={}", matcher.group());
                result = matcher.replaceAll("[INJECTION_NEUTRALIZED]");
            }
        }
        return result;
    }
}
