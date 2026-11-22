//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB URL去ID
package com.aidemo.api.warehouse.vo;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 数据集 ID 请求体（tableId 语义）：GET /api/warehouse/dataset/fields 翻转为
 * POST + JSON body 后原 @RequestParam tableId 由 body 承载。
 */
@Data
public class TableIdSo {

    @NotNull(message = "数据集ID不能为空")
    private Long tableId;
}
