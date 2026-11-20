//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB URL去ID
package com.aidemo.api.admin.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 菜单 ID 请求体：GET /api/admin/permission/menu?menuId= 翻转为 POST + JSON body
 * （menuId 属 ID 类参数清单；IdSo 语义为 id 故单独建类，字段名与原 query 参数一致）。
 */
@Data
@Schema(description = "菜单ID请求体")
public class MenuIdSo {

    @NotNull(message = "菜单ID不能为空")
    @Schema(description = "菜单ID")
    private Long menuId;
}
