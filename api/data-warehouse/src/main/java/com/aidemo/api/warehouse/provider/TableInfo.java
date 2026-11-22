package com.aidemo.api.warehouse.provider;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 数据库表信息
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TableInfo {
    private String tableName;
    private String comment;
}
