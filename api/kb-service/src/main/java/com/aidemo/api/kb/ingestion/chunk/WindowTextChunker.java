package com.aidemo.api.kb.ingestion.chunk;

import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Small-to-Big 窗口切片器：
 * 1. 核心块 (content)：目标 chunkSize（默认 300 字），优先在句末标点（。！？\n）软截断，相邻块保留 chunkOverlap（30~50 字）重叠。
 * 2. 推理上下文窗口 (window_content)：以核心块为中心向原文前后各扩展 windowExpandSize（默认 300 字，总计约 900 字），
 *    并记录 windowStart / windowEnd 字符偏移量供后续检索区间合并去重。
 */
@Component
public class WindowTextChunker {

    private static final Set<Character> SENTENCE_ENDINGS = Set.of(
            '。', '！', '？', '；', '.', '!', '?', ';', '\n'
    );
    private static final Pattern PLAIN_SECTION_PATTERN = Pattern.compile(
            "^(?:第[一二三四五六七八九十百0-9]+[章节条款]\\s*.*|[一二三四五六七八九十]+、\\s*.+|\\d+(?:\\.\\d+){1,3}\\s+.+)$");
    private static final int DEFAULT_OVERLAP_MIN = 60;
    private static final int DEFAULT_OVERLAP_MAX = 100;
    private static final int DEFAULT_WIN_MIN = 180;
    private static final int DEFAULT_WIN_MAX = 450;

    public record ChunkSlice(
            String content,
            String windowContent,
            int startOffset,
            int endOffset,
            int windowStart,
            int windowEnd,
            String sectionPath
    ) {
        public ChunkSlice(
                String content,
                String windowContent,
                int startOffset,
                int endOffset,
                int windowStart,
                int windowEnd
        ) {
            this(content, windowContent, startOffset, endOffset, windowStart, windowEnd, "");
        }
    }

    public List<ChunkSlice> split(String text, int chunkSize, int chunkOverlap, int windowExpandSize) {
        if (!StringUtils.hasText(text)) {
            return List.of();
        }
        String normalized = text.trim();
        int effectiveSize = Math.max(50, chunkSize);
        int effectiveOverlap = Math.max(0, Math.min(chunkOverlap, effectiveSize / 2));
        int expand = Math.max(0, windowExpandSize);
        int len = normalized.length();

        if (len <= effectiveSize) {
            return List.of(new ChunkSlice(normalized, normalized, 0, len, 0, len));
        }

        List<int[]> spans = new ArrayList<>();
        int start = 0;
        while (start < len) {
            int rawEnd = Math.min(len, start + effectiveSize);
            int end = rawEnd;
            if (rawEnd < len) {
                int searchFloor = start + (int) (effectiveSize * 0.5);
                int sentenceBreak = findLastSentenceBreak(normalized, searchFloor, rawEnd);
                if (sentenceBreak > start) {
                    end = sentenceBreak;
                }
            }
            if (end <= start) {
                end = rawEnd;
            }
            spans.add(new int[]{start, end});
            if (end >= len) {
                break;
            }
            int nextStart = backtrackSentenceOverlap(normalized, start, end, effectiveOverlap);
            start = nextStart > start ? nextStart : end;
        }

        List<ChunkSlice> result = new ArrayList<>(spans.size());
        for (int[] span : spans) {
            int s = span[0];
            int e = span[1];
            int winStart = snapWindowStart(normalized, s, expand);
            int winEnd = snapWindowEnd(normalized, e, len, expand);
            result.add(new ChunkSlice(
                    normalized.substring(s, e),
                    normalized.substring(winStart, winEnd),
                    s,
                    e,
                    winStart,
                    winEnd,
                    extractPlainSectionPath(normalized, s)
            ));
        }
        return result;
    }

    /** 整句回溯 Overlap：从 [start, end) 末尾回溯 1~2 个完整句子（默认 60~100 字），确保首尾无半句截断。 */
    public static int backtrackSentenceOverlap(String text, int start, int end, int configuredOverlap) {
        if (configuredOverlap <= 0 || end <= start) {
            return end;
        }
        int minBack = Math.min(Math.max(DEFAULT_OVERLAP_MIN, configuredOverlap), (end - start) / 2);
        int maxBack = Math.min(Math.max(DEFAULT_OVERLAP_MAX, configuredOverlap), Math.max(minBack, (end - start) * 2 / 3));
        if (maxBack <= 0) {
            return end;
        }
        int earliest = Math.max(start, end - maxBack);
        int latest = Math.max(start, end - minBack);
        int sentenceCount = 0;
        int candidate = -1;
        for (int i = end - 2; i >= earliest; i--) {
            if (SENTENCE_ENDINGS.contains(text.charAt(i))) {
                int boundary = skipLeadingWhitespace(text, i + 1, end);
                if (boundary > start && boundary < end) {
                    sentenceCount++;
                    candidate = boundary;
                    if (boundary <= latest && sentenceCount >= 1) {
                        return boundary;
                    }
                    if (sentenceCount >= 2) {
                        return boundary;
                    }
                }
            }
        }
        return candidate > start ? candidate : Math.max(start + 1, end - Math.min(configuredOverlap, (end - start) / 2));
    }

    /** 扩窗左边界吸附：围绕 expand（单侧弹性 180~450 字）向最近的段落或完整句子开头对齐。 */
    public static int snapWindowStart(String text, int chunkStart, int expand) {
        if (expand <= 0 || chunkStart <= 0) {
            return Math.max(0, chunkStart);
        }
        int minExpand = expand >= DEFAULT_WIN_MIN ? DEFAULT_WIN_MIN : Math.max(20, expand / 2);
        int maxExpand = expand >= DEFAULT_WIN_MIN ? DEFAULT_WIN_MAX : Math.max(expand, (int) (expand * 1.5));
        int ideal = Math.max(0, chunkStart - expand);
        if (ideal == 0) {
            return 0;
        }
        int lower = Math.max(0, chunkStart - maxExpand);
        int upper = Math.max(0, chunkStart - minExpand);
        int best = -1;
        int bestDist = Integer.MAX_VALUE;
        for (int i = lower; i <= upper; i++) {
            if (i == 0 || SENTENCE_ENDINGS.contains(text.charAt(i - 1))) {
                int snapped = skipLeadingWhitespace(text, i, chunkStart);
                int dist = Math.abs(snapped - ideal);
                if (dist < bestDist) {
                    bestDist = dist;
                    best = snapped;
                }
            }
        }
        return best >= 0 ? best : ideal;
    }

    /** 扩窗右边界吸附：围绕 expand（单侧弹性 180~450 字）向最近的段落或完整句子结尾对齐。 */
    public static int snapWindowEnd(String text, int chunkEnd, int len, int expand) {
        if (expand <= 0 || chunkEnd >= len) {
            return Math.min(len, chunkEnd);
        }
        int minExpand = expand >= DEFAULT_WIN_MIN ? DEFAULT_WIN_MIN : Math.max(20, expand / 2);
        int maxExpand = expand >= DEFAULT_WIN_MIN ? DEFAULT_WIN_MAX : Math.max(expand, (int) (expand * 1.5));
        int ideal = Math.min(len, chunkEnd + expand);
        if (ideal >= len) {
            return len;
        }
        int lower = Math.min(len, chunkEnd + minExpand);
        int upper = Math.min(len, chunkEnd + maxExpand);
        int best = -1;
        int bestDist = Integer.MAX_VALUE;
        for (int i = lower; i <= upper; i++) {
            if (i == len || (i > 0 && SENTENCE_ENDINGS.contains(text.charAt(i - 1)))) {
                int dist = Math.abs(i - ideal);
                if (dist < bestDist) {
                    bestDist = dist;
                    best = i;
                }
            }
        }
        return best >= 0 ? best : ideal;
    }

    /** 轻量正则识别纯文本中的最近中文章节号（如“第一章 总则”、“一、范围”、“1.1 适用对象”）。 */
    public static String extractPlainSectionPath(String text, int offset) {
        if (!StringUtils.hasText(text) || offset < 0) {
            return "";
        }
        int limit = Math.min(offset, text.length());
        int lineStart = 0;
        String lastHeading = "";
        for (int i = 0; i <= limit; i++) {
            if (i == limit || text.charAt(i) == '\n') {
                String line = text.substring(lineStart, i).trim();
                if (!line.isEmpty() && line.length() <= 60) {
                    Matcher m = PLAIN_SECTION_PATTERN.matcher(line);
                    if (m.matches()) {
                        lastHeading = line;
                    }
                }
                lineStart = i + 1;
            }
        }
        return lastHeading;
    }

    private static int skipLeadingWhitespace(String text, int pos, int limit) {
        int cur = pos;
        while (cur < limit && Character.isWhitespace(text.charAt(cur))) {
            cur++;
        }
        return cur;
    }

    private int findLastSentenceBreak(String text, int floor, int ceiling) {
        for (int i = ceiling - 1; i >= floor; i--) {
            if (SENTENCE_ENDINGS.contains(text.charAt(i))) {
                return i + 1;
            }
        }
        return -1;
    }
}
