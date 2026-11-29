package com.aidemo.api.warehouse.vo;
import lombok.Data;
/** 随机抽样 */
@Data
public class SampleSpec {
    /** 抽样行数 */
    private Integer size;
    /** 抽样方法: random（默认） */
    private String method;
}
