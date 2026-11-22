//@AI-GEN:2026-10-16 [MOD] by [GLM] CHB
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB（P1修正确性：监控写库改专用方法——通用update缺status/sync_count/last_sync_time列致进度终态静默丢失，并断言影响行数）
package com.aidemo.api.warehouse.service;

import com.aidemo.api.warehouse.entity.DwSyncTask;
import com.aidemo.api.warehouse.mapper.DwSyncTaskMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.aidemo.api.warehouse.seatunnel.SeaTunnelJobManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 同步任务监控服务
 * 定时轮询 SeaTunnel 作业状态并更新数据库
 */
@Slf4j
@Service
@RequiredArgsConstructor
// Retired duplicate poller. SyncTaskScheduler is the single authoritative status writer.
// Keep this legacy implementation opt-in only for controlled diagnostics.
@ConditionalOnProperty(name = "warehouse.sync.legacy-monitor-enabled", havingValue = "true")
public class SyncTaskMonitorService {

    private final DwSyncTaskMapper syncTaskMapper;
    private final SeaTunnelJobManager seaTunnelJobManager;
    private final com.aidemo.api.warehouse.service.impl.CdcClusterLock cdcClusterLock;

    /**
     * 每 30 秒轮询所有运行中的同步任务状态
     */
    @Scheduled(fixedRate = 30000)
    public void monitorRunningTasks() {
        try {
            boolean acquired = cdcClusterLock.tryRun(
                    com.aidemo.api.warehouse.service.impl.CdcClusterLock.POLL_LOCK,
                    this::monitorRunningTasksLocked);
            if (!acquired) {
                log.debug("[monitor] 跳过轮询：其他数据仓实例正在检查 SeaTunnel 状态");
            }
        } catch (Exception e) {
            log.warn("[monitor] 查询运行中任务失败: {}", e.getMessage());
        }
    }

    private void monitorRunningTasksLocked() {
        List<DwSyncTask> runningTasks = syncTaskMapper.selectSyncingTasks();
        if (runningTasks == null || runningTasks.isEmpty()) {
            return;
        }
        for (DwSyncTask task : runningTasks) {
            try {
                monitorSingleTask(task);
            } catch (Exception e) {
                log.error("[monitor] 监控任务异常, taskId={}, error={}", task.getId(), e.getMessage());
            }
        }
    }

    /**
     * 监控单个任务
     */
    private void monitorSingleTask(DwSyncTask task) {
        if (task.getSeatunnelJobId() == null || task.getSeatunnelJobId().isEmpty()) {
            // CDC 模式无 SeaTunnel JobId，跳过
            return;
        }

        JsonNode status = seaTunnelJobManager.getJobStatus(task.getSeatunnelJobId());
        if (status == null) {
            log.warn("[monitor] 无法获取任务状态, taskId={}, jobId={}", task.getId(), task.getSeatunnelJobId());
            return;
        }

        String jobStatus = status.has("status") ? status.get("status").asText() : "UNKNOWN";
        long readRows = status.has("readRowCount") ? status.get("readRowCount").asLong() : 0;
        long writeRows = status.has("writeRowCount") ? status.get("writeRowCount").asLong() : 0;

        switch (jobStatus) {
            case "RUNNING":
            case "running":
                // 更新同步进度（专用方法：写 sync_count/last_sync_time/status，不再走缺列的通用 update）
                assertUpdated("进度", syncTaskMapper.updateStatusAndSyncCount(
                        task.getId(), "syncing", task.getSeatunnelJobId(), writeRows));
                log.debug("[monitor] 任务运行中, taskId={}, readRows={}, writeRows={}",
                        task.getId(), readRows, writeRows);
                break;

            case "FINISHED":
            case "finished":
                // 任务完成
                assertUpdated("完成", syncTaskMapper.updateStatusAndSyncCount(
                        task.getId(), "success", task.getSeatunnelJobId(), writeRows));
                log.info("[monitor] 任务完成, taskId={}, totalRows={}", task.getId(), writeRows);
                break;

            case "FAILED":
            case "failed":
                // 任务失败
                String errorMsg = status.has("errorMsg") ? status.get("errorMsg").asText() : "SeaTunnel 作业失败";
                assertUpdated("失败", syncTaskMapper.updateStatusAndError(
                        task.getId(), "failed", task.getSeatunnelJobId(), errorMsg));
                log.error("[monitor] 任务失败, taskId={}, error={}", task.getId(), errorMsg);
                break;

            case "CANCELED":
            case "canceled":
                // 任务被取消
                assertUpdated("取消", syncTaskMapper.updateStatus(
                        task.getId(), "stopped", task.getSeatunnelJobId()));
                log.info("[monitor] 任务已取消, taskId={}", task.getId());
                break;

            default:
                log.debug("[monitor] 未知状态: {}, taskId={}", jobStatus, task.getId());
        }
    }

    /** 断言监控写库确实落行：0 行说明任务状态已被其它实例改写（如已停/已删），不能当作成功静默吞掉 */
    private void assertUpdated(String scene, int rows) {
        if (rows == 0) {
            log.warn("[monitor] {}写库影响 0 行（任务状态可能已被其它实例改写），taskId 相关进度未落库: {}", scene, rows);
        }
    }
}
