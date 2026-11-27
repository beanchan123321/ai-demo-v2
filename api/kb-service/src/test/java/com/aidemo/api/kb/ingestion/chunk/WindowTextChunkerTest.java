package com.aidemo.api.kb.ingestion.chunk;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WindowTextChunkerTest {

    private final WindowTextChunker chunker = new WindowTextChunker();

    @Test
    void shortTextShouldReturnSingleChunkWithIdenticalWindow() {
        String text = "企业智能中枢是统一平台。";
        List<WindowTextChunker.ChunkSlice> slices = chunker.split(text, 500, 0.2);

        assertEquals(1, slices.size());
        assertEquals(text, slices.getFirst().content());
        assertEquals(text, slices.getFirst().windowContent());
    }

    @Test
    void emptyOrBlankTextShouldReturnEmptyList() {
        assertTrue(chunker.split("", 500, 0.2).isEmpty());
        assertTrue(chunker.split("   \n ", 500, 0.2).isEmpty());
        assertTrue(chunker.split(null, 500, 0.2).isEmpty());
    }

    @Test
    void multiChunkShouldAlignToSentenceEndAndBuildWindowContext() {
        String s1 = "第一句介绍企业知识库架构。";
        String s2 = "第二句说明向量检索流程。";
        String s3 = "第三句说明图谱抽取规则。";
        String text = s1 + s2 + s3; // length ~ 39

        List<WindowTextChunker.ChunkSlice> slices = chunker.split(text, 16, 0.25);

        assertTrue(slices.size() >= 2);
        // 首块：无前文窗口，仅有后文窗口
        WindowTextChunker.ChunkSlice first = slices.getFirst();
        assertTrue(first.content().endsWith("。"));
        assertEquals(0, first.startOffset());
        assertTrue(first.windowContent().startsWith(first.content()));
        assertTrue(first.windowContent().length() > first.content().length());

        // 尾块：有前文窗口，无后文超出
        WindowTextChunker.ChunkSlice last = slices.getLast();
        assertEquals(text.length(), last.endOffset());
        assertTrue(last.windowContent().endsWith(last.content()));
        assertTrue(last.windowContent().length() > last.content().length());
    }
}
