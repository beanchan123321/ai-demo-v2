//@AI-GEN:2026-10-24 [MOD] by [GLM] CHB
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 凭据字段退出 toString：password 加 @ToString.Exclude，防日志/异常消息泄露口令（COD-LOG-01）
package com.aidemo.api.admin.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.ToString;

/**
 * 用户登录请求
 *
 * <p>【2026-11-15 FIX】password 标注 {@code @ToString.Exclude}：{@code @Data} 生成的 toString
 * 不再输出口令；equals/hashCode 仍含该字段（请求 VO 的字段全等比较语义保持，无需排除）。</p>
 */
@Data
@Schema(description = "用户登录请求")
public class SysUserLoginRequest {

    @Schema(description = "用户名", example = "admin")
    @NotBlank(message = "用户名不能为空")
    private String username;

    @Schema(description = "密码", example = "123456")
    @NotBlank(message = "密码不能为空")
    @ToString.Exclude
    private String password;

    /** 【等保2.0】图形验证码 key（GET /api/admin/user/captcha 返回） */
    @Schema(description = "验证码key")
    private String captchaKey;

    /** 【等保2.0】图形验证码输入值 */
    @Schema(description = "验证码")
    private String captchaCode;
}
