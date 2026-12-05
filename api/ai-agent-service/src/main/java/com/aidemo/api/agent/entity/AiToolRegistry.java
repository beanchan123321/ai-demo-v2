package com.aidemo.api.agent.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class AiToolRegistry {
    private Long id;
    private String code;
    private String name;
    private String description;
    private String targetService;
    private String httpMethod;
    private String endpointPath;
    private String inputSchemaJson;
    /**
     * 请求体模板（可选，JSON 对象）。
     *
     * <p>由注册表声明「工具入参 → 下游请求体」的映射，执行器不再按工具编码拼装请求。
     * 支持 {@code {{name}}} 取单个入参、{@code {{params}}} 取参数对象、{@code {{rest}}} 取剩余入参。
     */
    private String requestBodyTemplate;
    private String riskLevel;
    private String requiredPerm;
    private String ontologyClassCode;
    private String sourceType;
    private Long mcpServerId;
    private Boolean enabled;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
