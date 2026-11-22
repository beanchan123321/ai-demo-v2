//@AI-GEN:2026-10-28 [NEW] by [GLM] ZR 等保2.0 安全守卫回归测试
package com.aidemo.api.warehouse.util;

import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * BI SQL 守卫回归测试：只允许单条 SELECT，且不得触及文件读写与系统库。
 */
class BiSqlValidatorTest {

    private final BiSqlValidator validator = new BiSqlValidator();

    @Test
    @DisplayName("普通 SELECT 放行")
    void allowPlainSelect() {
        assertDoesNotThrow(() -> validator.validate("SELECT id, name FROM dw_user WHERE id = 1"));
        assertDoesNotThrow(() -> validator.validate("select count(*) from dw_order"));
        assertDoesNotThrow(() -> validator.validate("WITH t AS (SELECT 1 AS a) SELECT a FROM t"));
    }

    @Test
    @DisplayName("非 SELECT 语句被拒绝")
    void rejectNonSelect() {
        assertThrows(BusinessException.class, () -> validator.validate("DELETE FROM dw_user"));
        assertThrows(BusinessException.class, () -> validator.validate("UPDATE dw_user SET name = 'x'"));
        assertThrows(BusinessException.class, () -> validator.validate("DROP TABLE dw_user"));
        assertThrows(BusinessException.class, () -> validator.validate("CREATE TABLE t (id INT)"));
    }

    @Test
    @DisplayName("多语句拼接被拒绝")
    void rejectMultipleStatements() {
        assertThrows(BusinessException.class,
                () -> validator.validate("SELECT 1; DROP TABLE dw_user"));
    }

    @Test
    @DisplayName("文件读写与系统库访问被拒绝")
    void rejectFileAndSystemSchema() {
        assertThrows(BusinessException.class,
                () -> validator.validate("SELECT * FROM dw_user INTO OUTFILE '/tmp/x.txt'"));
        assertThrows(BusinessException.class,
                () -> validator.validate("SELECT LOAD_FILE('/etc/passwd')"));
        assertThrows(BusinessException.class,
                () -> validator.validate("SELECT * FROM information_schema.tables"));
        assertThrows(BusinessException.class,
                () -> validator.validate("SELECT * FROM mysql.user"));
    }

    @Test
    @DisplayName("延时探测函数被拒绝")
    void rejectTimeBasedProbe() {
        assertThrows(BusinessException.class, () -> validator.validate("SELECT SLEEP(5)"));
        assertThrows(BusinessException.class, () -> validator.validate("SELECT BENCHMARK(1000000, MD5('x'))"));
        assertThrows(BusinessException.class, () -> validator.validate("SELECT GET_LOCK('a', 10)"));
    }

    @Test
    @DisplayName("空值与无法解析的语句被拒绝")
    void rejectBlankAndUnparsable() {
        assertThrows(BusinessException.class, () -> validator.validate(null));
        assertThrows(BusinessException.class, () -> validator.validate(""));
        assertThrows(BusinessException.class, () -> validator.validate("   "));
        assertThrows(BusinessException.class, () -> validator.validate("this is not sql"));
    }
}
