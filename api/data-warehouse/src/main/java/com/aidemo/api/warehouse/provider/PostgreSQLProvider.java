// by [GLM] CHB 架构债 A7：手工 JSON mapper 收敛到 common JsonMapperFactory（统一 JavaTime/未知字段基线）
// by [GLM] CHB - Sonar S3776/S1192：executeQuery 三级重试链提取为独立私有方法、方言/字段名/固定文案提常量
package com.aidemo.api.warehouse.provider;
import com.alibaba.druid.pool.DruidDataSource;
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
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
/**
 * PostgreSQL / OpenGauss 数据源 Provider 实现
 * <p>支持 PostgreSQL 17+ 和 OpenGauss (PostgreSQL 兼容数据库)
 * 使用 Druid 连接池管理动态数据源连接。
 */
@Slf4j
@Component
public class PostgreSQLProvider extends BiProvider {
    private static final ObjectMapper MAPPER = JsonMapperFactory.create();
    /** 方言标识、configuration JSON 字段名与兜底文案常量（S1192） */
    private static final String DIALECT_POSTGRES = "postgres";
    private static final String FIELD_SCHEMA = "schema";
    private static final String FIELD_DATABASE = "database";
    private static final String FIELD_USERNAME = "username";
    private static final String FIELD_PASSWORD = "password";
    private static final String SSL_MODE_DISABLE = "disable";
    /** 配置键名 sslMode（S1192） */
    private static final String FIELD_SSL_MODE = "sslMode";
    private static final String QUERY_ERROR_FALLBACK = "查询执行失败，请检查 SQL 语法与数据源方言";
    /** 连接池缓存：datasourceId → DruidDataSource */
    private final Map<Long, DruidDataSource> poolCache = new ConcurrentHashMap<>();
    // by [GLM] ZR（SSH 隧道）
    private final SshTunnelManager sshTunnelManager;
    public PostgreSQLProvider(SshTunnelManager sshTunnelManager) {
        this.sshTunnelManager = sshTunnelManager;
    }
    @Override
    public CheckResult checkStatus(String configuration) {
        try (Connection conn = getConnection(configuration)) {
            DatabaseMetaData meta = conn.getMetaData();
            String version = meta.getDatabaseProductName() + " " + meta.getDatabaseProductVersion();
            return CheckResult.ok(version);
        } catch (Exception e) {
            return CheckResult.failSanitized("PostgreSQL ", e);
        }
    }
    @Override
    public List<TableInfo> getTables(String configuration) {
        List<TableInfo> tables = new ArrayList<>();
        try (Connection conn = getConnection(configuration)) {
            // PostgreSQL 获取表列表（包括表和视图）+ 表注释
            // 【修正】原实现写死 nspname='public'，表在其他 schema 时列表为空；改为按数据源配置的 schema（默认 public）
            String sql = "SELECT c.relname AS table_name, d.description AS table_comment " +
                    "FROM pg_class c " +
                    "JOIN pg_namespace n ON n.oid = c.relnamespace " +
                    "LEFT JOIN pg_description d ON d.objoid = c.oid AND d.objsubid = 0 " +
                    "WHERE n.nspname = ? AND relkind IN ('r', 'v') " +
                    "ORDER BY c.relname";
            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                stmt.setString(1, resolveSchema(configuration));
                try (ResultSet rs = stmt.executeQuery()) {
                    readTableInfos(rs, tables);
                }
            }
        } catch (Exception e) {
            // 【等保2.0 B3-6】原始异常含 schema/表名/内网地址，只落日志不回显
            log.error("获取表列表失败", e);
            throw new BusinessException("获取表列表失败，请检查数据源配置或联系管理员");
        }
        return tables;
    }
    /**
     * 读取数据源配置中的 schema（缺省 public），避免写死导致非 public 库表列不出来。
     * 【等保2.0 B3-2】schema 会拼进 JDBC URL 的 currentSchema，必须按标识符白名单校验，
     * 否则 {@code ?}/{@code &}/{@code /} 可改写连接参数（连别的库、开高危驱动参数）。
     */
    private String resolveSchema(String configuration) {
        try {
            com.fasterxml.jackson.databind.JsonNode node =
                    new com.fasterxml.jackson.databind.ObjectMapper().readTree(configuration);
            if (node != null && node.hasNonNull(FIELD_SCHEMA)) {
                String schema = node.get(FIELD_SCHEMA).asText();
                if (schema != null && !schema.isBlank()) {
                    return JdbcUrlSanitizer.requireIdentifier(schema.trim(), FIELD_SCHEMA);
                }
            }
        } catch (BusinessException e) {
            throw e;
        } catch (Exception ignored) {
            // 配置非 JSON 或未设置 schema 时回退默认值
        }
        return "public";
    }
    /** 去掉 tableName 中的 schema 前缀，仅保留表名参与匹配 */
    private String stripSchema(String tableName) {
        if (tableName == null) {
            return "";
        }
        int idx = tableName.lastIndexOf('.');
        return idx >= 0 ? tableName.substring(idx + 1) : tableName;
    }
    @Override
    public List<FieldInfo> getTableFields(String configuration, String tableName) {
        List<FieldInfo> fields = new ArrayList<>();
        try (Connection conn = getConnection(configuration)) {
            // PostgreSQL 获取字段列表 + 字段注释
            String sql = "SELECT a.attnum, a.attname AS column_name, ty.typname AS data_type, " +
                    "CASE WHEN a.attnotnull OR (t.typtype = 'd' AND t.typnotnull) THEN 'NO' ELSE 'YES' END AS is_nullable, " +
                    "a.attnum AS ordinal_position, " +
                    "col_description(c.oid, a.attnum) AS column_comment " +
                    "FROM pg_attribute a " +
                    "JOIN pg_class c ON a.attrelid = c.oid " +
                    "JOIN pg_namespace n ON c.relnamespace = n.oid " +
                    "JOIN pg_type ty ON a.atttypid = ty.oid " +
                    "LEFT JOIN pg_type t ON a.atttypid = t.typelem AND t.typtype = 'd' " +
                    "WHERE n.nspname = ? AND lower(c.relname) = lower(?) " +
                    "AND a.attnum > 0 AND NOT a.attisdropped " +
                    "ORDER BY a.attnum";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                // 【修正】原实现写死 schema='public' 且大小写严格匹配；
                // openGauss 表名常为大小写混合（如 HcMeetingRoomTerminal），用户输入小写时查不到字段
                ps.setString(1, resolveSchema(configuration));
                ps.setString(2, stripSchema(tableName));
                try (ResultSet rs = ps.executeQuery()) {
                    readFieldInfos(rs, fields);
                }
            }
        } catch (Exception e) {
            // 【等保2.0 B3-6】原始异常含 schema/表名/内网地址，只落日志不回显
            log.error("获取字段列表失败", e);
            throw new BusinessException("获取字段列表失败，请检查数据源配置或联系管理员");
        }
        return fields;
    }

    /** S134 拆嵌套：逐行读取 pg_class 表清单（与 Doris/Mysql Provider 同构） */
    private static void readTableInfos(ResultSet rs, List<TableInfo> tables) throws SQLException {
        while (rs.next()) {
            addTableInfo(tables, rs);
        }
    }

    /** S134 拆嵌套：逐行读取 pg_attribute 字段元数据（与 Doris/Mysql Provider 同构） */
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
        String trimmedSql = sql.trim();
        if (trimmedSql.endsWith(";")) {
            trimmedSql = trimmedSql.substring(0, trimmedSql.length() - 1).trim();
        }
        // 【 by [GLM] ZR】openGauss/PG 系不支持反引号引用（数据集参数绑定按 MySQL/Doris 风格生成 `列`），
        // 本 Provider 仅服务 pg/opengauss 类型，统一把反引号规范化为双引号，避免语法错误
        trimmedSql = trimmedSql.replace('`', '"');
        String upperSql = trimmedSql.toUpperCase();
        String limitedSql = upperSql.contains(" LIMIT ") ? trimmedSql : trimmedSql + " LIMIT " + limit;
        try {
            return runQuery(configuration, limitedSql, args);
        } catch (Exception e) {
            // 【修正】PG 未加引号的标识符会折叠为小写，混合大小写表名（如 BG_MeetingDetail）
            // 会报 relation "bg_meetingdetail" does not exist。此处按原始大小写加双引号重试一次。
            return retryOnMissingRelation(configuration, limitedSql, args, e);
        }
    }
    /** relation 不存在三级重试链第一级：加引号重试；无可替换项则按固定文案拒绝 // by [GLM] CHB S3776 整链提取 */
    private QueryResult retryOnMissingRelation(String configuration, String limitedSql, List<Object> args, Exception firstError) {
        String retried = quoteMissingRelation(firstError.getMessage(), limitedSql);
        if (retried == null) {
            log.error("查询执行失败：{}；SQL={}", firstError.getMessage(), abbreviate(limitedSql));
            // by [GLM] ZR（问题50：兜底报错去原始信息——PG 原始报错常带库内 schema/函数签名等内部细节，
            //统一固定文案，原始异常保留在 cause 与上方日志）
            throw translateOrFallback(firstError);
        }
        try {
            log.warn("[PG] relation 不存在，按原始大小写加引号重试");
            return runQuery(configuration, retried, args);
        } catch (Exception e2) {
            // 【 by [GLM] ZR】数据集字段 origin_name 抽取时已被折叠为小写，上面的加引号重试
            // 仍是小写、对帕斯卡卡名库表（如 BG_MeetingDetail）必然再失败——改查 information_schema 按不区分
            // 大小写解析库内真实表名后整体替换重试一次。
            return retryWithResolvedCase(configuration, retried, args, e2);
        }
    }
    /** 三级重试链第二级：information_schema 解析库内真实表名后整体替换再重试一次 */
    private QueryResult retryWithResolvedCase(String configuration, String retried, List<Object> args, Exception secondError) {
        String resolved = resolveRelationActualCase(configuration, secondError.getMessage());
        String sql3 = resolved == null ? null : replaceRelationName(retried, secondError.getMessage(), resolved);
        if (sql3 == null) {
            log.error("查询执行失败（重试后）：{}；SQL={}", secondError.getMessage(), abbreviate(retried));
            // by [GLM] ZR（问题50：兜底报错去原始信息，原始异常保留在 cause 与日志）
            throw translateOrFallback(secondError);
        }
        try {
            log.warn("[PG] relation 不存在，已按 information_schema 解析真实表名 {} 重试", resolved);
            return runQuery(configuration, sql3, args);
        } catch (Exception e3) {
            log.error("查询执行失败（真实表名重试后）：{}；SQL={}", e3.getMessage(), abbreviate(sql3));
            // by [GLM] ZR（问题50：兜底报错去原始信息，原始异常保留在 cause 与日志）
            throw translateOrFallback(e3);
        }
    }
    /** 异常文案翻译：可翻译则用译文，否则固定兜底文案（原始异常保留为 cause） */
    private static BusinessException translateOrFallback(Exception e) {
        String translated = SqlErrorTranslator.translate(DIALECT_POSTGRES, e.getMessage());
        return new BusinessException(translated != null ? translated : QUERY_ERROR_FALLBACK, e);
    }
    /** 执行一次查询并把结果映射为 QueryResult */
    private QueryResult runQuery(String configuration, String sql, List<Object> args) throws Exception {
        List<FieldInfo> fields = new ArrayList<>();
        List<Map<String, Object>> rows = new ArrayList<>();
        try (Connection conn = acquireConnection(configuration);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            applyQueryTimeout(ps, configuration);
            bindArgs(ps, args);
            try (ResultSet rs = ps.executeQuery()) {
                // 【排障】记录实际连接到的库与 schema：查询成功但 0 行时，
                // 需要与客户端连的库/schema 对比，判断是数据确实为空还是连错了库
                log.info("[PG] catalog={}, schema={}", conn.getCatalog(), safeSchema(conn));
                ResultSetMetaData meta = rs.getMetaData();
                int columnCount = meta.getColumnCount();
                collectFieldInfos(meta, columnCount, fields);
                collectRows(rs, meta, columnCount, rows);
            }
        }
        return new QueryResult(fields, rows, rows.size());
    }
    /** Sonar S134（嵌套>3层）：元数据查询结果行 → 表信息 */
    private static void addTableInfo(List<TableInfo> tables, ResultSet rs) throws SQLException {
        tables.add(new TableInfo(
                rs.getString("table_name"),
                rs.getString("table_comment")
        ));
    }
    /** Sonar S134（嵌套>3层）：pg_attribute 联查结果行 → 字段信息 */
    private static void collectFieldInfos(ResultSet rs, List<FieldInfo> fields) throws SQLException {
        fields.add(new FieldInfo(
                rs.getString("column_name"),
                rs.getString("data_type"),
                rs.getString("column_comment"),
                rs.getInt("ordinal_position")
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
    /** 取当前连接 schema，失败时返回未知（不影响主流程） */
    private String safeSchema(Connection conn) {
        try {
            return conn.getSchema();
        } catch (Exception e) {
            return "unknown";
        }
    }
    private String abbreviate(String sql) {
        return sql.length() > 800 ? sql.substring(0, 800) + "..." : sql;
    }
    /**
     * 从 {@code relation "xxx" does not exist} 中取出表名，把 SQL 中同名的未加引号标识符包上双引号。
     * 找不到可替换项时返回 null（例如表确实不存在，或已带引号）。
     */
    private String quoteMissingRelation(String message, String sql) {
        if (message == null || !message.contains("does not exist")) {
            return null;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("relation \"([^\"]+)\" does not exist").matcher(message);
        if (!m.find()) {
            return null;
        }
        String missing = m.group(1);
        java.util.regex.Pattern p = java.util.regex.Pattern.compile(
                "(?<![\\w\"])" + java.util.regex.Pattern.quote(missing) + "(?![\\w\"])",
                java.util.regex.Pattern.CASE_INSENSITIVE);
        java.util.regex.Matcher mm = p.matcher(sql);
        if (!mm.find()) {
            return null;
        }
        String replaced = mm.replaceAll("\"" + missing + "\"");
        return replaced.equals(sql) ? null : replaced;
    }
    /**
     * 【 // by [GLM] ZR】从 "relation \"x\" does not exist" 错误解析缺失表名，
     * 查 information_schema 按不区分大小写解析库内真实表名；解析不到或与缺失名一致时返回 null。
     * （数据集字段 origin_name 抽取时被折叠为小写，而库内实际是帕斯卡卡名，引号加小写名永远查不到真实表。）
     */
    private String resolveRelationActualCase(String configuration, String message) {
        String missing = missingRelationName(message);
        if (missing == null) {
            return null;
        }
        String sql = "SELECT table_name FROM information_schema.tables"
                + " WHERE lower(table_name) = lower(?)"
                + " AND table_schema NOT IN ('pg_catalog', 'information_schema', 'cstore', 'snapshot') LIMIT 1";
        try (Connection conn = acquireConnection(configuration);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, missing);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    String actual = rs.getString(1);
                    return actual == null || actual.equals(missing) ? null : actual;
                }
            }
        } catch (Exception ignore) {
            log.debug("[PG] 解析真实表名失败: {}", ignore.getMessage());
        }
        return null;
    }
    /** 取错误信息里的缺失关系名（不含引号）；非 relation 类缺失（如 column）返回 null */
    private String missingRelationName(String message) {
        if (message == null || !message.contains("does not exist")) {
            return null;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("relation \"([^\"]+)\" does not exist").matcher(message);
        return m.find() ? m.group(1) : null;
    }
    /** 把 SQL 里（不区分大小写、裸写或带引号）的旧关系名整体替换为带双引号的真实表名 */
    private String replaceRelationName(String sql, String message, String actual) {
        String missing = missingRelationName(message);
        if (missing == null) {
            return null;
        }
        java.util.regex.Pattern p = java.util.regex.Pattern.compile(
                "(?<![\\w\"])(" + java.util.regex.Pattern.quote(missing) + "|\"" + java.util.regex.Pattern.quote(missing) + "\")(?![\\w\"])",
                java.util.regex.Pattern.CASE_INSENSITIVE);
        java.util.regex.Matcher mm = p.matcher(sql);
        String replaced = mm.replaceAll("\"" + java.util.regex.Matcher.quoteReplacement(actual) + "\"");
        return replaced.equals(sql) ? null : replaced;
    }
    /**
     * 创建一次性连接（用于测试连通性）
     */
    private Connection getConnection(String configuration) throws Exception {
        JsonNode config = MAPPER.readTree(configuration);
        
        // 安全获取配置项，避免 NullPointerException
        // by [GLM] ZR（SSH 隧道 + JDBC 直连）
        SshTunnelManager.Target target = sshTunnelManager.resolve(config, 5432);
        String host = target.host();
        int port = target.port();
        String database = config.has(FIELD_DATABASE) ? config.get(FIELD_DATABASE).asText() : "testdb";
        String username = config.has(FIELD_USERNAME) ? config.get(FIELD_USERNAME).asText() : "testuser";
        String password = config.has(FIELD_PASSWORD) ? config.get(FIELD_PASSWORD).asText() : "test123";
        String sslMode = config.has(FIELD_SSL_MODE) ? config.get(FIELD_SSL_MODE).asText(SSL_MODE_DISABLE) : SSL_MODE_DISABLE;
        // by [GLM] ZR 等保整改：host/database/jdbcUrl 白名单校验（sslMode 枚举化）
        JdbcUrlSanitizer.requireHost(host, "host");
        JdbcUrlSanitizer.requireIdentifier(database, FIELD_DATABASE);
        if (!java.util.Set.of(SSL_MODE_DISABLE, "require", "verify-ca", "verify-full", "prefer").contains(sslMode)) {
            throw new BusinessException("数据源配置非法：SSL 模式取值错误（仅支持 disable/prefer/require/verify-ca/verify-full）");
        }
        String url;
        if ("jdbc".equals(config.path("connectionType").asText("host"))) {
            // by [GLM] CHB 直连 URL 兜底超时（PG 单位秒），避免源库不可达无限挂起
            url = JdbcUrlSanitizer.withPostgresTimeoutDefaults(
                    JdbcUrlSanitizer.sanitizeJdbcUrl(config.path("jdbcUrl").asText("")), 10, 60);
        } else {
            // 【修正】currentSchema 写死 public 会导致非 public schema 的表预览失败
            url = String.format(
                "jdbc:postgresql://%s:%d/%s?currentSchema=%s&ssl=%s&socketTimeout=30&connectTimeout=10",
                host, port, database, resolveSchema(configuration), sslMode);
        }
        return DriverManager.getConnection(url, username, password);
    }
    /**
     * 获取或创建连接池（用于数据集查询）
     */
    public DruidDataSource getOrCreatePool(Long datasourceId, String configuration) {
        return poolCache.computeIfAbsent(datasourceId, id -> {
            try {
                return createPool(configuration);
            } catch (Exception e) {
                throw new BusinessException("创建连接池失败：" + e.getMessage(), e);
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
            log.info("关闭数据源连接池：datasourceId={}", datasourceId);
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
        int port = config.has("port") ? config.get("port").asInt(5432) : 5432;
        String database = config.get(FIELD_DATABASE).asText();
        String username = config.get(FIELD_USERNAME).asText();
        String password = config.get(FIELD_PASSWORD).asText();
        int initialSize = config.has("initialPoolSize") ? config.get("initialPoolSize").asInt(5) : 5;
        int minIdle = config.has("minPoolSize") ? config.get("minPoolSize").asInt(5) : 5;
        int maxActive = config.has("maxPoolSize") ? config.get("maxPoolSize").asInt(50) : 50;
        String sslMode = config.has(FIELD_SSL_MODE) ? config.get(FIELD_SSL_MODE).asText(SSL_MODE_DISABLE) : SSL_MODE_DISABLE;
        // by [GLM] ZR 等保整改：host/database/jdbcUrl 白名单校验
        JdbcUrlSanitizer.requireHost(host, "host");
        JdbcUrlSanitizer.requireIdentifier(database, FIELD_DATABASE);
        String url;
        if ("jdbc".equals(config.path("connectionType").asText("host"))) {
            // by [GLM] CHB 直连 URL 兜底超时（PG 单位秒），避免源库不可达无限挂起
            url = JdbcUrlSanitizer.withPostgresTimeoutDefaults(
                    JdbcUrlSanitizer.sanitizeJdbcUrl(config.path("jdbcUrl").asText("")), 10, 60);
        } else {
            SshTunnelManager.Target target = sshTunnelManager.resolve(config, 5432);
            host = target.host();
            port = target.port();
            // 【等保2.0 B3-19】currentSchema 与一次性连接保持一致：写死 public 会让非 public
            // schema 的数据集预览查询报 relation does not exist（功能缺陷），同时必须用校验后的
            // 标识符，不能把用户原始输入直接拼进 URL（B3-2）
            url = String.format(
                "jdbc:postgresql://%s:%d/%s?currentSchema=%s&ssl=%s&socketTimeout=60&connectTimeout=20",
                host, port, database, resolveSchema(configuration), sslMode);
        }
        DruidDataSource ds = new DruidDataSource();
        ds.setUrl(url);
        ds.setUsername(username);
        ds.setPassword(password);
        ds.setDriverClassName("org.postgresql.Driver");
        ds.setInitialSize(initialSize);
        ds.setMinIdle(minIdle);
        ds.setMaxActive(maxActive);
        // // by [GLM] CHB 池等待 30s→5s，快速失败避免线程排队占满
        ds.setMaxWait(5000);
        ds.setTimeBetweenEvictionRunsMillis(60000);
        ds.setMinEvictableIdleTimeMillis(300000);
        ds.setValidationQuery("SELECT 1");
        ds.setValidationQueryTimeout(3);
        ds.setTestWhileIdle(true);
        ds.setTestOnBorrow(false);
        ds.setTestOnReturn(false);
        ds.setQueryTimeout(resolveQueryTimeoutSeconds(configuration));
        ds.setRemoveAbandoned(true);
        ds.setRemoveAbandonedTimeout(180);
        ds.setLogAbandoned(true);
        ds.setConnectionErrorRetryAttempts(0);
        ds.setBreakAfterAcquireFailure(true);
        ds.init();
        log.info("创建 Druid 连接池成功：{}:{}/{}", host, port, database);
        return ds;
    }
    /**
     * 获取连接：优先使用连接池，回退到一次性连接
     */
    private Connection acquireConnection(String configuration) throws Exception {
        Long dsId = extractDatasourceId(configuration);
        if (dsId != null) {
            DruidDataSource ds = poolCache.get(dsId);
            if (ds != null) {
                // // by [GLM] CHB 池耗尽直接失败，禁止绕过池上限新建连接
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
            // 【等保2.0 B3-25】configuration 非法时按"无 datasourceId"降级，留 debug 定位脏配置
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
            log.info("关闭连接池：datasourceId={}", id);
        });
        poolCache.clear();
    }
}

