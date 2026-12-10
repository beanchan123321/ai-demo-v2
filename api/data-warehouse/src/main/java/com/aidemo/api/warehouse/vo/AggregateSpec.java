package com.aidemo.api.warehouse.vo;
import lombok.Data;
/** 聚合函数 (SELECT 中的聚合表达式) */
@Data
public class AggregateSpec {
    /** COUNT, COUNT_DISTINCT, COUNT_DISTINCT_DATE, SUM, AVG, MIN, MAX */
    private String function;
    /** 字段名（COUNT 时可不填表示 COUNT(*)） */
    private String field;
    /** 结果列别名 */
    private String alias;
}
