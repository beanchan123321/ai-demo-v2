//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S8688：.now() 显式传入项目统一时区 TimeZones.CN
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB - 单表清理中途失败返回已删除数量并 WARN（原实现 catch 后 return 0，把"已删 3 批 6000 条后失败"伪装成"删了 0 条"，运维据日志误判清理无效）
package com.aidemo.api.log.task;

import com.aidemo.api.log.mapper.AccessAuditLogMapper;
import com.aidemo.api.log.mapper.OperationExceptionLogMapper;
import com.aidemo.api.log.mapper.UserOperationLogMapper;
import com.aidemo.common.cluster.ClusterJobLock;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.function.BiFunction;
import com.aidemo.common.util.TimeZones;

/**
 * 日志保留策略定时任务
 * 每天凌晨分批删除超过保留期的流水日志，防止日志表无限膨胀；
 * admin_audit_log 为等保审计哈希链表，不参与清理。
 * 保留天数通过 Nacos 配置 log.retention-days 控制（<=0 表示禁用清理）
 */
@Slf4j
@Component
public class LogRetentionTask {

    /** 单批删除行数：小批量多轮次，避免大事务长时间锁表 */
    private static final int BATCH_SIZE = 2000;

    /** 单表单次清理的最大删除量保护：超过则本次中止，剩余明天继续 */
    private static final long MAX_DELETE_PER_RUN = 500_000;

    private final UserOperationLogMapper userOperationLogMapper;
    private final AccessAuditLogMapper accessAuditLogMapper;
    private final OperationExceptionLogMapper operationExceptionLogMapper;
    private final ClusterJobLock clusterJobLock;

    @Value("${log.retention-days:200}")  // 【等保】默认 200 天（>6 个月法定留存期）
    private int retentionDays;

    public LogRetentionTask(UserOperationLogMapper userOperationLogMapper,
                            AccessAuditLogMapper accessAuditLogMapper,
                            OperationExceptionLogMapper operationExceptionLogMapper,
                            ClusterJobLock clusterJobLock) {
        this.userOperationLogMapper = userOperationLogMapper;
        this.accessAuditLogMapper = accessAuditLogMapper;
        this.operationExceptionLogMapper = operationExceptionLogMapper;
        this.clusterJobLock = clusterJobLock;
    }

    @Scheduled(cron = "${log.retention-cron:0 30 3 * * ?}")
    public void purgeExpiredLogs() {
        if (retentionDays <= 0) {
            log.info("日志清理已禁用 (log.retention-days={})", retentionDays);
            return;
        }
        // 【等保2.0 B3-15】多副本同时到点会并发清理同一批日志：重复 DELETE 造成锁等待/死锁，
        // 多节点同时跑大事务删除还会打爆磁盘 IO。以日期为时间桶，集群当天只由一个节点执行；
        // Redis 不可用时 ClusterJobLock 内部降级为数据库唯一索引裁决，仍保证单节点。
        String slot = LocalDate.now(TimeZones.CN).toString();
        if (!clusterJobLock.runOnce("log:retention", slot, Duration.ofHours(26), this::purge)) {
            log.info("日志清理已由其他节点执行，跳过: slot={}", slot);
        }
    }

    private void purge() {
        LocalDateTime cutoff = LocalDateTime.now(TimeZones.CN).minusDays(retentionDays);
        log.info("开始清理 {} 天前的流水日志, cutoff={}", retentionDays, cutoff);
        long userLogs = purgeTable("user_operation_log", cutoff, userOperationLogMapper::deleteExpiredBefore);
        long accessLogs = purgeTable("access_audit_log", cutoff, accessAuditLogMapper::deleteExpiredBefore);
        long exceptionLogs = purgeTable("operation_exception_log", cutoff, operationExceptionLogMapper::deleteExpiredBefore);
        log.info("日志清理完成: user_operation_log={} 条, access_audit_log={} 条, operation_exception_log={} 条",
                userLogs, accessLogs, exceptionLogs);
    }

    /**
     * 分批删除单表过期数据，直到不足一批或达到单次上限；
     * 单表失败只记日志不中断（其余表继续清理，残余数据留到下次任务）。
     * 中途失败时返回<b>已删除数量</b>（每批删除各自独立提交，已删部分是既成事实），
     * 不得伪装成"删了 0 条"——否则运维据汇总日志会误判该表清理完全无效。
     * 包私有可见性仅为单元测试直调（单测断言"中途失败返回已删数量"）
     */
    long purgeTable(String table, LocalDateTime cutoff,
                            BiFunction<LocalDateTime, Integer, Integer> deleteFn) {
        long total = 0;
        try {
            int deleted;
            do {
                deleted = deleteFn.apply(cutoff, BATCH_SIZE);
                total += deleted;
            } while (deleted == BATCH_SIZE && total < MAX_DELETE_PER_RUN);
            return total;
        } catch (Exception e) {
            log.warn("清理 {} 过期日志中途失败，已删除 {} 条（残余数据留待下次任务继续清理）: {}",
                    table, total, e.getMessage(), e);
            return total;
        }
    }
}
