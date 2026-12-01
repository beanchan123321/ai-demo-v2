package com.aidemo.api.ontology.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class OntClass {
    private Long id;
    private Long tenantId;
    private Long parentId;
    private String code;
    private String name;
    private Integer version;
    private String approvalStatus;
    private String aliasesJson;
    private Boolean isPlatformBase;
    private Long deleted;
    private Long createdBy;
    private Long updatedBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
