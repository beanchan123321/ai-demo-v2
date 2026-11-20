package com.aidemo.api.admin.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 本人资料修改请求（自助接口，不含角色/部门/状态等管理型字段）。
 *
 * <p>字段校验口径与 {@link SysUserUpdateRequest} 保持一致：手机号、邮箱允许留空（空串放行），
 * 姓名必填，性别取值 0=未知 / 1=男 / 2=女。</p>
 */
@Data
@Schema(description = "本人资料修改请求")
public class SysUserProfileUpdateRequest {

    @Schema(description = "真实姓名", example = "张三")
    @NotBlank(message = "姓名不能为空")
    @Size(max = 50, message = "真实姓名长度不能超过50个字符")
    private String realName;

    @Schema(description = "性别(0=未知,1=男,2=女)", example = "1")
    @NotNull(message = "请选择性别")
    @Min(value = 0, message = "性别值不能小于0")
    @Max(value = 2, message = "性别值不能大于2")
    private Integer gender;

    @Schema(description = "手机号", example = "13800138000")
    @Size(max = 20, message = "手机号长度不能超过20个字符")
    @Pattern(regexp = "^$|^1[3-9]\\d{9}$", message = "手机号格式不正确")
    private String phone;

    @Schema(description = "邮箱", example = "admin@example.com")
    @Size(max = 100, message = "邮箱长度不能超过100个字符")
    @Email(regexp = "^$|[\\w.%+-]+@[\\w.-]+\\.[\\w]{2,}$", message = "邮箱格式不正确")
    private String email;
}
