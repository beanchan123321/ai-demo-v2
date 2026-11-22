package com.aidemo.api.warehouse.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
@Schema(description = "数据集分组请求")
public class DatasetGroupRequest {

    @Schema(description = "分组ID（编辑接口由请求体传递，创建时为空）")
    private Long id;

    @NotBlank(message = "分组名称不能为空")
    @Size(max = 100, message = "分组名称长度不能超过100") //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB 128→100 对齐 DDL dw_dataset_group.name varchar(100)
    @Schema(description = "分组名称")
    private String name;

    @Schema(description = "父级ID, 0=根")
    private Long pid = 0L;

    @Schema(description = "类型: group")
    private String type = "group";
}
