//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
package com.aidemo.api.admin.vo;

import com.aidemo.api.admin.entity.SysRoleGroup;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 角色组视图对象
 */
@Data
@Schema(description = "角色组VO")
public class SysRoleGroupVO implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(description = "角色组ID")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;
    @Schema(description = "角色组名称")
    private String groupName;
    @Schema(description = "角色组编码")
    private String groupCode;
    @Schema(description = "描述")
    private String description;
    @Schema(description = "所属单位ID（NULL=通用）")
    @JsonSerialize(using = ToStringSerializer.class)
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
    public static SysRoleGroupVO fromEntity(SysRoleGroup group) {
        if (group == null) {
            return null;
        }
        SysRoleGroupVO vo = new SysRoleGroupVO();
        vo.setId(group.getId());
        vo.setGroupName(group.getGroupName());
        vo.setGroupCode(group.getGroupCode());
        vo.setDescription(group.getDescription());
        vo.setDeptId(group.getDeptId());
        vo.setSortOrder(group.getSortOrder());
        vo.setStatus(group.getStatus());
        vo.setCreateTime(group.getCreateTime());
        return vo;
    }
}
