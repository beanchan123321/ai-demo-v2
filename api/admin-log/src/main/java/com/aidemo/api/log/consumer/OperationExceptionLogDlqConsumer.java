//@AI-GEN:2026-10-23 [MOD] by [GLM] CHB
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB - 落库失败不再静默 ACK：recordOrThrow 抛出触发 RECONSUME_LATER（重试上限由 maxReconsumeTimes 控制），空/空消息体保持跳过（语义上无消息体可落库）
package com.aidemo.api.log.consumer;

import com.aidemo.api.log.service.DeadLetterLogService;
import com.aidemo.api.log.support.DlqAlertSender;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.springframework.stereotype.Component;

/**
 * 操作异常日志死信消费者
 * 监听 operation-exception-log-group 的死信队列，记录重试耗尽后仍失败的消息：
 * 死信体落 log_dead_letter 表供人工排查/重放，并投递 monitor-alert-event 生成站内告警
 */
@Slf4j
@Component
@RequiredArgsConstructor
@RocketMQMessageListener(
        topic = LogTopics.OPERATION_EXCEPTION_LOG_DLQ_TOPIC,
        consumerGroup = "operation-exception-log-dlq-group",
        // 与业务消费者同口径：落库失败重试 3 次后进 %DLQ%operation-exception-log-dlq-group（MQ 内仍可查，不静默丢弃）
        maxReconsumeTimes = 3
)
public class OperationExceptionLogDlqConsumer implements RocketMQListener<String> {

    private final DlqAlertSender dlqAlertSender;
    private final DeadLetterLogService deadLetterLogService;

    @Override
    public void onMessage(String message) {
        if (message == null || message.isBlank()) {
            // 空/空消息体：语义上无消息体可落库，跳过（保持 ACK，不算失败）
            log.warn("操作异常日志死信消息体为空，跳过落库");
            return;
        }
        log.error("=== 操作异常日志已达最大重试次数，进入死信队列 === message: {}", message);
        // 落库失败抛出 → RocketMQ RECONSUME_LATER（原实现 record 吞掉异常照常 ACK，死信体静默丢失）
        deadLetterLogService.recordOrThrow(LogTopics.OPERATION_EXCEPTION_LOG_DLQ_TOPIC, LogTopics.OPERATION_EXCEPTION_LOG_GROUP,
                message, "重试耗尽(reconsumeTimes=3)进入死信队列", null);
        dlqAlertSender.sendDlqAlert(LogTopics.OPERATION_EXCEPTION_LOG_TOPIC, LogTopics.OPERATION_EXCEPTION_LOG_GROUP, message);
    }
}
