package com.aidemo.api.warehouse.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import java.util.List;

@Data
@Schema(description = "字段批量编辑请求")
public class DatasetFieldBatchEditRequest {

    @NotNull(message = "字段列表不能为空")
    @Schema(description = "字段编辑列表")
    private List<FieldEditItem> fields;

    @Data
    public static class FieldEditItem {
        @Schema(description = "字段ID")
        private Long id;

        @Schema(description = "显示名称")
        private String name;

        @Schema(description = "d=维度, q=度量")
        private String groupType;

        @Schema(description = "DE类型: 0=文本,1=时间,2=整数,3=浮点")
        private Integer deType;

        @Schema(description = "是否启用")
        private Integer checked;

        @Schema(description = "字段长度（超长截断，空=不限）")
        //@AI-GEN:2026-10-20 [NEW] by [GLM] ZR
        private Integer fieldLength;

        @Schema(description = "主键标记: 0/1")
        //@AI-GEN:2026-10-20 [NEW] by [GLM] ZR
        private Integer isPrimary;
    }
}
