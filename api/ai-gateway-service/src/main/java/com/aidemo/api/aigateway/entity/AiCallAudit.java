package com.aidemo.api.aigateway.entity;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * AI 调用审计与成本统计实体（严禁存储原始明文 Prompt 与响应正文）。
 */
@Getter
@Setter
public class AiCallAudit {
    private Long id;
    private String traceId;
    private Long tenantId;
    private Long userId;
    private String modelAlias;
    private String callType;
    private Integer promptTokens;
    private Integer completionTokens;
    private Integer totalTokens;
    private BigDecimal estimatedCost;
    private Long latencyMs;
    private String status;
    private String guardrailAction;
    private String errorCode;
    private LocalDateTime createdAt;
}
