//@AI-GEN:2026-10-23 [FIX] by [GLM] CHB
package com.aidemo.api.admin.vo;

import com.aidemo.api.admin.entity.SysUser;
import com.fasterxml.jackson.annotation.JsonGetter;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AccessLevel;
import lombok.Data;
import lombok.Getter;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 后台管理员视图对象
 */
@Data
@Schema(description = "管理员用户VO")
public class SysUserVO implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(description = "用户ID")
    @Getter(AccessLevel.NONE)
    private Long id;

    @JsonGetter("id")
    @JsonSerialize(using = ToStringSerializer.class)
    public Long getId() {
        return id;
    }

    @Schema(description = "用户名")
    private String username;
    @Schema(description = "真实姓名")
    private String realName;
    @Schema(description = "手机号")
    private String phone;
    @Schema(description = "邮箱")
    private String email;
    @Schema(description = "头像URL")
    private String avatar;
    @Schema(description = "性别(0=未知,1=男,2=女)")
    private Integer gender;
    @Schema(description = "角色ID列表(逗号分隔)。API 契约字段：sys_user.role_ids 列已删除，由 Controller 从 sys_user_role 关联表组装回填")
    private String roleIds;
    @Schema(description = "角色组ID列表(逗号分隔)")
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    private String groupIds;
    @Schema(description = "所属部门ID")
    private Long departmentId;
    @Schema(description = "岗位")
    private String post;
    @Schema(description = "状态(0=禁用,1=正常)")
    private Integer status;
    @Schema(description = "最后登录时间")
    private LocalDateTime lastLoginTime;
    @Schema(description = "最后登录IP")
    private String lastLoginIp;
    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    /**
     * 从实体对象转换
     */
    public static SysUserVO fromEntity(SysUser user) {
        if (user == null) {
            return null;
        }
        SysUserVO vo = new SysUserVO();
        vo.setId(user.getId());
        vo.setUsername(user.getUsername());
        vo.setRealName(user.getRealName());
        vo.setPhone(user.getPhone());
        vo.setEmail(user.getEmail());
        vo.setAvatar(user.getAvatar());
        vo.setGender(user.getGender());
        // roleIds 不再从实体拷贝：sys_user.role_ids 列已删除，由调用方查 sys_user_role 回填 2026-10-23 [FIX] by [GLM] CHB
        vo.setGroupIds(user.getGroupIds());
        vo.setDepartmentId(user.getDepartmentId());
        vo.setPost(user.getPost());
        vo.setStatus(user.getStatus());
        vo.setLastLoginTime(user.getLastLoginTime());
        vo.setLastLoginIp(user.getLastLoginIp());
        vo.setCreateTime(user.getCreateTime());
        return vo;
    }
}
