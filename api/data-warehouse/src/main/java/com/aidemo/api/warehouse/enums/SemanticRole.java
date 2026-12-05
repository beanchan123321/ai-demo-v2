package com.aidemo.api.warehouse.enums;

import com.aidemo.common.exception.BusinessException;

import java.util.Locale;

/**
 * 数据集字段的<b>语义角色声明</b>。
 *
 * <p>与 {@code semanticType}（TIME / METRIC / DIMENSION，由字段类型与分组推断）不同，
 * 语义角色描述的是「这一列在业务上代表什么」，无法从类型或列名可靠推断：
 * 人员列、访问路径列、模块列在不同数据集里可能叫 {@code operator_name}、
 * {@code user_name} 或 {@code col_a}。因此它必须由数据侧声明，
 * 下游 Agent 读声明而不是猜列名。
 *
 * <p>约定：
 * <ul>
 *   <li>库中 {@code semantic_role} 为空 = 未声明，下游回退到推断值并标记 {@code roleSource=INFERRED}；</li>
 *   <li>非法取值在写入侧直接拒绝（400），读取侧按未声明处理，避免历史脏数据打断查询。</li>
 * </ul>
 */
public enum SemanticRole {

    /** 人员名称，如操作人、用户名 */
    PERSON_NAME,
    /** 人员标识，如 operator_id、user_id */
    PERSON_ID,
    /** 访问路径 / 接口 URI */
    URI,
    /** 业务模块 */
    MODULE,
    /** 时间轴 */
    TIME,
    /** 可聚合指标 */
    METRIC,
    /** 普通维度 */
    DIMENSION,
    /** 枚举值字段（配合 enum_values 使用） */
    ENUM;

    /**
     * 宽松解析：空值或非法值返回 {@code null}，供读取链路降级使用。
     */
    public static SemanticRole of(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return SemanticRole.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    /**
     * 严格解析：写入链路使用，非法取值直接拒绝。
     */
    public static SemanticRole requireValid(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new BusinessException(400, "semanticRole 不能为空");
        }
        SemanticRole role = of(raw);
        if (role == null) {
            throw new BusinessException(400, "semanticRole 非法: " + raw + "，允许值 " + allowedValues());
        }
        return role;
    }

    /** 允许取值，用于错误提示与文档一致性校验。 */
    public static String allowedValues() {
        StringBuilder sb = new StringBuilder();
        for (SemanticRole role : values()) {
            if (sb.length() > 0) {
                sb.append('/');
            }
            sb.append(role.name());
        }
        return sb.toString();
    }
}
