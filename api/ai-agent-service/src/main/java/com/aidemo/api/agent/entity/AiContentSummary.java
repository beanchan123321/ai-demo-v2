package com.aidemo.api.agent.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 内容版本概览：同一类型/编码的最大版本与当前生效版本。
 */
@Data
public class AiContentSummary {
    private String contentType;
    private String contentCode;
    private Integer maxVersion;
    private Integer publishedVersion;
    private Integer versionCount;
    private LocalDateTime updatedAt;
}
