//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB - SEC-009 SeaTunnel CDC/批量作业源 host SSRF 黑名单回归测试
package com.aidemo.api.warehouse.seatunnel;

import com.aidemo.api.warehouse.config.DorisConfig;
import com.aidemo.api.warehouse.config.SeaTunnelConfig;
import com.aidemo.api.warehouse.entity.DwDatasource;
import com.aidemo.api.warehouse.entity.DwSyncTask;
import com.aidemo.api.warehouse.mapper.DwDatasourceMapper;
import com.aidemo.api.warehouse.mapper.DwSeaTunnelJobMapper;
import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * SEC-009：SeaTunnel 作业把源数据源 host 原样拼进 base-url/source.url 与 SHOW REPLICAS 直连串，
 * 提交引擎前必须过 JdbcUrlSanitizer.requireHost（环回/内网/链路本地/CGNAT 拒绝）。
 * 三条构建路径（MySQL-CDC / Postgres 系 CDC / JDBC 批量）全部覆盖。
 */
class SeaTunnelJobManagerHostGuardTest {

    private final DwDatasourceMapper datasourceMapper = mock(DwDatasourceMapper.class);
    private final DwSeaTunnelJobMapper jobMapper = mock(DwSeaTunnelJobMapper.class);
    private final SeaTunnelJobManager manager = new SeaTunnelJobManager(
            new SeaTunnelConfig(), new DorisConfig(), datasourceMapper, jobMapper);

    private DwSyncTask task(String syncMode) {
        DwSyncTask task = new DwSyncTask();
        task.setId(1L);
        task.setName("t1");
        task.setSourceDatasourceId(100L);
        task.setSourceTable("tab1");
        task.setTargetTable("datahub.tab1");
        task.setSyncMode(syncMode);
        return task;
    }

    private void stubDatasource(String type, String host) {
        DwDatasource ds = new DwDatasource();
        ds.setType(type);
        ds.setConfiguration("{\"host\":\"" + host + "\",\"port\":3306,"
                + "\"database\":\"srcdb\",\"username\":\"u\",\"password\":\"p\"}");
        when(datasourceMapper.selectById(any())).thenReturn(ds);
    }

    @ParameterizedTest(name = "MySQL CDC 拒绝内网 host: {0}")
    @ValueSource(strings = {"127.0.0.1", "169.254.169.254", "192.168.1.10", "100.64.0.1"})
    @DisplayName("SEC-009 MySQL CDC 作业 host 黑名单")
    void mysqlCdcRejectsInternalHost(String host) {
        stubDatasource("mysql", host);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> manager.submitCdcJob(task("cdc")));
        assertTrue(ex.getMessage().contains("回环") || ex.getMessage().contains("内网")
                        || ex.getMessage().contains("元数据"),
                "应拒绝内网/环回 host: " + ex.getMessage());
    }

    @Test
    @DisplayName("SEC-009 Postgres 系 CDC 作业 host 黑名单")
    void pgCdcRejectsInternalHost() {
        stubDatasource("postgresql", "127.0.0.1");
        BusinessException ex = assertThrows(BusinessException.class,
                () -> manager.submitCdcJob(task("cdc")));
        assertTrue(ex.getMessage().contains("回环"), "应拒绝环回 host: " + ex.getMessage());
    }

    @Test
    @DisplayName("SEC-009 JDBC 批量同步作业 host 黑名单")
    void batchRejectsInternalHost() {
        stubDatasource("mysql", "192.168.1.10");
        BusinessException ex = assertThrows(BusinessException.class,
                () -> manager.submitCdcJob(task("batch")));
        assertTrue(ex.getMessage().contains("内网"), "应拒绝内网 host: " + ex.getMessage());
    }

    @Test
    @DisplayName("SEC-009 openGauss CDC 作业 host 黑名单")
    void openGaussCdcRejectsInternalHost() {
        stubDatasource("opengauss", "127.0.0.1");
        BusinessException ex = assertThrows(BusinessException.class,
                () -> manager.submitCdcJob(task("cdc")));
        assertTrue(ex.getMessage().contains("回环"), "应拒绝环回 host: " + ex.getMessage());
    }
}
