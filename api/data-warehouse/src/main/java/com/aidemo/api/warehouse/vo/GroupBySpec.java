package com.aidemo.api.warehouse.vo;
import lombok.Data;
/** 分组 (GROUP BY) */
@Data
public class GroupBySpec {
    private String field;
    /** 时间粒度截断: day, week, month, quarter, year（仅时间字段使用） */
    private String timeTrunc;
}
