package com.aidemo.api.agent.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class AiToolRegistry {
    private Long id;
    private String code;
    private String name;
    private String description;
    private String targetService;
    private String httpMethod;
    private String endpointPath;
    private String inputSchemaJson;
    private String riskLevel;
    private String requiredPerm;
    private String ontologyClassCode;
    private String sourceType;
    private Long mcpServerId;
    private Boolean enabled;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
