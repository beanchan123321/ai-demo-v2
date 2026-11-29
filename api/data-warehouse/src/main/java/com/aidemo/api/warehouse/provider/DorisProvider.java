// by [GLM] CHB 架构债 A7：手工 JSON mapper 收敛到 common JsonMapperFactory（统一 JavaTime/未知字段基线）
// by [GLM] CHB
// by [GLM] CHB - SEC-009 host 走 JdbcUrlSanitizer.requireHost、database 走 requireIdentifier 收口 buildJdbcUrl；SEC-026 JSON 取值链补 path()/默认值守卫；SEC-010 LIMIT 判断改 AST、查询连接 setReadOnly；SEC-025 对外文案收敛
// by [GLM] CHB - Sonar S1192：方言标识与 JSON 字段名提常量、translate 结果提局部变量免重复调用
package com.aidemo.api.warehouse.provider;
import com.alibaba.druid.pool.DruidDataSource;
import com.aidemo.api.warehouse.util.BiSqlValidator;
import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.databind.JsonNode;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.DatabaseMetaData;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
/**
 * Apache Doris 数据源 Provider 实现
 * <p>Doris 兼容 MySQL 协议，使用 mysql-connector-j 驱动通过 JDBC 访问 Doris FE。
 * 默认连接参数：端口 9030，用户 root，空密码。
 */
@Slf4j
@Component
public class DorisProvider extends BiProvider {
    // by [GLM] ZR（查询性能指标上报，需求 5.9 性能指标类系统告警）
    private final com.aidemo.api.warehouse.service.WarehouseMetricReporter metricReporter;
    public DorisProvider(com.aidemo.api.warehouse.service.WarehouseMetricReporter metricReporter) {
        this.metricReporter = metricReporter;
    }
    private static final ObjectMapper MAPPER = JsonMapperFactory.create();
    /** 方言标识与 configuration JSON 字段名常量（S1192） */
    private static final String DIALECT_DORIS = "doris";
    private static final String FIELD_DATABASE = "database";
    private static final int DEFAULT_PORT = 9030;
    private static final String DEFAULT_USER = "root";
    private static final String DEFAULT_PASSWORD = "";
    /** 连接池缓存: datasourceId → DruidDataSource */
    private final Map<Long, DruidDataSource> poolCache = new ConcurrentHashMap<>();
    @Override
    public CheckResult checkStatus(String configuration) {
        try (Connection conn = getConnection(configuration)) {
            return CheckResult.ok(resolveVersion(conn));
        } catch (Exception e) {
            return CheckResult.failSanitized("Doris ", e);
        }
    }
    /**
     * 解析真实版本号。
     * <p>Doris 兼容 MySQL 协议，JDBC 元数据只能读到伪装的 "MySQL 5.7.99"，
     * 因此优先读 @@version_comment（形如 "Doris version 2.1.7-rc03"）再回退元数据。</p>
     */
    private String resolveVersion(Connection conn) {
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT @@version_comment AS version_comment")) {
            if (rs.next()) {
                String comment = rs.getString("version_comment");
                if (comment != null && comment.toLowerCase(Locale.ROOT).contains(DIALECT_DORIS)) {
                    String version = comment.replaceFirst("(?i)^doris\\s+version\\s+", "").trim();
                    return "Doris " + version;
                }
            }
        } catch (Exception e) {
            // 个别版本 FE 不返回该变量，回退到 JDBC 元数据
            log.debug("读取 Doris version_comment 失败，回退 JDBC 元数据: {}", e.getMessage());
        }
        try {
            DatabaseMetaData meta = conn.getMetaData();
            return meta.getDatabaseProductName() + " " + meta.getDatabaseProductVersion();
        } catch (Exception e) {
            return "Doris";
        }
    }
    @Override
    public List<TableInfo> getTables(String configuration) {
        List<TableInfo> tables = new ArrayList<>();
        try (Connection conn = getConnection(configuration)) {
            DatabaseMetaData meta = conn.getMetaData();
            String catalog = conn.getCatalog();
            try (ResultSet rs = meta.getTables(catalog, null, "%", new String[]{"TABLE", "VIEW"})) {
                while (rs.next()) {
                    addTableIfUserVisible(tables, rs);
                }
            }
        } catch (Exception e) {
            // by [GLM] CHB SEC-025：对外固定文案，原始异常落日志
            log.warn("获取 Doris 表列表失败: {}", e.getMessage());
            throw new BusinessException("获取表列表失败，请检查 Doris 数据源配置或稍后重试", e);
        }
        return tables;
    }
    @Override
    public List<FieldInfo> getTableFields(String configuration, String tableName) {
        List<FieldInfo> fields = new ArrayList<>();
        try (Connection conn = getConnection(configuration)) {
            String sql = "SELECT COLUMN_NAME, DATA_TYPE, COLUMN_COMMENT, ORDINAL_POSITION " +
                    "FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? " +
                    "ORDER BY ORDINAL_POSITION";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, tableName);
                try (ResultSet rs = ps.executeQuery()) {
                    readFieldInfos(rs, fields);
                }
            }
        } catch (Exception e) {
            // by [GLM] CHB SEC-025：对外固定文案，原始异常落日志
            log.warn("获取 Doris 字段列表失败: {}", e.getMessage());
            throw new BusinessException("获取字段列表失败，请检查 Doris 数据源配置或稍后重试", e);
        }
        return fields;
    }

    /** S134 拆嵌套：逐行读取 INFORMATION_SCHEMA 字段元数据（与 Mysql/PostgreSQL Provider 同构） */
    private static void readFieldInfos(ResultSet rs, List<FieldInfo> fields) throws SQLException {
        while (rs.next()) {
            collectFieldInfos(rs, fields);
        }
    }
    @Override
    public QueryResult executeQuery(String configuration, String sql, int limit) {
        return executeQuery(configuration, sql, List.of(), limit);
    }
    @Override
    public QueryResult executeQuery(String configuration, String sql, List<Object> args, int limit) {
        List<FieldInfo> fields = new ArrayList<>();
        List<Map<String, Object>> rows = new ArrayList<>();
        String trimmedSql = sql.trim();
        if (trimmedSql.endsWith(";")) {
            trimmedSql = trimmedSql.substring(0, trimmedSql.length() - 1).trim();
        }
        // by [GLM] CHB SEC-010：LIMIT 判断改 JSqlParser AST——contains(" LIMIT ") 会被
        //子查询内部的 LIMIT 骗过导致外层实际未限时；解析失败 fail-safe 追加 LIMIT
        String limitedSql = BiSqlValidator.hasOuterLimit(trimmedSql) ? trimmedSql : trimmedSql + " LIMIT " + limit;
        // by [GLM] ZR（打点：连接获取耗时 / 执行耗时）
        Connection conn;
        long acquireMs;
        try {
            long acquireStart = System.currentTimeMillis();
            conn = acquireConnection(configuration);
            acquireMs = System.currentTimeMillis() - acquireStart;
        } catch (Exception e) {
            log.error("Doris 查询执行失败: {}", e.getMessage());
            // by [GLM] ZR（问题50：兜底报错去原始信息，统一固定文案，原始异常保留在 cause 与日志）
            String translated = SqlErrorTranslator.translate(DIALECT_DORIS, e.getMessage());
            throw new BusinessException(translated != null
                   ? translated
                   : "查询执行失败，请检查 SQL 语法与数据源方言", e);
        }
        long execStart = System.currentTimeMillis();
        try (conn) {
            // by [GLM] CHB SEC-010 只读加固：业务查询连接强制只读，
            //误执行的写/DDL 被驱动直接拒绝；finally 恢复原值，避免污染池内后续复用
            boolean prevReadOnly = setQueryReadOnly(conn);
            try (PreparedStatement ps = conn.prepareStatement(limitedSql)) {
                applyQueryTimeout(ps, configuration);
                bindArgs(ps, args);
                try (ResultSet rs = ps.executeQuery()) {
                    ResultSetMetaData meta = rs.getMetaData();
                    int columnCount = meta.getColumnCount();
                    collectFieldInfos(meta, columnCount, fields);
                    collectRows(rs, meta, columnCount, rows);
                }
            } finally {
                restoreQueryReadOnly(conn, prevReadOnly);
            }
        } catch (Exception e) {
            log.error("Doris 查询执行失败: {}", e.getMessage());
            // by [GLM] ZR（问题50：兜底报错去原始信息，统一固定文案，原始异常保留在 cause 与日志）
            String translated = SqlErrorTranslator.translate(DIALECT_DORIS, e.getMessage());
            throw new BusinessException(translated != null
                   ? translated
                   : "查询执行失败，请检查 SQL 语法与数据源方言", e);
        }
        long execMs = System.currentTimeMillis() - execStart;
        metricReporter.reportQueryMetrics(configuration, acquireMs, execMs, rows.size(), fields.size());
        return new QueryResult(fields, rows, rows.size());
    }
    /** Sonar S134（嵌套>3层）：CDC staging 表及切换回滚表属于内部实现，不作为用户可选的数据集表暴露 */
    private static void addTableIfUserVisible(List<TableInfo> tables, ResultSet rs) throws SQLException {
        String tableName = rs.getString("TABLE_NAME");
        if (tableName == null || tableName.endsWith("_cdc_data")
                || tableName.contains("_pre_cdc_")) {
            return;
        }
        tables.add(new TableInfo(tableName, rs.getString("REMARKS")));
    }
    /** Sonar S134（嵌套>3层）：INFORMATION_SCHEMA.COLUMNS 结果行 → 字段信息 */
    private static void collectFieldInfos(ResultSet rs, List<FieldInfo> fields) throws SQLException {
        fields.add(new FieldInfo(
                rs.getString("COLUMN_NAME"),
                rs.getString("DATA_TYPE"),
                rs.getString("COLUMN_COMMENT"),
                rs.getInt("ORDINAL_POSITION")
        ));
    }
    /** Sonar S134（嵌套>3层）：结果集元数据 → 字段信息列表 */
    private static void collectFieldInfos(ResultSetMetaData meta, int columnCount, List<FieldInfo> fields) throws SQLException {
        for (int i = 1; i <= columnCount; i++) {
            fields.add(new FieldInfo(
                    meta.getColumnLabel(i),
                    meta.getColumnTypeName(i),
                    meta.getColumnLabel(i),
                    i
            ));
        }
    }
    /** Sonar S134（嵌套>3层）：结果集 → 数据行列表 */
    private static void collectRows(ResultSet rs, ResultSetMetaData meta,
                                    int columnCount, List<Map<String, Object>> rows) throws SQLException {
        while (rs.next()) {
            Map<String, Object> row = new LinkedHashMap<>();
            for (int i = 1; i <= columnCount; i++) {
                row.put(meta.getColumnLabel(i), rs.getObject(i));
            }
            rows.add(row);
        }
    }
    /**
     * SEC-010 只读加固：查询连接强制只读，返回连接原 readOnly 状态供调用方 finally 恢复。
     * 设置失败（个别驱动/代理不支持）仅降级为告警，不阻断查询——校验仍由 SQL 校验器兜底。
     * // by [GLM] CHB
     */
    private static boolean setQueryReadOnly(Connection conn) {
        try {
            boolean prev = conn.isReadOnly();
            if (!prev) {
                conn.setReadOnly(true);
            }
            return prev;
        } catch (Exception e) {
            log.debug("设置连接只读失败（不阻断查询）: {}", e.getMessage());
            return false;
        }
    }
    /** SEC-010：查询结束恢复连接 readOnly 原值，避免污染连接池后续复用 // by [GLM] CHB */
    private static void restoreQueryReadOnly(Connection conn, boolean prevReadOnly) {
        try {
            conn.setReadOnly(prevReadOnly);
        } catch (Exception e) {
            log.debug("恢复连接只读状态失败: {}", e.getMessage());
        }
    }
    /**
     * 获取或创建连接池
     */
    public DruidDataSource getOrCreatePool(Long datasourceId, String configuration) {
        return poolCache.computeIfAbsent(datasourceId, id -> {
            try {
                return createPool(configuration);
            } catch (Exception e) {
                // by [GLM] CHB SEC-025：对外固定文案，原始异常落日志
                log.warn("创建 Doris 连接池失败: {}", e.getMessage());
                throw new BusinessException("创建 Doris 连接池失败，请检查数据源配置与网络", e);
            }
        });
    }
    /**
     * 移除连接池
     */
    public void removePool(Long datasourceId) {
        DruidDataSource ds = poolCache.remove(datasourceId);
        if (ds != null) {
            ds.close();
            log.info("关闭 Doris 连接池: datasourceId={}", datasourceId);
        }
    }
    /**
     * 关闭所有连接池
     */
    public void closeAllPools() {
        poolCache.forEach((id, ds) -> {
            ds.close();
            log.info("关闭 Doris 连接池: datasourceId={}", id);
        });
        poolCache.clear();
    }
    // ── 内部方法 ──────────────────────────────────
    private Connection getConnection(String configuration) throws Exception {
        JsonNode config = MAPPER.readTree(configuration);
        // by [GLM] CHB SEC-009/SEC-026：host 走 SSRF 黑名单校验、database 走标识符白名单；
        //JSON 取值链统一 path() + 默认值，配置缺 host/port 时不再 NPE
        String host = JdbcUrlSanitizer.requireHost(config.path("host").asText(""), "host");
        int port = config.path("port").asInt(DEFAULT_PORT);
        String database = config.path(FIELD_DATABASE).asText("");
        String username = config.path("username").asText(DEFAULT_USER);
        String password = config.path("password").asText(DEFAULT_PASSWORD);
        String url = buildJdbcUrl(host, port, database);
        return DriverManager.getConnection(url, username, password);
    }
    private Connection acquireConnection(String configuration) throws Exception {
        Long dsId = extractDatasourceId(configuration);
        if (dsId != null) {
            // // by [GLM] CHB 池获取失败直接抛出：原实现回退 DriverManager 会绕过池上限，
            // Doris 变慢时连接与线程同时失控（压测确认的线程占满根因之一）
            return getOrCreatePool(dsId, configuration).getConnection();
        }
        return getConnection(configuration);
    }
    private DruidDataSource createPool(String configuration) throws Exception {
        JsonNode config = MAPPER.readTree(configuration);
        // by [GLM] CHB SEC-009/SEC-026：与 getConnection 同规则收口（host 黑名单 + 标识符白名单 + path() 守卫）
        String host = JdbcUrlSanitizer.requireHost(config.path("host").asText(""), "host");
        int port = config.path("port").asInt(DEFAULT_PORT);
        String database = config.path(FIELD_DATABASE).asText("");
        String username = config.path("username").asText(DEFAULT_USER);
        String password = config.path("password").asText(DEFAULT_PASSWORD);
        int initialSize = config.has("initialPoolSize") ? config.get("initialPoolSize").asInt(2) : 2;
        int minIdle = config.has("minPoolSize") ? config.get("minPoolSize").asInt(2) : 2;
        int maxActive = config.has("maxPoolSize") ? config.get("maxPoolSize").asInt(20) : 20;
        String url = buildJdbcUrl(host, port, database);
        DruidDataSource ds = new DruidDataSource();
        ds.setUrl(url);
        ds.setUsername(username);
        ds.setPassword(password);
        ds.setDriverClassName("com.mysql.cj.jdbc.Driver");
        ds.setInitialSize(initialSize);
        ds.setMinIdle(minIdle);
        ds.setMaxActive(maxActive);
        // // by [GLM] CHB 池等待 30s→5s：Doris 慢查询/不可达时快速失败，避免请求线程排队占满
        ds.setMaxWait(5000);
        ds.setTimeBetweenEvictionRunsMillis(60000);
        ds.setMinEvictableIdleTimeMillis(300000);
        ds.setValidationQuery("SELECT 1");
        ds.setValidationQueryTimeout(3);
        ds.setTestWhileIdle(true);
        ds.setTestOnBorrow(false);
        ds.setTestOnReturn(false);
        ds.setQueryTimeout(resolveQueryTimeoutSeconds(configuration));
        // 回收泄漏连接 + Doris 宕机时不重试建连，直接快速失败
        ds.setRemoveAbandoned(true);
        ds.setRemoveAbandonedTimeout(180);
        ds.setLogAbandoned(true);
        ds.setConnectionErrorRetryAttempts(0);
        ds.setBreakAfterAcquireFailure(true);
        ds.init();
        log.info("创建 Doris 连接池成功: {}:{}/{}", host, port, database);
        return ds;
    }
    private String buildJdbcUrl(String host, int port, String database) {
        // by [GLM] CHB（connectTimeout 兜底 DNS/TCP 抖动，socketTimeout 保护大结果拉取）
        // by [GLM] CHB SEC-009：拼 URL 前双保险收口——host 过 SSRF 黑名单、database 过标识符白名单，
        //防止 host/database 夹带 ?&/ 等 URL 元字符改写连接参数（对齐 MysqlProvider/PostgreSQLProvider 既有写法）
        JdbcUrlSanitizer.requireHost(host, "host");
        String timeouts = "connectTimeout=5000&socketTimeout=120000";
        if (database != null && !database.isEmpty()) {
            JdbcUrlSanitizer.requireIdentifier(database, FIELD_DATABASE);
            return String.format("jdbc:mysql://%s:%d/%s?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&%s",
                    host, port, database, timeouts);
        }
        return String.format("jdbc:mysql://%s:%d?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&%s",
                host, port, timeouts);
    }
    private Long extractDatasourceId(String configuration) {
        try {
            JsonNode config = MAPPER.readTree(configuration);
            if (config.has("datasourceId")) {
                return config.get("datasourceId").asLong();
            }
        } catch (Exception e) {
            // 【等保2.0 B3-25】configuration 非法时按"无 datasourceId"降级，留 debug 定位脏配置
            log.debug("解析 configuration 中的 datasourceId 失败，按无值处理: error={}", e.getMessage());
        }
        return null;
    }
}

