//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S8688：.now() 显式传入项目统一时区 TimeZones.CN
//@AI-GEN:2026-11-15 [MOD] by [GLM] CHB - B4 回归：单表清理中途失败时 purgeTable 返回已删除数量（不再伪装成"删了 0 条"）
package com.aidemo.api.log.task;

import com.aidemo.api.log.mapper.AccessAuditLogMapper;
import com.aidemo.api.log.mapper.OperationExceptionLogMapper;
import com.aidemo.api.log.mapper.UserOperationLogMapper;
import com.aidemo.common.cluster.ClusterJobLock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.aidemo.common.util.TimeZones;

/**
 * LogRetentionTask 单元测试：禁用分支、分批删除循环、单次删除上限保护
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("LogRetentionTask 日志保留策略单元测试")
class LogRetentionTaskTest {

    @Mock
    private UserOperationLogMapper userOperationLogMapper;
    @Mock
    private AccessAuditLogMapper accessAuditLogMapper;
    @Mock
    private OperationExceptionLogMapper operationExceptionLogMapper;
    @Mock
    private ClusterJobLock clusterJobLock;

    private LogRetentionTask task;

    @BeforeEach
    void setUp() {
        task = new LogRetentionTask(userOperationLogMapper, accessAuditLogMapper, operationExceptionLogMapper,
                clusterJobLock);
        ReflectionTestUtils.setField(task, "retentionDays", 90);
        // 【等保2.0 B3-15】默认模拟"本节点抢到锁"：runOnce 直接执行传入的清理动作
        lenient().when(clusterJobLock.runOnce(anyString(), anyString(), any(Duration.class), any(Runnable.class)))
                .thenAnswer(invocation -> {
                    invocation.getArgument(3, Runnable.class).run();
                    return true;
                });
    }

    @Test
    @DisplayName("锁被其他节点占用时直接跳过，不触发删除")
    void purgeSkippedWhenLockHeldByAnotherNode() {
        when(clusterJobLock.runOnce(anyString(), anyString(), any(Duration.class), any(Runnable.class)))
                .thenReturn(false);

        task.purgeExpiredLogs();

        verify(userOperationLogMapper, never()).deleteExpiredBefore(any(), anyInt());
        verify(accessAuditLogMapper, never()).deleteExpiredBefore(any(), anyInt());
        verify(operationExceptionLogMapper, never()).deleteExpiredBefore(any(), anyInt());
    }

    @Test
    @DisplayName("retention-days<=0 时清理禁用，不触发任何删除")
    void purgeDisabledWhenRetentionNonPositive() {
        ReflectionTestUtils.setField(task, "retentionDays", 0);
        task.purgeExpiredLogs();
        verify(userOperationLogMapper, never()).deleteExpiredBefore(any(), anyInt());
        verify(accessAuditLogMapper, never()).deleteExpiredBefore(any(), anyInt());
        verify(operationExceptionLogMapper, never()).deleteExpiredBefore(any(), anyInt());
    }

    @Test
    @DisplayName("分批删除：连续满批则继续，直到不满一批为止")
    void purgeLoopsUntilBatchNotFull() {
        when(userOperationLogMapper.deleteExpiredBefore(any(), anyInt()))
                .thenReturn(2000)   // 第 1 批满
                .thenReturn(2000)   // 第 2 批满
                .thenReturn(500);   // 第 3 批不足，停止
        when(accessAuditLogMapper.deleteExpiredBefore(any(), anyInt())).thenReturn(0);
        when(operationExceptionLogMapper.deleteExpiredBefore(any(), anyInt())).thenReturn(0);

        task.purgeExpiredLogs();

        verify(userOperationLogMapper, times(3)).deleteExpiredBefore(any(LocalDateTime.class), anyInt());
        verify(accessAuditLogMapper, times(1)).deleteExpiredBefore(any(LocalDateTime.class), anyInt());
        verify(operationExceptionLogMapper, times(1)).deleteExpiredBefore(any(LocalDateTime.class), anyInt());
    }

    @Test
    @DisplayName("单次删除上限保护：持续满批时达到 50 万行即停止，剩余留到下次")
    void purgeStopsAtMaxDeletePerRun() {
        when(userOperationLogMapper.deleteExpiredBefore(any(), anyInt())).thenReturn(2000);
        when(accessAuditLogMapper.deleteExpiredBefore(any(), anyInt())).thenReturn(0);
        when(operationExceptionLogMapper.deleteExpiredBefore(any(), anyInt())).thenReturn(0);

        assertDoesNotThrow(task::purgeExpiredLogs);

        // 500000 / 2000 = 250 批后触顶停止
        verify(userOperationLogMapper, times(250)).deleteExpiredBefore(any(LocalDateTime.class), anyInt());
    }

    @Test
    @DisplayName("单表删除异常不中断任务（其余表继续清理）")
    void purgeContinuesWhenOneTableFails() {
        when(userOperationLogMapper.deleteExpiredBefore(any(), anyInt()))
                .thenThrow(new RuntimeException("db down"));
        when(accessAuditLogMapper.deleteExpiredBefore(any(), anyInt())).thenReturn(7);
        when(operationExceptionLogMapper.deleteExpiredBefore(any(), anyInt())).thenReturn(3);

        assertDoesNotThrow(task::purgeExpiredLogs);

        verify(accessAuditLogMapper, times(1)).deleteExpiredBefore(any(LocalDateTime.class), anyInt());
        verify(operationExceptionLogMapper, times(1)).deleteExpiredBefore(any(LocalDateTime.class), anyInt());
    }

    @Test
    @DisplayName("B4: 单表清理中途失败返回已删除数量（原实现 return 0 伪装成'删了 0 条'）")
    void purgeTableFailureReturnsDeletedSoFar() {
        LocalDateTime cutoff = LocalDateTime.now(TimeZones.CN);
        java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();

        long deleted = task.purgeTable("user_operation_log", cutoff, (c, batch) -> {
            if (calls.incrementAndGet() <= 2) {
                return 2000; // 前 2 批各删 2000 条
            }
            throw new IllegalStateException("db down mid-purge"); // 第 3 批失败
        });

        org.junit.jupiter.api.Assertions.assertEquals(4000, deleted,
                "失败时应返回已提交批次的总删除量，而非 0");
    }

    @Test
    @DisplayName("B4: 单表清理全程正常仍返回累计删除量")
    void purgeTableSuccessReturnsTotal() {
        LocalDateTime cutoff = LocalDateTime.now(TimeZones.CN);
        boolean[] firstBatch = {true};

        long deleted = task.purgeTable("access_audit_log", cutoff, (c, batch) -> {
            if (firstBatch[0]) {
                firstBatch[0] = false;
                return 2000; // 首批满批
            }
            return 0; // 次批 0 条 → 循环结束
        });

        org.junit.jupiter.api.Assertions.assertEquals(2000, deleted);
    }
}
