package com.aidemo.api.log.vo;

import com.aidemo.common.result.BasePageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

//@AI-GEN:2026-11-06 [FIX] by [GLM] CHB - 深翻页钳制 pageNum≤2000（对齐 OperationLogPageQuery PERF-008，异常页 stack_trace 为 longtext，大 OFFSET 回表代价更高）
@Data
@EqualsAndHashCode(callSuper = true)
public class ExceptionLogPageQuery extends BasePageQuery {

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
