package com.aidemo.api.kb.ingestion.clean;

import com.aidemo.api.kb.ingestion.chunk.WindowTextChunker;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 责任链式文档清洗与切片质量过滤门面。
 */
@Component
public class DocumentCleaningChain {

    private final List<TextCleaner> cleaners;
    private final ChunkQualityFilter chunkQualityFilter;

    public DocumentCleaningChain() {
        this(List.of(new LayoutNoiseCleaner(), new PiiMaskingCleaner(), new PromptInjectionCleaner()),
                new ChunkQualityFilter());
    }

    @Autowired
    public DocumentCleaningChain(List<TextCleaner> cleaners, ChunkQualityFilter chunkQualityFilter) {
        this.cleaners = cleaners != null ? cleaners : List.of();
        this.chunkQualityFilter = chunkQualityFilter != null ? chunkQualityFilter : new ChunkQualityFilter();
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
}
