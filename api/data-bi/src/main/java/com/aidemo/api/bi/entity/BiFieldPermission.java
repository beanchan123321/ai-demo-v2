package com.aidemo.api.bi.entity;

import lombok.Data;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 字段级权限实体 — 对应表 bi_field_permission。
 *
 * <p>控制数据集字段级别的访问权限，支持按用户/角色维度设置可见性或脱敏规则。
 * 可以对敏感字段（如手机号、身份证）配置脱码规则，实现数据脱敏展示。
 *
 * <p>状态说明:
 * <ul>
 *   <li>targetType: user=用户级权限 / role=角色级权限</li>
 *   <li>permission: visible=可见 / hidden=隐藏 / masked=脱敏</li>
 * </ul>
 *
 * @see bi_field_permission
 * @see BiRowPermission 行级权限
 */
@Data
public class BiFieldPermission implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 主键 ID */
    private Long id;

    /** 数据集 ID，关联目标数据集 */
    private Long datasetId;

    /** 字段名称，数据集中受控字段的标识 */
    private String fieldName;

    /** 权限目标类型: user=用户级权限 / role=角色级权限 */
    private String targetType;

    /** 权限目标 ID，当 targetType=user 时为用户 ID，为 role 时为角色 ID */
    private Long targetId;

    /** 权限类型: visible=可见 / hidden=隐藏 / masked=脱敏 */
    private String permission;

    /** 脱码规则，JSON 格式，定义脱敏方式（如手机号中间 4 位替换为 *） */
    private String maskRule;

    /** 创建人（网关注入操作人，写操作归属判定凭据；NULL=历史无主放行） //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB */
    private String createBy;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 最后更新时间 */
    private LocalDateTime updateTime;
}
