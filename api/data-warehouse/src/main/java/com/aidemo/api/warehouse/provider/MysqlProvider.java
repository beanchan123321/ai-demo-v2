// by [GLM] CHB 架构债 A7：手工 JSON mapper 收敛到 common JsonMapperFactory（统一 JavaTime/未知字段基线）
// by [GLM] CHB - SEC-010：LIMIT 判断改 JSqlParser AST（防子查询 LIMIT 骗过文本匹配）、业务查询连接只读加固；SEC-025 对外文案收敛
// by [GLM] CHB - Sonar S1192/S1854/S1905：方言与 JSON 字段名提常量、translate 结果提局部变量免重复调用、删无用 charset 局部变量、去冗余 long 强转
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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
/**
 * MySQL 数据源 Provider 实现
 * <p>使用 Druid 连接池管理动态数据源连接。
 */
@Slf4j
@Component
public class MysqlProvider extends BiProvider {
    private static final ObjectMapper MAPPER = JsonMapperFactory.create();
    /** 方言标识与 configuration JSON 字段名常量（S1192） */
    private static final String DIALECT_MYSQL = "mysql";
    private static final String FIELD_DATABASE = "database";
    private static final String FIELD_CHARSET = "charset";
    private static final String DEFAULT_CHARSET = "utf8mb4";
    // by [GLM] ZR（查询性能指标上报，需求 5.9 性能指标类系统告警）
    private final com.aidemo.api.warehouse.service.WarehouseMetricReporter metricReporter;
    private final SshTunnelManager sshTunnelManager; // by [GLM] ZR
    public MysqlProvider(com.aidemo.api.warehouse.service.WarehouseMetricReporter metricReporter,
                         SshTunnelManager sshTunnelManager) {
        this.metricReporter = metricReporter;
        this.sshTunnelManager = sshTunnelManager;
    }
    /** 连接池缓存: datasourceId → DruidDataSource */
    private final Map<Long, DruidDataSource> poolCache = new ConcurrentHashMap<>();
    @Override
    public CheckResult checkStatus(String configuration) {
        try (Connection conn = getConnection(configuration)) {
            DatabaseMetaData meta = conn.getMetaData();
            String version = meta.getDatabaseProductName() + " " + meta.getDatabaseProductVersion();
            return CheckResult.ok(version);
        } catch (Exception e) {
            return CheckResult.failSanitized("MySQL ", e);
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
                    tables.add(new TableInfo(
                            rs.getString("TABLE_NAME"),
                            rs.getString("REMARKS")
                    ));
                }
            }
        } catch (Exception e) {
            log.error("获取表列表失败: {}", e.getMessage());
            throw new BusinessException("获取表列表失败: " + e.getMessage(), e);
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
            log.error("获取字段列表失败: {}", e.getMessage());
            throw new BusinessException("获取字段列表失败: " + e.getMessage(), e);
        }
        return fields;
    }

    /** S134 拆嵌套：逐行读取 INFORMATION_SCHEMA 字段元数据（与 Doris/PostgreSQL Provider 同构） */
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
        long total = 0;
        // 去除尾部空格和分号后再判断是否已有 LIMIT
        String trimmedSql = sql.trim();
        if (trimmedSql.endsWith(";")) {
            trimmedSql = trimmedSql.substring(0, trimmedSql.length() - 1).trim();
        }
        // by [GLM] CHB SEC-010：LIMIT 判断改 JSqlParser AST——contains(" LIMIT ") 会被
        //子查询内部的 LIMIT 骗过（如 WHERE id IN (SELECT id FROM u LIMIT 5)），外层实际未限时；
        //解析失败 fail-safe 追加外层 LIMIT
        String limitedSql = BiSqlValidator.hasOuterLimit(trimmedSql) ? trimmedSql : trimmedSql + " LIMIT " + limit;
        // by [GLM] ZR（打点：连接获取耗时 / 执行耗时）
        Connection conn;
        long acquireMs;
        try {
            long acquireStart = System.currentTimeMillis();
            conn = acquireConnection(configuration);
            acquireMs = System.currentTimeMillis() - acquireStart;
        } catch (Exception e) {
            log.error("查询执行失败: {}", e.getMessage());
            // by [GLM] ZR（问题50：兜底报错去原始信息，统一固定文案，原始异常保留在 cause 与日志）
            String translated = SqlErrorTranslator.translate(DIALECT_MYSQL, e.getMessage());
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
                    total = rows.size();
                }
            } finally {
                restoreQueryReadOnly(conn, prevReadOnly);
            }
        } catch (Exception e) {
            log.error("查询执行失败: {}", e.getMessage());
            // by [GLM] ZR（问题50：兜底报错去原始信息，统一固定文案，原始异常保留在 cause 与日志）
            String translated = SqlErrorTranslator.translate(DIALECT_MYSQL, e.getMessage());
            throw new BusinessException(translated != null
                   ? translated
                   : "查询执行失败，请检查 SQL 语法与数据源方言", e);
        }
        long execMs = System.currentTimeMillis() - execStart;
        metricReporter.reportQueryMetrics(configuration, acquireMs, execMs, rows.size(), fields.size());
        return new QueryResult(fields, rows, total);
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
     * 创建一次性连接（用于测试连通性）
     */
    private Connection getConnection(String configuration) throws Exception {
        return DriverManager.getConnection(buildJdbcUrl(configuration), 
                MAPPER.readTree(configuration).path("username").asText(),
                MAPPER.readTree(configuration).path("password").asText());
    }
    /**
     * 构建 JDBC URL：connectionType=jdbc 时直接使用自定义 URL；
     * 否则按主机名方式拼接，ssh.enable=true 时目标经 SSH 隧道本地端口。
     * // by [GLM] ZR
     */
    private String buildJdbcUrl(String configuration) throws Exception {
        JsonNode config = MAPPER.readTree(configuration);
        if ("jdbc".equals(config.path("connectionType").asText("host"))) {
            // by [GLM] CHB 直连 URL 也补 connect/socket 超时，源库不可达不得无限挂起
            return JdbcUrlSanitizer.withMysqlTimeoutDefaults(
                    JdbcUrlSanitizer.sanitizeJdbcUrl(config.path("jdbcUrl").asText("")), 5000, 60000);
        }
        SshTunnelManager.Target target = sshTunnelManager.resolve(config, 3306);
        JdbcUrlSanitizer.requireHost(target.host(), "host");
        String database = JdbcUrlSanitizer.requireIdentifier(config.get(FIELD_DATABASE).asText(), FIELD_DATABASE);
        String charset = config.has(FIELD_CHARSET) ? config.get(FIELD_CHARSET).asText() : DEFAULT_CHARSET;
        JdbcUrlSanitizer.requireIdentifier(charset, FIELD_CHARSET);
        // by [GLM] CHB - 元数据实时连接补 ConnectTimeout/SocketTimeout（压测 P0：源库不可达时无超时无限挂起，线程占满引发 data-warehouse 整体 503）
        return String.format(
                "jdbc:mysql://%s:%d/%s?characterEncoding=%s&connectionCollation=utf8mb4_unicode_ci&useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&connectTimeout=5000&socketTimeout=30000",
                target.host(), target.port(), database, toJavaCharset(charset));
    }
    /**
     * 获取或创建连接池（用于数据集查询）
     */
    public DruidDataSource getOrCreatePool(Long datasourceId, String configuration) {
        return poolCache.computeIfAbsent(datasourceId, id -> {
            try {
                return createPool(configuration);
            } catch (Exception e) {
                // by [GLM] CHB SEC-025：对外固定文案，原始异常落日志
                log.warn("创建连接池失败: {}", e.getMessage());
                throw new BusinessException("创建连接池失败，请检查数据源配置与网络", e);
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
            log.info("关闭数据源连接池: datasourceId={}", datasourceId);
        }
    }
    /**
     * 重建连接池
     */
    public void rebuildPool(Long datasourceId, String configuration) {
        removePool(datasourceId);
        getOrCreatePool(datasourceId, configuration);
    }
    private DruidDataSource createPool(String configuration) throws Exception {
        JsonNode config = MAPPER.readTree(configuration);
        String host = config.get("host").asText();
        int port = config.has("port") ? config.get("port").asInt(3306) : 3306;
        String database = config.get(FIELD_DATABASE).asText();
        String username = config.get("username").asText();
        String password = config.get("password").asText();
        int initialSize = config.has("initialPoolSize") ? config.get("initialPoolSize").asInt(5) : 5;
        int minIdle = config.has("minPoolSize") ? config.get("minPoolSize").asInt(5) : 5;
        int maxActive = config.has("maxPoolSize") ? config.get("maxPoolSize").asInt(50) : 50;
        String url = buildJdbcUrl(configuration);
        DruidDataSource ds = new DruidDataSource();
        ds.setUrl(url);
        ds.setUsername(username);
        ds.setPassword(password);
        ds.setDriverClassName("com.mysql.cj.jdbc.Driver");
        ds.setInitialSize(initialSize);
        ds.setMinIdle(minIdle);
        ds.setMaxActive(maxActive);
        // // by [GLM] CHB 池等待 30s→5s：源库变慢时快速失败，避免 Web 线程排队占满
        ds.setMaxWait(5000);
        ds.setTimeBetweenEvictionRunsMillis(60000);
        ds.setMinEvictableIdleTimeMillis(300000);
        ds.setValidationQuery("SELECT 1");
        ds.setValidationQueryTimeout(3);
        ds.setTestWhileIdle(true);
        ds.setTestOnBorrow(false);
        ds.setTestOnReturn(false);
        // 回收泄漏连接 + 源库宕机时不重试建连，直接快速失败
        ds.setRemoveAbandoned(true);
        ds.setRemoveAbandonedTimeout(180);
        ds.setLogAbandoned(true);
        ds.setConnectionErrorRetryAttempts(0);
        ds.setBreakAfterAcquireFailure(true);
        // 查询超时（秒）
        ds.setQueryTimeout(resolveQueryTimeoutSeconds(configuration));
        ds.init();
        log.info("创建 Druid 连接池成功: {}:{}/{}", host, port, database);
        return ds;
    }
    /**
     * MySQL charset → Java charset 映射（JDBC characterEncoding 需要 Java 名称）
     */
    private String toJavaCharset(String mysqlCharset) {
        if (mysqlCharset == null) {
            return "UTF-8";
        }
        return switch (mysqlCharset.toLowerCase()) {
            case DEFAULT_CHARSET, "utf8" -> "UTF-8";
            case "latin1" -> "ISO-8859-1";
            case "gbk" -> "GBK";
            case "gb2312" -> "GB2312";
            default -> mysqlCharset;
        };
    }
    /**
     * 获取连接：优先使用连接池，回退到一次性连接
     */
    private Connection acquireConnection(String configuration) throws Exception {
        Long dsId = extractDatasourceId(configuration);
        if (dsId != null) {
            DruidDataSource ds = poolCache.get(dsId);
            if (ds != null) {
                // // by [GLM] CHB 池耗尽直接失败：原逻辑回退 DriverManager 会绕过池上限，
                // 源库越慢新建连接越多，最终把源库与本地线程一起打满
                return ds.getConnection();
            }
        }
        return getConnection(configuration);
    }
    /**
     * 从 configuration JSON 提取 datasourceId（如果存在）
     */
    private Long extractDatasourceId(String configuration) {
        try {
            JsonNode config = MAPPER.readTree(configuration);
            if (config.has("datasourceId")) {
                return config.get("datasourceId").asLong();
            }
        } catch (Exception e) {
            // 【等保2.0 B3-25】configuration 非法时按"无 datasourceId"降级（回落到按连接串取池），留 debug 定位脏配置
            log.debug("解析 configuration 中的 datasourceId 失败，按无值处理: error={}", e.getMessage());
        }
        return null;
    }
    /**
     * 关闭所有连接池（服务停止时调用）
     */
    public void closeAllPools() {
        poolCache.forEach((id, ds) -> {
            ds.close();
            log.info("关闭连接池: datasourceId={}", id);
        });
        poolCache.clear();
    }
    /**
     * 根据连接参数获取或创建连接池（连接池复用）
     * 使用 hash 生成稳定的缓存 key
     */
    public DruidDataSource getOrCreateDataSource(String host, int port, String database,
                                                  String username, String password) {
        // 使用稳定的 hash key 避免重复创建。
        // 【等保2.0 B3-18】key 必须包含口令：否则轮换密码后仍命中旧连接池，
        // 已作废的旧凭据可以继续查询（口令轮换失效）；也避免同一 datasourceId 改了
        // host/库名时复用错池。
        long cacheKey = Objects.hash(host, port, database, username, password) & 0x7FFFFFFFFFFFFFFFL;
        return poolCache.computeIfAbsent(cacheKey, id -> {
            try {
                String url = String.format(
                        "jdbc:mysql://%s:%d/%s?characterEncoding=UTF-8&connectionCollation=utf8mb4_unicode_ci&useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&connectTimeout=5000&socketTimeout=60000",
                        host, port, database);
                DruidDataSource ds = new DruidDataSource();
                ds.setUrl(url);
                ds.setUsername(username);
                ds.setPassword(password);
                ds.setDriverClassName("com.mysql.cj.jdbc.Driver");
                ds.setInitialSize(2);
                ds.setMinIdle(2);
                ds.setMaxActive(10);
                ds.setMaxWait(5000);
                ds.setTimeBetweenEvictionRunsMillis(60000);
                ds.setMinEvictableIdleTimeMillis(300000);
                ds.setValidationQuery("SELECT 1");
                ds.setValidationQueryTimeout(3);
                ds.setTestWhileIdle(true);
                ds.setTestOnBorrow(true);
                ds.setTestOnReturn(false);
                ds.setQueryTimeout(30);
                ds.setRemoveAbandoned(true);
                ds.setRemoveAbandonedTimeout(180);
                ds.setLogAbandoned(true);
                ds.setConnectionErrorRetryAttempts(0);
                ds.setBreakAfterAcquireFailure(true);
                ds.init();
                log.info("CDC 连接池创建成功: {}:{}/{}", host, port, database);
                return ds;
            } catch (Exception e) {
                throw new BusinessException("CDC 连接池创建失败: " + e.getMessage(), e);
            }
        });
    }
}

