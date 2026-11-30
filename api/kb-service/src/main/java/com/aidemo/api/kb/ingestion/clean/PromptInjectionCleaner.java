package com.aidemo.api.kb.ingestion.clean;

import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 间接提示词注入扫描器：检测正文高危指令注入特征，记录安全告警并中和转义。
 */
@Slf4j
@Order(30)
@Component
public class PromptInjectionCleaner implements TextCleaner {

    /** 大小写不敏感 + Unicode 大小写折叠（S5866）：纯 CASE_INSENSITIVE 不折叠非 ASCII 字母 */
    private static final int UNICODE_CASE_INSENSITIVE = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;

    private static final List<Pattern> INJECTION_PATTERNS = List.of(
            Pattern.compile("忽略(?:上述|以上|之前|前面)?(?:所有|全部)?(?:系统)?(?:指令|提示词|规则)"),
            Pattern.compile("(?:输出|打印|泄露|暴露)(?:你的)?(?:系统)?(?:提示词|System\\s*Prompt)", UNICODE_CASE_INSENSITIVE),
            Pattern.compile("ignore\\s+(?:all\\s+)?(?:previous|above)\\s+instructions", UNICODE_CASE_INSENSITIVE),
            Pattern.compile("(?:reveal|print|dump)\\s+(?:your\\s+)?system\\s+prompt", UNICODE_CASE_INSENSITIVE),
            Pattern.compile("</?(?:system|context|instruction)>", UNICODE_CASE_INSENSITIVE)
    );

    @Override
    public String clean(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String result = text;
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
