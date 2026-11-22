//@AI-GEN:2026-11-07 [NEW] by [GLM] CHB 压测 P0：查询超时解析回归测试
package com.aidemo.api.warehouse.provider;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * {@link BiProvider} 查询超时解析：缺省 30s、非法回落、上限 300s。
 */
class BiProviderTest {

    @Test
    @DisplayName("缺省/非法配置回落 30 秒")
    void defaultTimeout() {
        assertEquals(30, BiProvider.resolveQueryTimeoutSeconds(null));
        assertEquals(30, BiProvider.resolveQueryTimeoutSeconds("{}"));
        assertEquals(30, BiProvider.resolveQueryTimeoutSeconds("not-json"));
    }

    @Test
    @DisplayName("配置值生效并夹在 [1,300] 区间")
    void clampTimeout() {
        assertEquals(45, BiProvider.resolveQueryTimeoutSeconds("{\"queryTimeout\":45}"));
        assertEquals(1, BiProvider.resolveQueryTimeoutSeconds("{\"queryTimeout\":0}"));
        assertEquals(1, BiProvider.resolveQueryTimeoutSeconds("{\"queryTimeout\":-5}"));
        assertEquals(300, BiProvider.resolveQueryTimeoutSeconds("{\"queryTimeout\":9999}"));
    }
}
