//@AI-GEN:2026-10-23 [NEW] by [GLM] CHB
package com.aidemo.api.auth.vo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * Refresh Token 刷新请求体（/api/auth/refresh）
 */
@Data
public class AuthRefreshRequest {

    @NotBlank(message = "refreshToken 不能为空")
    @Size(max = 64, message = "refreshToken 长度非法")
    private String refreshToken;
}
