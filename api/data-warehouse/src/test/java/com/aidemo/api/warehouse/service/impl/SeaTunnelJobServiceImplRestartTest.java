//@AI-GEN:2026-11-17 [NEW] by [GLM] CHB - SeaTunnel 作业重启链路单测：直配通道、历史作业护栏（config 反解+当前作业校验）、无归属拒绝、旧作业行置 CANCELED
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S100 测试方法名改小驼峰（restart_directChannel 等四处）
//@AI-GEN:2026-11-19 [MOD] by [GLM] CHB - restartJob 回传新作业去向（UXP-11）：断言 oldJobId/newJobId/newJobStatus + 状态查询失败降级 UNKNOWN
package com.aidemo.api.warehouse.service.impl;

import com.aidemo.api.warehouse.entity.DwSeaTunnelJob;
import com.aidemo.api.warehouse.entity.DwSyncTask;
import com.aidemo.api.warehouse.mapper.DwSeaTunnelJobMapper;
import com.aidemo.api.warehouse.mapper.DwSyncTaskMapper;
import com.aidemo.api.warehouse.seatunnel.SeaTunnelJobManager;
import com.aidemo.api.warehouse.service.SyncTaskService;
import com.aidemo.api.warehouse.vo.SeaTunnelJobRestartVO;
import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link SeaTunnelJobServiceImpl#restartJob(String)} 双通道反解与护栏：
 * 任务当前作业直配命中 / 历史作业（config 反解但当前作业已更换）拒绝 / 无归属前缀拒绝；
 * 以及重启成功后的新作业去向回传（UXP-11 完成反馈真实性：状态查询失败降级 UNKNOWN 不推翻主操作）。
 */
@ExtendWith(MockitoExtension.class)
class SeaTunnelJobServiceImplRestartTest {

    @Mock
    private DwSeaTunnelJobMapper jobMapper;

    @Mock
    private SeaTunnelJobManager jobManager;

    @Mock
    private DwSyncTaskMapper syncTaskMapper;

    @Mock
    private SyncTaskService syncTaskService;

    private SeaTunnelJobServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new SeaTunnelJobServiceImpl(jobMapper, jobManager, syncTaskMapper, syncTaskService);
    }

    private DwSyncTask task(long id, String currentJobId) {
        DwSyncTask task = new DwSyncTask();
        task.setId(id);
        task.setSeatunnelJobId(currentJobId);
        return task;
    }

    private DwSeaTunnelJob jobWithPrefix(String jobId, String labelPrefix) {
        DwSeaTunnelJob job = new DwSeaTunnelJob();
        job.setJobId(jobId);
        job.setConfig("{\"sink\":[{\"sink.label-prefix\":\"" + labelPrefix + "\"}]}");
        return job;
    }

    @Test
    @DisplayName("直配通道：jobId 命中任务当前作业 → 重启任务、旧作业行置 CANCELED、回传新作业 RUNNING")
    void restartDirectChannel() throws Exception {
        when(syncTaskMapper.selectBySeatunnelJobId("j1")).thenReturn(task(7L, "j1"));
        when(syncTaskMapper.selectById(7L)).thenReturn(task(7L, "j-new"));
        when(jobManager.getJobStatus("j-new"))
                .thenReturn(new ObjectMapper().readTree("{\"jobStatus\":\"RUNNING\"}"));

        SeaTunnelJobRestartVO vo = service.restartJob("j1");

        verify(syncTaskService).restart(7L);
        verify(jobMapper).updateStatus("j1", "CANCELED");
        assertNotNull(vo);
        assertEquals("j1", vo.getOldJobId());
        assertEquals("j-new", vo.getNewJobId());
        assertEquals("RUNNING", vo.getNewJobStatus());
    }

    @Test
    @DisplayName("重启后即时状态查询失败 → 降级 UNKNOWN，不推翻已成功的重启")
    void restartStatusQueryFailureDegradesToUnknown() {
        when(syncTaskMapper.selectBySeatunnelJobId("j1")).thenReturn(task(7L, "j1"));
        when(syncTaskMapper.selectById(7L)).thenReturn(task(7L, "j-new"));
        when(jobManager.getJobStatus("j-new")).thenThrow(new BusinessException("查询 SeaTunnel 作业状态失败"));

        SeaTunnelJobRestartVO vo = service.restartJob("j1");

        verify(syncTaskService).restart(7L);
        verify(jobMapper).updateStatus("j1", "CANCELED");
        assertEquals("j-new", vo.getNewJobId());
        assertEquals("UNKNOWN", vo.getNewJobStatus());
    }

    @Test
    @DisplayName("历史作业护栏：config 反解到任务但当前作业已换成 j2 → 拒绝，不停健康作业、不改状态")
    void restartHistoricalJobRejected() {
        when(syncTaskMapper.selectBySeatunnelJobId("j1")).thenReturn(null);
        when(jobMapper.selectByJobId("j1")).thenReturn(jobWithPrefix("j1", "mysql_cdc_7"));
        when(syncTaskMapper.selectById(7L)).thenReturn(task(7L, "j2"));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.restartJob("j1"));

        assertTrue(ex.getMessage().contains("历史作业"), ex.getMessage());
        verify(syncTaskService, never()).restart(anyLong());
        verify(jobMapper, never()).updateStatus(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    @DisplayName("config 解析无归属前缀 → 无法关联，拒绝重启")
    void restartUnresolvableJob() {
        when(syncTaskMapper.selectBySeatunnelJobId("j9")).thenReturn(null);
        when(jobMapper.selectByJobId("j9")).thenReturn(jobWithPrefix("j9", "unknown_prefix"));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.restartJob("j9"));

        assertTrue(ex.getMessage().contains("无法关联"), ex.getMessage());
        verify(syncTaskService, never()).restart(anyLong());
    }

    @Test
    @DisplayName("config 反解命中且任务当前作业一致 → 允许重启")
    void restartConfigChannelWhenCurrentMatches() {
        when(syncTaskMapper.selectBySeatunnelJobId("j1")).thenReturn(null);
        when(jobMapper.selectByJobId("j1")).thenReturn(jobWithPrefix("j1", "batch_7"));
        when(syncTaskMapper.selectById(7L)).thenReturn(task(7L, "j1"));

        service.restartJob("j1");

        verify(syncTaskService).restart(7L);
        verify(jobMapper).updateStatus("j1", "CANCELED");
    }
}
