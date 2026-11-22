//@AI-GEN:2026-11-15 [NEW] by [GLM] CHB（P1修 fail-open 回归测试：引用服务不可用必须返回 null(未知) 而非空表，COD-GEN-02）
package com.aidemo.api.warehouse.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 引用客户端失败语义回归——P1 修复：服务不可用返回 null（未知），
 * 空列表只表示"确认无引用"。此前 fail-open 把两者混为一谈，导致
 * DatasetServiceImpl.delete 在 data-bi/monitor 不可用时误判"无引用"放行删除。
 */
class RefClientUnknownOnFailureTest {

    private static final String DEAD_BASE_URL = "http://127.0.0.1:1"; // 保留端口，连接必拒

    @Test
    void dataBiClientReturnsNullWhenServiceUnavailable() {
        DataBiClient client = new DataBiClient(DEAD_BASE_URL, "test-token");
        assertNull(client.listRefPanels(1L),
                "服务不可用必须返回 null（未知），空列表语义保留给'确认无引用'");
    }

    @Test
    void monitorRefClientReturnsNullWhenServiceUnavailable() {
        MonitorRefClient client = new MonitorRefClient(DEAD_BASE_URL, "test-token");
        assertNull(client.listDatasetRefs(1L),
                "服务不可用必须返回 null（未知），空列表语义保留给'确认无引用'");
    }

    @Test
    void nullDatasetIdIsConfirmedEmptyNotUnknown() {
        DataBiClient biClient = new DataBiClient(DEAD_BASE_URL, "t");
        MonitorRefClient monClient = new MonitorRefClient(DEAD_BASE_URL, "t");
        // 入参缺失属于调用方契约错误，语义上等同于"无可检查对象"——保持空表而非未知
        assertTrue(biClient.listRefPanels(null).isEmpty());
        assertTrue(monClient.listDatasetRefs(null).isEmpty());
    }
}
