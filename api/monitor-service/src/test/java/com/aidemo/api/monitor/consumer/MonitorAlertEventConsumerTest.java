//@AI-GEN:2026-10-23 [NEW] by [GLM] CHB
package com.aidemo.api.monitor.consumer;

import com.aidemo.api.monitor.entity.MonitorAlertEvent;
import com.aidemo.api.monitor.mapper.MonitorAlertEventMapper;
import com.aidemo.api.monitor.mapper.MonitorRuleMapper;
import com.aidemo.api.monitor.mapper.NotificationChannelMapper;
import com.aidemo.api.monitor.service.NotificationService;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.aidemo.common.util.IdUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * MonitorAlertEventConsumer 单元测试：外部告警事件组装落库与坏消息容错
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("MonitorAlertEventConsumer 系统告警消费单元测试")
class MonitorAlertEventConsumerTest {

    @Mock
    private MonitorAlertEventMapper mapper;

    //@AI-GEN:2026-10-27 [MOD] by [GLM] CHB（消费者新增预置规则路由/渠道分发依赖；mock 默认返回 null 走旧逻辑兜底分支）
    @Mock
    private MonitorRuleMapper monitorRuleMapper;

    @Mock
    private NotificationChannelMapper notificationChannelMapper;

    @Mock
    private NotificationService notificationService;

    private MonitorAlertEventConsumer consumer;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeAll
    static void initIdGenerator() {
        // IdUtil 静态生成器由 Spring 注入，纯单测环境需手动初始化
        new IdUtil().setIdGenerator(new SnowflakeIdGenerator(1L, 1L));
    }

    @BeforeEach
    void setUp() {
        consumer = new MonitorAlertEventConsumer(mapper, monitorRuleMapper, notificationChannelMapper, notificationService, objectMapper);
    }

    @Test
    @DisplayName("正常告警消息组装为 SYSTEM/HIGH 站内事件并落库")
    void assemblesSystemHighAlert() throws Exception {
        String message = objectMapper.writeValueAsString(java.util.Map.of(
                "source", "admin-log",
                "alertType", "DLQ_DEAD_LETTER",
                "topic", "user-operation-log",
                "content", "dead message body"
        ));

        consumer.onMessage(message);

        ArgumentCaptor<MonitorAlertEvent> captor = ArgumentCaptor.forClass(MonitorAlertEvent.class);
        verify(mapper).insert(captor.capture());
        MonitorAlertEvent event = captor.getValue();

        assertEquals(0L, event.getRuleId(), "系统预置告警 ruleId 占位为 0");
        assertEquals("SYSTEM", event.getAlertType());
        assertEquals("HIGH", event.getAlertLevel());
        assertEquals("user-operation-log", event.getMetricField());
        assertEquals(0, event.getSiteRead());
        assertEquals("admin-log DLQ_DEAD_LETTER", event.getRuleName());
        assertTrue(event.getNotificationContent().contains("user-operation-log"));
        assertTrue(event.getNotificationContent().contains("dead message body"));
    }

    @Test
    @DisplayName("缺失字段使用默认值，不抛异常")
    void missingFieldsFallbackToDefaults() {
        consumer.onMessage("{}");

        ArgumentCaptor<MonitorAlertEvent> captor = ArgumentCaptor.forClass(MonitorAlertEvent.class);
        verify(mapper).insert(captor.capture());
        assertEquals("unknown SYSTEM_ALERT", captor.getValue().getRuleName());
        assertEquals("-", captor.getValue().getMetricField());
    }

    @Test
    @DisplayName("坏 JSON 不抛异常且不落库（告警链路自身失败不阻塞）")
    void badJsonDoesNotThrowOrInsert() {
        assertDoesNotThrow(() -> consumer.onMessage("{broken"));
        verifyNoInteractions(mapper);
    }
}
