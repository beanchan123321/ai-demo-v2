//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB - SEC-039 回归：traceId 字段贯通且既有构造器/静态工厂完全兼容
package com.aidemo.common.result;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Result traceId 贯通单元测试")
class ResultTraceIdTest {

    @Test
    @DisplayName("既有静态工厂与 3 参构造不受影响（traceId 缺省 null）")
    void legacyFactoriesRemainCompatible() {
        Result<String> ok = Result.success("data");
        assertEquals(200, ok.getCode());
        assertEquals("data", ok.getData());
        assertNull(ok.getTraceId());
        assertTrue(ok.isSuccess());

        Result<Void> err = Result.error(403, "denied");
        assertEquals(403, err.getCode());
        assertNull(err.getTraceId());

        // admin-auth 现存的 3 参构造调用形态
        Result<String> legacy = new Result<>(403, "权限不足", "errorData");
        assertEquals("errorData", legacy.getData());
        assertNull(legacy.getTraceId());
    }

    @Test
    @DisplayName("withTraceId 链式填充与 4 参构造")
    void traceIdChainingAndFourArgConstructor() {
        Result<Void> result = Result.<Void>error(500, "系统繁忙，请稍后重试").withTraceId("trace-abc-123");
        assertEquals(500, result.getCode());
        assertEquals("trace-abc-123", result.getTraceId());
        // withTraceId 链式返回值即调用对象本身
        assertSame(result, result.withTraceId("trace-abc-123"));

        Result<String> fourArg = new Result<>(200, "ok", "d", "trace-1");
        assertEquals("trace-1", fourArg.getTraceId());
    }
}
