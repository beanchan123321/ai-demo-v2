//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
package com.aidemo.api.monitor.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 系统指标实体类（时序）
 * <p>需求 5.9 三大类预置系统告警的指标数据源：
 * 连接状态（CONNECTION_FAIL/CONNECTION_TIMEOUT/CONNECTION_BROKEN/POOL_EXHAUSTED）、
 * 性能指标（QUERY_RESPONSE_TIME/CONN_ACQUIRE_WAIT/QUERY_EXEC_TIME/TRANSFER_RATE）、
 * 安全与权限（AUTH_FAIL/PERMISSION_CHANGE/ABNORMAL_ACCESS/PWD_EXPIRING）。</p>
 */
@Data
public class MonitorSystemMetric {

    /** 主键 ID（雪花），以字符串返回避免前端精度丢失 */
    @JsonSerialize(using = ToStringSerializer.class)
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Long id;

    /** 指标键（预置 12 项之一） */
    private String metricKey;

    /** 关联数据源 ID（全局类指标为空） */
    @JsonSerialize(using = ToStringSerializer.class)
    private Long datasourceId;

    /** 指标值 */
    private Double metricValue;

    /** 单位：ms/MB/s/count */
    private String unit;

    /** 上下文 JSON（主机、错误信息等） */
    private String context;

    /** 指标发生时间 */
    private LocalDateTime eventTime;

    /** 创建时间 */
    private LocalDateTime createTime;
}
