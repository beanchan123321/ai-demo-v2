//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S8700：cutoff 时长校验改 ZonedDateTime（时区感知）计算，断言语义不变
package com.aidemo.api.admin.task;

import com.aidemo.api.admin.config.AdminSecurityProperties;
import com.aidemo.api.admin.mapper.SysUserMapper;
import com.aidemo.api.admin.service.TokenService;
import com.aidemo.common.cluster.ClusterJobLock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.aidemo.common.util.TimeZones;

/**
 * 【SEC-015】DormantAccountTask 单元测试（不启动 Spring，直接调任务方法）。
 */
@ExtendWith(MockitoExtension.class)
class DormantAccountTaskTest {

    @Mock private SysUserMapper sysUserMapper;
    @Mock private TokenService tokenService;
    @Mock private ClusterJobLock clusterJobLock;

    private AdminSecurityProperties properties;
    private DormantAccountTask task;

    @BeforeEach
    void setUp() {
        properties = new AdminSecurityProperties();
        task = new DormantAccountTask(sysUserMapper, tokenService, clusterJobLock, properties);
    }

    @Test
    @DisplayName("开关关闭（默认）→ 不查库不禁用，任务零动作")
    void shouldDoNothingWhenDisabled() {
        assertTrue(!properties.isDormancyEnabled());

        task.disableDormantAccounts();

        verify(clusterJobLock, never()).runOnce(any(), any(), any(Duration.class), any(Runnable.class));
        verify(sysUserMapper, never()).selectDormantUserIds(any(LocalDateTime.class));
        verify(sysUserMapper, never()).disableDormantUsers(any(LocalDateTime.class));
    }

    @Test
    @DisplayName("开关开启 + 存在超期账号 → 批量禁用并逐个吊销权限快照与 Refresh Token")
    void shouldDisableDormantUsersWhenEnabled() {
        properties.setDormancyEnabled(true);
        properties.setDormantDays(90);
        // ClusterJobLock 直通执行（单机语义）
        when(clusterJobLock.runOnce(any(), any(), any(Duration.class), any(Runnable.class)))
                .thenAnswer(inv -> {
                    ((Runnable) inv.getArgument(3)).run();
                    return true;
                });
        when(sysUserMapper.selectDormantUserIds(any(LocalDateTime.class))).thenReturn(List.of(11L, 12L));
        when(sysUserMapper.disableDormantUsers(any(LocalDateTime.class))).thenReturn(2);

        task.disableDormantAccounts();

        // 截止时间 = now - 90 天（近似校验：与当前时间差在 91~89 天区间；按系统时区转为时区感知类型计算，S8700）
        ArgumentCaptor<LocalDateTime> cutoff = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(sysUserMapper).disableDormantUsers(cutoff.capture());
        long days = Duration.between(cutoff.getValue().atZone(ZoneId.systemDefault()), ZonedDateTime.now(TimeZones.CN)).toDays();
        assertTrue(days >= 89 && days <= 91, "cutoff 应为 90 天前, 实际=" + days);

        InOrder inOrder = inOrder(tokenService);
        inOrder.verify(tokenService).evictPermissionCache(11L);
        inOrder.verify(tokenService).invalidateUserRefreshTokens(11L);
        inOrder.verify(tokenService).evictPermissionCache(12L);
        inOrder.verify(tokenService).invalidateUserRefreshTokens(12L);
    }

    @Test
    @DisplayName("开关开启 + 无超期账号 → 只扫描不禁用")
    void shouldScanOnlyWhenNoDormantUsers() {
        properties.setDormancyEnabled(true);
        when(clusterJobLock.runOnce(any(), any(), any(Duration.class), any(Runnable.class)))
                .thenAnswer(inv -> {
                    ((Runnable) inv.getArgument(3)).run();
                    return true;
                });
        when(sysUserMapper.selectDormantUserIds(any(LocalDateTime.class))).thenReturn(List.of());

        task.disableDormantAccounts();

        verify(sysUserMapper, never()).disableDormantUsers(any(LocalDateTime.class));
        verify(tokenService, never()).evictPermissionCache(any());
    }

    @Test
    @DisplayName("ClusterJobLock 抢占失败（其他节点已执行）→ 本节点不重复执行")
    void shouldSkipWhenLockNotAcquired() {
        properties.setDormancyEnabled(true);
        when(clusterJobLock.runOnce(any(), any(), any(Duration.class), any(Runnable.class))).thenReturn(false);

        task.disableDormantAccounts();

        verify(sysUserMapper, never()).selectDormantUserIds(any(LocalDateTime.class));
    }

    @Test
    @DisplayName("单用户会话吊销失败 → 跳过该用户剩余吊销动作，不阻断其余用户")
    void shouldContinueWhenSingleUserRevokeFails() {
        properties.setDormancyEnabled(true);
        when(clusterJobLock.runOnce(any(), any(), any(Duration.class), any(Runnable.class)))
                .thenAnswer(inv -> {
                    ((Runnable) inv.getArgument(3)).run();
                    return true;
                });
        when(sysUserMapper.selectDormantUserIds(any(LocalDateTime.class))).thenReturn(List.of(11L, 12L));
        when(sysUserMapper.disableDormantUsers(any(LocalDateTime.class))).thenReturn(2);
        doThrow(new IllegalStateException("redis down"))
                .when(tokenService).evictPermissionCache(11L);

        task.disableDormantAccounts();

        // 用户 11 吊销链路中断（evict 抛异常即跳过该用户剩余动作）
        verify(tokenService, never()).invalidateUserRefreshTokens(11L);
        // 用户 12 正常完成
        verify(tokenService).evictPermissionCache(12L);
        verify(tokenService).invalidateUserRefreshTokens(12L);
    }

    @Test
    @DisplayName("dormant-days<=0 配置非法 → 跳过不执行")
    void shouldSkipWhenInvalidDays() {
        properties.setDormancyEnabled(true);
        properties.setDormantDays(0);

        task.disableDormantAccounts();

        verify(clusterJobLock, never()).runOnce(any(), any(), any(Duration.class), any(Runnable.class));
        assertEquals(0, properties.getDormantDays());
    }
}
