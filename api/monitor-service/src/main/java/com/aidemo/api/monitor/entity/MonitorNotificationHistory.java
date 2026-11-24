package com.aidemo.api.monitor.entity;

import lombok.Data;
import java.time.LocalDateTime;

/**
 * 监控日志实体类
 * <p>记录每次监控规则的执行结果、告警触发情况和通知发送历史。</p>
 */
@Data
public class MonitorNotificationHistory {
    
    /** 主键 ID */
    private Long id;

    /** 关联的监控规则 ID */
    private Long ruleId;

    /** 规则名称（冗余存储，便于查询） */
    private String ruleName;

    /** 关联告警事件 ID（需求 5.9 告警管理数据关联） */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    private Long eventId;

    /** 通知渠道类型：EMAIL、SMS、DINGTALK、WECHAT */
    private String channelType;

    /** 通知渠道名称（冗余存储） */
    private String channelName;

    /** 接收者 (手机号/邮箱/用户 ID) */
    private String recipient;

    /** 触发的指标值 */
    private String triggerValue;

    /** 预期阈值 */
    private String expectedValue;

    /** 触发指标字段（列远程已存在，实体此前未映射） */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    private String metricField;

    /** 比较运算符（列远程已存在，实体此前未映射） */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    private String operator;

    /** 通知内容 */
    private String notificationContent;
    
    /** AI 分析结果 (如果启用了 AI 分析) */
    private String aiAnalysis;
    
    /** 
     * 发送状态枚举：PENDING、SENT、FAILED、RETRY
     */
    private String sendStatus;
    
    /** 错误信息 */
    private String errorMessage;
    
    /** 重试次数 */
    private Integer retryCount;
    
    /** 发送时间 */
    private LocalDateTime sentTime;

    /** 告警触发时间 */
    private LocalDateTime triggerTime;

    /** 创建时间 */
    private LocalDateTime createTime;
}
