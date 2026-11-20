//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S8688：.now() 显式传入项目统一时区 TimeZones.CN
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB - 告警发送非 SEND_OK（FLUSH_DISK_TIMEOUT/SLAVE_NOT_AVAILABLE 等）按失败处理：ERROR 日志 + 同步重投一次，重投仍失败再记 ERROR（原实现 onSuccess 只 debug 一笔带过，半成功状态=告警静默丢失）
package com.aidemo.api.log.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.client.producer.SendCallback;
import org.apache.rocketmq.client.producer.SendResult;
import org.apache.rocketmq.client.producer.SendStatus;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import com.aidemo.common.util.TimeZones;

/**
 * 死信告警发送器
 * 日志死信队列出现消息意味着流水可能丢失，除本地 error 日志外，
 * 同步投递 monitor-alert-event 主题由 monitor-service 生成站内 HIGH 级告警
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DlqAlertSender {

    static final String ALERT_TOPIC = "monitor-alert-event";

    private final RocketMQTemplate rocketMQTemplate;
    private final ObjectMapper objectMapper;

    public void sendDlqAlert(String topic, String consumerGroup, String deadMessage) {
        try {
            Map<String, Object> alert = new HashMap<>();
            alert.put("source", "admin-log");
            alert.put("alertType", "DLQ_DEAD_LETTER");
            alert.put("topic", topic);
            alert.put("consumerGroup", consumerGroup);
            alert.put("content", truncate(deadMessage, 1000));
            alert.put("occurTime", LocalDateTime.now(TimeZones.CN).toString());

            String payload = objectMapper.writeValueAsString(alert);
            rocketMQTemplate.asyncSend(ALERT_TOPIC,
                    MessageBuilder.withPayload(payload).build(),
                    new SendCallback() {
                        @Override
                        public void onSuccess(SendResult sendResult) {
                            // 非 SEND_OK（FLUSH_DISK_TIMEOUT/SLAVE_NOT_AVAILABLE/FLUSH_SLAVE_TIMEOUT）：
                            // 消息可能未真正落盘，按失败处理并同步重投一次，不再 debug 一笔带过
                            if (sendResult == null || sendResult.getSendStatus() != SendStatus.SEND_OK) {
                                String status = sendResult == null ? "null" : sendResult.getSendStatus().name();
                                log.error("死信告警发送返回非SEND_OK({})，同步重投一次: topic={}, group={}",
                                        status, topic, consumerGroup);
                                retrySync(topic, consumerGroup, payload, "首次异步发送非SEND_OK(" + status + ")");
                                return;
                            }
                            log.debug("死信告警发送成功: msgId={}", sendResult.getMsgId());
                        }

                        @Override
                        public void onException(Throwable e) {
                            log.error("死信告警发送失败，需人工关注 monitor 服务状态: topic={}, error={}, payload={}",
                                    topic, e.getMessage(), payload);
                        }
                    });
        } catch (Exception e) {
            log.error("构建死信告警失败: topic={}, error={}", topic, e.getMessage(), e);
        }
    }

    /** 非 SEND_OK 后的一次同步重投（回调线程内执行，仅一次、不递归） */
    private void retrySync(String topic, String consumerGroup, String payload, String firstFailure) {
        try {
            SendResult retry = rocketMQTemplate.syncSend(ALERT_TOPIC, MessageBuilder.withPayload(payload).build());
            if (retry != null && retry.getSendStatus() == SendStatus.SEND_OK) {
                log.info("死信告警重投成功: topic={}, group={}, msgId={}, 首次失败原因={}",
                        topic, consumerGroup, retry.getMsgId(), firstFailure);
            } else {
                log.error("死信告警重投仍非SEND_OK({})，告警可能丢失需人工关注 monitor 服务: topic={}, group={}, 首次失败原因={}",
                        retry == null ? "null" : retry.getSendStatus().name(), topic, consumerGroup, firstFailure);
            }
        } catch (Exception e) {
            log.error("死信告警重投失败，告警可能丢失需人工关注 monitor 服务: topic={}, group={}, 首次失败原因={}, 重试错误={}",
                    topic, consumerGroup, firstFailure, e.getMessage(), e);
        }
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength) + "... (truncated)";
    }
}
