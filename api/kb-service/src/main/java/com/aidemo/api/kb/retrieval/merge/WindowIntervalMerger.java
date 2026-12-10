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
            MergeState state = new MergeState(first.windowStart(), first.windowEnd(),
                    new StringBuilder(safeText(first)), new ArrayList<>(List.of(first.chunkId())),
                    safePath(first));

            for (int i = 1; i < sorted.size(); i++) {
                RetrievalDtos.ChunkCandidate next = sorted.get(i);
                if (next.windowStart() <= state.curEnd()) {
                    state = mergeAdjacent(next, state);
                } else {
                    state = startNewInterval(next, docId, result, state);
                }
            }
            result.add(new RetrievalDtos.MergedPassage(docId, state.curChunkIds(), state.curStart(),
                    state.curEnd(), state.curText().toString()));
        }
        return result;
    }

    /** 邻接窗口合并：重叠部分按字符区间去重后拼接，跨 sectionPath 时自动插入小节分隔标题。 */
    private static MergeState mergeAdjacent(RetrievalDtos.ChunkCandidate next, MergeState state) {
        String nextText = safeText(next);
        int overlap = Math.min(state.curEnd() - next.windowStart(), nextText.length());
        if (next.windowEnd() > state.curEnd() && overlap < nextText.length()) {
            String nextPath = safePath(next);
            if (StringUtils.hasText(nextPath) && !nextPath.equals(state.curSectionPath())) {
                state.curText().append("\n### ").append(nextPath).append("\n");
                state.setCurSectionPath(nextPath);
            }
            state.curText().append(nextText.substring(Math.max(0, overlap)));
            state.setCurEnd(next.windowEnd());
        }
        state.curChunkIds().add(next.chunkId());
        return state;
    }

    /** 开启新区间（S134 配套提取，语义不变） */
    private static MergeState startNewInterval(RetrievalDtos.ChunkCandidate next, long docId,
                                               List<RetrievalDtos.MergedPassage> result, MergeState state) {
        result.add(new RetrievalDtos.MergedPassage(docId, state.curChunkIds(), state.curStart(), state.curEnd(),
                state.curText().toString()));
        return new MergeState(next.windowStart(), next.windowEnd(), new StringBuilder(safeText(next)),
                new ArrayList<>(List.of(next.chunkId())), safePath(next));
    }

    /** 单文档合并游标状态（S134 拆分用可变承载） */
    private static final class MergeState {
        private final int curStart;
        private int curEnd;
        private final StringBuilder curText;
        private final List<Long> curChunkIds;
        private String curSectionPath;

        private MergeState(int curStart, int curEnd, StringBuilder curText, List<Long> curChunkIds, String curSectionPath) {
            this.curStart = curStart;
            this.curEnd = curEnd;
            this.curText = curText;
            this.curChunkIds = curChunkIds;
            this.curSectionPath = curSectionPath;
        }

        private int curStart() {
            return curStart;
        }

        private int curEnd() {
            return curEnd;
        }

        private StringBuilder curText() {
            return curText;
        }

        private List<Long> curChunkIds() {
            return curChunkIds;
        }

        private void setCurEnd(int curEnd) {
            this.curEnd = curEnd;
        }

        private String curSectionPath() {
            return curSectionPath;
        }

        private void setCurSectionPath(String curSectionPath) {
            this.curSectionPath = curSectionPath;
        }
    }

    private static String safePath(RetrievalDtos.ChunkCandidate c) {
        return c.sectionPath() != null ? c.sectionPath().trim() : "";
    }

    private static String safeText(RetrievalDtos.ChunkCandidate c) {
        if (StringUtils.hasText(c.windowContent())) {
            return c.windowContent();
        }
        return c.content() != null ? c.content() : "";
    }
}
