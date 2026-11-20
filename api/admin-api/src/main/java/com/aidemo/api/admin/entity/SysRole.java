package com.aidemo.api.admin.entity;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 角色实体类
 */
@Data
public class SysRole implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 主键ID (雪花ID)
     */
    private Long id;

    /**
     * 角色名称
     */
    private String roleName;

    /**
     * 角色编码
     */
    private String roleCode;

    /**
     * 角色描述
     */
    private String description;

    /**
     * 所属单位ID（关联sys_dept，NULL=通用）
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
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
