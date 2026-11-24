package com.aidemo.api.monitor.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.util.Map;

/**
 * 指标数据 DTO
 */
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
    
    /** 指标类型 */
    private String valueType; // count, sum, avg, min, max
    
    /** 采集时间 */
    private Long collectTime;
    
    /** 原始数据快照 */
    private Map<String, Object> snapshot;
}
