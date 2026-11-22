//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB - SEC-010 计算字段表达式 AST 白名单与外层 LIMIT 判定回归测试（含黑名单绕过样本 "( select\n 1)"）
package com.aidemo.api.warehouse.util;

import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * SEC-010：计算字段表达式校验（JSqlParser AST 节点/函数白名单）与 hasOuterLimit 回归测试。
 * 原实现为 contains 黑名单，存在 "( select\n 1)" 换行拆词等绕过样本，本集固定该回归。
 */
class BiSqlValidatorCalcExpressionTest {

    private final BiSqlValidator validator = new BiSqlValidator();

    private void assertRejected(String expression) {
        assertThrows(BusinessException.class, () -> validator.validateCalcExpression(expression),
                "应拒绝表达式: " + expression);
    }

    @ParameterizedTest(name = "放行合法表达式: {0}")
    @ValueSource(strings = {
            "1+1",
            "price * quantity - discount",
            "(amount + 1) / 2",
            "-amount",
            "ROUND(amount, 2)",
            "DATE_FORMAT(create_time, '%Y-%m-%d')",
            "CONCAT(name, '-', city)",
            "COALESCE(remark, '无')",
            "IFNULL(dept_name, '未分配')",
            "IF(amount > 0, '收入', '支出')",
            "CASE WHEN score >= 90 THEN 'A' WHEN score >= 60 THEN 'B' ELSE 'C' END",
            "DATEDIFF(end_time, start_time)",
            "TIMESTAMPDIFF(HOUR, start_time, end_time)",
            "SUBSTRING(name, 1, 3)",
            "CHAR_LENGTH(name) > 0",
            "`order` * 2",
            "t.amount + 1",
            "amount BETWEEN 1 AND 100",
            "status IN (1, 2, 3)",
            "remark IS NULL",
            "name LIKE '%x%'",
            "CURRENT_DATE",
            "NOW()",
            "NOT (amount = 0)"
    })
    @DisplayName("SEC-010 白名单表达式放行")
    void allowWhitelistedExpressions(String expression) {
        assertDoesNotThrow(() -> validator.validateCalcExpression(expression),
                "不应拒绝: " + expression);
    }

    @ParameterizedTest(name = "拒绝注入/危险表达式: {0}")
    @ValueSource(strings = {
            "( select\n 1)",
            "(select 1)",
            "( SELECT 1 FROM dw_user )",
            "1+1; DROP TABLE dw_user",
            "SLEEP(1)",
            "sleep(3)",
            "BENCHMARK(1000000, MD5('x'))",
            "USER()",
            "DATABASE()",
            "VERSION()",
            "CONNECTION_ID()",
            "LAST_INSERT_ID()",
            "LOAD_FILE('/etc/passwd')",
            "EXTRACTVALUE(1, CONCAT(0x7e, VERSION()))",
            "UPDATEXML(1, 'x', 'y')",
            "@@version",
            "@var",
            "a UNION SELECT b",
            "amount FROM dw_user",
            "GET_LOCK('k', 1)",
            "1 AND (SELECT SLEEP(1))",
            "CASE WHEN 1=1 THEN SLEEP(1) ELSE 0 END",
            "SUM(amount)",
            "COUNT(*)",
            "EXTRACT(YEAR FROM create_time)",
            "CAST(amount AS CHAR)",
            "'a' + '"
    })
    @DisplayName("SEC-010 子查询/危险函数/系统变量/注入形状拒绝")
    void rejectMaliciousExpressions(String expression) {
        assertRejected(expression);
    }

    @Test
    @DisplayName("SEC-010 空值与超长表达式拒绝")
    void rejectBlankAndTooLong() {
        assertRejected(null);
        assertRejected("");
        assertRejected("   ");
        assertRejected("x".repeat(2001));
    }

    @Test
    @DisplayName("SEC-010 原黑名单绕过样本必须拒绝（换行拆词 + 注释拆分）")
    void rejectBlacklistBypassSamples() {
        assertRejected("( select\n 1)");
        assertRejected("(select/**/1)");
        assertRejected("SLEEP/**/(1)");
        assertRejected("sElEcT 1");
    }

    @Test
    @DisplayName("SEC-010 引号注入形状列名拒绝，反引号正常列名放行")
    void rejectQuoteInjectionColumnShape() {
        assertDoesNotThrow(() -> validator.validateCalcExpression("`amount` + 1"));
        assertRejected("`amount``.salary + 1");
        assertRejected("\"amount + \"\" , (SELECT 1) --\" + 1");
    }

    @Test
    @DisplayName("SEC-010 hasOuterLimit：外层 LIMIT 识别，子查询 LIMIT 不算外层")
    void hasOuterLimitDetectsOnlyOuterLimit() {
        assertTrue(BiSqlValidator.hasOuterLimit("SELECT * FROM dw_user LIMIT 10"));
        assertTrue(BiSqlValidator.hasOuterLimit("select id from t order by id limit 5, 10"));
        assertTrue(BiSqlValidator.hasOuterLimit(
                "SELECT a FROM t UNION SELECT b FROM u LIMIT 5"));
        assertFalse(BiSqlValidator.hasOuterLimit("SELECT * FROM dw_user"));
        assertFalse(BiSqlValidator.hasOuterLimit(
                "SELECT * FROM t WHERE id IN (SELECT id FROM u LIMIT 5)"));
        assertFalse(BiSqlValidator.hasOuterLimit(
                "SELECT * FROM (SELECT * FROM u LIMIT 5) x"));
        // 解析失败 fail-safe：按未限处理（调用方追加外层 LIMIT）
        assertFalse(BiSqlValidator.hasOuterLimit("this is not sql"));
    }
}
