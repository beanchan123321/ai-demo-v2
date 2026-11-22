package com.aidemo.api.bi.entity;

import lombok.Data;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 行级权限实体 — 对应表 bi_row_permission。
 *
 * <p>控制数据集行级别的数据访问权限，通过字段条件过滤实现不同用户/角色看到不同数据行。
 * 支持多种比较运算符（等于、包含、范围等），常用于数据隔离场景（如按部门、地区限制数据）。
 *
 * <p>状态说明:
 * <ul>
 *   <li>targetType: user=用户级权限 / role=角色级权限</li>
 *   <li>operator: eq=等于 / neq=不等于 / in=包含 / notin=不包含 / like=模糊匹配 / between=范围</li>
 *   <li>enabled: 0=已禁用, 1=已启用</li>
 * </ul>
 *
 * @see bi_row_permission
 * @see BiFieldPermission 字段级权限
 */
@Data
public class BiRowPermission implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 主键 ID */
    private Long id;

    /** 数据集 ID，关联目标数据集 */
    private Long datasetId;

    /** 权限目标类型: user=用户级权限 / role=角色级权限 */
    private String targetType;

    /** 权限目标 ID，当 targetType=user 时为用户 ID，为 role 时为角色 ID */
    private Long targetId;

    /** 过滤字段名，数据集中用于行过滤的字段标识 */
    private String fieldName;

    /** 比较运算符: eq=等于 / neq=不等于 / in=包含 / notin=不包含 / like=模糊匹配 / between=范围 */
    private String operator;

    /** 过滤值，与 operator 配合使用；多值时以逗号分隔，between 时用逗号分隔上下限 */
    private String filterValue;

    /** 是否启用: 0=已禁用, 1=已启用 */
    private Integer enabled;

    /** 创建人（网关注入操作人，写操作归属判定凭据；NULL=历史无主放行） //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB */
    private String createBy;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 最后更新时间 */
    private LocalDateTime updateTime;
}
