package com.aidemo.api.ontology.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class OntAction {
    private Long id;
    private Long tenantId;
    private Long classId;
    private String actionCode;
    private String actionName;
    private String aliasesJson;
    private String description;
    private String targetType;
    private String targetCode;
    private String targetService;
    private String httpMethod;
    private String endpointPath;
    private String paramMappingJson;
    private String requiredPermCode;
    private Boolean requireApproval;
    private String riskLevel;
    private Boolean requiresConfirmation;
    private String confusableWith;
    private String requiredSlots;
    private String driftStatus;
    private Boolean enabled;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
