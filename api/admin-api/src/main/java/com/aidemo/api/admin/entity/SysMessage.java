//@AI-GEN:2026-10-27 [NEW] by [GLM] CHB
package com.aidemo.api.admin.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 系统消息实体（每人一条，只能看到自己的）
 *
 * <p>写入方：admin-api 的 SysMessageEventConsumer（消费 sys-message-event 后按人落库）；
 * 生产端：terminal-monitoring、video-detection-service、monitor-service。
 * 本服务负责写入与用户侧读取/已读。</p>
 */
@Data
public class SysMessage implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 主键 ID（雪花 ID，字符串返回避免浏览器精度丢失） */
    @JsonSerialize(using = ToStringSerializer.class)
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Long id;

    /** 接收用户 ID */
    @JsonSerialize(using = ToStringSerializer.class)
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Long userId;

    /** 标题 */
    private String title;

    /** 内容 */
    private String content;

    /** 消息类型：ALARM=监控告警，NOTICE=通知 */
    private String msgType;

    /** 级别：INFO/WARN/HIGH（沿用告警等级） */
    private String level;

    /** 来源系统（如 monitor-service） */
    private String source;

    /** 关联对象类型（如 ALERT_EVENT） */
    private String refType;

    /** 关联对象 ID */
    @JsonSerialize(using = ToStringSerializer.class)
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Long refId;

    /** 已读标记：0=未读，1=已读 */
    private Integer readFlag;

    /** 已读时间 */
    private LocalDateTime readTime;

    /** 重启触发事件ID（与最新待确认凭证比对，旧消息不显示重启按钮） */
    private String eventId;

    /** 幂等键：ALARM:<alarmId> / RESTART:<eventId> / LEGACY:<id>，配合唯一索引 (dedup_key,user_id) 去重 */
    private String dedupKey;

    /** 过期时间（手动重启确认时效截止；为空=不限制） */
    private LocalDateTime expireTime;

    /** 创建时间 */
    private LocalDateTime createTime;
}
