//@AI-GEN:2026-10-13 [NEW] by [GLM] ZR
package com.aidemo.api.warehouse.vo;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 计算字段保存/试算请求（参照 DataEase 计算字段）。
 * expression 为 SQL 标量表达式，如 ROUND(execution_time/1000, 2)。
 */
@Data
public class DatasetCalcFieldRequest {

    /** 字段 ID（更新计算字段时传） */
    private Long id;

    @NotNull(message = "数据集 ID 不能为空")
    private Long tableId;

    /** 字段显示名（数据集内唯一） */
    private String name;

    /** 字段角色: d=维度, q=度量（不传按 deType 自动推导） */
    private String groupType;

    /** DE 类型: 0=文本, 1=时间, 2=整数, 3=浮点 */
    private Integer deType;

    /** SQL 表达式（originName 存储） */
    private String expression;
}
