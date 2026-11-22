//@AI-GEN:2026-10-22 [NEW] by [GLM] CHB
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S3011：移除 setAccessible（classifyTypeChange 已改包级可见，同包直调）
package com.aidemo.api.warehouse.service.impl;

import com.aidemo.api.warehouse.config.DorisConfig;
import com.aidemo.api.warehouse.mapper.DwDatasourceMapper;
import com.aidemo.api.warehouse.mapper.DwSyncRestartBatchMapper;
import com.aidemo.api.warehouse.mapper.DwSyncTaskMapper;
import com.aidemo.api.warehouse.seatunnel.SeaTunnelJobManager;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

/**
 * 源表字段类型变化分类：安全加宽自动 MODIFY，不兼容变化告警人工，完全一致跳过。
 * 覆盖"字段修改"场景（varchar 扩容、整数宽化等），此前仅靠族级比较完全漏检 varchar 加宽。
 */
class SyncTypeChangeClassifyTest {

    private SyncTaskServiceImpl.TypeChange classify(String current, String desired) {
        SyncTaskServiceImpl service = new SyncTaskServiceImpl(mock(DwSyncTaskMapper.class),
                mock(DwSyncRestartBatchMapper.class), mock(DwDatasourceMapper.class),
                mock(SeaTunnelJobManager.class), mock(CdcClusterLock.class), new DorisConfig(), Runnable::run);
        ReflectionTestUtils.setField(service, "cdcControlEnabled", true);
        return service.classifyTypeChange(current, desired);
    }

    @Test
    void equalTypes() throws Exception {
        assertEquals(SyncTaskServiceImpl.TypeChange.EQUAL, classify("varchar(50)", "VARCHAR(50)"));
        assertEquals(SyncTaskServiceImpl.TypeChange.EQUAL, classify("bigint", "bigint"));
        assertEquals(SyncTaskServiceImpl.TypeChange.EQUAL, classify("text", "string"));
    }

    @Test
    void safeWidening() throws Exception {
        // 此前的漏检场景：varchar 加宽（族级比较视为同族不处理，超长数据写入直接失败）
        assertEquals(SyncTaskServiceImpl.TypeChange.SAFE_WIDEN, classify("varchar(50)", "varchar(200)"));
        assertEquals(SyncTaskServiceImpl.TypeChange.SAFE_WIDEN, classify("varchar(50)", "text"));
        assertEquals(SyncTaskServiceImpl.TypeChange.SAFE_WIDEN, classify("int", "bigint"));
        assertEquals(SyncTaskServiceImpl.TypeChange.SAFE_WIDEN, classify("tinyint", "largeint"));
        assertEquals(SyncTaskServiceImpl.TypeChange.SAFE_WIDEN, classify("float", "double"));
        assertEquals(SyncTaskServiceImpl.TypeChange.SAFE_WIDEN, classify("decimal(10,2)", "decimal(20,2)"));
    }

    @Test
    void unsafeChanges() throws Exception {
        assertEquals(SyncTaskServiceImpl.TypeChange.UNSAFE_CHANGE, classify("varchar(200)", "varchar(50)"));
        assertEquals(SyncTaskServiceImpl.TypeChange.UNSAFE_CHANGE, classify("bigint", "int"));
        assertEquals(SyncTaskServiceImpl.TypeChange.UNSAFE_CHANGE, classify("varchar(50)", "int"));
        assertEquals(SyncTaskServiceImpl.TypeChange.UNSAFE_CHANGE, classify("int", "varchar(50)"));
        assertEquals(SyncTaskServiceImpl.TypeChange.UNSAFE_CHANGE, classify("decimal(10,2)", "decimal(10,4)"));
        assertEquals(SyncTaskServiceImpl.TypeChange.UNSAFE_CHANGE, classify("datetime", "date"));
    }
}
