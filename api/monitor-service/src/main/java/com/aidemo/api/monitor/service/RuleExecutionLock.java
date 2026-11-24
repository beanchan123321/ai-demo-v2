//@AI-GEN:2026-10-22 [NEW] by [GLM] CHB
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S8688：.now() 显式传入项目统一时区 TimeZones.CN
package com.aidemo.api.monitor.service;

import com.aidemo.common.cluster.ClusterJobLock;
import com.aidemo.common.util.TimeZones;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 监控规则执行的集群互斥（{@link ClusterJobLock} 的规则语义封装）。
 *
 * <p>monitor-service 多副本/多机部署时，每个节点都会注册自己的 {@code @Scheduled}，
 * 而规则数据来自同一个 sys_user 库的 monitor_rule，于是同一分钟 N 个节点各执行一次同一条规则，
 * 表现为「每分钟执行两次、重复采集、重复告警、error_count 翻倍」。</p>
 *
 * <p>判重分两层，正确性不在 Redis 上：</p>
 * <ul>
 *   <li>Redis 前置 SETNX —— 只是快速失败，命中即跳过；</li>
 *   <li>MySQL 唯一索引 {@code sys_scheduler_job_slot(job_name, slot_key)} —— 真正的裁决。
 *       Redis 主从切换导致锁丢失时，两个节点都会到数据库抢，只有一个 INSERT 成功。</li>
 * </ul>
 *
 * <p>降级：Redis 不可用直接走数据库；数据库也不可用则放行并记 WARN，
 * 宁可重复执行也不让监控停摆。</p>
 */
@Slf4j
@Component
public class RuleExecutionLock {

    /** 任务标识前缀，数据库和 Redis 里都以它区分规则 */
    private static final String JOB_PREFIX = "monitor:rule:";
    private static final DateTimeFormatter MINUTE_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHHmm");
    /** 槽位 TTL 必须大于单次执行耗时上限，留出跨分钟重试余量 */
    private static final Duration SLOT_TTL = Duration.ofMinutes(3);

    private final ClusterJobLock clusterJobLock;

    public RuleExecutionLock(ObjectProvider<ClusterJobLock> lockProvider) {
        this.clusterJobLock = lockProvider.getIfAvailable();
        if (clusterJobLock == null) {
            log.warn("[RuleExecutionLock] 未装配 ClusterJobLock，规则执行将不做跨节点判重");
        }
    }

    /**
     * 尝试占用当前自然分钟的规则槽位
     *
     * @return true 表示本次由当前节点执行
     */
    public boolean tryAcquireMinuteSlot(Long ruleId) {
        if (ruleId == null) {
            return false;
        }
        if (clusterJobLock == null) {
            return true;
        }
        return clusterJobLock.tryAcquireSlot(
                JOB_PREFIX + ruleId,
                LocalDateTime.now(TimeZones.CN).format(MINUTE_FORMAT),
                SLOT_TTL);
    }

    /**
     * 获取规则运行锁（不阻塞）
     *
     * @return 持有凭证，null 表示已被其他执行体占用
     */
    public String tryLockRunning(Long ruleId, Duration lease) {
        if (ruleId == null) {
            return null;
        }
        if (clusterJobLock == null) {
            return "unlocked";
        }
        return clusterJobLock.tryLockRunning(JOB_PREFIX + ruleId, lease);
    }

    /**
     * 释放规则运行锁（仅当 token 匹配）
     */
    public void unlockRunning(Long ruleId, String token) {
        if (ruleId == null || token == null || clusterJobLock == null) {
            return;
        }
        clusterJobLock.unlockRunning(JOB_PREFIX + ruleId, token);
    }

    /**
     * 当前节点标识
     */
    public String node() {
        return clusterJobLock == null ? "unlocked" : clusterJobLock.node();
    }
}
