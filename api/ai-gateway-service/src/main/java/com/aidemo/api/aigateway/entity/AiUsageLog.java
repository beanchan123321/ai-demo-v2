package com.aidemo.api.aigateway.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * AI 调用审计日志实体（对应 ai_usage_log 表）。
 */
@Data
public class AiUsageLog {

    private Long id;
    private Long tenantId;
    private String traceId;
    private String callerService;
    private String bizScene;
    private String logicCode;
    private String actualModelName;
    private Integer inputTokens;
    private Integer outputTokens;
    private Long latencyMs;
    private String status;
    private String errorMsg;
    private LocalDateTime createdAt;
}
