package com.aidemo.api.admin.entity;

import lombok.Data;

import java.io.Serializable;

/**
 * 用户-角色关联实体类
 */
@Data
public class SysUserRole implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 主键ID (雪花ID)
     */
    private Long id;

    /**
     * 用户ID
     */
    private Long userId;

    /**
     * 角色ID
     */
    private Long roleId;
}
