// by [GLM] CHB 架构债 A7：手工 JSON mapper 收敛到 common JsonMapperFactory（统一 JavaTime/未知字段基线）
// by [GLM] CHB - Sonar S2077：DROP TABLE 拼接点标注 apiTableName 的 SAFE_IDENTIFIER 白名单校验来源
// by [GLM] CHB - Sonar S6353/S1141/S3776/S8688/S1192/S3358：正则 \w 简写、单数据源刷新与索引解析提取私有方法、isDue 拆 cron/simple、.now() 显式时区、Doris 类型提常量、嵌套三元提取
package com.aidemo.api.warehouse.service.impl;
import com.aidemo.api.warehouse.entity.DwDatasetTable;
import com.aidemo.api.warehouse.entity.DwDatasource;
import com.aidemo.api.warehouse.mapper.DwDatasetTableMapper;
import com.aidemo.api.warehouse.mapper.DwDatasourceMapper;
import com.aidemo.api.warehouse.provider.ApiProvider;
import com.aidemo.common.cluster.ClusterJobLock;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.TimeZones;
import com.fasterxml.jackson.databind.JsonNode;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
/**
 * API 数据源更新调度器。
 *
 * <p>每分钟扫描 type=api 的数据源，读取 configuration.schedule 节点：
 * <ul>
 *   <li>mode=simple：每 [intervalValue] [minute/hour/day] 更新一次</li>
 *   <li>mode=cron：Spring Cron 表达式</li>
 *   <li>startTime/endTime：调度窗口，endTime 为空则长期有效</li>
 *   <li>updateType：full=全量（覆盖）；增量预留（当前按全量执行）</li>
 * </ul>
 * 命中后逐表拉取 API 数据，全量写入 Doris 物化表 {@code api_{dsId}_{idx}}，
 * 并把引用该 API 定义的数据集 doris_sync=1 / doris_table 指向物化表，
 * 图表查询的 Doris 路由随之自动生效。
 */
@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "warehouse.api-refresh.enabled", havingValue = "true", matchIfMissing = true)
public class ApiSourceRefreshScheduler {
    private final DwDatasourceMapper datasourceMapper;
    private final DwDatasetTableMapper datasetTableMapper;
    private final ApiProvider apiProvider;
    // by [GLM] CHB（集群判重：Redis 主备切换下也不会重复刷新）
    private final ClusterJobLock clusterJobLock;
    /** 手动刷新跨实例互斥（MySQL GET_LOCK）；调度路径用 ClusterJobLock 判重，手动路径无周期槽可判 */
    private final CdcClusterLock cdcClusterLock;
    private final ObjectMapper objectMapper = JsonMapperFactory.create();
    /** 与 MaterializedTableRefreshService 保持一致：Doris 数据源固定 ID */
    private static final Long DORIS_DATASOURCE_ID = 341499420199616512L;
    private static final Pattern SAFE_IDENTIFIER = Pattern.compile("^[a-zA-Z_]\\w*$");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    /** 本实例最近一次执行时间（simple 间隔与 cron 到期判断基线） */
    private final Map<Long, LocalDateTime> lastRunByDs = new ConcurrentHashMap<>();
    /** 数据源级互斥，防止扫描与手动刷新并发写同一物化表 */
    private final Map<Long, Object> refreshLocks = new ConcurrentHashMap<>();
    @Scheduled(fixedRate = 60000, initialDelay = 60000)
    public void scanAndRefresh() {
        // 同一个 60s 周期内只让一个节点刷新，判重落在 MySQL 唯一索引上
        if (!clusterJobLock.tryAcquirePeriodSlot("warehouse:api-source-refresh", 60_000L, Duration.ofMinutes(3))) {
            log.debug("[ApiRefresh] 本周期已由其他节点执行，跳过");
            return;
        }
        try {
            List<DwDatasource> sources = datasourceMapper.selectList("api", null, 0, 10000);
            for (DwDatasource ds : sources) {
                refreshIfDueQuietly(ds);
            }
        } catch (Exception e) {
            log.error("[ApiRefresh] 调度扫描异常", e);
        }
    }
    /** 到期即刷新；失败仅记错不影响其余数据源 // by [GLM] CHB S1141 提取 */
    private void refreshIfDueQuietly(DwDatasource ds) {
        try {
            if (isDue(ds)) {
                refreshDatasource(ds.getId());
            }
        } catch (Exception e) {
            log.error("[ApiRefresh] 数据源 {} 调度刷新失败: {}", ds.getId(), e.getMessage());
        }
    }
    /** 手动立即刷新（保存后立即执行 / 前端「立即刷新」按钮）。
     *  // by [GLM] CHB 手动刷新补跨实例全局锁（调度路径有 ClusterJobLock 判重，手动路径无周期槽可判） */
    public Map<String, Object> refreshNow(Long dsId) {
        Map<String, Object>[] out = new Map[1];
        boolean acquired = cdcClusterLock.tryRun("ai_demo_api_source_refresh", () ->
                out[0] = refreshDatasource(dsId));
        if (!acquired) {
            throw new BusinessException("该数据源正在其他实例刷新，请稍后重试");
        }
        return out[0];
    }
    // ── 到期判断 ─────────────────────────────────────────────
    private boolean isDue(DwDatasource ds) {
        JsonNode schedule = parseSchedule(ds.getConfiguration());
        if (schedule == null) {
            return false;
        }
        String mode = schedule.path("mode").asText("");
        if (!"simple".equals(mode) && !"cron".equals(mode)) {
            return false;
        }
        // 起止窗口校验
        LocalDateTime now = LocalDateTime.now(TimeZones.CN);
        LocalDateTime start = parseTime(schedule.path("startTime").asText(null));
        LocalDateTime end = parseTime(schedule.path("endTime").asText(null));
        if (start != null && now.isBefore(start)) {
            return false;
        }
        if (end != null && now.isAfter(end)) {
            return false;
        }
        LocalDateTime last = lastRunByDs.get(ds.getId());
        if ("cron".equals(mode)) {
            return isCronDue(schedule, last, now);
        }
        // simple：每 N 分钟/小时/天 // by [GLM] CHB S3776 拆 cron/simple
        return isSimpleDue(schedule, last, now);
    }
    /** cron 模式到期判断：表达式合法且 now 已越过 last 的下一次触发点 */
    private static boolean isCronDue(JsonNode schedule, LocalDateTime last, LocalDateTime now) {
        String expr = schedule.path("cronExpression").asText("");
        if (expr.isBlank() || !CronExpression.isValidExpression(expr)) {
            return false;
        }
        if (last == null) {
            return true;
        }
        return !CronExpression.parse(expr).next(last).isAfter(now);
    }
    /** simple 间隔模式到期判断 */
    private static boolean isSimpleDue(JsonNode schedule, LocalDateTime last, LocalDateTime now) {
        long value = schedule.path("intervalValue").asLong(0);
        if (value <= 0) {
            return false;
        }
        if (last == null) {
            return true;
        }
        Duration interval = switch (schedule.path("intervalUnit").asText("minute")) {
            case "hour" -> Duration.ofHours(value);
            case "day" -> Duration.ofDays(value);
            default -> Duration.ofMinutes(value);
        };
        return last.plus(interval).isBefore(now) || last.plus(interval).isEqual(now);
    }
    private JsonNode parseSchedule(String configuration) {
        try {
            JsonNode node = objectMapper.readTree(configuration);
            JsonNode schedule = node.get("schedule");
            return (schedule != null && schedule.isObject()) ? schedule : null;
        } catch (Exception e) {
            return null;
        }
    }
    private LocalDateTime parseTime(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(text.length() > 10 ? text.substring(0, 19).replace('T', ' ') : text + " 00:00:00", TIME_FMT);
        } catch (Exception e) {
            return null;
        }
    }
    // ── 全量刷新：拉取 → 物化 Doris → 数据集路由 ──────────────
    private Map<String, Object> refreshDatasource(Long dsId) {
        Object lock = refreshLocks.computeIfAbsent(dsId, key -> new Object());
        synchronized (lock) {
            DwDatasource ds = datasourceMapper.selectById(dsId);
            if (ds == null) {
                throw new BusinessException("数据源不存在: " + dsId);
            }
            if (!"api".equals(ds.getType())) {
                throw new BusinessException("仅 API 数据源支持刷新");
            }
            JsonNode config;
            try {
                config = objectMapper.readTree(ds.getConfiguration());
            } catch (Exception e) {
                throw new BusinessException("数据源配置解析失败: " + e.getMessage());
            }
            JsonNode apiDefs = config.get("apiDefinitions");
            if (apiDefs == null || !apiDefs.isArray() || apiDefs.isEmpty()) {
                throw new BusinessException("API 数据源未配置任何数据表");
            }
            List<Map<String, Object>> tableResults = new ArrayList<>();
            for (int idx = 0; idx < apiDefs.size(); idx++) {
                String tableName = apiTableName(dsId, idx);
                try {
                    int rows = materializeTable(config, idx, tableName);
                    tableResults.add(Map.of("name", apiDefs.get(idx).path("name").asText("API_" + idx),
                            "table", tableName, "rows", rows, "success", true));
                } catch (Exception e) {
                    log.error("[ApiRefresh] 物化 {} 失败: {}", tableName, e.getMessage());
                    tableResults.add(Map.of("name", apiDefs.get(idx).path("name").asText("API_" + idx),
                            "table", tableName, "error", String.valueOf(e.getMessage()), "success", false));
                }
            }
            // 引用数据集路由到物化表
            routeDatasets(dsId);
            lastRunByDs.put(dsId, LocalDateTime.now(TimeZones.CN));
            log.info("[ApiRefresh] 数据源 {}({}) 刷新完成: {}", dsId, ds.getName(), tableResults);
            return Map.of("results", tableResults, "refreshTime", LocalDateTime.now(TimeZones.CN).format(TIME_FMT));
        }
    }
    /** 单表全量物化：拉取 → DROP/CREATE → 批量插入，返回写入行数 */
    private int materializeTable(JsonNode config, int idx, String tableName) throws Exception {
        String raw = apiProvider.fetchApiData(config.toString(), idx);
        JsonNode apiDef = config.get("apiDefinitions").get(idx);
        List<Map<String, Object>> rows = apiProvider.extractRows(raw, apiDef);
        List<ColumnSpec> columns = resolveColumns(apiDef, rows);
        if (columns.isEmpty()) {
            log.warn("[ApiRefresh] {} 无可用字段，跳过物化", tableName);
            return 0;
        }
        writeDorisTableRows(tableName, columns, rows);
        return rows.size();
    }

    /**
     * Doris 物化写表（S134 拆嵌套）：重建表 + 批量插入。
     * 标识符经 SqlIdentifier.validate 白名单校验后再拼接。
     */
    private void writeDorisTableRows(String tableName, List<ColumnSpec> columns, List<Map<String, Object>> rows) throws Exception {
        try (Connection conn = getConnection(getDorisConfig()); Statement stmt = conn.createStatement()) {
            // ADV-152：apiTableName 生成源已过 SAFE_IDENTIFIER 白名单；拼接前补公共校验器统一防线（防御生成逻辑回归）
            com.aidemo.api.warehouse.util.SqlIdentifier.validate(tableName);
            stmt.execute("DROP TABLE IF EXISTS `datahub`.`" + tableName + "`"); // NOSONAR: 标识符已过白名单校验
            stmt.execute(buildCreateSql(tableName, columns));
            if (!rows.isEmpty()) {
                insertDorisRows(conn, tableName, columns, rows);
            }
        }
    }

    /** S134 拆嵌套：批量插入 API 源数据（500 行/批） */
    private void insertDorisRows(Connection conn, String tableName, List<ColumnSpec> columns, List<Map<String, Object>> rows) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(buildInsertSql(tableName, columns))) {
            int batch = 0;
            for (Map<String, Object> row : rows) {
                addRowBatch(ps, row, columns);
                if (++batch >= 500) {
                    ps.executeBatch();
                    batch = 0;
                }
            }
            ps.executeBatch();
        }
    }

    /** S134 拆嵌套：单行入批，满 500 行先刷一批 */
    private void addRowBatch(PreparedStatement ps, Map<String, Object> row, List<ColumnSpec> columns) throws SQLException {
        for (int c = 0; c < columns.size(); c++) {
            ps.setObject(c + 1, normalize(columns.get(c), row.get(columns.get(c).name())));
        }
        ps.addBatch();
    }
    /** 把引用本数据源各 API 定义的数据集指向对应物化表（doris_sync=1） */
    private void routeDatasets(Long dsId) {
        try {
            for (DwDatasetTable table : datasetTableMapper.selectByDatasourceId(dsId)) {
                if (!"api".equalsIgnoreCase(table.getType())) {
                    continue;
                }
                int idx = resolveApiDefinitionIndex(table);
                DwDatasetTable update = new DwDatasetTable();
                update.setId(table.getId());
                update.setDorisSync(1);
                update.setDorisTable(apiTableName(dsId, idx));
                datasetTableMapper.updateById(update);
            }
        } catch (Exception e) {
            log.warn("[ApiRefresh] 数据集路由更新失败: {}", e.getMessage());
        }
    }
    /** 从数据集表 info 解析 apiDefinitionIndex；损坏时退化为 0 并留痕（等保2.0 B3-25） // by [GLM] CHB S1141 提取 */
    private int resolveApiDefinitionIndex(DwDatasetTable table) {
        try {
            JsonNode info = objectMapper.readTree(table.getInfo());
            if (info.has("apiDefinitionIndex")) {
                return info.get("apiDefinitionIndex").asInt(0);
            }
        } catch (Exception e) {
            // 【等保2.0 B3-25】info 损坏时退化为第 0 个 API 定义，路由可能指向错误的物化表，需留痕
            log.warn("数据集表 info 解析失败，按第 0 个 API 定义路由: tableId={}, error={}",
                    table.getId(), e.getMessage());
        }
        return 0;
    }
    private String apiTableName(Long dsId, int idx) {
        String name = "api_" + dsId + "_" + idx;
        if (!SAFE_IDENTIFIER.matcher(name).matches()) {
            throw new BusinessException("物化表名非法: " + name);
        }
        return name;
    }
    // ── 列解析 / DDL / 值规整 ─────────────────────────────────
    private record ColumnSpec(String name, String dorisType, Integer length, boolean primary) {}
    /** Doris 列类型常量（S1192） */
    private static final String TYPE_BIGINT = "BIGINT";
    private static final String TYPE_DOUBLE = "DOUBLE";
    private static final String TYPE_STRING = "STRING";
    /** 字段映射优先，缺省从首行数据推断 */
    private List<ColumnSpec> resolveColumns(JsonNode apiDef, List<Map<String, Object>> rows) {
        List<ColumnSpec> columns = new ArrayList<>();
        JsonNode fields = apiDef.get("fields");
        if (fields != null && fields.isArray() && !fields.isEmpty()) {
            for (JsonNode f : fields) {
                if (!f.hasNonNull("name")) {
                    continue;
                }
                String name = f.get("name").asText();
                Integer length = f.path("length").asInt(0) > 0 ? f.path("length").asInt() : null;
                columns.add(new ColumnSpec(name, mapDorisType(f.path("type").asText("varchar"), length), length,
                        f.path("primaryKey").asBoolean(false)));
            }
            return columns;
        }
        if (!rows.isEmpty()) {
            for (Map.Entry<String, Object> e : rows.get(0).entrySet()) {
                columns.add(new ColumnSpec(e.getKey(), inferDorisType(e.getValue()), null, false));
            }
        }
        return columns;
    }
    private String mapDorisType(String type, Integer length) {
        return switch (type == null ? "" : type.toLowerCase(Locale.ROOT)) {
            case "bigint", "int", "integer" -> TYPE_BIGINT;
            case "double", "float", "decimal" -> TYPE_DOUBLE;
            case "datetime", "date", "timestamp" -> "DATETIME";
            case "text" -> TYPE_STRING;
            // varchar：字段长度按字符语义（中文 UTF-8 3-4 字节），DDL 用 4 字节/字符防严格模式过滤，截断在写入层按字符执行
            default -> (length != null && length * 4L <= 65533) ? "VARCHAR(" + length * 4 + ")" : TYPE_STRING;
        };
    }
    private String inferDorisType(Object value) {
        if (value instanceof Integer || value instanceof Long) {
            return TYPE_BIGINT;
        }
        if (value instanceof Boolean) {
            return "TINYINT";
        }
        if (value instanceof Double || value instanceof Float) {
            return TYPE_DOUBLE;
        }
        return TYPE_STRING;
    }
    private String buildCreateSql(String tableName, List<ColumnSpec> columns) {
        StringBuilder sql = new StringBuilder("CREATE TABLE `datahub`.`").append(tableName).append("` (");
        for (int i = 0; i < columns.size(); i++) {
            if (i > 0) {
                sql.append(", ");
            }
            sql.append("`").append(columns.get(i).name()).append("` ").append(columns.get(i).dorisType());
        }
        // 主键标记列作 DUPLICATE KEY 排序键；否则取第一列
        String key = columns.stream().filter(ColumnSpec::primary).map(ColumnSpec::name).findFirst()
                .orElse(columns.get(0).name());
        sql.append(") ENGINE=OLAP DUPLICATE KEY(`").append(key).append("`)")
                .append(" DISTRIBUTED BY HASH(`").append(key).append("`) BUCKETS 10")
                .append(" PROPERTIES (\"replication_num\"=\"1\")");
        return sql.toString();
    }
    private String buildInsertSql(String tableName, List<ColumnSpec> columns) {
        StringBuilder sql = new StringBuilder("INSERT INTO `datahub`.`").append(tableName).append("` (");
        for (int i = 0; i < columns.size(); i++) {
            if (i > 0) {
                sql.append(", ");
            }
            sql.append("`").append(columns.get(i).name()).append("`");
        }
        sql.append(") VALUES (");
        for (int i = 0; i < columns.size(); i++) {
            if (i > 0) {
                sql.append(", ");
            }
            sql.append("?");
        }
        return sql.append(")").toString();
    }
    /** 按列类型规整 + 超长截断（字段长度在写入层生效） */
    private Object normalize(ColumnSpec column, Object value) {
        if (value == null) {
            return null;
        }
        try {
            return switch (column.dorisType()) {
                case TYPE_BIGINT -> (value instanceof Number n) ? n.longValue() : Long.parseLong(String.valueOf(value).trim());
                case TYPE_DOUBLE -> (value instanceof Number n) ? n.doubleValue() : Double.parseDouble(String.valueOf(value).trim());
                case "TINYINT" -> toTinyInt(value);
                default -> {
                    String s = String.valueOf(value);
                    yield truncateToColumnLength(s, column.length());
                }
            };
        } catch (Exception e) {
            String s = String.valueOf(value);
            return truncateToColumnLength(s, column.length());
        }
    }
    /** S1541 拆分辅助：字符串超长按列长度截断（列长未配置时原样返回） */
    private static String truncateToColumnLength(String s, Integer columnLength) {
        return (columnLength != null && s.length() > columnLength) ? s.substring(0, columnLength) : s;
    }
    /** Boolean → 1/0；其余按字符串解析为 int // by [GLM] CHB S3358 提取 */
    private static int toTinyInt(Object value) {
        if (value instanceof Boolean b) {
            return b.booleanValue() ? 1 : 0; // by [GLM] CHB S5411 装箱布尔显式拆箱
        }
        return Integer.parseInt(String.valueOf(value).trim());
    }
    private String getDorisConfig() {
        DwDatasource ds = datasourceMapper.selectById(DORIS_DATASOURCE_ID);
        if (ds == null) {
            throw new BusinessException("Doris 数据源不存在：id=" + DORIS_DATASOURCE_ID);
        }
        return ds.getConfiguration();
    }
    private Connection getConnection(String configuration) throws Exception {
        JsonNode config = objectMapper.readTree(configuration);
        String host = config.get("host").asText();
        int port = config.has("port") ? config.get("port").asInt(9030) : 9030;
        String database = config.has("database") ? config.get("database").asText() : "datahub";
        String username = config.has("username") ? config.get("username").asText() : "root";
        String password = config.has("password") ? config.get("password").asText() : "";
        // // by [GLM] CHB 补 connect/socket 超时：FE 不可达时调度线程不得无限挂起
        String url = "jdbc:mysql://" + host + ":" + port + "/" + database
                + "?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai"
                + "&connectTimeout=5000&socketTimeout=300000";
        return DriverManager.getConnection(url, username, password);
    }
}
