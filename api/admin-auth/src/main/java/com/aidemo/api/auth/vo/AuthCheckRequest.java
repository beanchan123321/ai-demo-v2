//@AI-GEN:2026-10-23 [NEW] by [GLM] CHB
package com.aidemo.api.auth.vo;

import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 网关鉴权检查请求体（/api/auth/check）
 */
@Data
public class AuthCheckRequest {

    /** 网关转发的目标请求路径 */
    @Size(max = 500, message = "路径长度不能超过500字符")
    private String path;

    /** 目标请求的 HTTP 方法（大写，如 GET/POST）；api_path 支持 METHOD:前缀 按方法细粒度鉴权 */
    @Size(max = 16, message = "HTTP方法长度不能超过16字符")
    private String method;
}
