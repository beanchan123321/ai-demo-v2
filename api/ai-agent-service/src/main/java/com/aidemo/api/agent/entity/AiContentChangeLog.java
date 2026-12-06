package com.aidemo.api.agent.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 内容型配置变更审计流水。
 */
@Data
public class AiContentChangeLog {
    private Long id;
    private Long tenantId;
    private String contentType;
    private String contentCode;
    private String action;
    private Integer fromVersion;
    private Integer toVersion;
    private String operator;
    private String reason;
    private LocalDateTime createdAt;
}
