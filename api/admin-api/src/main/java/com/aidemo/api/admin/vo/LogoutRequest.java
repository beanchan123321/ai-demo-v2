//@AI-GEN:2026-10-23 [NEW] by [GLM] CHB
package com.aidemo.api.admin.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 退出登录请求 VO（body 可选）
 * 携带 refreshToken 时登出会精确注销该 token，并按用户反向索引吊销全部 refresh token
 */
@Data
@Schema(description = "退出登录请求")
public class LogoutRequest {

    @Schema(description = "登录时下发的 refreshToken（可选，提供则登出时一并注销）")
    private String refreshToken;
}
