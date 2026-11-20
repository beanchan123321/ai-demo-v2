package com.aidemo.api.admin.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 主键请求体：POST 接口原路径参数 {@code /{id}} 改为请求体传递。
 *
 * @author wzj
 * @date 2026-11-06
 */
@Data
@Schema(description = "主键请求体")
public class IdSo {

    @NotNull(message = "ID不能为空")
    @Schema(description = "主键ID")
    private Long id;

    /** 【SEC-016】高危操作二次鉴别动态码（可选，仅删除类端点消费） //@AI-GEN:2026-11-11 [NEW] by [GLM] CHB */
    @Schema(description = "TOTP 动态码（操作人已绑定双因素时的高危操作必填）")
    private String totpCode;
}
