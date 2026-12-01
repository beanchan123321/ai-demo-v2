package com.aidemo.api.ontology.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class OntDataBinding {
    private Long id;
    private Long tenantId;
    private Long classId;
    private String sourceService;
    private String datasetOrTable;
    private String primaryKeyField;
    private String displayField;
    private String fieldMappingJson;
    private String rowScopeField;
    private String maskRuleCodesJson;
    private String driftStatus;
    private Boolean enabled;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
