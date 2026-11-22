package com.aidemo.api.warehouse.vo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class SyncTaskRequest {
    /** 任务ID（编辑接口由请求体传递，创建时为空） */
    private Long id;
    @NotBlank(message = "任务名称不能为空")
    private String name;
    @NotNull(message = "源数据源ID不能为空")
    private Long sourceDatasourceId;
    @NotBlank(message = "源表名不能为空")
    private String sourceTable;
    @NotBlank(message = "目标表名不能为空")
    private String targetTable;
    private String syncMode = "cdc";
    private String cronExpression;
}
