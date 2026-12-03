package com.aidemo.api.log.consumer;

import com.aidemo.api.log.entity.UserOperationLog;
import com.aidemo.api.log.service.DeadLetterLogService;
import com.aidemo.api.log.service.UserOperationLogService;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("UserOperationLogConsumer 源头单写与幂等消费单元测试")
class UserOperationLogConsumerTest {

    private static final String AUDIT_MSG = "{\"messageId\":\"mid-audit-001\",\"module\":\"用户管理\","
            + "\"operation\":\"重置密码\",\"description\":\"重置用户密码\",\"httpMethod\":\"POST\","
            + "\"requestUri\":\"/api/admin/user/reset-password\",\"requestParams\":\"{\\\"userId\\\":2002}\","
            + "\"executionTime\":10,\"status\":1,\"operatorId\":1,\"operatorName\":\"admin\",\"ip\":\"10.0.0.1\","
            + "\"requestId\":\"req-001\",\"isAudit\":1,\"riskLevel\":\"HIGH\",\"resourceType\":\"SYS_USER\","
            + "\"resourceId\":\"2002\",\"beforeValue\":\"{\\\"pwd\\\":\\\"******\\\"}\","
            + "\"afterValue\":\"{\\\"pwd\\\":\\\"******\\\"}\",\"traceId\":\"trace-001\"}";

    private static final String LEGACY_AUDIT_MSG = "{\"messageId\":\"mid-legacy-001\",\"module\":\"角色管理\","
            + "\"operation\":\"delete\",\"description\":\"删除角色\",\"httpMethod\":\"DELETE\","
            + "\"requestUri\":\"/api/admin/role/1\",\"executionTime\":8,\"status\":1,\"requestId\":\"req-002\"}";

    private static final String PLAIN_MSG = "{\"messageId\":\"mid-plain-001\",\"module\":\"报表中心\","
            + "\"operation\":\"page\",\"description\":\"查询\",\"httpMethod\":\"GET\",\"status\":1,"
            + "\"isAudit\":0,\"riskLevel\":\"LOW\"}";

    @Mock
    private UserOperationLogService userOperationLogService;
    @Mock
    private DeadLetterLogService deadLetterLogService;

    @SuppressWarnings("java:S1450")
    private UserOperationLogConsumer consumer;
    private final ObjectMapper objectMapper = JsonMapperFactory.create();

    @BeforeEach
    void setUp() {
        consumer = new UserOperationLogConsumer(
                userOperationLogService, deadLetterLogService, objectMapper);
    }

    @Test
    @DisplayName("高危操作仅单写 user_operation_log，完整落库审计标签与追踪上下文")
    void singleWritePreservesAuditMetadata() {
        when(userOperationLogService.saveBatch(anyList())).thenReturn(1);

        assertDoesNotThrow(() -> consumer.onMessage(AUDIT_MSG));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<UserOperationLog>> captor = ArgumentCaptor.forClass(List.class);
        verify(userOperationLogService, times(1)).saveBatch(captor.capture());
        List<UserOperationLog> saved = captor.getValue();
        assertEquals(1, saved.size());

        UserOperationLog entity = saved.get(0);
        assertEquals(1, entity.getIsAudit());
        assertEquals("HIGH", entity.getRiskLevel());
        assertEquals("SYS_USER", entity.getResourceType());
        assertEquals("2002", entity.getResourceId());
        assertEquals("trace-001", entity.getTraceId());
        assertEquals("{\"pwd\":\"******\"}", entity.getBeforeValue());
        assertEquals("{\"pwd\":\"******\"}", entity.getAfterValue());

        verify(deadLetterLogService, never()).recordDeadLetter(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("兼容旧消息（无 isAudit 字段）：安全模块写操作自动兜底 isAudit=1 且 traceId 回退 requestId")
    void legacySecurityMessageFallbackAuditTag() throws Exception {
        when(userOperationLogService.saveBatch(anyList())).thenReturn(2);

        String batch = objectMapper.writeValueAsString(List.of(LEGACY_AUDIT_MSG, PLAIN_MSG));
        assertDoesNotThrow(() -> consumer.onMessage(batch));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<UserOperationLog>> captor = ArgumentCaptor.forClass(List.class);
        verify(userOperationLogService, times(1)).saveBatch(captor.capture());
        List<UserOperationLog> saved = captor.getValue();
        assertEquals(2, saved.size());

        assertEquals(1, saved.get(0).getIsAudit());
        assertEquals("MEDIUM", saved.get(0).getRiskLevel());
        assertEquals("req-002", saved.get(0).getTraceId());

        assertEquals(0, saved.get(1).getIsAudit());
        assertEquals("LOW", saved.get(1).getRiskLevel());
    }

    @Test
    @DisplayName("saveBatch 返回 0 行（整批 message_id 唯一键冲突）→ 按幂等成功处理，不抛异常不重投")
    void allDuplicateBatchTreatedAsIdempotentSuccess() {
        when(userOperationLogService.saveBatch(anyList())).thenReturn(0);

        assertDoesNotThrow(() -> consumer.onMessage(AUDIT_MSG));
        verify(deadLetterLogService, never()).recordDeadLetter(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("poison message：走 best-effort record 落死信")
    void poisonMessageBestEffortDeadLetter() {
        assertDoesNotThrow(() -> consumer.onMessage("{invalid json!!!"));

        verify(deadLetterLogService).recordDeadLetter(
                eq(LogTopics.USER_OPERATION_LOG_TOPIC),
                eq(LogTopics.USER_OPERATION_LOG_GROUP),
                eq("{invalid json!!!"),
                contains("JSON反序列化失败"));
    }
}
