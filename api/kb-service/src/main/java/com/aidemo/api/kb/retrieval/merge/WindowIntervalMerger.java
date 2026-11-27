package com.aidemo.api.kb.retrieval.merge;

import com.aidemo.api.kb.retrieval.dto.RetrievalDtos;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 窗口区间合并器：
 * 按 doc_id 分组后，利用 window_start / window_end 将重叠或相邻的 900 字窗口合并为连续不重复段落。
 */
@Component
public class WindowIntervalMerger {

    public List<RetrievalDtos.MergedPassage> merge(List<RetrievalDtos.ChunkCandidate> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        Map<Long, List<RetrievalDtos.ChunkCandidate>> byDoc = new LinkedHashMap<>();
        for (RetrievalDtos.ChunkCandidate c : candidates) {
            byDoc.computeIfAbsent(c.docId(), k -> new ArrayList<>()).add(c);
        }

        List<RetrievalDtos.MergedPassage> result = new ArrayList<>();
        for (Map.Entry<Long, List<RetrievalDtos.ChunkCandidate>> entry : byDoc.entrySet()) {
            long docId = entry.getKey();
            List<RetrievalDtos.ChunkCandidate> sorted = entry.getValue().stream()
                    .sorted(Comparator.comparingInt(RetrievalDtos.ChunkCandidate::windowStart)
                            .thenComparingInt(RetrievalDtos.ChunkCandidate::windowEnd))
                    .toList();

            RetrievalDtos.ChunkCandidate first = sorted.getFirst();
            int curStart = first.windowStart();
            int curEnd = first.windowEnd();
            StringBuilder curText = new StringBuilder(safeText(first));
            List<Long> curChunkIds = new ArrayList<>();
            curChunkIds.add(first.chunkId());

            for (int i = 1; i < sorted.size(); i++) {
                RetrievalDtos.ChunkCandidate next = sorted.get(i);
                String nextText = safeText(next);
                if (next.windowStart() <= curEnd) {
                    int overlap = Math.min(curEnd - next.windowStart(), nextText.length());
                    if (next.windowEnd() > curEnd && overlap < nextText.length()) {
                        curText.append(nextText.substring(Math.max(0, overlap)));
                        curEnd = next.windowEnd();
                    }
                    curChunkIds.add(next.chunkId());
                } else {
                    result.add(new RetrievalDtos.MergedPassage(docId, curChunkIds, curStart, curEnd, curText.toString()));
                    curStart = next.windowStart();
                    curEnd = next.windowEnd();
                    curText = new StringBuilder(nextText);
                    curChunkIds = new ArrayList<>();
                    curChunkIds.add(next.chunkId());
                }
            }
            result.add(new RetrievalDtos.MergedPassage(docId, curChunkIds, curStart, curEnd, curText.toString()));
        }
        return result;
    }

    private String safeText(RetrievalDtos.ChunkCandidate c) {
        if (StringUtils.hasText(c.windowContent())) {
            return c.windowContent();
        }
        return c.content() != null ? c.content() : "";
    }
}
