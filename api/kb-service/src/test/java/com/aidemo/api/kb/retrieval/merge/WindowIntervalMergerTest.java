package com.aidemo.api.kb.retrieval.merge;

import com.aidemo.api.kb.retrieval.dto.RetrievalDtos;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WindowIntervalMergerTest {

    private final WindowIntervalMerger merger = new WindowIntervalMerger();

    @Test
    void overlappingIntervalsInSameDocShouldMergeWithoutDuplication() {
        // doc 1: [0, 10) "ABCDEFGHIJ" and [6, 16) "GHIJKLMNOP" -> merged [0, 16) "ABCDEFGHIJKLMNOP"
        var c1 = new RetrievalDtos.ChunkCandidate(1L, 100L, "A", "ABCDEFGHIJ", 0, 10, 0.9);
        var c2 = new RetrievalDtos.ChunkCandidate(2L, 100L, "B", "GHIJKLMNOP", 6, 16, 0.8);

        List<RetrievalDtos.MergedPassage> merged = merger.merge(List.of(c2, c1));

        assertEquals(1, merged.size());
        assertEquals(100L, merged.getFirst().docId());
        assertEquals(0, merged.getFirst().windowStart());
        assertEquals(16, merged.getFirst().windowEnd());
        assertEquals("ABCDEFGHIJKLMNOP", merged.getFirst().text());
        assertEquals(List.of(1L, 2L), merged.getFirst().chunkIds());
    }

    @Test
    void adjacentIntervalsShouldMergeContiguously() {
        var c1 = new RetrievalDtos.ChunkCandidate(1L, 100L, "A", "01234", 0, 5, 0.9);
        var c2 = new RetrievalDtos.ChunkCandidate(2L, 100L, "B", "56789", 5, 10, 0.8);

        List<RetrievalDtos.MergedPassage> merged = merger.merge(List.of(c1, c2));

        assertEquals(1, merged.size());
        assertEquals("0123456789", merged.getFirst().text());
        assertEquals(0, merged.getFirst().windowStart());
        assertEquals(10, merged.getFirst().windowEnd());
    }

    @Test
    void disjointIntervalsAndDifferentDocsShouldRemainSeparate() {
        var d1a = new RetrievalDtos.ChunkCandidate(1L, 100L, "A", "AAAA", 0, 4, 0.9);
        var d1b = new RetrievalDtos.ChunkCandidate(2L, 100L, "B", "BBBB", 20, 24, 0.7);
        var d2 = new RetrievalDtos.ChunkCandidate(3L, 200L, "C", "CCCC", 0, 4, 0.85);

        List<RetrievalDtos.MergedPassage> merged = merger.merge(List.of(d1a, d1b, d2));

        assertEquals(3, merged.size());
        assertEquals(100L, merged.get(0).docId());
        assertEquals(0, merged.get(0).windowStart());
        assertEquals(100L, merged.get(1).docId());
        assertEquals(20, merged.get(1).windowStart());
        assertEquals(200L, merged.get(2).docId());
    }
}
