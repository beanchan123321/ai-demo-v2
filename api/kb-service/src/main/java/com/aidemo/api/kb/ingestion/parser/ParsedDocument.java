package com.aidemo.api.kb.ingestion.parser;

import java.util.List;

/**
 * 统一文档解析结果，所有格式均输出保留标题层级与表格结构的标准 Markdown。
 */
public record ParsedDocument(
        String markdownContent,
        String parserType,
        int pageCount,
        ParseMetadata metadata
) {
    public record ParseMetadata(
            List<String> headings,
            int tableCount,
            int imageCount,
            boolean degraded,
            String degradeReason
    ) {
        public static ParseMetadata of(List<String> headings, int tableCount, int imageCount) {
            return new ParseMetadata(headings != null ? List.copyOf(headings) : List.of(),
                    tableCount, imageCount, false, null);
        }

        public ParseMetadata withDegraded(String reason) {
            return new ParseMetadata(headings, tableCount, imageCount, true, reason);
        }
    }

    public ParsedDocument withDegraded(String reason) {
        ParseMetadata nextMeta = metadata != null
                ? metadata.withDegraded(reason)
                : new ParseMetadata(List.of(), 0, 0, true, reason);
        return new ParsedDocument(markdownContent, parserType, pageCount, nextMeta);
    }
}
