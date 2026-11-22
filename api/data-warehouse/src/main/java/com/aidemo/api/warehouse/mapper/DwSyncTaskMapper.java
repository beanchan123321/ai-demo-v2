//@AI-GEN:2026-10-21 [MOD] by [GLM] CHB
package com.aidemo.api.warehouse.mapper;

import com.aidemo.api.warehouse.entity.DwSyncTask;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;

@Mapper
public interface DwSyncTaskMapper {
    int insert(DwSyncTask task);
    int update(DwSyncTask task);
    int deleteById(@Param("id") Long id);
    DwSyncTask selectById(@Param("id") Long id);

    /**
     * 按当前 SeaTunnel 作业 ID 反查同步任务（SeaTunnel 作业页重启用）。
     * 仅能命中任务的「当前」作业：任务再次启动会覆盖 seatunnel_job_id，
     * 历史作业由调用方走 dw_seatunnel_job.config 的 label-prefix 反解兜底。
     */
    DwSyncTask selectBySeatunnelJobId(@Param("seatunnelJobId") String seatunnelJobId);
    List<DwSyncTask> selectList(@Param("keyword") String keyword, @Param("offset") int offset, @Param("limit") int limit);
    int countList(@Param("keyword") String keyword);
    int updateStatus(@Param("id") Long id, @Param("status") String status, @Param("seatunnelJobId") String seatunnelJobId);
    int updateSyncCount(@Param("id") Long id, @Param("syncCount") Long syncCount);
    List<DwSyncTask> selectSyncingTasks();
    List<DwSyncTask> selectAllCdcTasks();
    List<DwSyncTask> selectBatchTasksWithCron();
    int updateStatusAndError(@Param("id") Long id, @Param("status") String status,
                             @Param("seatunnelJobId") String seatunnelJobId, @Param("errorMessage") String errorMessage);

    /**
     * 轮询专用（多 pod CAS）：仅当任务仍处于 running/syncing 且 seatunnel_job_id 仍是
     * 本次轮询读取到的作业时才落库，防止轮询快照过期后覆盖其它实例刚启动的新作业状态。
     * //@AI-GEN:2026-11-04 [NEW] by [GLM] CHB 多实例轮询 CAS
     */
    int updateStatusAndErrorIfJob(@Param("id") Long id, @Param("status") String status,
                                  @Param("seatunnelJobId") String seatunnelJobId,
                                  @Param("expectedJobId") String expectedJobId,
                                  @Param("errorMessage") String errorMessage);

    /** 轮询专用（多 pod CAS），语义同 {@link #updateStatusAndErrorIfJob} */
    int updateStatusAndSyncCountIfJob(@Param("id") Long id, @Param("status") String status,
                                      @Param("seatunnelJobId") String seatunnelJobId,
                                      @Param("expectedJobId") String expectedJobId,
                                      @Param("syncCount") Long syncCount);

    /**
     * 保存后自动重同步失败的守卫标记（CAS）：仅当任务停在 stopped 才标 error 交守卫接管。
     * //@AI-GEN:2026-11-05 [NEW] by [GLM] CHB 守卫标记防并发覆盖
     */
    int markErrorIfStopped(@Param("id") Long id, @Param("errorMessage") String errorMessage);

    int updateStatusAndSyncCount(@Param("id") Long id, @Param("status") String status,
                                 @Param("seatunnelJobId") String seatunnelJobId, @Param("syncCount") Long syncCount);
    int updateWatermark(@Param("id") Long id, @Param("incrementalColumn") String incrementalColumn,
                        @Param("lastWatermark") String lastWatermark);
}
