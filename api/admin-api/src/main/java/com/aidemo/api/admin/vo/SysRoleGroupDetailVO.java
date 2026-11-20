//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
package com.aidemo.api.admin.vo;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 角色组详情视图对象
 * 基本信息 + 所属单位 + 组内角色（含单位）+ 关联用户数，供「查看」弹窗一次请求展示
 */
@Data
@Schema(description = "角色组详情VO")
public class SysRoleGroupDetailVO implements Serializable {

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
    @Schema(description = "所属单位名称（未关联单位时为空）")
    private String deptName;
    @Schema(description = "排序号")
    private Integer sortOrder;
    @Schema(description = "状态(0=禁用,1=正常)")
    private Integer status;
    @Schema(description = "创建时间")
    private LocalDateTime createTime;
    @Schema(description = "关联用户数")
    private Long userCount;
    @Schema(description = "组内角色列表（含所属单位）")
    private List<RoleItem> roles;

    /**
     * 组内角色条目
     */
    @Data
    @Schema(description = "角色组内角色条目")
    public static class RoleItem implements Serializable {

        private static final long serialVersionUID = 1L;

        @Schema(description = "角色ID")
        @JsonSerialize(using = ToStringSerializer.class)
        private Long roleId;
        @Schema(description = "角色名称")
        private String roleName;
        @Schema(description = "角色编码")
        private String roleCode;
        @Schema(description = "所属单位ID")
        @JsonSerialize(using = ToStringSerializer.class)
        private Long deptId;
        @Schema(description = "所属单位名称")
        private String deptName;
        @Schema(description = "状态(0=禁用,1=正常)")
        private Integer status;
    }
}
