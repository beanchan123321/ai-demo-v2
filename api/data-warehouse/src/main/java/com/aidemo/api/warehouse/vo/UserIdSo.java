//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB URL去ID
package com.aidemo.api.warehouse.vo;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 用户 ID 请求体（资源选择器语义）：GET /api/warehouse/chart/user-context 翻转为
 * POST + JSON body；userId 必须等于当前登录用户的强校验保留在 Controller。
 */
@Data
public class UserIdSo {

    @NotNull(message = "用户ID不能为空")
    private Long userId;
}
