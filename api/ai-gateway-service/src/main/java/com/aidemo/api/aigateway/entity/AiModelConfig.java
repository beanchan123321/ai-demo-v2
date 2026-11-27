package com.aidemo.api.aigateway.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 动态 AI 模型配置实体（对应 ai_model_config 表）。
 */
@Data
public class AiModelConfig {

    private Long id;
    private Long tenantId;
    private String logicCode;
    private String modelType;
    private String provider;
    private String baseUrl;
    private String apiKeyEncrypted;
    private String actualModelName;
    private Integer timeoutMs;
    private Integer isEnabled;
    private Long isDeleted;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
