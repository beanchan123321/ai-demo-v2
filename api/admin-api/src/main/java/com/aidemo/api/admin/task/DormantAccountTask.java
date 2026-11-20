//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S8688：.now() 显式传入项目统一时区 TimeZones.CN
package com.aidemo.api.admin.task;

import com.aidemo.api.admin.config.AdminSecurityProperties;
import com.aidemo.api.admin.mapper.SysUserMapper;
import com.aidemo.api.admin.service.TokenService;
import com.aidemo.common.cluster.ClusterJobLock;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import com.aidemo.common.util.TimeZones;

/**
 * 【SEC-015】账号休眠自动禁用任务（配置门控，默认关闭）。
 *
 * <p>每日扫描 {@code last_login_time}（从未登录回退 {@code create_time}）超过
 * {@code aidemo.security.dormant-days}（默认 90 天）且 status=1 的账号，批量置 status=0
 * （与人工禁用同语义），并对每个被禁用账号复用现有禁用后的会话吊销链路
 * （清权限快照 + 吊销全部 Refresh Token），防止休眠账号凭存量 Token 继续访问。</p>
 *
 * <p>开关 {@code aidemo.security.dormancy-enabled} 默认 false：26 演示环境不受影响，
 * 启用属部署决策。多实例互斥走 {@link ClusterJobLock#runOnce}（MySQL 唯一索引裁决）。
 * 审计留痕：本任务以 INFO 日志记录禁用数量与用户 ID 清单（操作日志通道面向人工写操作，
 * 定时任务不产生 @OperationLog 审计，与 LogRetentionTask 口径一致）。</p>
 */
@Slf4j
@Component
public class DormantAccountTask {

    /** 任务标识（ClusterJobLock 槽位按日分桶） */
    private static final String JOB_NAME = "admin-api:dormant-account-scan";
    /** 槽位有效期：按日执行一次，TTL 2 天保证覆盖跨日漂移 */
    private static final Duration SLOT_TTL = Duration.ofDays(2);
    private static final DateTimeFormatter DAY_SLOT = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final SysUserMapper sysUserMapper;
    private final TokenService tokenService;
    private final ClusterJobLock clusterJobLock;
    private final AdminSecurityProperties adminSecurityProperties;

    public DormantAccountTask(SysUserMapper sysUserMapper, TokenService tokenService,
                              ClusterJobLock clusterJobLock, AdminSecurityProperties adminSecurityProperties) {
        this.sysUserMapper = sysUserMapper;
        this.tokenService = tokenService;
        this.clusterJobLock = clusterJobLock;
        this.adminSecurityProperties = adminSecurityProperties;
    }

    /** 每日 03:40 执行（避开整点任务高峰） */
    @Scheduled(cron = "0 40 3 * * ?")
    public void disableDormantAccounts() {
        if (!adminSecurityProperties.isDormancyEnabled()) {
            log.debug("账号休眠任务未启用（aidemo.security.dormancy-enabled=false），跳过");
            return;
        }
        int dormantDays = adminSecurityProperties.getDormantDays();
        if (dormantDays <= 0) {
            log.warn("账号休眠任务 dormant-days 配置非法（{}<=0），跳过", dormantDays);
            return;
        }
        String slot = LocalDateTime.now(TimeZones.CN).format(DAY_SLOT);
        clusterJobLock.runOnce(JOB_NAME, slot, SLOT_TTL, () -> doDisable(dormantDays));
    }

    /** 任务体（供 runOnce 回调与单测复用） */
    void doDisable(int dormantDays) {
        LocalDateTime cutoff = LocalDateTime.now(TimeZones.CN).minusDays(dormantDays);
        List<Long> dormantUserIds = sysUserMapper.selectDormantUserIds(cutoff);
        if (dormantUserIds.isEmpty()) {
            log.info("账号休眠扫描完成: {} 天未登录的启用账号 0 个", dormantDays);
            return;
        }
        int disabled = sysUserMapper.disableDormantUsers(cutoff);
        // 复用现有禁用语义：立即吊销被禁用账号的权限快照与全部 Refresh Token
        for (Long userId : dormantUserIds) {
            try {
                tokenService.evictPermissionCache(userId);
                tokenService.invalidateUserRefreshTokens(userId);
            } catch (Exception e) {
                // 单用户会话吊销失败不阻断其余用户（账号已禁用，登录时仍会被状态检查拦截）
                log.warn("休眠账号会话吊销失败: userId={}, {}", userId, e.getMessage());
            }
        }
        log.info("账号休眠扫描完成: 阈值={}天, 禁用 {} 个账号, userIds={}", dormantDays, disabled, dormantUserIds);
    }
}
