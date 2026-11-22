//@AI-GEN:2026-11-18 [NEW] by [GLM] CHB - 同步任务目标表名标识符白名单守卫回归（S2077：target_table 用户输入仅 @NotBlank，拼接 SHOW/DESC/TRUNCATE 前必须 fail-closed）
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S3011/S112：移除 setAccessible（physicalTargetTable 已改包级可见），throws Exception 收窄为 ReflectiveOperationException
package com.aidemo.api.warehouse.service.impl;

import com.aidemo.api.warehouse.config.DorisConfig;
import com.aidemo.api.warehouse.entity.DwSyncTask;
import com.aidemo.api.warehouse.mapper.DwSyncTaskMapper;
import com.aidemo.api.warehouse.mapper.DwSyncRestartBatchMapper;
import com.aidemo.api.warehouse.mapper.DwDatasourceMapper;
import com.aidemo.api.warehouse.seatunnel.SeaTunnelJobManager;
import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

/**
 * S2077 守卫回归：physicalTargetTable 是全部 SHOW TABLES / DESCRIBE / TRUNCATE / INSERT
 * 拼接点的唯一表名出口，target_table 为用户输入（仅 @NotBlank），必须在出口处白名单拦截。
 */
class SyncTaskServiceImplTargetTableGuardTest {

    private static final String DATABASE = "datahub";

    private SyncTaskServiceImpl service;

    @BeforeEach
    void setUp() {
        DorisConfig dorisConfig = new DorisConfig();
        dorisConfig.setDatabase(DATABASE);
        service = new SyncTaskServiceImpl(mock(DwSyncTaskMapper.class), mock(DwSyncRestartBatchMapper.class),
                mock(DwDatasourceMapper.class), mock(SeaTunnelJobManager.class), null, dorisConfig, Runnable::run);
    }

    private String invoke(String targetTable, String syncMode) {
        DwSyncTask task = new DwSyncTask();
        task.setTargetTable(targetTable);
        task.setSyncMode(syncMode);
        return service.physicalTargetTable(task);
    }

    @Test
    @DisplayName("合法表名直接通过")
    void acceptsPlainIdentifier() throws Exception {
        assertEquals("dm_terminal_info", invoke("dm_terminal_info", "full"));
    }

    @Test
    @DisplayName("带库前缀剥前缀，统一小写")
    void stripsDatabasePrefixAndLowercases() throws Exception {
        assertEquals("dm_x", invoke(DATABASE + ".DM_X", "full"));
    }

    @Test
    @DisplayName("CDC 模式追加 _cdc_data 物理表后缀")
    void appendsCdcSuffix() throws Exception {
        assertEquals("dm_y_cdc_data", invoke("dm_y", "cdc"));
    }

    @Test
    @DisplayName("携带分号/引号/注释等注入形状拒绝")
    void rejectsInjectionShapes() {
        assertThrows(BusinessException.class, () -> invoke("dm_t; DROP TABLE x", "full"));
        assertThrows(BusinessException.class, () -> invoke("dm_t`--", "full"));
        assertThrows(BusinessException.class, () -> invoke("dm_t WHERE 1=1", "full"));
        assertThrows(BusinessException.class, () -> invoke(DATABASE + ".dm_t', '')", "full"));
    }

    @Test
    @DisplayName("连字符/空格/点段/空串等非法标识符拒绝")
    void rejectsInvalidIdentifierShapes() {
        assertThrows(BusinessException.class, () -> invoke("dm-t", "full"));
        assertThrows(BusinessException.class, () -> invoke("a b", "full"));
        assertThrows(BusinessException.class, () -> invoke("a.b", "full"));
        assertThrows(BusinessException.class, () -> invoke("", "full"));
    }

    @Test
    @DisplayName("守卫口径与 SeaTunnelJobManager 既有约定一致：[a-z0-9_$]+（允许数字开头）")
    void acceptsDigitLeadingIdentifier() throws Exception {
        assertEquals("1abc", invoke("1ABC", "full"));
    }
}
