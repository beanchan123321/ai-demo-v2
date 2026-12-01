package com.aidemo.api.agent.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class AiAgentStep {
    private Long id;
    private Long tenantId;
    private Long runId;
    private Integer stepNo;
    private String agentCode;
    private String stepType;
    private String skillCode;
    private String toolCode;
    private String toolArgsJson;
    private String argsHash;
    private String idempotencyKey;
    private String toolResultSummary;
    private String approvalStatus;
    private String approvalComment;
    private Integer tokensUsed;
    private Long latencyMs;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
    private String guardrailAction;
    private LocalDateTime createdAt;
}
