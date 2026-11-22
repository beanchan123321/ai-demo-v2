//@AI-GEN:2026-10-16 [NEW] by [GLM] CHB
package com.aidemo.api.warehouse.service.impl;

import com.aidemo.api.warehouse.config.DorisConfig;
import com.aidemo.api.warehouse.entity.DwSyncRestartBatch;
import com.aidemo.api.warehouse.mapper.DwDatasourceMapper;
import com.aidemo.api.warehouse.mapper.DwSyncRestartBatchMapper;
import com.aidemo.api.warehouse.mapper.DwSyncTaskMapper;
import com.aidemo.api.warehouse.seatunnel.SeaTunnelJobManager;
import com.aidemo.api.warehouse.vo.CdcRestartBatchVO;
import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SyncTaskServiceImplCdcRestartTest {

    private SyncTaskServiceImpl newService(DwSyncTaskMapper taskMapper,
                                           DwSyncRestartBatchMapper batchMapper,
                                           CdcClusterLock clusterLock) {
        SyncTaskServiceImpl service = new SyncTaskServiceImpl(taskMapper, batchMapper, mock(DwDatasourceMapper.class),
                mock(SeaTunnelJobManager.class), clusterLock, new DorisConfig(), Runnable::run);
        ReflectionTestUtils.setField(service, "cdcControlEnabled", true);
        return service;
    }

    private CdcClusterLock passthroughLock() {
        CdcClusterLock clusterLock = mock(CdcClusterLock.class);
        when(clusterLock.tryRun(any(String.class), any(Runnable.class))).thenAnswer(invocation -> {
            invocation.<Runnable>getArgument(1).run();
            return true;
        });
        return clusterLock;
    }

    @Test
    void submitsBatchAndReturnsQueryableStatus() {
        DwSyncTaskMapper taskMapper = mock(DwSyncTaskMapper.class);
        when(taskMapper.selectAllCdcTasks()).thenReturn(List.of());
        DwSyncRestartBatchMapper batchMapper = mock(DwSyncRestartBatchMapper.class);
        // DB 存储语义：插入后可按 batchId 读回终态（执行线程同步跑完）
        AtomicReference<DwSyncRestartBatch> stored = new AtomicReference<>();
        when(batchMapper.selectByBatchId(any(String.class))).thenAnswer(inv -> stored.get());
        when(batchMapper.insert(any(DwSyncRestartBatch.class))).thenAnswer(inv -> {
            stored.set(new DwSyncRestartBatch());
            org.springframework.beans.BeanUtils.copyProperties(inv.getArgument(0), stored.get());
            return 1;
        });
        when(batchMapper.updateProgress(any(DwSyncRestartBatch.class))).thenAnswer(inv -> {
            org.springframework.beans.BeanUtils.copyProperties(inv.getArgument(0), stored.get());
            return 1;
        });

        SyncTaskServiceImpl service = newService(taskMapper, batchMapper, passthroughLock());

        CdcRestartBatchVO submitted = service.submitRestartAllCdcTasks();

        assertTrue(submitted.getBatchId() != null && !submitted.getBatchId().isBlank());
        CdcRestartBatchVO completed = service.getCdcRestartBatch(submitted.getBatchId());
        assertEquals("SUCCEEDED", completed.getStatus());
        assertEquals(0, completed.getTotal());
        assertEquals(0, completed.getFailed());
    }

    @Test
    void rejectsBatchWhenActiveBatchExists() {
        DwSyncTaskMapper taskMapper = mock(DwSyncTaskMapper.class);
        DwSyncRestartBatchMapper batchMapper = mock(DwSyncRestartBatchMapper.class);
        when(batchMapper.countActive()).thenReturn(1);

        SyncTaskServiceImpl service = newService(taskMapper, batchMapper, passthroughLock());

        assertThrows(BusinessException.class, service::submitRestartAllCdcTasks);
    }

    @Test
    void rejectsBatchWhenCdcControlIsDisabled() {
        SyncTaskServiceImpl service = new SyncTaskServiceImpl(mock(DwSyncTaskMapper.class), mock(DwSyncRestartBatchMapper.class),
                mock(DwDatasourceMapper.class), mock(SeaTunnelJobManager.class), mock(CdcClusterLock.class),
                new DorisConfig(), Runnable::run);

        assertThrows(BusinessException.class, service::submitRestartAllCdcTasks);
    }
}
