package com.aidemo.api.agent.entity;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class AiRouteEvalRun {
    private Long id;
    private Long tenantId;
    private Integer totalCases;
    private BigDecimal agentAccuracy;
    private BigDecimal skillAccuracy;
    private Long avgLatencyMs;
    private String detailJson;
    private LocalDateTime createdAt;
}
