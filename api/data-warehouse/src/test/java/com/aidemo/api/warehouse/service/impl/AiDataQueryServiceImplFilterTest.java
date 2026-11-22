//@AI-GEN:2026-11-15 [NEW] by [GLM] CHB（P0修安全回归测试：FilterSpec.op 白名单拒绝注入形状，COD-GEN-02）
package com.aidemo.api.warehouse.service.impl;

import com.aidemo.api.warehouse.vo.FilterSpec;
import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * FilterSpec.op 白名单回归测试——P0 SQL 注入修复
 * （原 default 分支把任意 op 拼进 WHERE，现仅白名单比较操作符可通过）。
 */
class AiDataQueryServiceImplFilterTest {

    private final AiDataQueryServiceImpl service =
            new AiDataQueryServiceImpl(null, null, null, null, null, null, null);

    private String cond(String op, Object value) {
        FilterSpec f = new FilterSpec();
        f.setField("amount");
        f.setOp(op);
        f.setValue(value);
        return service.buildFilterCondition(f);
    }

    @Test
    void whitelistedOpsAllProduceSql() {
        for (String op : FilterSpec.SUPPORTED_OPS) {
            String sql;
            switch (op) {
                case "between" -> {
                    FilterSpec f = new FilterSpec();
                    f.setField("amount");
                    f.setOp(op);
                    f.setValue("1");
                    f.setValue2("10");
                    sql = service.buildFilterCondition(f);
                }
                case "in" -> sql = cond(op, List.of("a", "b"));
                default -> sql = cond(op, "10");
            }
            assertNotNull(sql, "白名单操作符不应被拒绝: " + op);
            assertTrue(sql.startsWith("`amount`"), "条件应以列名开头: " + op + " -> " + sql);
        }
    }

    @Test
    void injectionShapedOpsAreRejected() {
        List<String> attacks = List.of(
                "= 1 OR 1=1 --",
                "IN (SELECT 1)",
                "union all select",
                "<>; DROP TABLE t",
                "between 1 AND 2) OR (1=1",
                "is null OR '1'='1");
        for (String op : attacks) {
            assertThrows(BusinessException.class, () -> cond(op, "10"),
                    "注入形状操作符必须被拒绝: " + op);
        }
    }

    @Test
    void opsAreCaseInsensitive() {
        assertEquals(cond("like", "x"), cond("LIKE", "x"));
        assertEquals(cond("is null", "10"), cond("IS NULL", "10"));
        assertEquals(cond(">=", "10"), cond(">= ", "10"));
    }

    @Test
    void likeValueQuotesAreEscaped() {
        String sql = cond("like", "a'b");
        assertTrue(sql.contains("a''b"), "单引号必须转义: " + sql);
    }

    @Test
    void numericLiteralStaysUnquoted() {
        String sql = cond("=", "42.5");
        assertEquals("`amount` = 42.5", sql);
    }
}
