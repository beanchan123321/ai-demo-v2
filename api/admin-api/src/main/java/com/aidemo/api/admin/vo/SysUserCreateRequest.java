//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 新增 totpCode 字段：创建用户涉及角色/角色组绑定属提权路径，操作人已绑定 TOTP 时必须携带有效动态码（COD-AUTH-06）
package com.aidemo.api.admin.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 用户创建请求VO
 */
@Data
@Schema(description = "创建用户请求")
public class SysUserCreateRequest {

    @Schema(description = "用户名", example = "admin")
    @NotBlank(message = "用户名不能为空")
    @Size(min = 2, max = 50, message = "用户名长度应在2-50个字符之间")
    private String username;

    @Schema(description = "密码（至少8位，需包含大写字母、小写字母、数字和特殊字符）", example = "Admin@123")
    @NotBlank(message = "密码不能为空")
    @Size(min = 8, max = 128, message = "密码长度应在8-128个字符之间")
    @Pattern(regexp = com.aidemo.common.util.PasswordValidator.PASSWORD_REGEX, message = "密码需≥8位且包含大写字母、小写字母、数字和特殊字符")
    private String password;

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

    /** 【2026-11-15 FIX】高危操作二次鉴别动态码（可选）：操作人已启用 TOTP 且本次涉及角色/角色组绑定时必填 */
    @Schema(description = "TOTP 动态码（操作人已绑定双因素且本次创建用户绑定角色/角色组时必填）")
    @Size(max = 10, message = "动态码长度不能超过10个字符")
    private String totpCode;
}