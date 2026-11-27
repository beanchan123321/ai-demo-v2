package com.aidemo.api.kb.common;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 所有表的公共列：租户、逻辑删除（0=正常）与审计。 */
@Getter
@Setter
public abstract class BaseEntity {
    private Long id;
    private Long tenantId;
    private Long deleted;
    private Long createdBy;
    private Long updatedBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
