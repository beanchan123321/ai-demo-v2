package com.aidemo.api.admin.entity;

import lombok.Data;

import java.io.Serializable;

/**
 * 用户-角色组关联实体（sys_user_role_group 关联表）。
 *
 * <p>仅用于批量查询用户所属角色组（导出组装「角色组」列名），关联表本身以 (user_id, group_id) 唯一，
 * 业务新增/删除仍走 Mapper 的按用户维度方法，不依赖本实体。</p>
 */
@Data
public class SysUserRoleGroup implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 自增主键 */
    private Long id;

    /** 用户 ID */
    private Long userId;

    /** 角色组 ID */
    private Long groupId;
}
