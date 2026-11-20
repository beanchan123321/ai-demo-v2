//@AI-GEN:2026-11-18 [MOD] by [GLM] CHB 重置密码改系统生成：移除 newPassword 输入字段（需求 2026-11-18：密码由系统生成并在弹窗一次性展示，管理员不再输入）
package com.aidemo.api.admin.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 重置密码请求(管理员操作，系统生成模式)
 *
 * <p>【2026-11-18】移除 newPassword 输入字段：新密码由后端
 * {@link com.aidemo.api.admin.util.PasswordGenerator} 生成，明文仅随本次响应返回一次。
 * 保留 id 与 TOTP 动态码。</p>
 */
@Data
@Schema(description = "重置密码请求")
public class SysUserResetPasswordRequest {

    /** 主键：原 PUT /{id}/reset-password 路径参数改为请求体传递 */
    @Schema(description = "用户ID", example = "1")
    @NotNull(message = "用户ID不能为空")
    private Long id;

    /** 【SEC-016】高危操作二次鉴别动态码（可选）：操作人已启用 TOTP 时必填 //@AI-GEN:2026-11-11 [NEW] by [GLM] CHB */
    @Schema(description = "TOTP 动态码（操作人已绑定双因素时必填）")
    private String totpCode;
}
