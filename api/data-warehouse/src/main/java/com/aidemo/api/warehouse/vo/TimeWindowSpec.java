package com.aidemo.api.warehouse.vo;
import lombok.Data;
/** 时间窗口 */
@Data
public class TimeWindowSpec {
    /** 时间字段名 */
    private String field;
    /** 起始时间（含）, 格式: yyyy-MM-dd 或 yyyy-MM-dd HH:mm:ss */
    private String start;
    /** 截止时间（含） */
    private String end;
    /** 时间粒度: raw, day, week, month, quarter, year（非 raw 时自动 GROUP BY） */
    private String granularity;
}
