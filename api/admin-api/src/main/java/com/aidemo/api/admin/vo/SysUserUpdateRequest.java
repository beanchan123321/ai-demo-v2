package com.aidemo.api.admin.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 用户更新请求VO
 */
@Data
@Schema(description = "更新用户请求")
public class SysUserUpdateRequest {

    /** 主键：原 PUT /{id} 路径参数改为请求体传递 */
    @Schema(description = "用户ID", example = "1")
    @NotNull(message = "用户ID不能为空")
    private Long id;

    @Schema(description = "真实姓名", example = "张三")
    @Size(max = 50, message = "真实姓名长度不能超过50个字符")
    private String realName;

    @Schema(description = "手机号", example = "13800138000")
    @Size(max = 20, message = "手机号长度不能超过20个字符")
    //@AI-GEN:2026-11-03 [FIX] by [GLM] ZR FC-071：手机号格式校验（空串放行=允许不填）
    @Pattern(regexp = "^$|^1[3-9]\\d{9}$", message = "手机号格式不正确")
    private String phone;

    @Schema(description = "邮箱", example = "admin@example.com")
    @Size(max = 100, message = "邮箱长度不能超过100个字符")
    @Email(regexp = "^$|^[\\w.%+-]+@[\\w.-]+\\.[\\w]{2,}$", message = "邮箱格式不正确")
    private String email;

    @Schema(description = "头像URL")
    @Size(max = 255, message = "头像路径长度不能超过255个字符")
    private String avatar;

    @Schema(description = "性别(0=未知,1=男,2=女)", example = "0")
    @Min(value = 0, message = "性别值不能小于0")
    @Max(value = 2, message = "性别值不能大于2")
    private Integer gender;

    @Schema(description = "状态(0=禁用,1=正常)", example = "1")
    @Min(value = 0, message = "状态值不能小于0")
    @Max(value = 1, message = "状态值不能大于1")
    private Integer status;

    @Schema(description = "角色ID列表(逗号分隔)", example = "1,2")
    private String roleIds;

    @Schema(description = "角色组ID列表(逗号分隔)", example = "364000000000000002")
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    private String groupIds;

    @Schema(description = "所属部门ID", example = "2")
    private Long departmentId;

    @Schema(description = "岗位", example = "系统管理员")
    @Size(max = 50, message = "岗位长度不能超过50个字符")
    private String post;

    /** 【SEC-016】角色改绑属提权路径，操作人已启用 TOTP 时必须携带有效动态码（可选字段） //@AI-GEN:2026-11-11 [NEW] by [GLM] CHB */
    @Schema(description = "TOTP 动态码（操作人已绑定双因素且本次发生角色改绑时必填）")
    private String totpCode;
}
