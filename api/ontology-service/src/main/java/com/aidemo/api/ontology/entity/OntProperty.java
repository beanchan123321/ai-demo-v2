package com.aidemo.api.ontology.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class OntProperty {
    private Long id;
    private Long tenantId;
    private Long classId;
    private String code;
    private String name;
    private String dataType;
    private Boolean isRequired;
    private String aliasesJson;
    private String propertyKind;
    private String metricFormula;
    private Long deleted;
    private Long createdBy;
    private Long updatedBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
