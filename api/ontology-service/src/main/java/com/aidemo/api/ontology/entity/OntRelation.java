package com.aidemo.api.ontology.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class OntRelation {
    private Long id;
    private Long tenantId;
    private Long sourceClassId;
    private Long targetClassId;
    private String code;
    private String name;
    private String aliasesJson;
    private Long deleted;
    private Long createdBy;
    private Long updatedBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
