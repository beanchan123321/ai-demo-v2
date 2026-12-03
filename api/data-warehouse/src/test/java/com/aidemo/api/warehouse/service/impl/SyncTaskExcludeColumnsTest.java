package com.aidemo.api.warehouse.service.impl;

import com.aidemo.api.warehouse.config.DorisConfig;
import com.aidemo.api.warehouse.entity.DwDatasource;
import com.aidemo.api.warehouse.entity.DwSyncTask;
import com.aidemo.api.warehouse.mapper.DwDatasourceMapper;
import com.aidemo.api.warehouse.mapper.DwSyncRestartBatchMapper;
import com.aidemo.api.warehouse.mapper.DwSyncTaskMapper;
import com.aidemo.api.warehouse.seatunnel.SeaTunnelJobManager;
import com.aidemo.api.warehouse.vo.SyncTaskRequest;
import com.aidemo.api.warehouse.vo.SyncTaskVO;
import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SyncTaskExcludeColumnsTest {

    private DwSyncTaskMapper syncTaskMapper;
    private DwDatasourceMapper datasourceMapper;
    private SyncTaskServiceImpl service;

    @BeforeEach
    void setUp() {
        new com.aidemo.common.util.IdUtil().setIdGenerator(new com.aidemo.common.id.SnowflakeIdGenerator(1, 1));
        syncTaskMapper = mock(DwSyncTaskMapper.class);
        datasourceMapper = mock(DwDatasourceMapper.class);
        DorisConfig dorisConfig = new DorisConfig();
        dorisConfig.setDatabase("datahub");
        service = new SyncTaskServiceImpl(syncTaskMapper, mock(DwSyncRestartBatchMapper.class),
                datasourceMapper, mock(SeaTunnelJobManager.class), null, dorisConfig, Runnable::run);
    }

    @Test
    @DisplayName("正常：serializeExcludeColumns 规范化并去重，filterExcludedColumns 大小写不敏感过滤")
    void normalizesAndFiltersExcludedColumns() {
        assertEquals("password,totp_secret",
                SyncTaskServiceImpl.serializeExcludeColumns(List.of(" Password ", "totp_secret", "PASSWORD", "")));

        Map<String, String> sourceCols = new LinkedHashMap<>();
        sourceCols.put("id", "bigint");
        sourceCols.put("username", "varchar(64)");
        sourceCols.put("PASSWORD", "varchar(255)");
        sourceCols.put("totp_secret", "varchar(128)");

        DwSyncTask task = new DwSyncTask();
        task.setExcludeColumns("password,totp_secret");

        Map<String, String> filtered = SyncTaskServiceImpl.filterExcludedColumns(sourceCols, task);
        assertEquals(List.of("id", "username"), List.copyOf(filtered.keySet()));
        assertFalse(filtered.containsKey("PASSWORD"));
        assertFalse(filtered.containsKey("totp_secret"));
    }

    @Test
    @DisplayName("正常：create 保存 excludeColumns 且 getById 还原列表")
    void createPersistsExcludeColumnsAndReturnsInVo() {
        DwDatasource ds = new DwDatasource();
        ds.setId(100L);
        ds.setName("admin-mysql");
        ds.setType("mysql");
        when(datasourceMapper.selectById(100L)).thenReturn(ds);

        SyncTaskRequest req = new SyncTaskRequest();
        req.setName("sync_sys_user");
        req.setSourceDatasourceId(100L);
        req.setSourceTable("sys_user");
        req.setTargetTable("sys_user");
        req.setSyncMode("cdc");
        req.setExcludeColumns(List.of("password", "totp_secret"));

        service.create(req, 1L);

        ArgumentCaptor<DwSyncTask> captor = ArgumentCaptor.forClass(DwSyncTask.class);
        verify(syncTaskMapper).insert(captor.capture());
        DwSyncTask saved = captor.getValue();
        assertEquals("password,totp_secret", saved.getExcludeColumns());

        when(syncTaskMapper.selectById(saved.getId())).thenReturn(saved);
        SyncTaskVO vo = service.getById(saved.getId());
        assertEquals(List.of("password", "totp_secret"), vo.getExcludeColumns());
    }

    @Test
    @DisplayName("边界：空或 null excludeColumns 保持全列")
    void emptyExcludeColumnsKeepsAllColumns() {
        assertNull(SyncTaskServiceImpl.serializeExcludeColumns(null));
        assertNull(SyncTaskServiceImpl.serializeExcludeColumns(List.of()));

        Map<String, String> sourceCols = new LinkedHashMap<>();
        sourceCols.put("id", "bigint");
        sourceCols.put("name", "varchar(64)");

        DwSyncTask task = new DwSyncTask();
        assertEquals(sourceCols, SyncTaskServiceImpl.filterExcludedColumns(sourceCols, task));
        assertTrue(SyncTaskServiceImpl.parseExcludeColumns(task).isEmpty());
    }

    @Test
    @DisplayName("异常：非法排除列名或同步 sys_user_password_history 被拒绝")
    void rejectsInvalidColumnOrForbiddenPasswordHistoryTable() {
        assertThrows(BusinessException.class,
                () -> SyncTaskServiceImpl.serializeExcludeColumns(List.of("password; DROP TABLE x")));
        assertThrows(BusinessException.class,
                () -> SyncTaskServiceImpl.serializeExcludeColumns(List.of("bad-col")));

        DwDatasource ds = new DwDatasource();
        ds.setId(100L);
        ds.setType("mysql");
        when(datasourceMapper.selectById(100L)).thenReturn(ds);

        SyncTaskRequest req = new SyncTaskRequest();
        req.setName("sync_pwd_history");
        req.setSourceDatasourceId(100L);
        req.setSourceTable("sys_user_password_history");
        req.setTargetTable("sys_user_password_history");
        req.setSyncMode("cdc");

        assertThrows(BusinessException.class, () -> service.create(req, 1L));
    }
}
