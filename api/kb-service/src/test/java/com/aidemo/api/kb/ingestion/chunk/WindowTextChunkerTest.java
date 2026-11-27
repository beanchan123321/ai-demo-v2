package com.aidemo.api.kb.ingestion.chunk;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WindowTextChunkerTest {

    private final WindowTextChunker chunker = new WindowTextChunker();

    @Test
    void shortTextShouldReturnSingleChunkWithFullWindowOffsets() {
        String text = "企业智能中枢是统一平台。";
        List<WindowTextChunker.ChunkSlice> slices = chunker.split(text, 300, 40, 300);

        assertEquals(1, slices.size());
        assertEquals(text, slices.getFirst().content());
        assertEquals(text, slices.getFirst().windowContent());
        assertEquals(0, slices.getFirst().windowStart());
        assertEquals(text.length(), slices.getFirst().windowEnd());
    }

    @Test
    void emptyOrBlankTextShouldReturnEmptyList() {
        assertTrue(chunker.split("", 300, 40, 300).isEmpty());
        assertTrue(chunker.split("   \n ", 300, 40, 300).isEmpty());
        assertTrue(chunker.split(null, 300, 40, 300).isEmpty());
    }

    @Test
    void smallToBigShouldPreserveOverlapAndExpandWindowWithOffsets() {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= 30; i++) {
            sb.append("第").append(i).append("句介绍企业智能中枢的向量检索与知识图谱能力。");
        }
        String text = sb.toString();

        List<WindowTextChunker.ChunkSlice> slices = chunker.split(text, 300, 40, 300);

        assertTrue(slices.size() >= 3);
        WindowTextChunker.ChunkSlice first = slices.getFirst();
        assertTrue(first.content().endsWith("。"));
        assertEquals(0, first.windowStart());
        assertTrue(first.windowEnd() > first.endOffset());
        assertTrue(first.windowContent().length() > first.content().length());

        // 验证相邻块存在重叠
        WindowTextChunker.ChunkSlice second = slices.get(1);
        assertTrue(second.startOffset() < first.endOffset());
        assertTrue(second.windowStart() <= Math.max(0, second.startOffset() - 300));

        // 尾块窗口截止到文本末尾
        WindowTextChunker.ChunkSlice last = slices.getLast();
        assertEquals(text.length(), last.endOffset());
        assertEquals(text.length(), last.windowEnd());
    }
}
