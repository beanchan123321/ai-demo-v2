package com.aidemo.api.kb.base.entity;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 知识库快慢双通道异步幂等任务实体（对应 kb_async_task 表）。
 */
@Getter
@Setter
public class KbAsyncTask {
    private Long id;
    private Long tenantId;
    private Long docId;
    private Integer docVersion;
    private Long wikiPageId;
    private String lane;
    private String taskType;
    private String status;
    private Integer retryCount;
    private LocalDateTime nextRetryAt;
    private LocalDateTime leaseExpireAt;
    private String lockedBy;
    private String errorMsg;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
