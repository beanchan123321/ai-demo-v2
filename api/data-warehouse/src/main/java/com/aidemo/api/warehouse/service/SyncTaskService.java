// by [GLM] CHB
package com.aidemo.api.warehouse.service;
import com.aidemo.common.result.PageResult;
import com.aidemo.api.warehouse.vo.SyncTaskRequest;
import com.aidemo.api.warehouse.vo.SyncTaskVO;
import com.aidemo.api.warehouse.vo.CdcRestartBatchVO;
import com.aidemo.api.warehouse.vo.SourceColumnsQuerySo;
import com.aidemo.api.warehouse.vo.SourceColumnsResponseVO;
public interface SyncTaskService {
    PageResult<SyncTaskVO> page(String keyword, int pageNum, int pageSize);
    SyncTaskVO getById(Long id);
    SourceColumnsResponseVO getSourceColumns(SourceColumnsQuerySo so);
    Long create(SyncTaskRequest request, Long operatorId);
    void update(Long id, SyncTaskRequest request);
    void start(Long id);
    void stop(Long id);
    void delete(Long id);
    /**
     * 重启同步任务（先停止再启动）
     */
    void restart(Long id);
    CdcRestartBatchVO submitRestartAllCdcTasks();
    CdcRestartBatchVO getCdcRestartBatch(String batchId);
}
