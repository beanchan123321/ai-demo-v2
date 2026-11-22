//@AI-GEN:2026-11-11 [FIX] by [GLM] CHB COD-FE-01：收藏切换参数由 POST query 迁入 JSON body，
// 写请求参数一律走请求体（SM4 上行加密覆盖），避免目标 ID 暴露在 URL 查询串。
package com.aidemo.api.bi.vo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 收藏切换请求体（POST /api/bi/favorite/toggle）。
 * <p>原 @RequestParam 形态整体迁入 body；字段语义不变（targetType: panel / dataset）。
 */
@Data
public class FavoriteToggleRequest {

    /** 收藏对象类型（panel / dataset） */
    @NotBlank(message = "收藏类型不能为空")
    @Size(max = 32, message = "收藏类型非法")
    @Pattern(regexp = "[A-Za-z_]{1,32}", message = "收藏类型非法")
    private String targetType;

    /** 收藏对象 ID */
    @NotNull(message = "收藏对象ID不能为空")
    private Long targetId;
}
