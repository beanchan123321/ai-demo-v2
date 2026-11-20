package com.aidemo.api.admin.entity;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 部门实体类（多级树形结构）
 */
@Data
public class SysDepartment implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 主键ID (雪花ID)
     */
    private Long id;

    /**
     * 部门编码
     */
    private String deptCode;

    /**
     * 上级部门ID（0=顶级）
     */
    private Long parentId;

    /**
     * 部门名称
     */
    private String name;

    /**
     * 排序号
     */
    private Integer sortOrder;

    /**
     * 负责人
     */
    private String leader;

    /**
     * 联系电话
     */
    private String phone;

    /**
     * 邮箱
     */
    private String email;

    /**
     * 部门类型（集团总部/职能部门/会议管理部门/运维部门/技术支持部门/分公司）
     */
    private String deptType;

    /**
     * 状态 (0:停用, 1:正常)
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
