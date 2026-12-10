package com.aidemo.api.kb.retrieval.entity;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * RAG 知识缺口记录实体（对应 kb_knowledge_gap 表）。
 */
@Getter
@Setter
public class KbKnowledgeGap {
    private Long id;
    private Long tenantId;
    private Long kbId;
    private String queryText;
    private String queryHash;
    private String rewrittenQuery;
    private BigDecimal topScore;
    private BigDecimal threshold;
    private Integer hitCount;
    private LocalDateTime lastHitAt;
    private Boolean resolved;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
