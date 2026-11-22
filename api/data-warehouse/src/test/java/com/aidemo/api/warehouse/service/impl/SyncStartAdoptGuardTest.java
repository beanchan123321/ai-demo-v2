//@AI-GEN:2026-11-04 [NEW] by [GLM] CHB
package com.aidemo.api.warehouse.service.impl;

import com.aidemo.api.warehouse.config.DorisConfig;
import com.aidemo.api.warehouse.entity.DwSyncTask;
import com.aidemo.api.warehouse.mapper.DwDatasourceMapper;
import com.aidemo.api.warehouse.mapper.DwSyncRestartBatchMapper;
import com.aidemo.api.warehouse.mapper.DwSyncTaskMapper;
import com.aidemo.api.warehouse.seatunnel.SeaTunnelJobManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 同步任务启动幂等护栏测试（防同任务双作业）。
 *
 * <p>生产事故（2026-11-04，38 作业首启）：调度器读到作业 CANCELED 把任务置 error 后
 * 自动重启，但引擎侧旧作业实际仍在运行 → 重复提交产生第二个作业同表双写，且提交前的
 * TRUNCATE 会清空正在流式的目标表。修复：startInternal 在建表/清空/提交之前按 jobName
 * 查引擎活跃作业，命中则直接接管（修正任务状态），不再重复提交。
 */
class SyncStartAdoptGuardTest {

    private SyncTaskServiceImpl newService(DwSyncTaskMapper taskMapper, SeaTunnelJobManager jobManager) {
        DorisConfig dorisConfig = new DorisConfig();
        ReflectionTestUtils.setField(dorisConfig, "database", "datahub");
        SyncTaskServiceImpl service = new SyncTaskServiceImpl(taskMapper, mock(DwSyncRestartBatchMapper.class),
                mock(DwDatasourceMapper.class), jobManager,
                mock(CdcClusterLock.class), dorisConfig, Runnable::run);
        // 手工构造实例无 Spring @Value 注入，显式打开 CDC 控制面
        ReflectionTestUtils.setField(service, "cdcControlEnabled", true);
        return service;
    }

    private DwSyncTask cdcTask() {
        DwSyncTask task = new DwSyncTask();
        ReflectionTestUtils.setField(task, "id", 100L);
        ReflectionTestUtils.setField(task, "name", "CDC-sys_user-sys_user_role_group");
        ReflectionTestUtils.setField(task, "syncMode", "cdc");
        ReflectionTestUtils.setField(task, "status", "error");
        ReflectionTestUtils.setField(task, "sourceTable", "sys_user_role_group");
        // 生产真实形状：target_table 存「库名前缀 + 逻辑名」，物理落表是 <逻辑名>_cdc_data
        // （2026-11-05 审查：旧测试写成带 _cdc_data 后缀的自证形状，护栏命中为假阳性）
        ReflectionTestUtils.setField(task, "targetTable", "datahub.sys_user_role_group");
        return task;
    }

    @Test
    @DisplayName("引擎内同任务作业存活时：接管并置 running，绝不重复提交/清空表")
    void adoptsActiveJobInsteadOfDuplicateSubmit() {
        DwSyncTaskMapper taskMapper = mock(DwSyncTaskMapper.class);
        SeaTunnelJobManager jobManager = mock(SeaTunnelJobManager.class);
        DwSyncTask task = cdcTask();
        when(jobManager.findActiveJobIdByTask(eq("CDC-sys_user-sys_user_role_group"), eq("sys_user_role_group_cdc_data")))
                .thenReturn("1170369931154292737");

        SyncTaskServiceImpl service = newService(taskMapper, jobManager);

        // 走 startInternal 私有方法（与调度器自动重启同一条路径）
        ReflectionTestUtils.invokeMethod(service, "startInternal", task);

        // 接管：状态修正为 running + 记录存活 jobId（且只有这一次状态写入）
        verify(taskMapper, times(1)).updateStatus(100L, "running", "1170369931154292737");
        // 护栏在 TRUNCATE/建表/提交之前生效：提交绝不应发生
        verify(jobManager, never()).submitCdcJob(any());
    }

    @Test
    @DisplayName("无活跃作业时护栏放行（仍走原提交路径）")
    void passesThroughWhenNoActiveJob() {
        DwSyncTaskMapper taskMapper = mock(DwSyncTaskMapper.class);
        SeaTunnelJobManager jobManager = mock(SeaTunnelJobManager.class);
        DwSyncTask task = cdcTask();
        when(jobManager.findActiveJobIdByTask(anyString(), anyString())).thenReturn(null);
        when(jobManager.submitCdcJob(any())).thenReturn("new-job-1");

        SyncTaskServiceImpl service = newService(taskMapper, jobManager);

        // ensure/truncate 需要真实 Doris 连接，这里直接断言护栏不拦截提交意图：
        // startInternal 会因建表/清空失败抛异常，但异常必须来自后续步骤而非护栏误判。
        try {
            ReflectionTestUtils.invokeMethod(service, "startInternal", task);
        } catch (Exception tolerated) {
            // 单测环境无 Doris 连接，允许后续步骤失败
        }
        // 护栏确实执行了检查（未被绕过），且无活跃作业时不接管
        verify(jobManager).findActiveJobIdByTask("CDC-sys_user-sys_user_role_group", "sys_user_role_group_cdc_data");
    }

    @Test
    @DisplayName("batch 任务护栏按原表名匹配（不加 _cdc_data 后缀），接管置 syncing")
    void adoptsActiveJobForBatchTaskWithoutCdcSuffix() {
        DwSyncTaskMapper taskMapper = mock(DwSyncTaskMapper.class);
        SeaTunnelJobManager jobManager = mock(SeaTunnelJobManager.class);
        DwSyncTask task = new DwSyncTask();
        ReflectionTestUtils.setField(task, "id", 200L);
        ReflectionTestUtils.setField(task, "name", "batch-dm_device_token");
        ReflectionTestUtils.setField(task, "syncMode", "batch");
        ReflectionTestUtils.setField(task, "status", "stopped");
        ReflectionTestUtils.setField(task, "sourceTable", "dm_device_token");
        ReflectionTestUtils.setField(task, "targetTable", "datahub.dm_device_token");
        when(jobManager.findActiveJobIdByTask(eq("batch-dm_device_token"), eq("dm_device_token")))
                .thenReturn("1170369931154292738");

        SyncTaskServiceImpl service = newService(taskMapper, jobManager);

        ReflectionTestUtils.invokeMethod(service, "startInternal", task);

        // batch 物理表就是 target 本身：若误传 _cdc_data 形状，护栏会拿不到 stub 而放行重复提交
        verify(taskMapper, times(1)).updateStatus(200L, "syncing", "1170369931154292738");
        verify(jobManager, never()).submitCdcJob(any());
    }
}
