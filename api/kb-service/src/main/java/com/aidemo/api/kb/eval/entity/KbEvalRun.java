package com.aidemo.api.kb.eval.entity;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
public class KbEvalRun {
    private Long id;
    private Long tenantId;
    private Long kbId;
    private String configSnapshotJson;
    private Integer totalCases;
    private BigDecimal hitRateAt5;
    private BigDecimal keywordHitRate;
    private Long avgLatencyMs;
    private String detailJson;
    private LocalDateTime createdAt;
}
