//@AI-GEN:2026-10-30 [NEW] by [GLM] CHB 等保2.0 P0-07 回归测试：参数绑定与方言转义
package com.aidemo.api.warehouse.service;

import com.aidemo.api.warehouse.service.SqlParamInjector.InjectedSql;
import com.aidemo.api.warehouse.service.SqlParamInjector.UserContext;
import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 参数注入回归测试：SQL 数据集必须编译为 ? 绑定（值不进 SQL 文本），
 * 表数据集条件按方言转义（MySQL 转反斜杠 / PG 只翻倍单引号）。
 */
class SqlParamInjectorTest {

    private final SqlParamInjector injector = new SqlParamInjector(null);

    private static final UserContext CTX =
            new UserContext(7L, "zhangsan", "张三", 100L, List.of("100", "101"));

    @Test
    @DisplayName("SQL 数据集：${name} 编译为 ? 占位，注入载荷不进入 SQL 文本")
    void injectCompilesToPlaceholders() {
        String sql = "SELECT * FROM dw_order WHERE order_name = ${kw} AND amount > ${amt}";
        String defs = """
                [{"name":"kw","type":"text","scope":"editor"},
                 {"name":"amt","type":"numerical","scope":"editor"}]
                """;

        InjectedSql r = injector.inject(sql, defs,
                Map.of("kw", "' OR 1=1 --", "amt", "10"), CTX);

        assertEquals("SELECT * FROM dw_order WHERE order_name = ? AND amount > ?", r.sql());
        assertFalse(r.sql().contains("OR 1=1"), "参数值不得出现在执行 SQL 中");
        assertEquals("' OR 1=1 --", r.args().get(0));
        assertEquals(0, new BigDecimal("10").compareTo((BigDecimal) r.args().get(1)));
        // 校验用 SQL：占位符还原为类型哑值，保证仍可被 SQL 解析器解析
        assertEquals("SELECT * FROM dw_order WHERE order_name = 'x' AND amount > 0", r.validationSql());
    }

    @Test
    @DisplayName("时间参数绑定为 java.time 原生类型（避免 PgJDBC 按 varchar 传参导致类型不匹配）")
    void timeParamBindsAsJavaTime() {
        String sql = "SELECT 1 FROM t WHERE biz_date = ${d} AND created_at > ${ts}";
        String defs = """
                [{"name":"d","type":"time","scope":"editor"},
                 {"name":"ts","type":"time","scope":"editor"}]
                """;

        InjectedSql r = injector.inject(sql, defs,
                Map.of("d", "2026-01-01", "ts", "2026-01-01 08:30:00"), CTX);

        assertEquals("SELECT 1 FROM t WHERE biz_date = ? AND created_at > ?", r.sql());
        assertEquals(LocalDate.of(2026, 1, 1), r.args().get(0));
        assertEquals(LocalDateTime.of(2026, 1, 1, 8, 30), r.args().get(1));
    }

    @Test
    @DisplayName("本单位及下级部门：展开为多个 ? 并逐个绑定")
    void deptAndChildrenExpandsToPlaceholders() {
        String defs = """
                [{"name":"depts","type":"text","scope":"global","source":"system",
                  "systemKey":"CURRENT_DEPT_AND_CHILDREN"}]
                """;

        InjectedSql r = injector.inject("SELECT * FROM dw_order WHERE dept_id IN (${depts})", defs, null, CTX);

        assertEquals("SELECT * FROM dw_order WHERE dept_id IN (?, ?)", r.sql());
        assertEquals(List.of("100", "101"), r.args());
    }

    @Test
    @DisplayName("表数据集条件：MySQL 系转义反斜杠，PG 系仅翻倍单引号")
    void dbConditionsEscapeByDialect() {
        String defs = """
                [{"name":"kw","type":"text","scope":"editor","bindField":"order_name"}]
                """;
        Map<String, String> runtime = Map.of("kw", "a'b\\c");
        Set<String> columns = Set.of("order_name");

        // MySQL：\ → \\，' → ''（反斜杠不转义时 \' 可闭合字符串）
        assertEquals("`order_name` = 'a''b\\\\c'",
                injector.buildDbConditions(defs, runtime, CTX, columns, "`", "mysql"));
        // PostgreSQL：standard_conforming_strings=on 下 \ 是普通字符，只翻倍单引号
        assertEquals("\"order_name\" = 'a''b\\c'",
                injector.buildDbConditions(defs, runtime, CTX, columns, "\"", "postgresql"));
    }

    @Test
    @DisplayName("MySQL 系拒绝控制字符（\\n 会参与反斜杠转义语义）")
    void dbConditionsRejectControlCharsOnMysql() {
        String defs = """
                [{"name":"kw","type":"text","scope":"editor","bindField":"order_name"}]
                """;

        assertThrows(BusinessException.class, () -> injector.buildDbConditions(
                defs, Map.of("kw", "a\nb"), CTX, Set.of("order_name"), "`", "mysql"));
        // PG 无此语义，允许保留
        assertTrue(injector.buildDbConditions(defs, Map.of("kw", "a\nb"), CTX,
                Set.of("order_name"), "\"", "postgresql").contains("a\nb"));
    }

    @Test
    @DisplayName("占位符未定义时拒绝执行")
    void rejectUndefinedPlaceholder() {
        assertThrows(BusinessException.class,
                () -> injector.inject("SELECT * FROM t WHERE a = ${nope}", "[]", Map.of("nope", "1"), CTX));
    }
}
