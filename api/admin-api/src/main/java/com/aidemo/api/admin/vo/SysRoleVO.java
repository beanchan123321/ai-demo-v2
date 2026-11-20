package com.aidemo.api.admin.vo;

import com.aidemo.api.admin.entity.SysRole;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 角色视图对象
 */
@Data
@Schema(description = "角色VO")
public class SysRoleVO implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(description = "角色ID")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;
    @Schema(description = "角色名称")
    private String roleName;
    @Schema(description = "角色编码")
    private String roleCode;
    @Schema(description = "角色描述")
    private String description;
    @Schema(description = "所属单位ID（NULL=通用）")
    @JsonSerialize(using = ToStringSerializer.class)
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    private Long deptId;
    @Schema(description = "排序号")
    private Integer sortOrder;
    @Schema(description = "状态(0=禁用,1=正常)")
    private Integer status;
    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    /**
     * 从实体对象转换
     */
    public static SysRoleVO fromEntity(SysRole role) {
        if (role == null) {
            return null;
        }
        SysRoleVO vo = new SysRoleVO();
        vo.setId(role.getId());
        vo.setRoleName(role.getRoleName());
        vo.setRoleCode(role.getRoleCode());
        vo.setDescription(role.getDescription());
        vo.setDeptId(role.getDeptId());
        vo.setSortOrder(role.getSortOrder());
        vo.setStatus(role.getStatus());
        vo.setCreateTime(role.getCreateTime());
        return vo;
    }
}
