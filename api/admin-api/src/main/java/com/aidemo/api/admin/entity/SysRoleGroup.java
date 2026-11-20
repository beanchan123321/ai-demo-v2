//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
package com.aidemo.api.admin.entity;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 角色组实体类
 * 角色组是一组角色的集合：用户分配角色组后，登录时按组内所有角色加载权限
 */
@Data
public class SysRoleGroup implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 主键ID (雪花ID)
     */
    private Long id;

    /**
     * 角色组名称
     */
    private String groupName;

    /**
     * 角色组编码
     */
    private String groupCode;

    /**
     * 描述
     */
    private String description;

    /**
     * 所属单位ID（关联sys_dept，NULL=通用）
     */
    private Long deptId;

    /**
     * 排序
     */
    private Integer sortOrder;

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
