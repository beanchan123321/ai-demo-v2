//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S8688：.now() 显式传入项目统一时区 TimeZones.CN
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB - 补 record/recordOrThrow 单测：messageId/body 摘要 SETNX 去重、重复跳过、Redis 异常 fail-open 放行落库、落库失败抛出（B3/C2/C3）
package com.aidemo.api.log.service.impl;

import com.aidemo.api.log.entity.LogDeadLetter;
import com.aidemo.api.log.mapper.LogDeadLetterMapper;
import com.aidemo.api.log.vo.DeadLetterReplayRequest;
import com.aidemo.api.log.vo.DeadLetterReplayResult;
import com.aidemo.common.exception.BusinessException;
import org.apache.rocketmq.client.producer.SendResult;
import org.apache.rocketmq.client.producer.SendStatus;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.aidemo.common.util.TimeZones;

/**
 * DeadLetterLogServiceImpl 单元测试（replayPending + record/recordOrThrow）
 */
@ExtendWith(MockitoExtension.class)
class DeadLetterLogServiceImplTest {

    @Mock
    private LogDeadLetterMapper logDeadLetterMapper;

    @Mock
    private RocketMQTemplate rocketMQTemplate;

    @Mock
    private StringRedisTemplate stringRedisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    @InjectMocks
    private DeadLetterLogServiceImpl service;

    private void allowDedup() {
        lenient().when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
        lenient().when(valueOperations.setIfAbsent(anyString(), anyString(), any(Duration.class)))
                .thenReturn(true);
    }

    @org.junit.jupiter.api.BeforeEach
    void setUpIdGenerator() {
        // IdUtil 静态生成器由 Spring 注入，纯单测环境需手动初始化（与 UserOperationLogServiceImplTest 同口径）
        new com.aidemo.common.util.IdUtil()
                .setIdGenerator(new com.aidemo.common.id.SnowflakeIdGenerator(1L, 1L));
    }

    private LogDeadLetter pending(String group) {
        LogDeadLetter d = new LogDeadLetter();
        d.setId(1L);
        d.setTopic("%DLQ%" + group);
        d.setConsumerGroup(group);
        d.setMessageBody("{\"messageId\":\"m-1\"}");
        d.setFailReason("重试耗尽(reconsumeTimes=3)进入死信队列");
        d.setCreateTime(LocalDateTime.now(TimeZones.CN));
        return d;
    }

    private SendResult okResult() {
        SendResult r = new SendResult();
        r.setSendStatus(SendStatus.SEND_OK);
        r.setMsgId("mq-id-1");
        return r;
    }

    @Test
    @DisplayName("请求指定白名单外的消费组：拒绝并抛 BusinessException")
    void replayPendingUnknownGroupInRequestRejected() {
        DeadLetterReplayRequest req = new DeadLetterReplayRequest();
        req.setConsumerGroup("not-a-log-group");

        BusinessException ex = assertThrows(BusinessException.class, () -> service.replayPending(req));
        assertEquals(400, ex.getCode());
        verify(logDeadLetterMapper, never()).selectPending(any(), any(), anyInt());
    }

    @Test
    @DisplayName("发送 SEND_OK：标记 replay_time 且成功计数")
    void replayPendingSendOkMarked() {
        when(logDeadLetterMapper.selectPending(isNull(), isNull(), anyInt()))
                .thenReturn(List.of(pending("access-audit-log-group")));
        when(rocketMQTemplate.syncSend(eq("access-audit-log"), any(org.springframework.messaging.Message.class)))
                .thenReturn(okResult());

        DeadLetterReplayResult result = service.replayPending(null);

        assertEquals(1, result.getReplayed());
        assertEquals(0, result.getFailed());
        ArgumentCaptor<String> resultCaptor = ArgumentCaptor.forClass(String.class);
        verify(logDeadLetterMapper).markReplayed(eq(1L), resultCaptor.capture(), any(LocalDateTime.class));
        assertEquals(true, resultCaptor.getValue().contains("mq-id-1"));
    }

    @Test
    @DisplayName("发送抛异常：不标记 replay_time（可再次重放），failed=1")
    void replayPendingSendExceptionNotMarked() {
        when(logDeadLetterMapper.selectPending(isNull(), isNull(), anyInt()))
                .thenReturn(List.of(pending("user-operation-log-group")));
        when(rocketMQTemplate.syncSend(eq("user-operation-log"), any(org.springframework.messaging.Message.class)))
                .thenThrow(new RuntimeException("broker busy"));

        DeadLetterReplayResult result = service.replayPending(null);

        assertEquals(0, result.getReplayed());
        assertEquals(1, result.getFailed());
        assertEquals(true, result.getFirstFailReason().contains("broker busy"));
        verify(logDeadLetterMapper, never()).markReplayed(any(), anyString(), any());
    }

    @Test
    @DisplayName("记录本身属于未知消费组（历史脏数据）：跳过不投递")
    void replayPendingDirtyGroupRecordSkipped() {
        LogDeadLetter dirty = pending("legacy-group");
        when(logDeadLetterMapper.selectPending(isNull(), isNull(), anyInt()))
                .thenReturn(List.of(dirty));

        DeadLetterReplayResult result = service.replayPending(null);

        assertEquals(0, result.getReplayed());
        assertEquals(1, result.getSkipped());
        verify(rocketMQTemplate, never()).syncSend(anyString(), any(org.springframework.messaging.Message.class));
        verify(logDeadLetterMapper, never()).markReplayed(any(), anyString(), any());
    }

    @Test
    @DisplayName("limit 越界被夹紧到上限 1000")
    void replayPendingLimitClamped() {
        when(logDeadLetterMapper.selectPending(isNull(), isNull(), anyInt())).thenReturn(List.of());
        DeadLetterReplayRequest req = new DeadLetterReplayRequest();
        req.setLimit(99999);

        service.replayPending(req);

        verify(logDeadLetterMapper).selectPending(isNull(), isNull(), eq(1000));
    }

    // ---- //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB record/recordOrThrow：去重与失败语义 ----

    @Test
    @DisplayName("C2/C3：带 messageId 的 record 按 messageId 生成去重键 SETNX，首次落库")
    void recordWithMessageIdDedupByMessageId() {
        allowDedup();

        service.recordDeadLetter("user-operation-log", "user-operation-log-group", "{\"messageId\":\"m-1\"}", "重试耗尽", "m-1");

        verify(valueOperations).setIfAbsent(
                eq("admin-log:dlq:dedup:user-operation-log-group:mid:m-1"), eq("1"), any(Duration.class));
        verify(logDeadLetterMapper).insert(any(LogDeadLetter.class));
    }

    @Test
    @DisplayName("C2：无 messageId 时按 topic|group|body SHA-256 摘要生成确定性去重键")
    void recordWithoutMessageIdDedupByBodyDigest() {
        allowDedup();

        service.recordDeadLetter("user-operation-log", "user-operation-log-group", "{poison body}", "JSON反序列化失败");

        String expectedKey = "admin-log:dlq:dedup:user-operation-log-group:sha256:"
                + sha256Hex("user-operation-log|user-operation-log-group|{poison body}");
        verify(valueOperations).setIfAbsent(eq(expectedKey), eq("1"), any(Duration.class));
        verify(logDeadLetterMapper).insert(any(LogDeadLetter.class));
    }

    @Test
    @DisplayName("C3：重复死信（去重键已存在）跳过落库，不刷重复行")
    void recordDuplicateSkipped() {
        when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(false);

        service.recordDeadLetter("user-operation-log", "user-operation-log-group", "{body}", "重试耗尽", "m-1");

        verify(logDeadLetterMapper, never()).insert(any(LogDeadLetter.class));
    }

    @Test
    @DisplayName("C2：Redis 异常时 fail-open 放行落库（去重是防刷不是防丢，绝不因去重层故障丢死信）")
    void recordRedisFailureFailOpen() {
        when(stringRedisTemplate.opsForValue()).thenThrow(new IllegalStateException("redis down"));

        service.recordDeadLetter("user-operation-log", "user-operation-log-group", "{body}", "重试耗尽", "m-1");

        verify(logDeadLetterMapper).insert(any(LogDeadLetter.class));
    }

    @Test
    @DisplayName("D3：message_body 按 UTF-8 字节截断（text 列 65535 字节），全 CJK 不再插入失败")
    void recordBodyTruncatedByUtf8Bytes() {
        allowDedup();
        String bigBody = "审".repeat(30000); // 90000 字节

        service.recordDeadLetter("user-operation-log", "user-operation-log-group", bigBody, "重试耗尽", "m-1");

        ArgumentCaptor<LogDeadLetter> captor = ArgumentCaptor.forClass(LogDeadLetter.class);
        verify(logDeadLetterMapper).insert(captor.capture());
        byte[] storedBytes = captor.getValue().getMessageBody().getBytes(StandardCharsets.UTF_8);
        assertTrue(storedBytes.length <= 60_000, "截断后应 ≤ 60000 字节，实际 " + storedBytes.length);
        assertEquals(20000, captor.getValue().getMessageBody().length());
    }

    @Test
    @DisplayName("B3：recordOrThrow 落库失败向上抛出（DLQ 消费者据此 RECONSUME_LATER，不再静默 ACK）")
    void recordOrThrowInsertFailureThrows() {
        allowDedup();
        doThrow(new RuntimeException("db down")).when(logDeadLetterMapper).insert(any(LogDeadLetter.class));

        assertThrows(RuntimeException.class, () -> service.recordOrThrow(
                "user-operation-log", "user-operation-log-group", "{body}", "重试耗尽", null));
    }

    @Test
    @DisplayName("B3：recordOrThrow 重复死信（去重命中）按幂等成功返回，不落库不抛异常")
    void recordOrThrowDuplicateIdempotentSuccess() {
        when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(false);

        org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> service.recordOrThrow(
                "user-operation-log", "user-operation-log-group", "{body}", "重试耗尽", "m-1"));

        verify(logDeadLetterMapper, never()).insert(any(LogDeadLetter.class));
    }

    @Test
    @DisplayName("record（best-effort）落库失败吞掉异常仅记日志，不向外抛")
    void recordInsertFailureSwallowed() {
        allowDedup();
        doThrow(new RuntimeException("db down")).when(logDeadLetterMapper).insert(any(LogDeadLetter.class));

        org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> service.recordDeadLetter(
                "user-operation-log", "user-operation-log-group", "{body}", "重试耗尽", "m-1"));
    }

    private static String sha256Hex(String data) {
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest(data.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(64);
            for (byte b : hashBytes) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
