package com.aidemo.api.aigateway.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 租户配额实体（对应 ai_tenant_quota 表）。
 */
@Data
public class AiTenantQuota {
    private Long id;
    private Long tenantId;
    private Integer qpsLimit;
    private Long dailyTokenLimit;
    private Integer isEnabled;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
