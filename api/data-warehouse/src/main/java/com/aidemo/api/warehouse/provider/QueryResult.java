package com.aidemo.api.warehouse.provider;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.util.List;
import java.util.Map;

/**
 * 查询结果
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class QueryResult {
    /** 字段列表 */
    private List<FieldInfo> fields;
    /** 数据行: 每行是 Map<列名, 值> */
    private List<Map<String, Object>> rows;
    /** 总行数(分页时有意义) */
    private long total;
}
