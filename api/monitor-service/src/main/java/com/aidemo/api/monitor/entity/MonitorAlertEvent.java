//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
package com.aidemo.api.monitor.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 告警事件实体类
 * <p>需求 5.9 告警管理：规则触发条件被满足后，后端生成的告警记录（告警事件）。
 * 与规则管理（rule_id）、通知历史（monitor_notification_history.event_id）做数据关联。</p>
 */
@Data
public class MonitorAlertEvent {

    /** 主键 ID（雪花），以字符串返回避免前端精度丢失 */
    @JsonSerialize(using = ToStringSerializer.class)
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Long id;

    /** 监控规则 ID */
    @JsonSerialize(using = ToStringSerializer.class)
    private Long ruleId;

    /** 规则名称快照 */
    private String ruleName;

    /** 告警类型：DATASET=数据集指标，SYSTEM=系统预置 */
    private String alertType;

    /** 命中指标名称 */
    private String metricName;

    /** 命中指标字段（数据集字段或系统指标键） */
    private String metricField;

    /** 运算符 */
    private String operator;

    /** 触发值 */
    private String triggerValue;

    /** 阈值 */
    private String expectedValue;

    /** 告警方式快照 JSON：SITE_POPUP/SITE_GLOBAL/EMAIL */
    private String alertMethods;

    /** 站内展示位置：TOP/TOP_RIGHT/BOTTOM_RIGHT/CENTER */
    private String alertPosition;

    /** 告警等级快照：LOW=一般，MEDIUM=重要，HIGH=紧急 */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    private String alertLevel;

    /** 告警内容 */
    private String notificationContent;

    /** 站内已读：0=未读，1=已读 */
    private Integer siteRead;

    /** 站内已读时间 */
    private LocalDateTime siteReadTime;

    /** 触发时间 */
    private LocalDateTime triggerTime;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 更新时间 */
    private LocalDateTime updateTime;

    /** 逻辑删除：0=未删除，1=已删除 */
    private Integer deleted;
}
