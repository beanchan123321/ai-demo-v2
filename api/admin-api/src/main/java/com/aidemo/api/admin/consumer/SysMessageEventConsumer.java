//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S8688：.now() 显式传入项目统一时区 TimeZones.CN
//@AI-GEN:2026-11-16 [MOD] by [GLM] ZR（B 方案：去掉逐条判重查询，改用 dedup_key + 唯一索引，
// 并通过 SysMessageBatchWriter 做 20ms/64 条微批 INSERT IGNORE；适配 rocketmq-spring 2.3.2 单条监听）
//@AI-GEN:2026-11-17 [MOD] by [GLM] ZR（新增 ALERT_EVENT 幂等键分支：monitor-service 站内信改为投递本 topic）
package com.aidemo.api.admin.consumer;

import com.aidemo.api.admin.entity.SysMessage;
import com.aidemo.common.util.IdUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import com.alibaba.fastjson2.JSON;
import com.aidemo.common.util.TimeZones;

/**
 * 系统消息事件消费者（站内信统一落库入口）。
 *
 * <p>消费 terminal-monitoring、video-detection-service、monitor-service 的
 * {@code sys-message-event} 事件，按接收人 userId 每人写一条 sys_message
 * （msg_type=ALARM，read_flag=0），供「我的消息」与终端告警右上角弹窗展示。</p>
 *
 * <p><b>幂等（2026-11-16 起）</b>：不再逐条 count 查询，改为写 dedup_key +
 * {@code (dedup_key,user_id)} 唯一索引；批量写入使用 {@code INSERT IGNORE}。
 * MQ at-least-once 重投、批量失败后的 MQ 重试都不会产生重复行。</p>
 *
 * <p><b>吞吐</b>：rocketmq-spring 2.3.2 的监听器只能一次回调一条消息，
 * 这里把待写行交给 {@link SysMessageBatchWriter} 做应用侧微批（20ms 或 64 条一批），
 * 低峰单条也在 20ms 内落库，不会等待凑批。</p>
 *
 * @author wzj
 * @date 2026-10-27
 */
@Slf4j
@Component
@RequiredArgsConstructor
@RocketMQMessageListener(
        topic = "sys-message-event",
        consumerGroup = "admin-api-sys-message-consumer",
        consumeThreadNumber = 20,
        maxReconsumeTimes = 3)
public class SysMessageEventConsumer implements RocketMQListener<String> {

    /** 重启站内信关联类型前缀（TERMINAL_RESTART / TERMINAL_RESTART_AUTO） */
    private static final String REF_TYPE_RESTART_PREFIX = "TERMINAL_RESTART";

    /** 告警类幂等键前缀 */
    private static final String DEDUP_ALARM_PREFIX = "ALARM:";

    /** 重启类幂等键前缀 */
    private static final String DEDUP_RESTART_PREFIX = "RESTART:";

    /** 监控服务告警通知幂等键前缀（refId=通知历史ID，与终端告警 ID 命名空间隔离） */
    private static final String DEDUP_ALERT_PREFIX = "ALERT:";

    private final SysMessageBatchWriter batchWriter;

    @Override
    public void onMessage(String raw) {
        SysMessageEvent event;
        try {
            event = JSON.parseObject(raw, SysMessageEvent.class);
        } catch (Exception e) {
            // 解析失败属脏消息，重试无意义，记录后丢弃
            log.error("系统消息事件解析失败, raw={}", raw, e);
            return;
        }
        if (event == null || event.userIds == null || event.userIds.isEmpty()) {
            log.warn("系统消息事件无接收人, refId={}", event == null ? null : event.refId);
            return;
        }
        String dedupKey = dedupKey(event);
        LocalDateTime createTime = LocalDateTime.now(TimeZones.CN);
        LocalDateTime expireTime = toLocalDateTime(event.expireTime);
        Long refId = parseLong(event.refId);
        List<SysMessage> rows = new ArrayList<>(event.userIds.size());
        for (Long userId : event.userIds) {
            SysMessage message = new SysMessage();
            message.setId(IdUtil.nextId());
            message.setUserId(userId);
            message.setTitle(truncate(event.title, 200));
            message.setContent(truncate(event.content, 5000));
            message.setMsgType("ALARM");
            message.setLevel(event.level);
            message.setSource(event.source);
            message.setRefType(event.refType);
            message.setRefId(refId);
            message.setEventId(event.eventId);
            message.setDedupKey(dedupKey);
            message.setReadFlag(0);
            message.setExpireTime(expireTime);
            message.setCreateTime(createTime);
            rows.add(message);
        }
        try {
            batchWriter.submit(rows);
            if (log.isDebugEnabled()) {
                log.debug("系统消息已入批, dedupKey={}, users={}, title={}",
                        dedupKey, event.userIds.size(), event.title);
            }
        } catch (Exception e) {
            log.error("系统消息批量写入失败, dedupKey={}, users={}", dedupKey, event.userIds.size(), e);
            throw e;
        }
    }

    /**
     * 幂等键。
     *
     * <ul>
     *   <li>普通告警：{@code ALARM:<alarmId>}（一个告警一个键，MQ 重投/重试只写一条）</li>
     *   <li>监控服务通知：{@code ALERT:<通知历史ID>}，与终端告警 ID 命名空间隔离</li>
     *   <li>重启消息（新事件，有 eventId）：{@code RESTART:<eventId>}</li>
     *   <li>历史无 eventId 的重启消息：{@code RESTART:<terminalId>:<messageId>}，
     *       保证同一条消息重投幂等；历史消息缺少 messageId 时退化为 refId+过期时间</li>
     * </ul>
     */
    private String dedupKey(SysMessageEvent event) {
        if ("ALARM_BATCH".equals(event.refType)) {
            return "ALARM_BATCH:" + (hasText(event.messageId)
                    ? event.messageId : event.refId);
        }
        if ("ALERT_EVENT".equals(event.refType)) {
            String ref = hasText(event.refId) ? event.refId : nullToEmpty(event.messageId);
            return DEDUP_ALERT_PREFIX + ref;
        }
        boolean restart = event.refType != null && event.refType.startsWith(REF_TYPE_RESTART_PREFIX);
        if (restart) {
            if (hasText(event.eventId)) {
                return DEDUP_RESTART_PREFIX + event.eventId;
            }
            String suffix = hasText(event.messageId)
                    ? event.messageId
                    : String.valueOf(event.expireTime);
            return DEDUP_RESTART_PREFIX + nullToEmpty(event.refId) + ":" + suffix;
        }
        String alarmId = hasText(event.refId) ? event.refId : nullToEmpty(event.messageId);
        return DEDUP_ALARM_PREFIX + alarmId;
    }

/** 非空白文本判定 //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar S3776：提取谓词降低 dedupKey 圈复杂度 */
    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private Long parseLong(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() > maxLength ? value.substring(0, maxLength) : value;
    }

    /** 事件中的过期时间（epoch 毫秒）转本地时间；为空表示不限时（自动重启/普通告警） */
    private LocalDateTime toLocalDateTime(Long expireTime) {
        return expireTime == null ? null : LocalDateTime.ofInstant(Instant.ofEpochMilli(expireTime), ZoneId.systemDefault());
    }

    /** 事件消息体（生产端 SysMessageEvent 的消费侧映射） */
    public static class SysMessageEvent {
        public String messageId;
        public List<Long> userIds;
        public String title;
        public String content;
        public String level;
        public String msgType;
        public String source;
        public String refType;
        public String refId;
        /** 重启触发事件ID（与最新待确认凭证比对） */
        public String eventId;
        /** 过期时间（epoch 毫秒）：手动重启 = 触发时间 + 重启时效；自动重启/普通告警为空 */
        public Long expireTime;
    }
}