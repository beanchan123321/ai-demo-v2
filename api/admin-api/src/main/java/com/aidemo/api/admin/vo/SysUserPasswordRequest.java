//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 凭据字段退出 toString：oldPassword/newPassword 加 @ToString.Exclude，防日志/异常消息泄露口令（COD-LOG-01）
package com.aidemo.api.admin.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.ToString;

/**
 * 修改密码请求
 *
 * <p>【2026-11-15 FIX】oldPassword/newPassword 标注 {@code @ToString.Exclude}：
 * {@code @Data} 生成的 toString 不再输出新旧口令；equals/hashCode 仍含这些字段
 * （请求 VO 的字段全等比较语义保持，无需排除）。</p>
 */
@Data
@Schema(description = "修改密码请求")
public class SysUserPasswordRequest {

    /** 主键：原 PUT /{id}/password 路径参数改为请求体传递 */
    @Schema(description = "用户ID", example = "1")
    @NotNull(message = "用户ID不能为空")
    private Long id;

    @Schema(description = "旧密码", example = "123456")
    @NotBlank(message = "旧密码不能为空")
    @ToString.Exclude
    private String oldPassword;

    @Schema(description = "新密码（至少8位，需包含大写字母、小写字母、数字和特殊字符）", example = "Admin@123")
    @NotBlank(message = "新密码不能为空")
    @Size(min = 8, max = 128, message = "新密码长度应在8-128个字符之间")
    @Pattern(regexp = com.aidemo.common.util.PasswordValidator.PASSWORD_REGEX, message = "密码需≥8位且包含大写字母、小写字母、数字和特殊字符")
    @ToString.Exclude
    private String newPassword;
}