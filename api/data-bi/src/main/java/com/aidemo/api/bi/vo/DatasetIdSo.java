//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB URL去ID
package com.aidemo.api.bi.vo;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 数据集 ID 请求体（datasetId 语义）：panel/refs/by-dataset、permission/row/list、
 * permission/field/list 三个 GET 端点翻转为 POST + JSON body 共用（契约第 3 条：同形 DTO 复用）。
 */
@Data
public class DatasetIdSo {

    @NotNull(message = "数据集ID不能为空")
    private Long datasetId;
}
