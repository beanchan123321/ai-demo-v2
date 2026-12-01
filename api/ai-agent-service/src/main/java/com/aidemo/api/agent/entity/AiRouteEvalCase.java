package com.aidemo.api.agent.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class AiRouteEvalCase {
    private Long id;
    private Long tenantId;
    private String question;
    private String expectedAgentCode;
    private String expectedSkillCode;
    private String expectedToolCode;
    private Boolean enabled;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
