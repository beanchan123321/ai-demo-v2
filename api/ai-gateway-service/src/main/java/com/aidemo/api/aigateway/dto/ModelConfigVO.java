package com.aidemo.api.aigateway.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 模型配置视图对象（API Key 脱敏返回）。
 */
@Data
public class ModelConfigVO {

    private Long id;
    private Long tenantId;
    private String logicCode;
    private String modelType;
    private String provider;
    private String baseUrl;
    private String apiKeyMasked;
    private String actualModelName;
    private Integer timeoutMs;
    private Integer isEnabled;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
