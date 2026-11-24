//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB URL去ID
package com.aidemo.api.monitor.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 数据集 ID 请求体（datasetId 语义）：GET /api/monitor/refs/by-dataset 翻转为
 * POST + JSON body（data-warehouse 的 MonitorRefClient 已同批锁步翻转）。
 */
@Data
public class DatasetIdRequest {

    @NotNull(message = "数据集ID不能为空")
    private Long datasetId;
}
