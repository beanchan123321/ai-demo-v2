//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB URL去ID
package com.aidemo.api.warehouse.vo;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 分组 ID 请求体：GET /api/warehouse/dataset/listByGroup 翻转为 POST + JSON body 后
 * 原 @RequestParam groupId 由 body 承载（契约 COD-FILE-01：无现成 DTO 才新建）。
 */
@Data
public class GroupIdSo {

    @NotNull(message = "分组ID不能为空")
    private Long groupId;
}
