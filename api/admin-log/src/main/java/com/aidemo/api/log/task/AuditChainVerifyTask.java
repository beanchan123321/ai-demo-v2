//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S8688：.now() 显式传入项目统一时区 TimeZones.CN
// 开关 aidemo.audit.verify-enabled 默认开启；ClusterJobLock 集群单节点执行），断链时 ERROR 日志带定位信息供告警采集
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB - 巡检调度两处修正：①时间桶由"日期"改为"cron 触发时刻(分钟)"——verify-cron 是可配置项，
//  原日期桶使同一天内的第 2..N 次触发全部被槽位挡掉（配置每小时巡检实际只跑一次）；②巡检动作内全捕获异常：
//  ClusterJobLock.runOnce 只在 action 正常返回后才 markDone，原实现 verifyChain 抛异常会穿透导致槽位停留
//  RUNNING 26h（TTL 内同槽无法重试），现在异常记 ERROR 后正常返回，槽位必达 DONE（finally 语义）；
//  SchedulerSlotStore 无 failed 状态（common 模块，本次不改），失败信号由 ERROR 日志供告警采集
package com.aidemo.api.log.task;

import com.aidemo.api.log.service.AuditLogService;
import com.aidemo.common.cluster.ClusterJobLock;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import com.aidemo.common.util.TimeZones;

/**
 * 审计日志哈希链每日巡检任务（SEC-021/SEC-006）。
 *
 * <p>哈希链是等保 2.0 防篡改审计的核心，断链/篡改必须被主动发现，
 * 不能依赖有人手工调 /api/log/audit-logs/verify。本任务每日 03:10
 * （错开 LogRetentionTask 的 03:30 清理窗口与业务低峰）调用
 * {@link AuditLogService#verifyChain()} 分段流式校验：</p>
 * <ul>
 *   <li>断链/篡改时 log.error 输出链路定位信息（failedAt 记录 ID、期望/实际哈希），供告警采集；</li>
 *   <li>{@code aidemo.audit.verify-enabled=false} 可整体关闭（应急用，默认开启）；</li>
 *   <li>{@code aidemo.audit.verify-cron} 可改巡检频率/时间（Spring cron，默认 {@code 0 10 3 * * ?}），
 *       时间桶精度为分钟，支持不低于每分钟一次的频率。</li>
 * </ul>
 *
 * <p>多实例部署下由 {@link ClusterJobLock#runOnce} 保证同一时间桶集群内单节点执行，
 * 与 LogRetentionTask 同一模式；verifyChain 只读，重复执行无害，锁仅省资源。</p>
 */
@Slf4j
@Component
public class AuditChainVerifyTask {

    private static final String JOB_NAME = "log:audit-chain-verify";

    /** 时间桶格式：cron 触发时刻截断到分钟（同分钟内集群各节点共享同一槽，跨节点钟差 &lt;1min 前提） */
    private static final DateTimeFormatter SLOT_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHHmm");

    /**
     * 槽位 TTL：每次 cron 触发生成独立槽键，TTL 只需远大于单次巡检耗时（2h 足够），
     * 不再需要原日期桶的 26h 跨天覆盖
     */
    private static final Duration SLOT_TTL = Duration.ofHours(2);

    private final AuditLogService auditLogService;
    private final ClusterJobLock clusterJobLock;

    /** 巡检开关：默认开启；false 仅供应急关闭巡检（哈希链校验只读，开销可控） */
    @Value("${aidemo.audit.verify-enabled:true}")
    private boolean verifyEnabled;

    public AuditChainVerifyTask(AuditLogService auditLogService, ClusterJobLock clusterJobLock) {
        this.auditLogService = auditLogService;
        this.clusterJobLock = clusterJobLock;
    }

    /** 每日 03:10 巡检（aidemo.audit.verify-cron 可覆盖频率与时间） */
    @Scheduled(cron = "${aidemo.audit.verify-cron:0 10 3 * * ?}")
    public void verifyChainDaily() {
        if (!verifyEnabled) {
            log.info("审计哈希链巡检已关闭 (aidemo.audit.verify-enabled=false)");
            return;
        }
        // 以 cron 触发时刻（分钟）为时间桶：每次触发一个独立槽，可配置 cron 不再被日期桶合并成每日一次
        String slot = LocalDateTime.now(TimeZones.CN).truncatedTo(java.time.temporal.ChronoUnit.MINUTES).format(SLOT_FORMAT);
        boolean executed = clusterJobLock.runOnce(JOB_NAME, slot, SLOT_TTL, this::doVerifySafely);
        if (!executed) {
            log.info("审计哈希链巡检已由其他节点执行，跳过: slot={}", slot);
        }
    }

    /**
     * 巡检动作的异常屏障：runOnce 仅在 action 正常返回后 markDone，
     * 异常穿透会让槽位停留 RUNNING 直到 TTL 过期（同槽期间无法重试）；
     * 此处全捕获后正常返回，保证槽位必达 DONE（等价 markDone 放 finally）。
     * 巡检失败信息经 ERROR 日志上报告警采集。
     */
    private void doVerifySafely() {
        try {
            doVerify();
        } catch (Exception e) {
            log.error("【审计告警】审计哈希链巡检执行异常，本轮未完成（槽位已标记完成，等待下次 cron 触发）: {}",
                    e.getMessage(), e);
        }
    }

    private void doVerify() {
        log.info("开始每日审计哈希链巡检");
        Map<String, Object> result = auditLogService.verifyChain();
        boolean valid = Boolean.TRUE.equals(result.get("valid"));
        if (valid) {
            log.info("审计哈希链巡检通过: {}", result.get("message"));
            return;
        }
        // SEC-021：断链必须 ERROR 且带链路定位信息（failedAt=断裂记录 ID），供告警规则采集
        log.error("【审计告警】哈希链完整性巡检失败，疑似篡改或写入异常！checkedCount={}, failedAt={}, detail={}",
                result.get("checkedCount"), result.get("failedAt"), result.get("message"));
    }
}
