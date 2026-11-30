package com.aidemo.api.kb.retrieval.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Phase 2 检索中间结果与溯源追踪 DTO 集合。
 */
public final class RetrievalDtos {

    private RetrievalDtos() {}

    public record WikiHit(long wikiId, String title, String summary, double score) {}

    public record ChunkCandidate(
            long chunkId,
            long docId,
            String content,
            String windowContent,
            int windowStart,
            int windowEnd,
            double score
    ) {}

    public record MergedPassage(
            long docId,
            List<Long> chunkIds,
            int windowStart,
            int windowEnd,
            String text
    ) {}

    public record CitationItem(
            long docId,
            List<Long> chunkIds,
            int windowStart,
            int windowEnd
    ) {}

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @SuppressWarnings("java:S9438")
    public static class RetrievalTrace {
        private String l1Intent;
        private boolean l2Triggered;
        private boolean wikiShortCircuit;
        private boolean vectorFallback;
        private boolean rerankTriggered;
        private String chatModel;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @SuppressWarnings("java:S9438")
    public static class RetrievalContext {
        private List<WikiHit> wikiHits = List.of();
        private List<String> graphPaths = List.of();
        private List<MergedPassage> mergedPassages = List.of();
        private RetrievalTrace trace = new RetrievalTrace();
    }
}
