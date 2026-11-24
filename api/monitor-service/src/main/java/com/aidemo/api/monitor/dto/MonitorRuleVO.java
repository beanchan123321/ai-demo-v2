package com.aidemo.api.monitor.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import java.time.LocalDateTime;

/**
 * 监控规则 VO
 */
@Data
public class MonitorRuleVO {
    
    /** 主键 ID */
    private Long id;
    
    /** 规则名称 */
    private String name;
    
    /** 关联的数据集数据源 ID */
    private Long datasourceId;
    
    /** 数据表名 */
    private String datasetTableName;
    
    /** 指标字段配置 JSON */
    @JsonProperty("metricFields")
    private String metricFieldsJson;
    
    /** Cron 表达式 */
    private String cronExpression;
    
    /** 是否启用：0=禁用，1=启用 */
    private Integer enabled;
    
    /** 运行状态：0=空闲，1=执行中 */
    private Integer status;
    
    /** 上次执行时间 */
    private LocalDateTime lastRunTime;
    
    /** 下次预计执行时间 */
    private LocalDateTime nextRunTime;
    
    /** 通知渠道 ID 列表 JSON */
    private String channelIds;

    /** 通知总次数上限，0 表示不限制 */
    private Integer notificationLimit;

    /** 已通知次数 */
    private Integer notificationCount;

    /** 错误次数 */
    private Integer errorCount;
    
    /** 创建人 */
    private String createBy;
    
    /** 更新人 */
    private String updateBy;
    
    /** 创建时间 */
    private LocalDateTime createTime;
    
    /** 更新时间 */
    private LocalDateTime updateTime;
}
