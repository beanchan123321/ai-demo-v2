package com.aidemo.api.warehouse.service;

import com.aidemo.common.result.PageResult;
import com.aidemo.api.warehouse.vo.SeaTunnelJobRestartVO;
import com.aidemo.api.warehouse.vo.SeaTunnelJobVO;

public interface SeaTunnelJobService {
    PageResult<SeaTunnelJobVO> page(int pageNum, int pageSize, String keyword, String status);
    SeaTunnelJobVO getByJobId(String jobId);
    void stopJob(String jobId);
    /**
     * 重启作业：反查作业归属的同步任务后走 SyncTaskService.restart(taskId)
     * （停止当前作业并重新提交；CDC 任务会重新执行全量快照）。
     *
     * @return 新作业去向（UXP-11 完成反馈真实性）：旧作业 ID（终态 CANCELED）、
     *         新作业 ID、新作业引擎侧即时状态（查询失败为 UNKNOWN）
     */
    SeaTunnelJobRestartVO restartJob(String jobId);
}
