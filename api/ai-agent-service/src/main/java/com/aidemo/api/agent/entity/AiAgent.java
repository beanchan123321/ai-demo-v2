package com.aidemo.api.agent.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class AiAgent {
    private Long id;
    private Long tenantId;
    private String code;
    private String name;
    private String roleType;
    private String description;
    private String systemPrompt;
    private String modelAlias;
    private String routerModelAlias;
    private String kbIdsJson;
    private Integer maxSteps;
    private Integer tokenBudget;
    private Boolean enabled;
    private Long deleted;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
