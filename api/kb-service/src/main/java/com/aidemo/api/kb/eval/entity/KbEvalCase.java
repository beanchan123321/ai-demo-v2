package com.aidemo.api.kb.eval.entity;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
public class KbEvalCase {
    private Long id;
    private Long tenantId;
    private Long kbId;
    private String scenarioCode;
    private String sourceTraceId;
    private String question;
    private String expectedDocIds;
    private String expectedKeywords;
    private Boolean enabled;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
