package com.aidemo.api.kb.ingestion.clean;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

/**
 * 版面去噪清洗器：清理页眉页脚页码、水印残留、不可见控制字符与连续冗余空行。
 */
@Order(10)
@Component
public class LayoutNoiseCleaner implements TextCleaner {

    private static final Pattern CONTROL_CHARS = Pattern.compile("[\\p{Cntrl}&&[^\r\n\t]]");
    /** 页码行按语种拆成三条低复杂度正则（S5843），依次替换与合并版语义一致 */
    private static final Pattern CN_PAGE_NUMBERS = Pattern.compile(
            "(?m)^\\s*第\\s*\\d+\\s*页(?:\\s*/\\s*共\\s*\\d+\\s*页)?\\s*$");
    private static final Pattern EN_PAGE_NUMBERS = Pattern.compile(
            "(?miu)^\\s*Page\\s+\\d+(?:\\s+of\\s+\\d+)?\\s*$");
    private static final Pattern DASH_PAGE_NUMBERS = Pattern.compile(
            "(?m)^\\s*-\\s*\\d+\\s*-\\s*$");
    private static final Pattern WATERMARK_LINES = Pattern.compile(
            "(?miu)^\\s*(?:内部资料\\s*请勿外传|机密文件\\s*严禁复制|CONFIDENTIAL\\s*-\\s*INTERNAL\\s*USE\\s*ONLY)\\s*$");
    private static final Pattern MULTI_BLANK_LINES = Pattern.compile("\\r?\\n{3,}");
    private static final Pattern MULTI_SPACES = Pattern.compile("[ \\t]{2,}");

    @Override
    public String clean(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String s = CONTROL_CHARS.matcher(text).replaceAll("");
        s = CN_PAGE_NUMBERS.matcher(s).replaceAll("");
        s = EN_PAGE_NUMBERS.matcher(s).replaceAll("");
        s = DASH_PAGE_NUMBERS.matcher(s).replaceAll("");
        s = WATERMARK_LINES.matcher(s).replaceAll("");
        s = MULTI_SPACES.matcher(s).replaceAll(" ");
        s = MULTI_BLANK_LINES.matcher(s).replaceAll("\n\n");
        return s.trim();
    }
}
