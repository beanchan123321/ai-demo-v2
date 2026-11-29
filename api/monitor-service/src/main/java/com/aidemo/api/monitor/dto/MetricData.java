package com.aidemo.api.monitor.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.util.Map;

/**
 * 指标数据 DTO
 */
//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S139 尾注独立行
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MetricData {

    /** 指标字段（与 metricFields 配置中的 field 对应，用于条件匹配） */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    private String field;

    /** 指标名称 */
    private String metricName;

    /** 指标值 */
    private Object value;

    /** 指标类型：count, sum, avg, min, max */
    private String valueType;

    /** 采集时间 */
    private Long collectTime;

    /** 原始数据快照 */
    private Map<String, Object> snapshot;
}
