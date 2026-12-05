package com.aidemo.api.ontology.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public final class OntologyDtos {

    private OntologyDtos() {
    }

    public record IdReq(@NotNull(message = "id 不能为空") Long id) {}

    public record ClassReq(
            Long id,
            Long parentId,
            @NotBlank(message = "code 不能为空") String code,
            @NotBlank(message = "name 不能为空") String name,
            String aliasesJson,
            Boolean isPlatformBase,
            String approvalStatus
    ) {}

    public record PropertyReq(
            Long id,
            @NotNull(message = "classId 不能为空") Long classId,
            @NotBlank(message = "code 不能为空") String code,
            @NotBlank(message = "name 不能为空") String name,
            @NotBlank(message = "dataType 不能为空") String dataType,
            Boolean isRequired,
            String aliasesJson,
            String propertyKind,
            String metricFormula
    ) {}

    public record RelationReq(
            Long id,
            @NotNull(message = "sourceClassId 不能为空") Long sourceClassId,
            @NotNull(message = "targetClassId 不能为空") Long targetClassId,
            @NotBlank(message = "code 不能为空") String code,
            @NotBlank(message = "name 不能为空") String name,
            String aliasesJson
    ) {}

    public record DataBindingReq(
            Long id,
            @NotNull(message = "classId 不能为空") Long classId,
            @NotBlank(message = "sourceService 不能为空") String sourceService,
            @NotBlank(message = "datasetOrTable 不能为空") String datasetOrTable,
            @NotBlank(message = "primaryKeyField 不能为空") String primaryKeyField,
            @NotBlank(message = "displayField 不能为空") String displayField,
            String fieldMappingJson,
            String rowScopeField,
            String maskRuleCodesJson,
            Boolean enabled
    ) {}

    public record KnowledgeBindingReq(
            Long id,
            @NotNull(message = "classId 不能为空") Long classId,
            @NotBlank(message = "targetType 不能为空") String targetType,
            @NotNull(message = "targetId 不能为空") Long targetId,
            BigDecimal bindingWeight,
            Boolean enabled
    ) {}

    public record ActionReq(
            Long id,
            @NotNull(message = "classId 不能为空") Long classId,
            @NotBlank(message = "actionCode 不能为空") String actionCode,
            @NotBlank(message = "actionName 不能为空") String actionName,
            String aliasesJson,
            @NotBlank(message = "description 不能为空") String description,
            @NotBlank(message = "targetType 不能为空") String targetType,
            @NotBlank(message = "targetCode 不能为空") String targetCode,
            String paramMappingJson,
            String requiredPermCode,
            Boolean requireApproval,
            String riskLevel,
            Boolean requiresConfirmation,
            String confusableWith,
            String requiredSlots,
            Boolean enabled,
            String targetService,
            String httpMethod,
            String endpointPath
    ) {
        public ActionReq(
                Long id,
                Long classId,
                String actionCode,
                String actionName,
                String aliasesJson,
                String description,
                String targetType,
                String targetCode,
                String paramMappingJson,
                String requiredPermCode,
                Boolean requireApproval,
                Boolean enabled) {
            this(id, classId, actionCode, actionName, aliasesJson, description, targetType, targetCode,
                    paramMappingJson, requiredPermCode, requireApproval, null, null, null, null, enabled,
                    null, null, null);
        }

        public ActionReq(
                Long id,
                Long classId,
                String actionCode,
                String actionName,
                String aliasesJson,
                String description,
                String targetType,
                String targetCode,
                String paramMappingJson,
                String requiredPermCode,
                Boolean requireApproval,
                String riskLevel,
                Boolean requiresConfirmation,
                String confusableWith,
                String requiredSlots,
                Boolean enabled) {
            this(id, classId, actionCode, actionName, aliasesJson, description, targetType, targetCode,
                    paramMappingJson, requiredPermCode, requireApproval, riskLevel, requiresConfirmation,
                    confusableWith, requiredSlots, enabled, null, null, null);
        }
    }

    public record BindingQueryReq(Long classId) {}
}
