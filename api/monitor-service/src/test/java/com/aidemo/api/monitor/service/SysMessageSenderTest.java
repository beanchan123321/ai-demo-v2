//@AI-GEN:2026-11-17 [MOD] by [GLM] CHB（整改 A7：测试手工 JSON 改走 common JsonMapperFactory，替代 new ObjectMapper）
package com.aidemo.api.monitor.service;

import com.aidemo.common.id.SnowflakeIdGenerator;
import com.aidemo.common.util.IdUtil;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.messaging.Message;

import java.sql.ResultSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * SysMessageSender 单元测试：站内信事件的生产契约。
 *
 * <p>monitor-service 不再跨库写 sys_message，改为投递 {@code sys-message-event}；
 * admin-api 消费端按 {@code ALERT_EVENT -> ALERT:<refId>} 计算幂等键。</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("SysMessageSender 站内信事件投递单元测试")
class SysMessageSenderTest {

    private static final String TOPIC = "sys-message-event";

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Mock
    private RocketMQTemplate rocketMQTemplate;

    private final ObjectMapper objectMapper = JsonMapperFactory.create();

    @BeforeAll
    static void initIdGenerator() {
        new IdUtil().setIdGenerator(new SnowflakeIdGenerator(1L, 1L));
    }

    @Test
    @DisplayName("投递事件契约：source/refType/refId/userIds/level 与消费端对齐")
    void sendPublishesExpectedEvent() throws Exception {
        mockTargetUser(1001L, "admin");

        SysMessageSender sender = new SysMessageSender(jdbcTemplate, rocketMQTemplate);
        int delivered = sender.send("{\"targetUserIds\":[\"1001\"]}", "标题", "内容", "HIGH", "ALERT_EVENT", 9001L);

        ArgumentCaptor<Message> captor = ArgumentCaptor.forClass(Message.class);
        verify(rocketMQTemplate).send(eq(TOPIC), captor.capture());
        JsonNode event = objectMapper.readTree(String.valueOf(captor.getValue().getPayload()));

        assertEquals(1, delivered);
        assertTrue(event.hasNonNull("messageId"));
        assertEquals(1001L, event.get("userIds").get(0).asLong());
        assertEquals("标题", event.get("title").asText());
        assertEquals("内容", event.get("content").asText());
        assertEquals("HIGH", event.get("level").asText());
        assertEquals("ALARM", event.get("msgType").asText());
        assertEquals("monitor-service", event.get("source").asText());
        assertEquals("ALERT_EVENT", event.get("refType").asText());
        assertEquals("9001", event.get("refId").asText());
    }

    @Test
    @DisplayName("两次不同通知生成不同 refId，消费端幂等键不会互相覆盖")
    void twoNotificationsUseDistinctRefIds() throws Exception {
        mockTargetUser(1001L, "admin");

        SysMessageSender sender = new SysMessageSender(jdbcTemplate, rocketMQTemplate);
        sender.send("{\"targetUserIds\":[\"1001\"]}", "第一条", "内容", "INFO", "ALERT_EVENT", 9001L);
        sender.send("{\"targetUserIds\":[\"1001\"]}", "第二条", "内容", "INFO", "ALERT_EVENT", 9002L);

        ArgumentCaptor<Message> captor = ArgumentCaptor.forClass(Message.class);
        verify(rocketMQTemplate, times(2)).send(eq(TOPIC), captor.capture());
        List<Message> messages = captor.getAllValues();
        String firstRefId = objectMapper.readTree(String.valueOf(messages.get(0).getPayload())).get("refId").asText();
        String secondRefId = objectMapper.readTree(String.valueOf(messages.get(1).getPayload())).get("refId").asText();

        assertEquals("9001", firstRefId);
        assertNotEquals(firstRefId, secondRefId);
    }

    @Test
    @DisplayName("refId 缺失时生成雪花 ID，保证幂等键唯一且可被消费端 Long 解析")
    void nullRefIdFallsBackToGeneratedId() throws Exception {
        mockTargetUser(1001L, "admin");

        SysMessageSender sender = new SysMessageSender(jdbcTemplate, rocketMQTemplate);
        sender.send("{\"targetUserIds\":[\"1001\"]}", "标题", "内容", "INFO", "ALERT_EVENT", null);

        ArgumentCaptor<Message> captor = ArgumentCaptor.forClass(Message.class);
        verify(rocketMQTemplate).send(eq(TOPIC), captor.capture());
        String refId = objectMapper.readTree(String.valueOf(captor.getValue().getPayload())).get("refId").asText();

        assertFalse(refId.isBlank());
        assertDoesNotThrowLong(refId);
    }

    private void assertDoesNotThrowLong(String value) {
        try {
            Long.parseLong(value);
        } catch (NumberFormatException e) {
            throw new AssertionError("refId 必须为数字字符串，实际=" + value, e);
        }
    }

    /** 模拟 resolveTargets 的收件人查询：返回一个有效用户 */
    private void mockTargetUser(long userId, String username) {
        ResultSet rs = org.mockito.Mockito.mock(ResultSet.class);
        try {
            when(rs.getLong(1)).thenReturn(userId);
            when(rs.getString(2)).thenReturn(username);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        doAnswer(invocation -> {
            RowCallbackHandler handler = invocation.getArgument(1);
            handler.processRow(rs);
            return null;
        }).when(jdbcTemplate).query(anyString(), any(RowCallbackHandler.class), any(Object[].class));
    }
}