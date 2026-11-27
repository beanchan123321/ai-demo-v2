package com.aidemo.api.kb.ingestion.chunk;

import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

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

    public record ChunkSlice(
            String content,
            String windowContent,
            int startOffset,
            int endOffset,
            int windowStart,
            int windowEnd
    ) {}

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
            int nextStart = end - effectiveOverlap;
            start = nextStart > start ? nextStart : end;
        }

        List<ChunkSlice> result = new ArrayList<>(spans.size());
        for (int[] span : spans) {
            int s = span[0];
            int e = span[1];
            int winStart = Math.max(0, s - expand);
            int winEnd = Math.min(len, e + expand);
            result.add(new ChunkSlice(
                    normalized.substring(s, e),
                    normalized.substring(winStart, winEnd),
                    s,
                    e,
                    winStart,
                    winEnd
            ));
        }
        return result;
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
