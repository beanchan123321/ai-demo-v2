package com.aidemo.api.ontology.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 实体主键抽取规则（KnowledgeEntityBinding）：声明本体类在知识库侧如何得到实体主键。
 */
@Data
public class OntEntityKeyRule {
    private Long id;
    private Long tenantId;
    private Long classId;
    /** METADATA / ALIAS_RESOLVE / LLM_EXTRACT */
    private String idStrategy;
    private String metadataField;
    /** LOW / MEDIUM / HIGH */
    private String sensitivity;
    private Boolean enabled;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
