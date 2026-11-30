package com.aidemo.api.log.vo;

import com.aidemo.common.result.BasePageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

// 深翻页钳制 pageNum≤2000（对齐 OperationLogPageQuery PERF-008，异常页 stack_trace 为 longtext，大 OFFSET 回表代价更高）
@Data
@EqualsAndHashCode(callSuper = true)
@SuppressWarnings("java:S2160") // Lombok @EqualsAndHashCode(callSuper=true) 已生成 equals/hashCode（含父类字段），Sonar 未识别生成方法
public class ExceptionLogPageQuery extends BasePageQuery {
    private static final long serialVersionUID = 1L;

    @Override
    public void setPageNum(Integer pageNum) {
        Integer v = (pageNum == null || pageNum < 1) ? 1 : pageNum;
        super.setPageNum(Math.min(v, 2000));
    }

    private String module;
    private String operatorName;
    private String exceptionType;
    private String startTime;
    private String endTime;
    private String keyword;
}
