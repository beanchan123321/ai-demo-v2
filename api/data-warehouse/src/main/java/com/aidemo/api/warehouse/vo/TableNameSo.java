package com.aidemo.api.warehouse.vo;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 表名请求体：物化表刷新接口原路径参数 tableName 改为请求体传递。
 */
@Data
public class TableNameSo {

    @NotBlank(message = "表名不能为空")
    private String tableName;
}
