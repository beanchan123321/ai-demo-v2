//@AI-GEN:2026-10-30 [NEW] by [GLM] 等保2.0 B4-4 SQL 注入回归载荷集
package com.aidemo.api.warehouse.util;

import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 【等保2.0 B4-4】SQL 注入回归载荷集（B1-4/B1-5 载荷固化）。
 *
 * <p>每个载荷都对应一种真实绕过手法：堆叠语句、注释拆分、大小写/反引号混淆、
 * 版本化注释、系统库探测、文件读写、延时探测、锁定读。
 * 正例同集保留，防止"一律拒绝"式的过度收紧打断存量报表。
 */
class BiSqlValidatorPayloadTest {

    private final BiSqlValidator validator = new BiSqlValidator();

    private void assertRejected(String payload) {
        assertThrows(BusinessException.class, () -> validator.validate(payload), "应拒绝: " + payload);
    }

    @ParameterizedTest(name = "拒绝堆叠语句: {0}")
    @ValueSource(strings = {
            "SELECT * FROM dw_user; DROP TABLE dw_user",
            "SELECT * FROM dw_user; DELETE FROM dw_user;",
            "SELECT 1; UPDATE sys_user SET password = 'x'",
            "'; DROP TABLE dw_user; --",
            "SELECT * FROM dw_user WHERE id = 1; SHUTDOWN"
    })
    @DisplayName("B1-4 堆叠语句载荷")
    void rejectStackedStatements(String payload) {
        assertRejected(payload);
    }

    @ParameterizedTest(name = "拒绝系统库探测: {0}")
    @ValueSource(strings = {
            "SELECT * FROM information_schema.tables",
            "SELECT table_name FROM INFORMATION_SCHEMA.COLUMNS",
            "SELECT * FROM `information_schema`.tables",
            "SELECT * FROM mysql.user",
            "SELECT * FROM performance_schema.threads",
            "SELECT * FROM sys.`user_summary`",
            "SELECT * FROM pg_catalog.pg_user",
            "SELECT * FROM pg_shadow",
            "SELECT * FROM `pg_catalog`.`pg_shadow`",
            "SELECT * FROM dw_user WHERE id IN (SELECT 1 FROM information_schema.tables)"
    })
    @DisplayName("B1-4 系统库/系统表载荷")
    void rejectSystemSchema(String payload) {
        assertRejected(payload);
    }

    @ParameterizedTest(name = "拒绝文件读写: {0}")
    @ValueSource(strings = {
            "SELECT * FROM dw_user INTO OUTFILE '/tmp/out.txt'",
            "SELECT * FROM dw_user INTO DUMPFILE '/tmp/out.bin'",
            "SELECT LOAD_FILE('/etc/passwd')",
            "SELECT pg_read_file('/etc/passwd')",
            "SELECT pg_ls_dir('/')",
            "LOAD DATA INFILE '/tmp/a.csv' INTO TABLE dw_user"
    })
    @DisplayName("B1-5 文件读写载荷")
    void rejectFileAccess(String payload) {
        assertRejected(payload);
    }

    @ParameterizedTest(name = "拒绝延时/加锁探测: {0}")
    @ValueSource(strings = {
            "SELECT SLEEP(5)",
            "SELECT sleep(5) FROM dw_user LIMIT 1",
            "SELECT BENCHMARK(1000000, MD5('x'))",
            "SELECT pg_sleep(5)",
            "SELECT GET_LOCK('lock1', 10)",
            "SELECT MASTER_POS_WAIT('bin.000001', 100)",
            "SELECT * FROM dw_user WHERE id = 1 AND (SELECT 1 FROM (SELECT SLEEP(3)) x)"
    })
    @DisplayName("B1-5 延时/加锁载荷")
    void rejectTimeProbe(String payload) {
        assertRejected(payload);
    }

    @ParameterizedTest(name = "拒绝报错注入: {0}")
    @ValueSource(strings = {
            "SELECT EXTRACTVALUE(1, CONCAT(0x7e, VERSION()))",
            "SELECT UPDATEXML(1, CONCAT(0x7e, (SELECT user())), 1)"
    })
    @DisplayName("B1-5 报错注入载荷")
    void rejectErrorBasedInjection(String payload) {
        assertRejected(payload);
    }

    @ParameterizedTest(name = "拒绝注释拆分绕过: {0}")
    @ValueSource(strings = {
            "SELECT /*x*/ SLEEP(1)",
            "SELECT SLEEP/**/(1)",
            "SELECT /*!50000 SLEEP(1)*/",
            "SELECT * FROM dw_user FOR UPDATE",
            "SELECT * FROM dw_user LOCK IN SHARE MODE"
    })
    @DisplayName("B1-5 注释拆分 / 锁定读载荷")
    void rejectCommentSplitAndLockingRead(String payload) {
        assertRejected(payload);
    }

    @ParameterizedTest(name = "拒绝非 SELECT: {0}")
    @ValueSource(strings = {
            "CALL sync_proc()",
            "SET GLOBAL general_log = 'ON'",
            "GRANT ALL ON *.* TO 'x'@'%'",
            "TRUNCATE TABLE dw_user",
            "INSERT INTO dw_user (id) VALUES (1)",
            "ALTER TABLE dw_user ADD COLUMN c INT"
    })
    @DisplayName("非 SELECT 语句载荷")
    void rejectNonSelect(String payload) {
        assertRejected(payload);
    }

    @ParameterizedTest(name = "放行正常报表 SQL: {0}")
    @ValueSource(strings = {
            "SELECT id, name FROM dw_user WHERE id = 1",
            "SELECT DATE_FORMAT(create_time, '%Y-%m-%d') d, COUNT(*) c FROM dw_order GROUP BY d",
            "SELECT a.id, b.name FROM dw_user a LEFT JOIN dw_dept b ON a.dept_id = b.id",
            "WITH t AS (SELECT id FROM dw_user) SELECT COUNT(*) FROM t",
            "SELECT SUM(amount) OVER (PARTITION BY dept_id) s FROM dw_order",
            "SELECT * FROM dw_user WHERE name = 'sleep(1)'",
            "SELECT * FROM dw_user WHERE remark LIKE '%for update%'"
    })
    @DisplayName("正例：合法报表 SQL 不得被误杀")
    void allowLegitQueries(String payload) {
        assertDoesNotThrow(() -> validator.validate(payload), "不应拒绝: " + payload);
    }
}
