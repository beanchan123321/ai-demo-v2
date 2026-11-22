//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB URL去ID
package com.aidemo.api.warehouse.vo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 数据源表字段查询请求体：GET /api/warehouse/datasource/tableFields（id + tableName）
 * 翻转为 POST + JSON body；无现成 DTO 故新建（TableNameSo 仅有 tableName，复用需改动既有语义）。
 */
@Data
public class DatasourceTableFieldSo {

    @NotNull(message = "数据源ID不能为空")
    private Long id;

    @NotBlank(message = "表名不能为空")
    private String tableName;
}
