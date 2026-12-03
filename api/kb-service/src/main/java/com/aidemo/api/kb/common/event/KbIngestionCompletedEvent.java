package com.aidemo.api.kb.common.event;

import java.time.Instant;
import java.util.List;

/**
 * Phase 1 文档切片与知识图谱抽取完成后发布的领域事件，触发 LLM Wiki 自动合成与增量更新。
 */
public record KbIngestionCompletedEvent(
        Long tenantId,
        Long kbId,
        Long docId,
        String docTitle,
        List<String> entityIds,
        Long operatorId,
        Instant occurredAt,
        boolean skipWikiSynthesis
) {
    /** 向后兼容 7 参构造器（默认触发 Wiki 合成）。 */
    public KbIngestionCompletedEvent(
            Long tenantId,
            Long kbId,
            Long docId,
            String docTitle,
            List<String> entityIds,
            Long operatorId,
            Instant occurredAt
    ) {
        this(tenantId, kbId, docId, docTitle, entityIds, operatorId, occurredAt, false);
    }
}
