//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S100：测试方法名下划线改驼峰
// 不再吞掉照常 ACK（原实现 record best-effort 吞异常=死信体静默丢失）；空/null 消息体保持跳过
package com.aidemo.api.log.consumer;

import com.aidemo.api.log.service.DeadLetterLogService;
import com.aidemo.api.log.support.DlqAlertSender;
import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
@DisplayName("DLQ 死信消费者落库失败语义单元测试")
class UserOperationLogDlqConsumerTest {

    @Mock
    private DlqAlertSender dlqAlertSender;
    @Mock
    private DeadLetterLogService deadLetterLogService;

    //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S1450：@BeforeEach 装配的被测对象按测试生命周期判为局部变量模式，JUnit 标准写法保留字段（跨 @Test 复用），误报豁免
    @SuppressWarnings("java:S1450") // JUnit @BeforeEach 装配 + 跨 @Test 复用为标准测试写法，Sonar 按每测生命周期判误报
    private UserOperationLogDlqConsumer consumer;

    @BeforeEach
    void setUp() {
        consumer = new UserOperationLogDlqConsumer(dlqAlertSender, deadLetterLogService);
    }

    @Test
    @DisplayName("正常死信：recordOrThrow + 告警发送")
    void normalDeadLetterRecordedAndAlerted() {
        assertDoesNotThrow(() -> consumer.onMessage("{\"messageId\":\"m-1\"}"));

        verify(deadLetterLogService).recordOrThrow(
                eq(LogTopics.USER_OPERATION_LOG_DLQ_TOPIC),
                eq(LogTopics.USER_OPERATION_LOG_GROUP),
                eq("{\"messageId\":\"m-1\"}"),
                anyString(),
                isNull());
        verify(dlqAlertSender).sendDlqAlert(eq(LogTopics.USER_OPERATION_LOG_TOPIC),
                eq(LogTopics.USER_OPERATION_LOG_GROUP), anyString());
    }

    @Test
    @DisplayName("B3：落库失败异常穿透（触发 RocketMQ RECONSUME_LATER），不再吞掉照常 ACK")
    void recordFailurePropagatesForReconsume() {
        doThrow(new BusinessException("死信落库失败"))
                .when(deadLetterLogService).recordOrThrow(any(), any(), any(), any(), any());

        assertThrows(BusinessException.class, () -> consumer.onMessage("{\"messageId\":\"m-1\"}"));

        verify(dlqAlertSender, never()).sendDlqAlert(any(), any(), any());
    }

    @Test
    @DisplayName("空/null 消息体：语义上无消息体，跳过落库（保持 ACK 不算失败）")
    void blankPayloadSkipped() {
        assertDoesNotThrow(() -> consumer.onMessage(null));
        assertDoesNotThrow(() -> consumer.onMessage("   "));

        verify(deadLetterLogService, never()).recordOrThrow(any(), any(), any(), any(), any());
        verify(dlqAlertSender, never()).sendDlqAlert(any(), any(), any());
    }
}
