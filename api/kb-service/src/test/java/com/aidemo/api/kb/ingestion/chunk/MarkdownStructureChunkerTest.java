package com.aidemo.api.kb.ingestion.chunk;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MarkdownStructureChunkerTest {

    private final MarkdownStructureChunker chunker = new MarkdownStructureChunker();

    @Test
    void shouldInjectHeadingBreadcrumbAndPreserveWindowOffsets() {
        String md = """
                # 系统总览
                
                ## 摄取链路
                
                ### 解析路由
                
                多格式解析路由负责把文档统一转换为标准 Markdown，并保留标题层级与表格结构。
                """;
        MarkdownStructureChunker.Options opts = new MarkdownStructureChunker.Options(300, 40, 300, true, true);

        List<WindowTextChunker.ChunkSlice> slices = chunker.split(md, "知识库白皮书", opts);

        assertEquals(1, slices.size());
        WindowTextChunker.ChunkSlice slice = slices.getFirst();
        assertFalse(slice.content().startsWith("[知识库白皮书"));
        assertEquals("系统总览 > 摄取链路 > 解析路由", slice.sectionPath());
        assertTrue(slice.content().contains("多格式解析路由负责把文档统一转换为标准 Markdown"));
        assertTrue(slice.windowStart() >= 0);
        assertTrue(slice.windowEnd() <= md.trim().length());
        assertTrue(slice.windowContent().contains("多格式解析路由"));
    }

    @Test
    void shouldSplitOversizedTableWithOriginalHeaderAndSeparator() {
        String md = """
                # 指标清单
                
                | 编号 | 指标名称 | 目标值 |
                | --- | --- | --- |
                | M1 | 向量召回率指标 | 90% |
                | M2 | 关键词召回率指标 | 85% |
                | M3 | 端到端响应延迟指标 | 500ms |
                | M4 | 切片结构完整率指标 | 99% |
                """;
        MarkdownStructureChunker.Options opts = new MarkdownStructureChunker.Options(95, 20, 120, true, true);

        List<WindowTextChunker.ChunkSlice> slices = chunker.split(md, "SLA", opts);

        assertTrue(slices.size() >= 2, "超长表格应按行拆分为多个分片");
        for (WindowTextChunker.ChunkSlice slice : slices) {
            assertTrue(slice.content().contains("| 编号 | 指标名称 | 目标值 |"), "每个分片必须补全表头");
            assertTrue(slice.content().contains("| --- | --- | --- |"), "每个分片必须补全分隔线");
            assertTrue(slice.windowStart() <= slice.startOffset());
            assertTrue(slice.windowEnd() >= slice.endOffset());
        }
    }

    @Test
    void shouldProtectCodeBlockAsAtomicUnit() {
        String md = """
                # 代码示例
                
                ```java
                public class Demo {
                    public String hello() {
                        return "world-with-very-long-method-body-that-must-stay-intact";
                    }
                }
                ```
                """;
        MarkdownStructureChunker.Options opts = new MarkdownStructureChunker.Options(60, 15, 100, true, true);

        List<WindowTextChunker.ChunkSlice> slices = chunker.split(md, "开发手册", opts);

        assertEquals(1, slices.size(), "代码块应作为原子块不被拦腰截断");
        assertTrue(slices.getFirst().content().contains("```java"));
        assertTrue(slices.getFirst().content().contains("```"));
    }
}
