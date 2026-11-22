//@AI-GEN:2026-10-28 [NEW] by [GLM] ZR 等保2.0 安全守卫回归测试
package com.aidemo.api.warehouse.provider;

import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * SSRF / JDBC 注入守卫的回归测试。
 *
 * <p>覆盖三类历史风险：① 库名夹带 {@code ?}/{@code &} 改写连接参数；
 * ② jdbc 直连指向回环/内网/云元数据地址；③ 附加 allowLoadLocalInfile 等高危驱动参数。
 */
class JdbcUrlSanitizerTest {

    /** 内网段断言依赖白名单未配置；若环境已配置白名单则跳过，避免误报失败 */
    private void assumeNoWhitelist() {
        Assumptions.assumeTrue(System.getenv("DATASOURCE_INTERNAL_WHITELIST") == null,
                "已配置 DATASOURCE_INTERNAL_WHITELIST，跳过内网拒绝断言");
    }

    // ── 标识符（库名/charset）─────────────────────────────────────────────

    @Test
    @DisplayName("合法标识符放行，非法字符与超长拒绝")
    void requireIdentifier() {
        assertEquals("demo_db", JdbcUrlSanitizer.requireIdentifier("demo_db", "database"));
        assertEquals("a$1", JdbcUrlSanitizer.requireIdentifier("a$1", "database"));

        assertThrows(BusinessException.class, () -> JdbcUrlSanitizer.requireIdentifier("db?x=1", "database"));
        assertThrows(BusinessException.class, () -> JdbcUrlSanitizer.requireIdentifier("db/x", "database"));
        assertThrows(BusinessException.class, () -> JdbcUrlSanitizer.requireIdentifier("db name", "database"));
        assertThrows(BusinessException.class, () -> JdbcUrlSanitizer.requireIdentifier(null, "database"));
        assertThrows(BusinessException.class,
                () -> JdbcUrlSanitizer.requireIdentifier("a".repeat(65), "database"));
    }

    @Test
    @DisplayName("错误文案使用中文字段名，不回显内部配置键")
    void errorMessageUsesChineseFieldLabel() {
        BusinessException db = assertThrows(BusinessException.class,
                () -> JdbcUrlSanitizer.requireIdentifier("db-name", "database"));
        assertTrue(db.getMessage().contains("数据库名"), db.getMessage());
        assertFalse(db.getMessage().contains("database"), db.getMessage());
        assertTrue(db.getMessage().contains("64"), db.getMessage());

        BusinessException host = assertThrows(BusinessException.class,
                () -> JdbcUrlSanitizer.requireHost("host?x=1", "host"));
        assertTrue(host.getMessage().contains("主机地址"), host.getMessage());
        assertFalse(host.getMessage().contains("host"), host.getMessage());

        // 未知内部键不暴露原文，统一显示“配置项”
        BusinessException unknown = assertThrows(BusinessException.class,
                () -> JdbcUrlSanitizer.requireIdentifier("bad name", "foo"));
        assertTrue(unknown.getMessage().contains("配置项"), unknown.getMessage());
        assertFalse(unknown.getMessage().contains("foo"), unknown.getMessage());
    }

    // ── 主机名 / IP ──────────────────────────────────────────────────────

    @Test
    @DisplayName("公网域名与公网 IP 放行")
    void allowPublicHosts() {
        assertDoesNotThrow(() -> JdbcUrlSanitizer.requireHost("mysql.example.com", "host"));
        assertDoesNotThrow(() -> JdbcUrlSanitizer.requireHost("8.8.8.8", "host"));
    }

    @Test
    @DisplayName("回环与云元数据地址一律拒绝")
    void rejectLoopbackAndMetadata() {
        assertThrows(BusinessException.class, () -> JdbcUrlSanitizer.requireHost("localhost", "host"));
        assertThrows(BusinessException.class, () -> JdbcUrlSanitizer.requireHost("127.0.0.1", "host"));
        assertThrows(BusinessException.class, () -> JdbcUrlSanitizer.requireHost("0.0.0.0", "host"));
        assertThrows(BusinessException.class, () -> JdbcUrlSanitizer.requireHost("169.254.169.254", "host"));
        assertThrows(BusinessException.class, () -> JdbcUrlSanitizer.requireHost("100.64.0.1", "host"));
        assertThrows(BusinessException.class, () -> JdbcUrlSanitizer.requireHost("metadata.google.internal", "host"));
    }

    @Test
    @DisplayName("内网段默认拒绝（未登记白名单时）")
    void rejectPrivateNetwork() {
        assumeNoWhitelist();
        assertThrows(BusinessException.class, () -> JdbcUrlSanitizer.requireHost("10.0.0.5", "host"));
        assertThrows(BusinessException.class, () -> JdbcUrlSanitizer.requireHost("192.168.1.10", "host"));
        assertThrows(BusinessException.class, () -> JdbcUrlSanitizer.requireHost("172.16.0.1", "host"));
        assertThrows(BusinessException.class, () -> JdbcUrlSanitizer.requireHost("172.31.255.1", "host"));
    }

    @Test
    @DisplayName("172.32 已超出内网段，应放行")
    void allowNonPrivate172() {
        assumeNoWhitelist();
        assertDoesNotThrow(() -> JdbcUrlSanitizer.requireHost("172.32.0.1", "host"));
    }

    // ── jdbc 直连 URL ────────────────────────────────────────────────────

    @Test
    @DisplayName("合法的 mysql/postgresql 连接串放行")
    void allowValidJdbcUrl() {
        assertDoesNotThrow(() -> JdbcUrlSanitizer.sanitizeJdbcUrl(
                "jdbc:mysql://db.example.com:3306/demo_db?useUnicode=true&characterEncoding=UTF-8"));
        assertDoesNotThrow(() -> JdbcUrlSanitizer.sanitizeJdbcUrl(
                "jdbc:postgresql://db.example.com:5432/demo_db?ssl=false"));
    }

    @Test
    @DisplayName("高危驱动参数被拒绝")
    void rejectDangerousDriverParams() {
        assertThrows(BusinessException.class, () -> JdbcUrlSanitizer.sanitizeJdbcUrl(
                "jdbc:mysql://db.example.com:3306/demo?allowLoadLocalInfile=true"));
        assertThrows(BusinessException.class, () -> JdbcUrlSanitizer.sanitizeJdbcUrl(
                "jdbc:mysql://db.example.com:3306/demo?autoDeserialize=true"));
        assertThrows(BusinessException.class, () -> JdbcUrlSanitizer.sanitizeJdbcUrl(
                "jdbc:mysql://db.example.com:3306/demo?statementInterceptors=com.evil.X"));
    }

    @Test
    @DisplayName("非 mysql/postgresql 前缀与畸形连接串被拒绝")
    void rejectUnsupportedJdbcUrl() {
        assertThrows(BusinessException.class,
                () -> JdbcUrlSanitizer.sanitizeJdbcUrl("jdbc:oracle:thin:@db.example.com:1521:demo"));
        assertThrows(BusinessException.class,
                () -> JdbcUrlSanitizer.sanitizeJdbcUrl("jdbc:h2:mem:test"));
        assertThrows(BusinessException.class, () -> JdbcUrlSanitizer.sanitizeJdbcUrl(null));
        assertThrows(BusinessException.class, () -> JdbcUrlSanitizer.sanitizeJdbcUrl("  "));
    }

    @Test
    @DisplayName("jdbc URL 指向回环地址同样被拒绝")
    void rejectJdbcUrlToLoopback() {
        assertThrows(BusinessException.class, () -> JdbcUrlSanitizer.sanitizeJdbcUrl(
                "jdbc:mysql://127.0.0.1:3306/demo?useSSL=false"));
        assertThrows(BusinessException.class, () -> JdbcUrlSanitizer.sanitizeJdbcUrl(
                "jdbc:mysql://localhost:3306/demo?useSSL=false"));
    }

    // ── 直连 URL 超时兜底（2026-11-07 压测 P0）──────────────────────────

    @Test
    @DisplayName("MySQL 直连 URL 缺省超时参数时补齐，已有值不覆盖")
    void mysqlTimeoutDefaults() {
        assertEquals(
                "jdbc:mysql://db.example.com:3306/demo?useSSL=false&connectTimeout=5000&socketTimeout=60000",
                JdbcUrlSanitizer.withMysqlTimeoutDefaults(
                        "jdbc:mysql://db.example.com:3306/demo?useSSL=false", 5000, 60000));
        assertEquals(
                "jdbc:mysql://db.example.com:3306/demo?connectTimeout=5000&socketTimeout=60000",
                JdbcUrlSanitizer.withMysqlTimeoutDefaults(
                        "jdbc:mysql://db.example.com:3306/demo", 5000, 60000));
        String existing = "jdbc:mysql://db.example.com:3306/demo?connectTimeout=1000&socketTimeout=2000";
        assertEquals(existing, JdbcUrlSanitizer.withMysqlTimeoutDefaults(existing, 5000, 60000));
        assertEquals(
                "jdbc:mysql://db.example.com:3306/demo?connectTimeout=1000&socketTimeout=60000",
                JdbcUrlSanitizer.withMysqlTimeoutDefaults(
                        "jdbc:mysql://db.example.com:3306/demo?connectTimeout=1000", 5000, 60000));
    }

    @Test
    @DisplayName("PostgreSQL 直连 URL 超时单位为秒，同样只补缺省值")
    void postgresTimeoutDefaults() {
        assertEquals(
                "jdbc:postgresql://db.example.com:5432/demo?ssl=false&connectTimeout=10&socketTimeout=60",
                JdbcUrlSanitizer.withPostgresTimeoutDefaults(
                        "jdbc:postgresql://db.example.com:5432/demo?ssl=false", 10, 60));
        String existing = "jdbc:postgresql://db.example.com:5432/demo?connectTimeout=3&socketTimeout=5";
        assertEquals(existing, JdbcUrlSanitizer.withPostgresTimeoutDefaults(existing, 10, 60));
    }
}
