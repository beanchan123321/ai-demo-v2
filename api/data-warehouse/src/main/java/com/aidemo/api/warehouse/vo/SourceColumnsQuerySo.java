package com.aidemo.api.warehouse.vo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 查询源表字段元数据及分级建议请求参数。
 */
@SuppressWarnings("java:S9438")
@Data
public class SourceColumnsQuerySo {
    @NotNull(message = "源数据源ID不能为空")
    private Long datasourceId;
    @NotBlank(message = "源表名不能为空")
    private String tableName;
    /** 目标表名（可选，用于预检查 Doris 目标表 NOT NULL 冲突） */
    private String targetTable;
    /** 同步模式（可选，默认 cdc） */
    private String syncMode = "cdc";
}
