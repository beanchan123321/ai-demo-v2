package com.aidemo.api.agent.dag;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;

/**
 * 统一证据协议：KB 与 DW 节点向编排器及 Synthesizer 输出的标准化结构。
 *
 * <p>{@code summary} 仅承载给 LLM 的精简统计/结论，严禁将大批量 {@code entityIds} 写入其中；
 * 完整明细通过 {@code rawPayload} 旁路透传给前端分轨渲染。
 */
public record AgentEvidence(
        String stepId,
        SourceType sourceType,
        String summary,
        JsonNode rawPayload,
        List<CitationRef> citations,
        ExtractedEntities extractedEntities
) {

    public enum SourceType {
        KNOWLEDGE_BASE,
        DATA_WAREHOUSE
    }

    public record CitationRef(
            String kind,
            String refId,
            String title,
            List<Long> chunkIds
    ) {
    }

    public record ExtractedEntities(
            String entityType,
            String idKind,
            List<String> entityIds,
            boolean resolved,
            boolean truncated,
            int totalCount
    ) {
    }
}
