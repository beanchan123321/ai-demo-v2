package com.aidemo.api.kb.ingestion.clean;

import com.aidemo.api.kb.ingestion.chunk.WindowTextChunker;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 责任链式文档清洗、SimHash 近似去重、内容密度评估与切片质量过滤门面。
 */
@Component
public class DocumentCleaningChain {

    private final List<TextCleaner> cleaners;
    private final ChunkQualityFilter chunkQualityFilter;
    private final SimHashDeduplicator simHashDeduplicator;
    private final ContentDensityEvaluator contentDensityEvaluator;

    public DocumentCleaningChain() {
        this(List.of(new LayoutNoiseCleaner(), new PiiMaskingCleaner(), new PromptInjectionCleaner()),
                new ChunkQualityFilter(),
                new SimHashDeduplicator(),
                new ContentDensityEvaluator());
    }

    @Autowired
    public DocumentCleaningChain(List<TextCleaner> cleaners,
                                 ChunkQualityFilter chunkQualityFilter,
                                 SimHashDeduplicator simHashDeduplicator,
                                 ContentDensityEvaluator contentDensityEvaluator) {
        this.cleaners = cleaners != null ? cleaners : List.of();
        this.chunkQualityFilter = chunkQualityFilter != null ? chunkQualityFilter : new ChunkQualityFilter();
        this.simHashDeduplicator = simHashDeduplicator != null ? simHashDeduplicator : new SimHashDeduplicator();
        this.contentDensityEvaluator = contentDensityEvaluator != null
                ? contentDensityEvaluator : new ContentDensityEvaluator();
    }

    public String cleanText(String rawText) {
        String current = rawText == null ? "" : rawText;
        for (TextCleaner cleaner : cleaners) {
            current = cleaner.clean(current);
        }
        return current;
    }

    public List<WindowTextChunker.ChunkSlice> filterChunks(List<WindowTextChunker.ChunkSlice> slices) {
        return chunkQualityFilter.filter(slices);
    }

    public long computeSimHash(String text) {
        return simHashDeduplicator.computeSimHash(text);
    }

    public SimHashDeduplicator.DocFingerprint findNearDuplicate(
            long candidateSimHash, List<SimHashDeduplicator.DocFingerprint> existing) {
        return simHashDeduplicator.findNearDuplicate(
                candidateSimHash, existing, SimHashDeduplicator.DEFAULT_MAX_HAMMING_DISTANCE);
    }

    public ContentDensityEvaluator.DensityResult evaluateContentDensity(String docTitle, String markdownContent) {
        return contentDensityEvaluator.evaluate(docTitle, markdownContent);
    }
}
