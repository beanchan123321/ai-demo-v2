//AI-GEN:2026-10-23 [MOD] by [GLM] CHB
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S3011：移除 setAccessible（normalizeType 已改包级可见，同包直调）
package com.aidemo.api.warehouse.service.impl;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MaterializedTableRefreshServiceTypeTest {

    @Test
    void normalizesDorisTextAliasToString() {
        MaterializedTableRefreshService service = new MaterializedTableRefreshService(null, null, null, null, null);

        assertEquals("STRING", service.normalizeType("TEXT"));
        assertEquals("STRING", service.normalizeType("STRING"));
        // VARCHAR 刻意保留长度（物化层只加宽不缩短语义），不归一化为 STRING
        assertEquals("VARCHAR(200)", service.normalizeType("VARCHAR(200)"));
    }
}
