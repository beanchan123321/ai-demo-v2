package com.aidemo.api.agent.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class AiAgentRun {
    private Long id;
    private Long tenantId;
    private Long userId;
    private String traceId;
    private Long agentId;
    private String agentCode;
    private String agentName;
    private String userMessage;
    private String finalAnswer;
    private String status;
    private Integer stepCount;
    private Integer lastStepNo;
    private Integer totalTokens;
    private Long latencyMs;
    private String messagesJson;
    private String checkpointJson;
    private String errorMessage;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
