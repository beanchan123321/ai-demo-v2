//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S100：测试方法名下划线改驼峰
// saveBatch 受影响行数为 0（ON DUPLICATE KEY UPDATE no-op 吞冲突）时按"整批重复消息"幂等成功，不得重投
package com.aidemo.api.log.consumer;

import com.aidemo.api.log.service.AuditLogService;
import com.aidemo.api.log.service.DeadLetterLogService;
import com.aidemo.api.log.service.UserOperationLogService;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("UserOperationLogConsumer 审计链失败落死信与幂等成功单元测试")
class UserOperationLogConsumerTest {

    private static final String AUDIT_MSG = "{\"messageId\":\"mid-audit-001\",\"module\":\"用户管理\","
            + "\"operation\":\"delete\",\"description\":\"删除用户\",\"httpMethod\":\"DELETE\","
            + "\"requestUri\":\"/api/admin/user/1\",\"requestParams\":\"{\\\"id\\\":1}\","
            + "\"executionTime\":10,\"status\":1,\"operatorId\":1,\"operatorName\":\"admin\",\"ip\":\"10.0.0.1\"}";

    private static final String PLAIN_MSG = "{\"messageId\":\"mid-plain-001\",\"module\":\"报表中心\","
            + "\"operation\":\"page\",\"description\":\"查询\",\"httpMethod\":\"GET\",\"status\":1}";

    @Mock
    private UserOperationLogService userOperationLogService;
    @Mock
    private AuditLogService auditLogService;
    @Mock
    private DeadLetterLogService deadLetterLogService;

    //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S1450：@BeforeEach 装配的被测对象按测试生命周期判为局部变量模式，JUnit 标准写法保留字段（跨 @Test 复用），误报豁免
    @SuppressWarnings("java:S1450") // JUnit @BeforeEach 装配 + 跨 @Test 复用为标准测试写法，Sonar 按每测生命周期判误报
    private UserOperationLogConsumer consumer;
    private final ObjectMapper objectMapper = JsonMapperFactory.create();

    @BeforeEach
    void setUp() {
        consumer = new UserOperationLogConsumer(
                userOperationLogService, auditLogService, deadLetterLogService, objectMapper);
    }

    @Test
    @DisplayName("B1：审计链写入失败 → 该批审计相关原始消息体逐条落死信表（带 messageId 去重键与可重放原因），主流程不抛异常")
    void auditChainFailureRecordsRawMessagesToDeadLetter() throws Exception {
        when(userOperationLogService.saveBatch(anyList())).thenReturn(1);
        doThrow(new RuntimeException("审计链写锁暂不可用")).when(auditLogService).saveBatch(anyList());

        // 批量格式：JSON 数组承载多条消息字符串（与 common OperationLogAspect 批量发送一致）
        String batch = objectMapper.writeValueAsString(java.util.List.of(AUDIT_MSG, PLAIN_MSG));

        assertDoesNotThrow(() -> consumer.onMessage(batch));

        // 只有审计相关（用户管理/delete）的消息落死信，普通消息不落
        verify(deadLetterLogService).recordDeadLetter(
                eq(LogTopics.USER_OPERATION_LOG_TOPIC),
                eq(LogTopics.USER_OPERATION_LOG_GROUP),
                eq(AUDIT_MSG),
                contains("安全审计哈希链写入失败"),
                eq("mid-audit-001"));
        verify(deadLetterLogService, never()).recordDeadLetter(any(), any(), eq(PLAIN_MSG), any(), any());
        // 非审计相关的 record(4参) 也不应出现普通消息
        verify(deadLetterLogService, never()).recordDeadLetter(any(), any(), eq(PLAIN_MSG), any());
    }

    @Test
    @DisplayName("审计链写入成功：不落死信")
    void auditChainSuccessNoDeadLetter() {
        when(userOperationLogService.saveBatch(anyList())).thenReturn(1);

        assertDoesNotThrow(() -> consumer.onMessage(AUDIT_MSG));

        verify(deadLetterLogService, never()).recordDeadLetter(any(), any(), any(), any(), any());
        verify(deadLetterLogService, never()).recordDeadLetter(any(), any(), any(), any());
    }

    @Test
    @DisplayName("C1：saveBatch 返回 0 行（整批 message_id 唯一键冲突）→ 按幂等成功处理，不抛异常不重投")
    void allDuplicateBatchTreatedAsIdempotentSuccess() {
        when(userOperationLogService.saveBatch(anyList())).thenReturn(0);

        assertDoesNotThrow(() -> consumer.onMessage(AUDIT_MSG));

        // 幂等成功：不落死信（死信仅用于审计链失败等不可自动恢复场景）
        verify(deadLetterLogService, never()).recordDeadLetter(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("poison message：仍走 best-effort record（确定性失败，重试无意义）")
    void poisonMessageBestEffortDeadLetter() {
        assertDoesNotThrow(() -> consumer.onMessage("{invalid json!!!"));

        verify(deadLetterLogService).recordDeadLetter(
                eq(LogTopics.USER_OPERATION_LOG_TOPIC),
                eq(LogTopics.USER_OPERATION_LOG_GROUP),
                eq("{invalid json!!!"),
                contains("JSON反序列化失败"));
    }
}
