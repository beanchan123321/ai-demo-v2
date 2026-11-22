//@AI-GEN:2026-10-22 [MOD] by [GLM] CHB
package com.aidemo.api.warehouse.service.impl;

import com.aidemo.api.warehouse.entity.DwSeaTunnelJob;
import com.aidemo.api.warehouse.entity.DwSyncTask;
import com.aidemo.api.warehouse.mapper.DwSeaTunnelJobMapper;
import com.aidemo.api.warehouse.mapper.DwSyncTaskMapper;
import com.aidemo.api.warehouse.seatunnel.SeaTunnelJobManager;
import com.aidemo.common.util.TimeZones;
import com.aidemo.api.warehouse.service.SyncTaskService;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S1192/S8688/S135/S3776：任务状态 error 提常量、.now() 显式时区、守卫循环合并 continue、pollTask 作业缺失/状态分派提取私有方法
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 同步任务状态轮询调度器
 * 每 30 秒检查正在运行的 SeaTunnel 作业，查询作业状态并更新同步任务。
 */
@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "warehouse.cdc.control-enabled", havingValue = "true", matchIfMissing = true)
public class SyncTaskScheduler {

    /**
     * 作业状态连续查不到（SeaTunnel 明确表示不存在）达到该次数后，把任务标记为 error，避免永久假 running。
     * 注意必须大于 SeaTunnel pod 重启后全部作业 restore 的窗口（38 作业实测 ~10 分钟）：
     * restore 未完成期间 job-info 404 会被计为 miss，阈值过低会让守卫把全部任务判死并
     * 触发 TRUNCATE+全量重灌（2026-11-05 实锤）。30 次 × 30s = 15 分钟留足余量。
     * //@AI-GEN:2026-11-05 [FIX] by [GLM] CHB 阈值覆盖 restore 窗口
     */
    private static final int MARK_ERROR_AFTER_MISSES = 30;

    /** 同步任务失败状态值（S1192） */
    private static final String STATUS_ERROR = "error";
    /** SeaTunnel 状态 JSON 字段 jobStatus（S1192） */
    private static final String FIELD_JOB_STATUS = "jobStatus";

    /** error 状态任务的自动重启守卫：最多自动拉起次数（超过后保留 error 供人工排查）。 */
    private static final int AUTO_RESTART_MAX_ATTEMPTS = 10;

    /** 自动重启的最小间隔（分钟）：避免失败风暴（如 Doris 不可用）时反复撞墙。 */
    private static final long AUTO_RESTART_MIN_INTERVAL_MINUTES = 3;

    /**
     * 批量拉起时相邻任务的重启间隔（毫秒）：错峰提交。
     * 每次拉起都触发 TRUNCATE+initial 全量快照重灌，多作业同时快照会堆高
     * SeaTunnel JVM 内存与 Doris 写入压力（曾导致 checkpoint 超时/写入失败连锁），
     * 10 秒错峰让前一作业的快照高峰过去后再提交下一个。
     */
    private static final long AUTO_RESTART_STAGGER_MS = 10_000;

    /** 任务 ID → {自动重启次数}，配合 error 状态里的时间戳做间隔控制（集群锁内单实例访问）。 */
    private final Map<Long, Integer> autoRestartCount = new ConcurrentHashMap<>();

    private final DwSyncTaskMapper syncTaskMapper;
    private final DwSeaTunnelJobMapper jobMapper;
    private final SeaTunnelJobManager seaTunnelJobManager;
    private final CdcClusterLock cdcClusterLock;
    private final SyncTaskService syncTaskService;
    private final Map<String, Integer> jobStatusMissCount = new ConcurrentHashMap<>();

    /**
     * 独立调度线程池：不与 @Scheduled 共享调度器。
     * Spring 默认调度线程池曾出现本任务在某轮后静默停止调度（无异常日志、线程空闲、
     * 物化刷新仍正常），疑似与单线程调度器内部状态有关；自管理线程池彻底隔离。
     */
    private final ScheduledExecutorService ownScheduler = Executors.newScheduledThreadPool(
            1, r -> {
                Thread t = new Thread(r, "sync-poll-guard");
                t.setDaemon(true);
                return t;
            });

    @PostConstruct
    public void startPolling() {
        ownScheduler.scheduleWithFixedDelay(this::pollSafely, 30, 30, TimeUnit.SECONDS);
        log.info("SeaTunnel 同步轮询守卫已启动（独立线程，30s 周期）");
    }

    @PreDestroy
    public void stopPolling() {
        ownScheduler.shutdownNow();
    }

    /**
     * 每 30 秒轮询运行中的 SeaTunnel 任务（包含持续运行的 CDC）+ 失败自动重启守卫。
     * MySQL advisory lock ensures only one data-warehouse node polls the shared engine.
     */
    public void pollSafely() {
        try {
            boolean acquired = cdcClusterLock.tryRun(CdcClusterLock.POLL_LOCK, this::pollAndGuardLocked);
            if (!acquired) {
                log.debug("跳过本轮 SeaTunnel 状态轮询：其他数据仓实例正在轮询");
            }
        } catch (Throwable t) {
            // 捕 Throwable：周期任务抛出未捕获异常会被 ScheduledExecutorService 静默取消后续调度。
            log.error("同步任务状态轮询异常（捕获 Throwable 保住后续调度）", t);
        }
    }

    private void pollAndGuardLocked() {
        pollSyncingTasksLocked();
        autoRestartErrorTasks();
    }

    /**
     * 失败任务自动重启守卫：error 状态的 CDC 任务在退避间隔后自动重新拉起。
     * 常见失败（checkpoint 超时、Stream Load 307 抖动、SeaTunnel 重启作业丢失）
     * 都可通过重启自愈；连续 AUTO_RESTART_MAX_ATTEMPTS 次失败则保留 error 待人工排查。
     * <p>
     * 多 pod 语义：本方法在 POLL_LOCK 锁内执行，全集群同一时刻只有一个实例做守卫决策；
     * autoRestartCount 为持锁实例的内存态，轮询权漂移（如持锁实例重启）时计数重新开始，
     * 最坏情况多拉起若干轮，由 AUTO_RESTART_MAX_ATTEMPTS 兜底防失控。
     */
    private void autoRestartErrorTasks() {
        List<DwSyncTask> errorTasks = syncTaskMapper.selectAllCdcTasks().stream()
                .filter(t -> STATUS_ERROR.equals(t.getStatus()))
                .toList();
        if (errorTasks.isEmpty()) {
            autoRestartCount.clear();
            return;
        }
        LocalDateTime threshold = LocalDateTime.now(TimeZones.CN).minusMinutes(AUTO_RESTART_MIN_INTERVAL_MINUTES);
        for (DwSyncTask task : errorTasks) {
            LocalDateTime failedAt = task.getUpdateTime() != null ? task.getUpdateTime() : task.getCreateTime();
            int attempts = autoRestartCount.getOrDefault(task.getId(), 0);
            boolean attemptsExhausted = attempts >= AUTO_RESTART_MAX_ATTEMPTS;
            if (attemptsExhausted) {
                log.error("同步任务自动重启次数用尽（{}），保留 error 待人工处理: id={}, table={}",
                        attempts, task.getId(), task.getSourceTable());
            }
            // 失败未满退避间隔或重启次数用尽：本轮跳过（ //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S135 合并 continue）
            if (attemptsExhausted || (failedAt != null && failedAt.isAfter(threshold))) {
                continue;
            }
            try {
                syncTaskService.start(task.getId());
                autoRestartCount.put(task.getId(), attempts + 1);
                log.warn("同步任务失败后自动重启（第 {} 次）: id={}, table={}, 原因: {}",
                        attempts + 1, task.getId(), task.getSourceTable(), task.getErrorMessage());
                // 错峰：批量拉起（如 SeaTunnel 重启后全部任务 error）时降低对
                // SeaTunnel 提交与 Doris TRUNCATE/快照的瞬时压力
                Thread.sleep(AUTO_RESTART_STAGGER_MS);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                log.warn("同步任务自动重启失败: id={}, table={}, error={}",
                        task.getId(), task.getSourceTable(), e.getMessage());
                autoRestartCount.put(task.getId(), attempts + 1);
            }
        }
    }

    private void pollSyncingTasksLocked() {
        List<DwSyncTask> syncingTasks = syncTaskMapper.selectSyncingTasks();
        if (syncingTasks.isEmpty()) {
            return;
        }
        for (DwSyncTask task : syncingTasks) {
            pollTask(task);
        }
    }

    private void pollTask(DwSyncTask task) {
        String jobId = task.getSeatunnelJobId();
        if (jobId == null || jobId.isBlank() || jobId.startsWith("cdc-")) {
            String reason = jobId != null && jobId.startsWith("cdc-")
                    ? "旧版 JDBC 轮询任务标识无效；请重新启动以提交 SeaTunnel MySQL-CDC 作业"
                    : "SeaTunnel Job ID 缺失";
            log.warn("任务 {} 缺少有效 SeaTunnel jobId，标记为 error", task.getId());
            //@AI-GEN:2026-11-05 [FIX] by [GLM] CHB 缺 jobId 路径同样走 CAS（expected=当前 job_id，允许 NULL/空串）
            casWrite(syncTaskMapper.updateStatusAndErrorIfJob(
                    task.getId(), STATUS_ERROR, null, jobId, reason), task.getId(), jobId);
            return;
        }

        try {
            JobStatusQuery query = queryJobStatus(task, jobId);
            if (query.failed()) {
                return;
            }
            JsonNode status = query.status();
            if (status == null) {
                // SeaTunnel 明确表示作业不存在（典型场景：SeaTunnel 集群重启导致作业丢失）。
                // 连续多轮确认后标记 error，防止任务永久停留在 running 但无数据流动。
                handleMissingJob(task, jobId);
                return;
            }
            String jobStatus = status.has(FIELD_JOB_STATUS) ? status.get(FIELD_JOB_STATUS).asText() : "";
            // SeaTunnel 重启后 job-info 可能残留半空记录（只有 jobId 无 jobStatus），
            // 视为作业不存在走 miss 计数，避免任务永久停留在假 running。
            // 注意：miss 计数期间不能 remove（否则每轮被清零，永远到不了阈值）。
            if (jobStatus.isBlank()) {
                handleBlankJobStatus(task, jobId);
                return;
            }
            jobStatusMissCount.remove(jobId);
            log.debug("任务 {} jobId={} SeaTunnel 状态: {}", task.getId(), jobId, jobStatus);

            applyJobStatus(task, jobId, status, jobStatus);
        } catch (Exception e) {
            log.error("轮询任务 {} jobId={} 异常: {}", task.getId(), jobId, e.getMessage());
        }
    }

    /** 状态查询结果：failed=true 表示瞬时故障（调用方跳过本轮，不计数） */
    private record JobStatusQuery(boolean failed, JsonNode status) {}

    /** 查询 SeaTunnel 作业状态；网络/解析类瞬时故障仅告警并按 failed 返回（不中断轮询） //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S1141 嵌套 try 提取 */
    private JobStatusQuery queryJobStatus(DwSyncTask task, String jobId) {
        try {
            return new JobStatusQuery(false, seaTunnelJobManager.getJobStatus(jobId));
        } catch (Exception e) {
            log.warn("任务 {} jobId={} 状态查询失败（瞬时故障，跳过本轮）: {}", task.getId(), jobId, e.getMessage());
            return new JobStatusQuery(true, null);
        }
    }

    /** 作业 404 缺失的连续计数与 CAS 标记 error //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S3776 整块提取 */
    private void handleMissingJob(DwSyncTask task, String jobId) {
        int misses = jobStatusMissCount.merge(jobId, 1, Integer::sum);
        if (misses >= MARK_ERROR_AFTER_MISSES) {
            jobStatusMissCount.remove(jobId);
            String reason = "SeaTunnel 作业已不存在（连续 " + misses + " 次未查到，作业可能随 SeaTunnel 重启丢失），请重启任务";
            if (casWrite(syncTaskMapper.updateStatusAndErrorIfJob(
                    task.getId(), STATUS_ERROR, jobId, jobId, reason), task.getId(), jobId)) {
                updateJobRecord(jobId, "LOST", 0L);
                log.error("任务 {} 的 SeaTunnel 作业丢失，已标记 error: jobId={}", task.getId(), jobId);
            }
        } else {
            log.warn("任务 {} 的 SeaTunnel 作业未查到（{}/{}）: jobId={}",
                    task.getId(), misses, MARK_ERROR_AFTER_MISSES, jobId);
        }
    }

    /** 作业状态半空记录的连续计数与 CAS 标记 error */
    private void handleBlankJobStatus(DwSyncTask task, String jobId) {
        int misses = jobStatusMissCount.merge(jobId, 1, Integer::sum);
        if (misses >= MARK_ERROR_AFTER_MISSES) {
            jobStatusMissCount.remove(jobId);
            if (casWrite(syncTaskMapper.updateStatusAndErrorIfJob(task.getId(), STATUS_ERROR, jobId, jobId,
                    "SeaTunnel 作业状态为空（作业可能随 SeaTunnel 重启丢失），请重启任务"), task.getId(), jobId)) {
                log.error("任务 {} 的 SeaTunnel 作业状态为空，已标记 error: jobId={}", task.getId(), jobId);
            }
        }
    }

    /** 按引擎作业状态分派任务落库（CAS：作业号未被并发替换才写） //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S3776 整块提取 */
    private void applyJobStatus(DwSyncTask task, String jobId, JsonNode status, String jobStatus) {
        switch (jobStatus.toUpperCase()) {
            case "FINISHED" -> {
                // 作业完成：更新状态 + 同步行数（CAS：作业号未被并发替换才落库）
                Long writeRows = extractWriteRowCount(status);
                if (casWrite(syncTaskMapper.updateStatusAndSyncCountIfJob(
                        task.getId(), "completed", jobId, jobId, writeRows), task.getId(), jobId)) {
                    // 同步更新 dw_seatunnel_job 监控记录
                    updateJobRecord(jobId, "FINISHED", writeRows);
                    log.info("同步任务完成: id={}, jobId={}, rows={}", task.getId(), jobId, writeRows);
                }
            }
            case "FAILED", "CANCELED", "CANCELLED" -> {
                String errorMsg = extractErrorMessage(status);
                if (casWrite(syncTaskMapper.updateStatusAndErrorIfJob(
                        task.getId(), STATUS_ERROR, jobId, jobId, errorMsg), task.getId(), jobId)) {
                    updateJobRecord(jobId, jobStatus.toUpperCase(), 0L);
                    log.warn("同步任务失败: id={}, jobId={}, error={}", task.getId(), jobId, errorMsg);
                }
            }
            case "RUNNING" -> {
                Long committedRows = extractWriteRowCount(status);
                String runningStatus = "cdc".equals(task.getSyncMode()) ? "running" : "syncing";
                if (casWrite(syncTaskMapper.updateStatusAndSyncCountIfJob(
                        task.getId(), runningStatus, jobId, jobId, committedRows), task.getId(), jobId)) {
                    updateJobRecord(jobId, "RUNNING", committedRows);
                }
            }
            case "CREATED", "SCHEDULED" -> {
                // 作业已提交，等待 SeaTunnel 启动
            }
            default -> {
                log.debug("任务 {} 未知状态: {}", task.getId(), jobStatus);
            }
        }
    }

    /**
     * 轮询结果落库（多 pod CAS）：仅当任务状态与作业号在读取后未被改写才落库。
     *
     * <p>轮询锁（POLL_LOCK）与启停锁（CONTROL_LOCK）是两把独立锁：若本实例轮询读到旧快照后，
     * 另一实例已重启任务（新 jobId 落库），直接写库会把新作业状态覆盖回旧作业的终态
     * （假 error/假 running），随后自动重启守卫再拉起一个作业，造成同表双作业双写。
     * affected=0 表示已被并发改写，放弃本轮写入。
     * //@AI-GEN:2026-11-04 [NEW] by [GLM] CHB 多实例轮询 CAS
     */
    private boolean casWrite(int affected, Long taskId, String jobId) {
        if (affected == 0) {
            log.warn("任务状态已被其他实例并发更新，放弃本轮轮询写入: id={}, jobId={}", taskId, jobId);
            return false;
        }
        return true;
    }

    /**
     * 更新 dw_seatunnel_job 监控记录
     */
    private void updateJobRecord(String jobId, String status, Long writeRows) {
        try {
            DwSeaTunnelJob job = new DwSeaTunnelJob();
            job.setJobId(jobId);
            job.setStatus(status);
            job.setWriteRowCount(writeRows);
            job.setEndTime(LocalDateTime.now(TimeZones.CN));
            jobMapper.update(job);
        } catch (Exception e) {
            log.warn("更新 dw_seatunnel_job 失败: jobId={}, {}", jobId, e.getMessage());
        }
    }

    /**
     * 从 SeaTunnel 作业状态中提取写入行数
     */
    private Long extractWriteRowCount(JsonNode status) {
        try {
            if (status.has("metrics")) {
                JsonNode metrics = status.get("metrics");
                // SeaTunnel Hazelcast REST API returns SinkWriteCount as string
                if (metrics.has("SinkWriteCount")) {
                    return metrics.get("SinkWriteCount").asLong(0);
                }
                if (metrics.has("SinkCommittedCount")) {
                    return metrics.get("SinkCommittedCount").asLong(0);
                }
                // Fallback: writeRowCount (older SeaTunnel versions)
                if (metrics.has("writeRowCount")) {
                    return metrics.get("writeRowCount").asLong(0);
                }
            }
        } catch (Exception e) {
            log.warn("提取写入行数失败: {}", e.getMessage());
        }
        return 0L;
    }

    /**
     * 从 SeaTunnel 作业状态中提取错误信息
     */
    private String extractErrorMessage(JsonNode status) {
        try {
            if (status.has(STATUS_ERROR)) {
                return status.get(STATUS_ERROR).asText("未知错误");
            }
            if (status.has("errorMessage")) {
                return status.get("errorMessage").asText("未知错误");
            }
            if (status.has(FIELD_JOB_STATUS)) {
                return "SeaTunnel 作业状态: " + status.get(FIELD_JOB_STATUS).asText();
            }
        } catch (Exception e) {
            log.warn("提取错误信息失败: {}", e.getMessage());
        }
        return "作业执行失败";
    }
}
