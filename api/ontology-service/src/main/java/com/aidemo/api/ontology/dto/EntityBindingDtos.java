package com.aidemo.api.ontology.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.util.List;

/**
 * 实体主键抽取规则（KnowledgeEntityBinding）相关 DTO。
 */
public final class EntityBindingDtos {

    public static final String STRATEGY_METADATA = "METADATA";
    public static final String STRATEGY_ALIAS_RESOLVE = "ALIAS_RESOLVE";
    public static final String STRATEGY_LLM_EXTRACT = "LLM_EXTRACT";

    private EntityBindingDtos() {
    }

    public record SaveEntityKeyRuleReq(
            @NotNull(message = "classId 不能为空") Long classId,
            @NotBlank(message = "idStrategy 不能为空")
            @Pattern(regexp = "METADATA|ALIAS_RESOLVE|LLM_EXTRACT", message = "idStrategy 仅支持 METADATA/ALIAS_RESOLVE/LLM_EXTRACT")
            String idStrategy,
            String metadataField,
            @Pattern(regexp = "LOW|MEDIUM|HIGH", message = "sensitivity 仅支持 LOW/MEDIUM/HIGH")
            String sensitivity,
            Boolean enabled
    ) {
    }

    /**
     * 实体绑定视图：抽取规则 + 数据绑定（物理主键/展示列/行级范围/脱敏），供 Agent 做主键桥接。
     */
    public record EntityBindingVO(
            String classCode,
            Long classId,
            String idStrategy,
            String metadataField,
            String sensitivity,
            String datasetOrTable,
            String primaryKeyField,
            String displayField,
            String rowScopeField,
            List<String> maskRuleCodes
    ) {
    }
}
