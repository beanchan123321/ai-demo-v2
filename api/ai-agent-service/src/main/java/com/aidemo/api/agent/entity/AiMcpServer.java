package com.aidemo.api.agent.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class AiMcpServer {
    private Long id;
    private Long tenantId;
    private String code;
    private String name;
    private String endpointUrl;
    private String transport;
    private String authConfigEnc;
    private Boolean enabled;
    private LocalDateTime lastSyncedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
