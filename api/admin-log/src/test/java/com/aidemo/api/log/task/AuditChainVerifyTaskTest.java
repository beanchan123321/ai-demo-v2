//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB - SEC-021 回归：哈希链每日巡检任务（开关关闭不校验/锁被占不校验/断链不抛异常仍完成巡检）
//@AI-GEN:2026-11-15 [MOD] by [GLM] CHB - E1/E2 回归：时间桶改 cron 触发时刻（分钟）、TTL 26h→2h、verifyChain 抛异常被屏障捕获（槽位仍标记完成，markDone finally 语义）
package com.aidemo.api.log.task;

import com.aidemo.api.log.service.AuditLogService;
import com.aidemo.common.cluster.ClusterJobLock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("AuditChainVerifyTask 哈希链巡检任务单元测试")
class AuditChainVerifyTaskTest {

    @Mock
    private AuditLogService auditLogService;
    @Mock
    private ClusterJobLock clusterJobLock;

    private AuditChainVerifyTask task;

    @BeforeEach
    void setUp() {
        task = new AuditChainVerifyTask(auditLogService, clusterJobLock);
        ReflectionTestUtils.setField(task, "verifyEnabled", true);
        // 默认模拟"本节点抢到锁"：runOnce 直接执行传入的巡检动作
        lenient().when(clusterJobLock.runOnce(anyString(), anyString(), any(Duration.class), any(Runnable.class)))
                .thenAnswer(invocation -> {
                    invocation.getArgument(3, Runnable.class).run();
                    return true;
                });
    }

    @Test
    @DisplayName("开关开启：每日任务触发 verifyChain，时间桶=cron 触发时刻(分钟)、TTL=2h")
    void dailyVerifyInvokesVerifyChain() {
        task.verifyChainDaily();
        verify(clusterJobLock).runOnce(eq("log:audit-chain-verify"), anyString(),
                eq(Duration.ofHours(2)), any(Runnable.class));
        verify(auditLogService).verifyChain();
    }

    @Test
    @DisplayName("E2: 同一 verifyChainDaily 调用内槽键为分钟桶（yyyyMMddHHmm），可配置 cron 不再被日期桶合并")
    void slotIsMinuteBucketOfTriggerTime() {
        java.util.List<String> slots = new java.util.ArrayList<>();
        lenient().when(clusterJobLock.runOnce(eq("log:audit-chain-verify"), anyString(), any(Duration.class), any(Runnable.class)))
                .thenAnswer(invocation -> {
                    slots.add(invocation.getArgument(1, String.class));
                    return true;
                });

        task.verifyChainDaily();

        org.junit.jupiter.api.Assertions.assertEquals(1, slots.size());
        org.junit.jupiter.api.Assertions.assertTrue(slots.get(0).matches("\\d{12}"),
                "槽键应为 yyyyMMddHHmm 分钟桶: " + slots.get(0));
    }

    @Test
    @DisplayName("aidemo.audit.verify-enabled=false：巡检关闭，不调用 verifyChain")
    void verifyDisabledByFlag() {
        ReflectionTestUtils.setField(task, "verifyEnabled", false);
        task.verifyChainDaily();
        verify(auditLogService, never()).verifyChain();
    }

    @Test
    @DisplayName("锁被其他节点占用：本节点跳过，不重复巡检")
    void skippedWhenAnotherNodeHoldsLock() {
        when(clusterJobLock.runOnce(anyString(), anyString(), any(Duration.class), any(Runnable.class)))
                .thenReturn(false);
        task.verifyChainDaily();
        verify(auditLogService, never()).verifyChain();
    }

    @Test
    @DisplayName("断链结果：巡检不抛异常（ERROR 日志由切面/日志采集捕获），任务正常完成")
    void brokenChainDoesNotBreakTask() {
        Map<String, Object> broken = new HashMap<>();
        broken.put("valid", false);
        broken.put("checkedCount", 42);
        broken.put("failedAt", 123456789L);
        broken.put("message", "哈希链在记录 ID=123456789 处断裂");
        when(auditLogService.verifyChain()).thenReturn(broken);

        assertDoesNotThrow(task::verifyChainDaily);
        verify(auditLogService).verifyChain();
    }

    @Test
    @DisplayName("E1: verifyChain 抛异常被动作屏障捕获，runOnce 的 action 正常返回（槽位可标记 DONE，不再停留 RUNNING）")
    void verifyExceptionSwallowedInsideAction() {
        when(auditLogService.verifyChain()).thenThrow(new RuntimeException("verify blew up"));

        assertDoesNotThrow(task::verifyChainDaily);
        verify(auditLogService).verifyChain();
    }
}
