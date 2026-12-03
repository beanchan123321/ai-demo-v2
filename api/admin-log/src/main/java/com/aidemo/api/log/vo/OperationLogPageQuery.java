package com.aidemo.api.log.vo;

import com.aidemo.common.result.BasePageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@SuppressWarnings("java:S2160") // Lombok @EqualsAndHashCode(callSuper=true) 已生成 equals/hashCode（含父类字段），Sonar 未识别生成方法
public class OperationLogPageQuery extends BasePageQuery {
    private static final long serialVersionUID = 1L;

    /**
     * 深翻页上限：日志表 7 万+ 行，pageNum 过大会触发大 OFFSET 扫描。
     * // PERF-008：钳制 pageNum ≤ 2000（2000 页 × 200 条 = 40 万行覆盖余量）
     */
    @Override
    public void setPageNum(Integer pageNum) {
        Integer v = (pageNum == null || pageNum < 1) ? 1 : pageNum;
        super.setPageNum(Math.min(v, 2000));
    }
    private String module;
    private String operatorName;
    private Integer status;
    private String startTime;
    private String endTime;
    private String keyword;
    private Integer isAudit;
    private String riskLevel;
    private String resourceType;
    private String traceId;
}
