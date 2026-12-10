package com.aidemo.api.warehouse.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 源表字段元数据查询响应。
 */
@SuppressWarnings("java:S9438")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SourceColumnsResponseVO {
    private boolean targetTableExists;
    private List<SourceColumnMetaVO> columns;
}
