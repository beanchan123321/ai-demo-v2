//@AI-GEN:2026-10-24 [NEW] by [GLM] CHB
package com.aidemo.api.admin.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 双因素登录第二步请求：携带第一步返回的 preAuthToken + 验证器动态码
 */
@Data
@Schema(description = "双因素登录第二步请求")
public class SysUserTotpLoginRequest {

    @Schema(description = "第一步登录返回的一次性凭证")
    @NotBlank(message = "登录凭证不能为空")
    private String preAuthToken;

    @Schema(description = "验证器6位动态码")
    @NotBlank(message = "动态码不能为空")
    private String code;
}
