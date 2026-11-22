package com.aidemo.api.warehouse.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
@Schema(description = "数据集请求")
public class DatasetTableRequest {

    @Schema(description = "数据集ID（编辑接口由请求体传递，创建时为空）")
    private Long id;

    @NotBlank(message = "数据集名称不能为空")
    @Size(max = 100, message = "名称长度不能超过100") //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB 128→100 对齐 DDL dw_dataset_table.name varchar(100)
    @Schema(description = "数据集名称")
    private String name;

    @NotNull(message = "分组ID不能为空")
    @Schema(description = "所属分组ID")
    private Long groupId;

    @NotNull(message = "数据源ID不能为空")
    @Schema(description = "数据源ID")
    private Long datasourceId;

    @NotBlank(message = "类型不能为空")
    @Schema(description = "类型: db / sql / api")
    private String type;

    @NotBlank(message = "数据信息不能为空")
    @Schema(description = "数据信息(JSON): db={table:'x'}, sql={sql:'SELECT...'}, api={apiDefinitionIndex:0}")
    private String info;
}
