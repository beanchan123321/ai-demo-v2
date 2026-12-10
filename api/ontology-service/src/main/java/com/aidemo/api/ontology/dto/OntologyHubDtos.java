package com.aidemo.api.ontology.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * Step 3B 本体中枢核心引擎请求与响应契约。
 */
public final class OntologyHubDtos {

    private OntologyHubDtos() {
    }

    public record SemanticContextVO(
            Long classId,
            String classCode,
            String className,
            Boolean isPlatformBase,
            List<String> aliases,
            List<PropertyItem> attributes,
            List<PropertyItem> metrics,
            List<RelationHop> relations,
            List<DataBindingSummary> dataBindings,
            List<KnowledgeBindingSummary> knowledgeBindings,
            List<ActionSummary> actions,
            long generatedAtEpochMs,
            DatasetIntelligenceVO datasetIntelligence,
            String approvalStatus
    ) {
        public SemanticContextVO(
                Long classId,
                String classCode,
                String className,
                Boolean isPlatformBase,
                List<String> aliases,
                List<PropertyItem> attributes,
                List<PropertyItem> metrics,
                List<RelationHop> relations,
                List<DataBindingSummary> dataBindings,
                List<KnowledgeBindingSummary> knowledgeBindings,
                List<ActionSummary> actions,
                long generatedAtEpochMs,
                DatasetIntelligenceVO datasetIntelligence) {
            this(classId, classCode, className, isPlatformBase, aliases, attributes, metrics,
                    relations, dataBindings, knowledgeBindings, actions, generatedAtEpochMs,
                    datasetIntelligence, null);
        }

        public SemanticContextVO(
                Long classId,
                String classCode,
                String className,
                Boolean isPlatformBase,
                List<String> aliases,
                List<PropertyItem> attributes,
                List<PropertyItem> metrics,
                List<RelationHop> relations,
                List<DataBindingSummary> dataBindings,
                List<KnowledgeBindingSummary> knowledgeBindings,
                List<ActionSummary> actions,
                long generatedAtEpochMs) {
            this(classId, classCode, className, isPlatformBase, aliases, attributes, metrics,
                    relations, dataBindings, knowledgeBindings, actions, generatedAtEpochMs, null, null);
        }
    }

    public record DatasetIntelligenceVO(
            Long datasetId,
            String summary,
            String timeRange,
            String updateFrequency,
            String dataDomain,
            List<String> recommendedFilters,
            List<String> recommendedDimensions,
            List<String> recommendedMetrics,
            String recommendedTimeField,
            List<FieldMetaSummary> fieldMetas
    ) {}

    public record FieldMetaSummary(
            String fieldName,
            String displayName,
            String enumValues,
            boolean sensitive,
            boolean indexed,
            String description,
            String sensitiveLevel,
            boolean masked,
            String maskRule
    ) {
        public FieldMetaSummary(String fieldName, String displayName, String enumValues,
                                boolean sensitive, boolean indexed, String description) {
            this(fieldName, displayName, enumValues, sensitive, indexed, description, null, false, null);
        }
    }

    public record PropertyItem(
            Long id,
            String code,
            String name,
            String dataType,
            String propertyKind,
            String metricFormula,
            List<String> aliases,
            boolean required
    ) {}

    public record RelationHop(
            int hop,
            String code,
            String name,
            String direction,
            Long sourceClassId,
            String sourceClassCode,
            Long targetClassId,
            String targetClassCode,
            List<String> aliases
    ) {}

    public record DataBindingSummary(
            Long id,
            String sourceService,
            String datasetOrTable,
            String primaryKeyField,
            String displayField,
            String rowScopeField,
            List<String> maskRuleCodes,
            String driftStatus
    ) {}

    public record KnowledgeBindingSummary(
            Long id,
            String targetType,
            Long targetId,
            BigDecimal bindingWeight,
            String driftStatus
    ) {}

    public record ActionSummary(
            Long id,
            String actionCode,
            String actionName,
            List<String> aliases,
            String description,
            String targetType,
            String targetCode,
            String requiredPermCode,
            boolean requireApproval,
            String riskLevel,
            boolean requiresConfirmation,
            List<String> confusableWith,
            List<String> requiredSlots,
            String driftStatus
    ) {}

    public record PreviewObjectsReq(
            Long dataBindingId,
            String keyword,
            Map<String, Object> filters,
            Boolean expandRelations,
            @Min(1) @Max(2) Integer depth,
            @Min(1) @Max(100) Integer pageNum,
            @Min(1) @Max(100) Integer pageSize,
            List<Map<String, Object>> filterSpecs,
            List<Map<String, Object>> groups,
            List<Map<String, Object>> metrics,
            List<Map<String, Object>> orders
    ) {
        public PreviewObjectsReq(
                Long dataBindingId,
                String keyword,
                Map<String, Object> filters,
                Boolean expandRelations,
                Integer depth,
                Integer pageNum,
                Integer pageSize) {
            this(dataBindingId, keyword, filters, expandRelations, depth, pageNum, pageSize,
                    null, null, null, null);
        }
    }

    public record PreviewObjectsVO(
            String classCode,
            String sourceService,
            String datasetOrTable,
            String rowScopeApplied,
            List<String> maskRulesApplied,
            List<Map<String, Object>> records,
            Map<String, List<Map<String, Object>>> relatedObjects,
            long total,
            boolean degraded,
            String degradeReason
    ) {}

    public record ActionDryRunReq(
            List<String> objectIds,
            Map<String, Object> params
    ) {}

    public record ActionDryRunVO(
            String actionCode,
            String actionName,
            String targetType,
            String targetCode,
            boolean permitted,
            String requiredPermCode,
            boolean requireApproval,
            List<String> affectedObjectIds,
            Map<String, Object> mappedParams
    ) {}

    public record ActionDispatchReq(
            List<String> objectIds,
            Map<String, Object> params,
            Boolean approved,
            String idempotencyKey,
            String approvalTicketId
    ) {
        public ActionDispatchReq(List<String> objectIds, Map<String, Object> params, Boolean approved, String idempotencyKey) {
            this(objectIds, params, approved, idempotencyKey, null);
        }
    }

    public record ActionDispatchVO(
            String actionCode,
            String status,
            boolean requireApproval,
            String executionId,
            Map<String, Object> result,
            String message
    ) {}

    public record DriftCheckReq(
            Long classId
    ) {}

    public record DriftItem(
            String bindingType,
            Long bindingId,
            Long classId,
            String target,
            String status,
            String detail
    ) {}

    public record DriftCheckVO(
            int totalChecked,
            int driftedCount,
            int degradedCount,
            List<DriftItem> items
    ) {}

    public record ImpactVO(
            Long classId,
            String classCode,
            String className,
            int totalImpactCount,
            List<DataBindingSummary> dataBindings,
            List<KnowledgeBindingSummary> knowledgeBindings,
            List<ActionSummary> actions,
            List<RelationHop> relations
    ) {}

    public record ReverseDraftReq(
            @NotBlank(message = "sourceService 不能为空") String sourceService,
            @NotBlank(message = "datasetOrTable 不能为空") String datasetOrTable,
            String classCode,
            String className,
            String primaryKeyField,
            String displayField,
            String rowScopeField,
            List<ColumnMeta> columns
    ) {}

    public record ColumnMeta(
            String columnName,
            String dataType,
            String comment,
            Boolean nullable,
            Boolean primaryKey
    ) {}

    public record ReverseDraftVO(
            Long classId,
            String classCode,
            String className,
            int propertyCount,
            Long dataBindingId
    ) {}

    public record PublishSnapshotReq(
            @NotBlank(message = "versionTag 不能为空") String versionTag
    ) {}

    public record OntologyChangedEvent(
            long tenantId,
            String classCode,
            String eventType,
            String versionTag,
            long timestamp
    ) {}

    /**
     * 本体类目录条目：供调用方（尤其 Agent）在不预先知道 classCode 的情况下发现可用本体类。
     *
     * <p>同一编码的租户扩展与平台基线合并为一条，计数为合并后的启用/总量，
     * 与语义上下文实际可见的数据、知识、动作保持一致。
     */
    public record ClassCatalogItem(
            Long classId,
            String classCode,
            String className,
            String approvalStatus,
            boolean platformBase,
            long dataBindingCount,
            long actionCount,
            long actionTotal,
            long knowledgeBindingCount,
            boolean previewable
    ) {}

    public record ClassCatalogVO(
            long total,
            List<ClassCatalogItem> items
    ) {}
}
