package com.aidemo.api.monitor.entity;

import lombok.Data;
import java.time.LocalDateTime;

/**
 * 监控日志实体类
 * <p>记录每次监控规则的执行结果、告警触发情况和运行指标。</p>
 */
@Data
public class MonitorLog {
    
    /** 主键 ID */
    private Long id;
    
    /** 关联的监控规则 ID */
    private Long ruleId;
    
    /** 规则名称（冗余存储） */
    private String ruleName;
    
    /** 执行时间 */
    private LocalDateTime runTime;
    
    /** 
     * 执行状态枚举：SUCCESS、TRIGGERED、NORMAL、ERROR
     */
    private String status;
    
    /** 耗时 (毫秒) */
    private Integer durationMs;
    
    /** 采集值 */
    private String collectedValue;
    
    /** 错误信息 */
    private String errorMessage;
    
    /** 创建时间 */
    private LocalDateTime createTime;
}
