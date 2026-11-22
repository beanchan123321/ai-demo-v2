//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB 字段复制契约改造：POST /dataset/fields/copy 的 tableId/fieldId 由 @RequestParam 改为请求体传递
package com.aidemo.api.warehouse.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 字段复制请求体：POST /api/warehouse/dataset/fields/copy 原 @RequestParam 改为请求体传递，
 * 避免 id 类参数出现在 URL 上（日志/缓存扩散面）。JSON 字段名严格为 tableId / fieldId。
 */
@Data
@Schema(description = "数据集字段复制请求")
public class DatasetFieldCopyRequest {

    @NotNull(message = "tableId不能为空")
    @Schema(description = "所属数据集ID")
    private Long tableId;

    @NotNull(message = "fieldId不能为空")
    @Schema(description = "被复制字段ID")
    private Long fieldId;
}
