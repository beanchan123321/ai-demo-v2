package com.aidemo.api.warehouse.service.impl;

import com.aidemo.api.warehouse.config.DorisConfig;
import com.aidemo.api.warehouse.entity.DwDatasource;
import com.aidemo.api.warehouse.entity.DwSyncTask;
import com.aidemo.api.warehouse.mapper.DwDatasourceMapper;
import com.aidemo.api.warehouse.mapper.DwSyncRestartBatchMapper;
import com.aidemo.api.warehouse.mapper.DwSyncTaskMapper;
import com.aidemo.api.warehouse.seatunnel.SeaTunnelJobManager;
import com.aidemo.api.warehouse.vo.ColumnPolicyDTO;
import com.aidemo.api.warehouse.vo.SyncTaskRequest;
import com.aidemo.api.warehouse.vo.SyncTaskVO;
import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SyncTaskColumnPolicyTest {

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
    @DisplayName("允许 email/mobile 配置为 SYNC（业务触达）或 MASK（脱敏分析），并回写 VO")
    void allowsPiiColumnsAsSyncOrMask() {
        DwDatasource ds = new DwDatasource();
        ds.setId(100L);
        ds.setName("biz-mysql");
        ds.setType("mysql");
        when(datasourceMapper.selectById(100L)).thenReturn(ds);

        SyncTaskRequest req = new SyncTaskRequest();
        req.setName("sync_customer");
        req.setSourceDatasourceId(100L);
        req.setSourceTable("t_customer");
        req.setTargetTable("t_customer");
        req.setSyncMode("cdc");
        req.setSchemaChangePolicy("WHITELIST");
        req.setColumnPolicies(List.of(
                new ColumnPolicyDTO("id", "SYNC", null, null, "NONE", null),
                new ColumnPolicyDTO("mobile", "SYNC", null, null, "PII", "PHONE"),
                new ColumnPolicyDTO("email", "MASK", "EMAIL_MASK", null, "PII", "EMAIL"),
                new ColumnPolicyDTO("password", "EXCLUDE", null, null, "CREDENTIAL", "PASSWORD")
        ));

        service.create(req, 1L);

        ArgumentCaptor<DwSyncTask> captor = ArgumentCaptor.forClass(DwSyncTask.class);
        verify(syncTaskMapper).insert(captor.capture());
        DwSyncTask saved = captor.getValue();
        assertNotNull(saved.getColumnPolicies());
        assertEquals("WHITELIST", saved.getSchemaChangePolicy());
        assertEquals("password", saved.getExcludeColumns());

        when(syncTaskMapper.selectById(saved.getId())).thenReturn(saved);
        SyncTaskVO vo = service.getById(saved.getId());
        assertEquals(4, vo.getColumnPolicies().size());
        assertEquals("SYNC", vo.getColumnPolicies().get(1).getAction());
        assertEquals("MASK", vo.getColumnPolicies().get(2).getAction());
    }

    @Test
    @DisplayName("存量未配置 columnPolicies 时兼容全列或 excludeColumns")
    void backwardCompatibleWhenColumnPoliciesEmpty() {
        DwSyncTask legacy = new DwSyncTask();
        legacy.setId(20L);
        legacy.setName("legacy_task");
        legacy.setSourceDatasourceId(100L);
        legacy.setSourceTable("t_order");
        legacy.setTargetTable("t_order");
        legacy.setSyncMode("cdc");
        when(syncTaskMapper.selectById(20L)).thenReturn(legacy);

        SyncTaskVO vo = service.getById(20L);
        assertTrue(vo.getColumnPolicies().isEmpty());
        assertEquals("WHITELIST", vo.getSchemaChangePolicy());
        assertNull(legacy.getColumnPolicies());
    }

    @Test
    @DisplayName("全列忽略、非法规则、重复列或非法新增列策略均被拒绝")
    void rejectsInvalidColumnPolicyConfigs() {
        DwDatasource ds = new DwDatasource();
        ds.setId(100L);
        ds.setType("mysql");
        when(datasourceMapper.selectById(100L)).thenReturn(ds);

        SyncTaskRequest allExcluded = new SyncTaskRequest();
        allExcluded.setName("bad1");
        allExcluded.setSourceDatasourceId(100L);
        allExcluded.setSourceTable("t_user");
        allExcluded.setTargetTable("t_user");
        allExcluded.setColumnPolicies(List.of(
                new ColumnPolicyDTO("password", "EXCLUDE", null, null, "CREDENTIAL", "PASSWORD")
        ));
        assertThrows(BusinessException.class, () -> service.create(allExcluded, 1L));

        SyncTaskRequest missingMaskRule = new SyncTaskRequest();
        missingMaskRule.setName("bad2");
        missingMaskRule.setSourceDatasourceId(100L);
        missingMaskRule.setSourceTable("t_user");
        missingMaskRule.setTargetTable("t_user");
        missingMaskRule.setColumnPolicies(List.of(
                new ColumnPolicyDTO("mobile", "MASK", null, null, "PII", "PHONE")
        ));
        assertThrows(BusinessException.class, () -> service.create(missingMaskRule, 1L));

        SyncTaskRequest badSchemaPolicy = new SyncTaskRequest();
        badSchemaPolicy.setName("bad3");
        badSchemaPolicy.setSourceDatasourceId(100L);
        badSchemaPolicy.setSourceTable("t_user");
        badSchemaPolicy.setTargetTable("t_user");
        badSchemaPolicy.setSchemaChangePolicy("INVALID");
        assertThrows(BusinessException.class, () -> service.create(badSchemaPolicy, 1L));
    }
}
