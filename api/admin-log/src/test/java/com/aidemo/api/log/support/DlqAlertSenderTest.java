//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S100：测试方法名下划线改驼峰
//@AI-GEN:2026-11-15 [MOD] by [GLM] CHB - 补非 SEND_OK 回归：FLUSH_DISK_TIMEOUT 等半成功状态按失败处理并同步重投一次（原实现 debug 一笔带过=告警静默丢失）
package com.aidemo.api.log.support;

import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.rocketmq.client.producer.SendCallback;
import org.apache.rocketmq.client.producer.SendResult;
import org.apache.rocketmq.client.producer.SendStatus;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.Message;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * DlqAlertSender 单元测试：告警消息投递到 monitor-alert-event 主题且字段完整
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("DlqAlertSender 死信告警单元测试")
class DlqAlertSenderTest {

    @Mock
    private RocketMQTemplate rocketMQTemplate;

    private DlqAlertSender sender;
    private final ObjectMapper objectMapper = JsonMapperFactory.create();

    @BeforeEach
    void setUp() {
        sender = new DlqAlertSender(rocketMQTemplate, objectMapper);
    }

    @Test
    @DisplayName("死信告警发送到 monitor-alert-event，payload 含 topic/source/alertType 且 content 超长截断")
    void sendsAlertToCorrectTopicWithFields() throws Exception {
        String longDeadMessage = "x".repeat(2000);

        sender.sendDlqAlert("user-operation-log", "user-operation-log-group", longDeadMessage);

        ArgumentCaptor<Message<?>> messageCaptor = ArgumentCaptor.forClass(Message.class);
        verify(rocketMQTemplate).asyncSend(eq("monitor-alert-event"), messageCaptor.capture(), any(SendCallback.class));

        JsonNode payload = objectMapper.readTree((String) messageCaptor.getValue().getPayload());
        assertEquals("admin-log", payload.get("source").asText());
        assertEquals("DLQ_DEAD_LETTER", payload.get("alertType").asText());
        assertEquals("user-operation-log", payload.get("topic").asText());
        assertEquals("user-operation-log-group", payload.get("consumerGroup").asText());
        // content 截断到 1000 + 标记
        assertTrue(payload.get("content").asText().length() <= "x".repeat(1000).length() + "... (truncated)".length());
        assertTrue(payload.get("content").asText().endsWith("... (truncated)"));
        assertTrue(payload.has("occurTime"));
    }

    @Test
    @DisplayName("序列化/发送链路异常不向外抛出（告警失败不影响 DLQ 消费）")
    void doesNotThrowOnFailure() {
        doAnswer(invocation -> {
            throw new RuntimeException("broker down");
        }).when(rocketMQTemplate).asyncSend(any(String.class), any(Message.class), any(SendCallback.class));

        org.junit.jupiter.api.Assertions.assertDoesNotThrow(
                () -> sender.sendDlqAlert("t", "g", "m"));
    }

    @Test
    @DisplayName("B2: onSuccess 返回非 SEND_OK(FLUSH_DISK_TIMEOUT) → 按失败处理并同步重投一次")
    void nonSendOkResultRetriedSynchronously() {
        SendResult flushTimeout = new SendResult();
        flushTimeout.setSendStatus(SendStatus.FLUSH_DISK_TIMEOUT);
        flushTimeout.setMsgId("half-done-1");

        sender.sendDlqAlert("user-operation-log", "user-operation-log-group", "dead body");

        ArgumentCaptor<SendCallback> callbackCaptor = ArgumentCaptor.forClass(SendCallback.class);
        verify(rocketMQTemplate).asyncSend(eq("monitor-alert-event"), any(Message.class), callbackCaptor.capture());

        whenSyncSendOk();

        callbackCaptor.getValue().onSuccess(flushTimeout);

        verify(rocketMQTemplate).syncSend(eq("monitor-alert-event"), any(Message.class));
    }

    @Test
    @DisplayName("B2: SEND_OK 正常路径不触发重投")
    void sendOkResultNoRetry() {
        SendResult ok = new SendResult();
        ok.setSendStatus(SendStatus.SEND_OK);
        ok.setMsgId("ok-1");

        sender.sendDlqAlert("user-operation-log", "user-operation-log-group", "dead body");

        ArgumentCaptor<SendCallback> callbackCaptor = ArgumentCaptor.forClass(SendCallback.class);
        verify(rocketMQTemplate).asyncSend(eq("monitor-alert-event"), any(Message.class), callbackCaptor.capture());

        callbackCaptor.getValue().onSuccess(ok);

        verify(rocketMQTemplate, never()).syncSend(any(String.class), any(Message.class));
    }

    @Test
    @DisplayName("B2: 重投仍失败（抛异常）不外抛，仅记 ERROR（告警链路不反向影响 DLQ 消费）")
    void retryFailureDoesNotThrow() {
        SendResult flushTimeout = new SendResult();
        flushTimeout.setSendStatus(SendStatus.SLAVE_NOT_AVAILABLE);

        sender.sendDlqAlert("user-operation-log", "user-operation-log-group", "dead body");

        ArgumentCaptor<SendCallback> callbackCaptor = ArgumentCaptor.forClass(SendCallback.class);
        verify(rocketMQTemplate).asyncSend(eq("monitor-alert-event"), any(Message.class), callbackCaptor.capture());

        org.mockito.Mockito.when(rocketMQTemplate.syncSend(eq("monitor-alert-event"), any(Message.class)))
                .thenThrow(new RuntimeException("broker down again"));

        org.junit.jupiter.api.Assertions.assertDoesNotThrow(
                () -> callbackCaptor.getValue().onSuccess(flushTimeout));
    }

    private void whenSyncSendOk() {
        SendResult ok = new SendResult();
        ok.setSendStatus(SendStatus.SEND_OK);
        ok.setMsgId("retry-ok-1");
        org.mockito.Mockito.when(rocketMQTemplate.syncSend(eq("monitor-alert-event"), any(Message.class)))
                .thenReturn(ok);
    }
}
