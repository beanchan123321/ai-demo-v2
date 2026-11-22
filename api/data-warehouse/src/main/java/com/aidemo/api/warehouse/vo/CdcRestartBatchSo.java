//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB URL去ID
package com.aidemo.api.warehouse.vo;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * CDC 批量重启批次查询请求体：GET /api/warehouse/sync/restart-all-cdc/status 翻转为
 * POST + JSON body 后原 @RequestParam batchId 由 body 承载（batchId 属 ID 类参数清单）。
 */
@Data
public class CdcRestartBatchSo {

    @NotBlank(message = "批次ID不能为空")
    private String batchId;
}
