package com.aidemo.api.kb.ingestion.chunk;

import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 前后比例上下文切片器：
 * 按 chunkSize 尽量在句末标点处切分出核心 content，再按 contextRatio 向前后截取相邻原文拼装 window_content。
 */
@Component
public class WindowTextChunker {

    private static final Set<Character> SENTENCE_ENDINGS = Set.of(
            '。', '！', '？', '；', '.', '!', '?', ';', '\n'
    );

    public record ChunkSlice(String content, String windowContent, int startOffset, int endOffset) {}

    public List<ChunkSlice> split(String text, int chunkSize, double contextRatio) {
        if (!StringUtils.hasText(text)) {
            return List.of();
        }
        String normalized = text.trim();
        int effectiveSize = Math.max(1, chunkSize);
        double ratio = Math.max(0.0, contextRatio);
        int len = normalized.length();

        if (len <= effectiveSize) {
            return List.of(new ChunkSlice(normalized, normalized, 0, len));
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
            start = end;
        }

        int contextPad = (int) Math.round(effectiveSize * ratio);
        List<ChunkSlice> result = new ArrayList<>(spans.size());
        for (int[] span : spans) {
            int s = span[0];
            int e = span[1];
            int winStart = Math.max(0, s - contextPad);
            int winEnd = Math.min(len, e + contextPad);
            result.add(new ChunkSlice(
                    normalized.substring(s, e),
                    normalized.substring(winStart, winEnd),
                    s,
                    e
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
