package com.aidemo.api.agent.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 内容型配置版本（提示词 / 技能 SOP / 工具说明 / 话术模板 / 消息）。
 *
 * <p>{@code published_guard} 是数据库生成列，只在库内参与唯一约束，映射层不读不写。
 */
@Data
public class AiContentVersion {
    private Long id;
    private Long tenantId;
    private String contentType;
    private String contentCode;
    private Integer version;
    private String body;
    private String checksum;
    private String status;
    private String changeNote;
    private String createdBy;
    private String publishedBy;
    private LocalDateTime publishedAt;
    private LocalDateTime archivedAt;
    private Integer rolledBackFrom;
    private Long deleted;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
