package com.aidemo.api.kb.base.mapper;

import com.aidemo.api.kb.base.entity.KbAsyncTask;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 知识库快慢双通道异步幂等任务 Mapper（SQL 统一在 mapper/KbAsyncTaskMapper.xml）。
 */
public interface KbAsyncTaskMapper {

    int upsertPending(@Param("id") long id,
                      @Param("tenantId") long tenantId,
                      @Param("docId") long docId,
                      @Param("docVersion") int docVersion,
                      @Param("wikiPageId") long wikiPageId,
                      @Param("lane") String lane,
                      @Param("taskType") String taskType);

    KbAsyncTask selectByIdemKey(@Param("tenantId") long tenantId,
                              @Param("lane") String lane,
                              @Param("taskType") String taskType,
                              @Param("docId") long docId,
                              @Param("docVersion") int docVersion,
                              @Param("wikiPageId") long wikiPageId);

    int casClaimRunning(@Param("id") long id,
                        @Param("lockedBy") String lockedBy,
                        @Param("leaseExpireAt") LocalDateTime leaseExpireAt);

    default int casClaimRunning(long id) {
        return casClaimRunning(id, "local", LocalDateTime.now().plusMinutes(5));
    }

    int resetStaleToPending(@Param("id") long id);

    int markSucceeded(@Param("id") long id);

    int markFailed(@Param("id") long id,
                   @Param("status") String status,
                   @Param("retryCount") int retryCount,
                   @Param("nextRetryAt") LocalDateTime nextRetryAt,
                   @Param("errorMsg") String errorMsg);

    List<KbAsyncTask> selectDueTasks(@Param("lane") String lane, @Param("limit") int limit);

    List<KbAsyncTask> selectExpiredLeases(@Param("limit") int limit);

    KbAsyncTask selectById(@Param("id") long id);

    List<KbAsyncTask> selectDeadTasks(@Param("tenantId") Long tenantId,
                                      @Param("offset") int offset,
                                      @Param("size") int size);

    long countDeadTasksByTenant(@Param("tenantId") Long tenantId);

    int replayDeadTask(@Param("id") long id, @Param("tenantId") long tenantId);

    List<java.util.Map<String, Object>> selectRunningTenantCounts(@Param("lane") String lane);

    long countDeadTasks();
}
