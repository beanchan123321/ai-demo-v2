package com.aidemo.api.ontology.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class OntAction {
    private Long id;
    private Long tenantId;
    private Long classId;
    private String actionCode;
    private String actionName;
    private String aliasesJson;
    private String description;
    private String targetType;
    private String targetCode;
    private String targetService;
    private String httpMethod;
    private String endpointPath;
    private String paramMappingJson;
    private String requiredPermCode;
    private Boolean requireApproval;
    private String riskLevel;
    private Boolean requiresConfirmation;
    private String confusableWith;
    private String requiredSlots;
    private String driftStatus;
    private Boolean enabled;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    /**
     * 运行时补充字段，不落库：动作所属本体类的编码。
     *
     * <p>对外返回动作清单时只带数字 {@code classId}，模型会把它当成 {@code classCode}
     * 直接回传给语义上下文/对象预览接口，产生「本体类不存在」的无效重试。
     * 这里显式带上编码，让调用方无需再猜 ID 与编码的对应关系。
     */
    private String classCode;
}
