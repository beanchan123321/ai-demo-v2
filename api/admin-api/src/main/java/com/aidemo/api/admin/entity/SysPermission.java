package com.aidemo.api.admin.entity;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 权限实体类
 * 权限类型: 0=页面权限, 1=按钮权限
 */
@Data
public class SysPermission implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 主键ID (雪花ID)
     */
    private Long id;

    /**
     * 所属菜单ID
     */
    private Long menuId;

    /**
     * 权限名称
     */
    private String permName;

    /**
     * 权限编码 (如: user:add, user:edit)
     */
    private String permCode;

    /**
     * 权限类型 (0:页面权限, 1:按钮权限)
     */
    private Integer permType;

    /**
     * API请求路径
     */
    private String apiPath;

    /**
     * 权限描述
     */
    private String description;

    /**
     * 状态 (0:禁用, 1:正常)
     */
    private Integer status;

    /**
     * 逻辑删除 (0:未删除, 1:已删除)
     */
    private Integer deleted;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

    /**
     * 更新时间
     */
    private LocalDateTime updateTime;

    /**
     * 创建人ID
     */
    private Long createBy;

    /**
     * 更新人ID
     */
    private Long updateBy;
}
