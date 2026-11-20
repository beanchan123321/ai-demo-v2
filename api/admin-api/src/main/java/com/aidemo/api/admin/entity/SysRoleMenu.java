package com.aidemo.api.admin.entity;

import lombok.Data;

import java.io.Serializable;

/**
 * 角色-菜单关联实体类
 */
@Data
public class SysRoleMenu implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 主键ID (雪花ID)
     */
    private Long id;

    /**
     * 角色ID
     */
    private Long roleId;

    /**
     * 菜单ID
     */
    private Long menuId;
}
