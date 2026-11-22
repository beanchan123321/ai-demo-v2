//@AI-GEN:2026-10-21 [NEW] by [GLM] CHB
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S8688/S1612：.now() 显式时区、lambda 换 Objects::nonNull 方法引用
package com.aidemo.api.warehouse.service.impl;

import com.aidemo.api.warehouse.entity.DwSyncTask;
import com.aidemo.common.util.TimeZones;

import java.util.Objects;
import com.aidemo.api.warehouse.mapper.DwSyncTaskMapper;
import com.aidemo.api.warehouse.service.SyncTaskService;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * 定时批量同步调度器：按 dw_sync_task.cron_expression 周期性触发 batch 任务。
 * <p>
 * 每分钟扫描一次，对每个"非运行中且配了 cron"的 batch 任务计算下一个到期时刻，
 * 到期即调用 {@link SyncTaskService#start}（内部会先做表结构检查并清空目标表后全量重灌）。
 * 与 CDC 控制面一样只在一个数据仓实例上运行（warehouse.cdc.control-enabled）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "warehouse.cdc.control-enabled", havingValue = "true", matchIfMissing = true)
public class BatchSyncScheduler {

    private final DwSyncTaskMapper syncTaskMapper;
    private final SyncTaskService syncTaskService;
    private final CdcClusterLock cdcClusterLock;
    /** 任务最近一次被调度触发的时刻（内存态）：防止任务失败后每分钟重试风暴 */
    private final Map<Long, LocalDateTime> lastTriggerAt = new ConcurrentHashMap<>();

    /**
     * 自管理调度线程（与 SyncTaskScheduler/MaterializedTableRefreshService 同模式，
     * 不走 Spring @Scheduled 共享调度器）。多 pod 下靠 BATCH_TRIGGER_LOCK 互斥。
     */
    private final ScheduledExecutorService ownScheduler = Executors.newSingleThreadScheduledExecutor(
            r -> {
                Thread t = new Thread(r, "batch-sync-trigger");
                t.setDaemon(true);
                return t;
            });

    @PostConstruct
    public void startTriggerLoop() {
        ownScheduler.scheduleWithFixedDelay(this::triggerSafely, 45, 60, TimeUnit.SECONDS);
        log.info("定时批量任务调度已启动（独立线程，60s 周期，集群锁 BATCH_TRIGGER_LOCK 互斥）");
    }

    @PreDestroy
    public void stopTriggerLoop() {
        ownScheduler.shutdownNow();
    }

    public void triggerSafely() {
        try {
            boolean acquired = cdcClusterLock.tryRun(CdcClusterLock.BATCH_TRIGGER_LOCK, this::triggerLocked);
            if (!acquired) {
                log.debug("跳过本轮批量任务调度：其他数据仓实例正在触发");
            }
        } catch (Throwable t) {
            log.error("批量任务定时调度异常（捕获 Throwable 保住后续调度）", t);
        }
    }

    private void triggerLocked() {
        List<DwSyncTask> tasks = syncTaskMapper.selectBatchTasksWithCron();
        if (tasks.isEmpty()) {
            return;
        }
        for (DwSyncTask task : tasks) {
            try {
                triggerIfDue(task);
            } catch (Exception e) {
                log.warn("触发定时批量任务失败: taskId={}, name={}, error={}",
                        task.getId(), task.getName(), e.getMessage());
            }
        }
    }

    private void triggerIfDue(DwSyncTask task) {
        CronExpression cron = parseCronExpression(task.getCronExpression());
        if (cron == null) {
            return;
        }
        LocalDateTime now = LocalDateTime.now(TimeZones.CN);
        // 锚点取"最近一次触发/完成/创建"的最大值：任务失败时不会被每分钟重试，
        // 服务重启丢失内存锚点后最多补跑一次错过的周期
        LocalDateTime anchor = Stream.of(
                        lastTriggerAt.get(task.getId()),
                        task.getLastSyncTime(),
                        task.getCreateTime())
                .filter(Objects::nonNull)
                .max(LocalDateTime::compareTo)
                .orElse(now.minusMinutes(1));
        LocalDateTime next = cron.next(anchor);
        if (next == null || next.isAfter(now)) {
            return;
        }
        lastTriggerAt.put(task.getId(), now);
        log.info("定时批量任务到期，触发同步: taskId={}, name={}, cron={}",
                task.getId(), task.getName(), task.getCronExpression());
        syncTaskService.start(task.getId());
    }

    /**
     * 解析 cron 表达式（6 位：秒 分 时 日 月 周）。兼容 Quartz 风格的 {@code ?}（视同 {@code *}）。
     *
     * @return 非法表达式返回 null（仅记录告警，不阻断其他任务调度）
     */
    public static CronExpression parseCronExpression(String cronExpression) {
        if (cronExpression == null || cronExpression.isBlank()) {
            return null;
        }
        String normalized = cronExpression.trim().replace('?', '*');
        try {
            return CronExpression.parse(normalized);
        } catch (IllegalArgumentException e) {
            log.warn("cron 表达式非法，任务不会参与定时调度: cron={}, reason={}", cronExpression, e.getMessage());
            return null;
        }
    }
}
