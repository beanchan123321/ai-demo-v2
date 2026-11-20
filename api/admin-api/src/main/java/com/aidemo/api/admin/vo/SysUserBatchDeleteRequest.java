//@AI-GEN:2026-10-16 [NEW] by [GLM] ZR
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB - SEC-016 批量删除属高危操作，增加可选 totpCode 二次鉴别字段
package com.aidemo.api.admin.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

@Data
@Schema(description = "用户批量删除请求")
public class SysUserBatchDeleteRequest {

    @Schema(description = "待删除的用户 ID 列表")
    @NotEmpty(message = "请选择要删除的用户")
    private List<Long> ids;

    /** 【SEC-016】高危操作二次鉴别动态码（可选）：操作人已启用 TOTP 时必填 */
    @Schema(description = "TOTP 动态码（操作人已绑定双因素时必填）")
    private String totpCode;
}
