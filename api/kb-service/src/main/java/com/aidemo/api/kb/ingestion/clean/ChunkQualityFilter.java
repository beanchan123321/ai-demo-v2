package com.aidemo.api.kb.ingestion.clean;

import com.aidemo.api.kb.ingestion.chunk.WindowTextChunker;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 切片后质量与去重过滤器：
 * 1. SHA-256 精确去重；
 * 2. 拦截长度 < 20 字的无实质内容碎片；
 * 3. 拦截乱码字符占比过高的低质块。
 */
@Slf4j
@Component
public class ChunkQualityFilter {

    private static final int MIN_EFFECTIVE_CHARS = 20;
    private static final double MAX_GARBLED_RATIO = 0.30;

    public List<WindowTextChunker.ChunkSlice> filter(List<WindowTextChunker.ChunkSlice> slices) {
        if (slices == null || slices.isEmpty()) {
            return List.of();
        }
        Set<String> seenHashes = new HashSet<>();
        List<WindowTextChunker.ChunkSlice> kept = new ArrayList<>(slices.size());
        for (WindowTextChunker.ChunkSlice slice : slices) {
            if (accept(slice, seenHashes)) {
                kept.add(slice);
            }
        }
        return kept;
    }

    /** 单切片质量判定（S135：原循环内 3 个 continue 收敛为布尔判定，丢弃原因日志与顺序不变） */
    private static boolean accept(WindowTextChunker.ChunkSlice slice, Set<String> seenHashes) {
        String content = slice.content() == null ? "" : slice.content().trim();
        if (effectiveLength(content) < MIN_EFFECTIVE_CHARS) {
            log.debug("丢弃过短切片: len={}", content.length());
            return false;
        }
        if (isHighGarbled(content)) {
            log.warn("丢弃高乱码率切片: len={}", content.length());
            return false;
        }
        String hash = FileSecurityValidator.sha256Hex(content);
        if (!seenHashes.add(hash)) {
            log.debug("丢弃重复切片: hash={}", hash);
            return false;
        }
        return true;
    }

    private static int effectiveLength(String text) {
        int count = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (!Character.isWhitespace(c) && !isPunctuation(c)) {
                count++;
            }
        }
        return count;
    }

    /** 乱码字符判定：替换符与全部「非字母数字、非空白、非标点、非允许符号」的字符（S1067 条件符收敛） */
    private static boolean isGarbledChar(char c) {
        if (c == '\uFFFD') {
            return true;
        }
        if (Character.isLetterOrDigit(c) || Character.isWhitespace(c) || isPunctuation(c)) {
            return false;
        }
        return !isAllowedSymbol(c);
    }

    /** 允许保留的自由符号（与原字面量白名单一致，补充 Markdown 表格/引用符号） */
    private static boolean isAllowedSymbol(char c) {
        return c == '-' || c == '_' || c == '/' || c == ':'
                || c == '.' || c == '#' || c == '*' || c == '`'
                || c == '|' || c == '>';
    }

    private static boolean isHighGarbled(String text) {
        if (text.isEmpty()) {
            return true;
        }
        int garbled = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (isGarbledChar(c)) {
                garbled++;
            }
        }
        return ((double) garbled / text.length()) > MAX_GARBLED_RATIO;
    }

    private static boolean isPunctuation(char c) {
        int type = Character.getType(c);
        return type == Character.CONNECTOR_PUNCTUATION
                || type == Character.DASH_PUNCTUATION
                || type == Character.START_PUNCTUATION
                || type == Character.END_PUNCTUATION
                || type == Character.INITIAL_QUOTE_PUNCTUATION
                || type == Character.FINAL_QUOTE_PUNCTUATION
                || type == Character.OTHER_PUNCTUATION;
    }
}
