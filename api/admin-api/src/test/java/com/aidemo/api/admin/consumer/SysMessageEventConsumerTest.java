//@AI-GEN:2026-11-17 [NEW] by [GLM] ZR（monitor-service 站内信改投 sys-message-event：
// 验证 ALERT_EVENT 使用 ALERT:<refId> 幂等键，且原终端告警 ALARM:<refId> 契约不变）
package com.aidemo.api.admin.consumer;

import com.aidemo.api.admin.entity.SysMessage;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.aidemo.common.util.IdUtil;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.verify;

/**
 * SysMessageEventConsumer 单元测试：多生产端事件契约与幂等键。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("SysMessageEventConsumer 站内信事件消费单元测试")
class SysMessageEventConsumerTest {

    @Mock
    private SysMessageBatchWriter batchWriter;

    private SysMessageEventConsumer consumer;

    @BeforeAll
    static void initIdGenerator() {
        new IdUtil().setIdGenerator(new SnowflakeIdGenerator(1L, 1L));
    }

    @BeforeEach
    void setUp() {
        consumer = new SysMessageEventConsumer(batchWriter);
    }

    @Test
    @DisplayName("monitor-service 的 ALERT_EVENT 使用 ALERT:<通知历史ID> 幂等键")
    void monitorAlertEventUsesAlertDedupKey() {
        consumer.onMessage("""
                {"messageId":"m-1","userIds":[1001],"title":"【监控告警】规则A","content":"指标超阈值",
                 "level":"HIGH","msgType":"ALARM","source":"monitor-service","refType":"ALERT_EVENT","refId":"9001"}
                """);

        SysMessage row = captureSingleRow();
        assertEquals("ALERT:9001", row.getDedupKey());
        assertEquals(1001L, row.getUserId());
        assertEquals("monitor-service", row.getSource());
        assertEquals("ALERT_EVENT", row.getRefType());
        assertEquals(9001L, row.getRefId());
        assertEquals("ALARM", row.getMsgType());
        assertEquals(0, row.getReadFlag());
        assertNotNull(row.getId());
    }

    @Test
    @DisplayName("终端告警 ALARM 契约保持不变")
    void terminalAlarmKeepsAlarmDedupKey() {
        consumer.onMessage("""
                {"messageId":"m-2","userIds":[1001],"title":"终端 - 视频帧率过低","content":"当前值低于阈值",
                 "level":"INFO","msgType":"ALARM","source":"terminal-monitoring","refType":"ALARM","refId":"2122599899080003586"}
                """);

        SysMessage row = captureSingleRow();
        assertEquals("ALARM:2122599899080003586", row.getDedupKey());
        assertEquals("terminal-monitoring", row.getSource());
    }

    @SuppressWarnings("unchecked")
    private SysMessage captureSingleRow() {
        ArgumentCaptor<List<SysMessage>> captor = ArgumentCaptor.forClass(List.class);
        verify(batchWriter).submit(captor.capture());
        List<SysMessage> rows = captor.getValue();
        assertEquals(1, rows.size());
        return rows.get(0);
    }
}