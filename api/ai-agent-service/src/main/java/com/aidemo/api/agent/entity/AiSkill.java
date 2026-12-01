package com.aidemo.api.agent.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class AiSkill {
    private Long id;
    private Long tenantId;
    private String code;
    private String name;
    private String description;
    private String instructionsMd;
    private Integer version;
    private String status;
    private String visibility;
    private Long deleted;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
