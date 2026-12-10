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

    public record WikiHit(
            long wikiId,
            String title,
            String summary,
            double score,
            String topicKey,
            String scopeKey
    ) {
        public WikiHit(long wikiId, String title, String summary, double score) {
            this(wikiId, title, summary, score, "", "");
        }
    }

    public record ChunkCandidate(
            long chunkId,
            long docId,
            String content,
            String windowContent,
            int windowStart,
            int windowEnd,
            double score,
            String sectionPath
    ) {
        public ChunkCandidate(
                long chunkId,
                long docId,
                String content,
                String windowContent,
                int windowStart,
                int windowEnd,
                double score
        ) {
            this(chunkId, docId, content, windowContent, windowStart, windowEnd, score, "");
        }
    }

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

    public record PreFilter(
            java.util.Set<String> orgScope,
            java.util.Set<String> visibleRoles,
            String bizEntity,
            boolean titleBoostOnFallback,
            String scopeKey
    ) {
        public PreFilter(java.util.Set<String> orgScope, java.util.Set<String> visibleRoles,
                         String bizEntity, boolean titleBoostOnFallback) {
            this(orgScope, visibleRoles, bizEntity, titleBoostOnFallback, null);
        }

        public static PreFilter empty() {
            return new PreFilter(java.util.Set.of(), java.util.Set.of(), null, false, null);
        }
    }

    public record DocAuthorityMeta(
            long docId,
            String title,
            Long deptId,
            double authorityScore,
            String scopeKey
    ) {
        public DocAuthorityMeta(long docId, String title, Long deptId, double authorityScore) {
            this(docId, title, deptId, authorityScore, "");
        }
    }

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
        private boolean rerankDegraded;
        private String chatModel;
        private boolean entityFilterFallback;
        private String appliedPreFilter;
        private boolean semanticCacheHit;
        private boolean rejected;
        private boolean needClarify;
        private String routeTarget = "KB";
        private List<String> subQueries = List.of();
        private boolean conflictDetected;
        private String rewrittenQuery;
        private String pathMode = "AGENTIC_PARALLEL";
        private long retrievalLatencyMs;
        private String recallSummary;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @SuppressWarnings("java:S9438")
    public static class RetrievalContext {
        private List<WikiHit> wikiHits = List.of();
        private List<String> graphPaths = List.of();
        private List<MergedPassage> mergedPassages = List.of();
        private List<String> clarifyTopics = List.of();
        private List<DocAuthorityMeta> docMetas = List.of();
        private RetrievalTrace trace = new RetrievalTrace();
    }
}
