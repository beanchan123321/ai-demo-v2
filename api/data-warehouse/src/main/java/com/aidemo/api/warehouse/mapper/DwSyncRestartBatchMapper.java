//@AI-GEN:2026-10-22 [NEW] by [GLM] CHB
package com.aidemo.api.warehouse.mapper;

import com.aidemo.api.warehouse.entity.DwSyncRestartBatch;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * CDC 批量重启批次进度（多实例共享）。
 * 进度更新为整行覆盖写：批次的执行线程单实例内串行推进，无并发写竞争。
 */
@Mapper
public interface DwSyncRestartBatchMapper {

    int insert(DwSyncRestartBatch batch);

    DwSyncRestartBatch selectByBatchId(@Param("batchId") String batchId);

    /** 活跃（QUEUED/RUNNING）批次数，用于提交互斥 */
    int countActive();

    /** 覆盖写进度（status/计数/当前任务/错误明细/结束时间） */
    int updateProgress(DwSyncRestartBatch batch);

    /** RUNNING 且心跳超时的批次标记为 INTERRUPTED（执行实例崩溃/重启） */
    int interruptStaleRunning(@Param("staleBefore") java.time.LocalDateTime staleBefore,
                              @Param("reason") String reason);

    /** 清理历史：终结态批次只保留最近 keepCount 条 */
    int deleteOldFinished(@Param("keepCount") int keepCount);
}
