package com.aidemo.api.ontology.entity;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class OntKnowledgeBinding {
    private Long id;
    private Long tenantId;
    private Long classId;
    private String targetType;
    private Long targetId;
    private BigDecimal bindingWeight;
    private String driftStatus;
    private Boolean enabled;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
