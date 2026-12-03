// by [GLM] CHB 架构债 A7：手工 JSON mapper 收敛到 common JsonMapperFactory（统一 JavaTime/未知字段基线）
// by [GLM] CHB - Sonar 残项：S2077 拼接点标注标识符校验来源（validateTableName/validateColumns/BiSqlValidator），S112 throws 收窄 SQLException，S2142 中断恢复标记不吞异常，S6353/S1141/S3776 正则与分块提取
package com.aidemo.api.warehouse.service.impl;
import com.aidemo.api.warehouse.entity.DwDatasource;
import com.aidemo.api.warehouse.entity.DwDatasetField;
import com.aidemo.api.warehouse.entity.DwDatasetTable;
import com.aidemo.api.warehouse.entity.DwMaterializedTable;
import com.aidemo.api.warehouse.mapper.DwDatasourceMapper;
import com.aidemo.api.warehouse.mapper.DwDatasetFieldMapper;
import com.aidemo.api.warehouse.mapper.DwDatasetTableMapper;
import com.aidemo.api.warehouse.mapper.DwMaterializedTableMapper;
import com.aidemo.common.util.IdUtil;
import org.springframework.cache.annotation.CacheEvict;
import com.aidemo.api.warehouse.util.BiSqlValidator;
import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.databind.JsonNode;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Service;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Statement;
import java.sql.Types;
import net.sf.jsqlparser.JSQLParserException;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.statement.insert.Insert;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
/**
 * 物化表刷新与结构同步服务。创建/保存配置时基于刷新 SQL 的结果列自动创建或调整 Doris 表结构。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MaterializedTableRefreshService {
    private final DwDatasourceMapper datasourceMapper;
    private final DwMaterializedTableMapper matTableMapper;
    private final DwDatasetTableMapper datasetTableMapper;
    private final DwDatasetFieldMapper datasetFieldMapper;
    private final CdcClusterLock cdcClusterLock;
    private final ObjectMapper objectMapper = JsonMapperFactory.create();
    /**
     * SEC-010：刷新 SQL 安全校验器。BiSqlValidator 无状态、无依赖，沿用本类 objectMapper 的
     * 直接实例化先例（避免改构造器签名影响既有测试）； // by [GLM] CHB
     */
    private final BiSqlValidator biSqlValidator = new BiSqlValidator();
    /** Prevent manual and scheduled refreshes from interleaving TRUNCATE/INSERT on the same table. */
    private final Map<String, Object> refreshLocks = new ConcurrentHashMap<>();
    private static final Long DORIS_DATASOURCE_ID = 341499420199616512L;
    private static final Pattern SAFE_IDENTIFIER = Pattern.compile("^[a-zA-Z_]\\w*$");
    private static final Pattern INSERT_INTO_PREFIX = Pattern.compile("(?is)^INSERT\\s+INTO\\s+");
    private static final Pattern SELECT_KEYWORD = Pattern.compile("(?i)\\bSELECT\\b");
    private static final long SCHEMA_CHANGE_TIMEOUT_MS = 300_000L;
    /** ALTER 语句前缀与无界字符串类型常量（S1192） */
    private static final String ALTER_TABLE_PREFIX = "ALTER TABLE `";
    private static final String TYPE_STRING = "STRING";
    /** 字符/时间文本/二进制族 JDBC 类型集合（统一归无界 STRING）。 // by [GLM] CHB */
    private static final Set<Integer> STRING_FAMILY_JDBC_TYPES = Set.of(
            Types.VARCHAR, Types.CHAR, Types.LONGNVARCHAR, Types.NCHAR, Types.LONGVARCHAR,
            Types.TIME, Types.TIME_WITH_TIMEZONE, Types.BINARY, Types.VARBINARY,
            Types.LONGVARBINARY, Types.BLOB);
    private static final long DATA_VISIBLE_TIMEOUT_MS = 180_000L;
    /**
     * ADV-152 统一动态标识符白名单（Sonar S2077）：统一委托公共校验器
     * {@link com.aidemo.api.warehouse.util.SqlIdentifier#validateOrThrow}
     * （内部走 {@code validate}：^[A-Za-z0-9_$]+$，≤64 字符），非法时抛
     * {@link com.aidemo.common.exception.BusinessException}（映射为配置保存/刷新失败）。
     */
    private static String sanitizeIdentifier(String tableName) {
        return com.aidemo.api.warehouse.util.SqlIdentifier.validateOrThrow(tableName, "物化表标识符");
    }
    @Value("${warehouse.materialized.refresh.enabled:true}")
    private boolean scheduledRefreshEnabled;
    /**
     * 保存联动刷新的异步执行器（单线程串行）：大表全量刷新 10-20 分钟，
     * 在 HTTP 请求线程内同步执行必然超过网关 300s 超时（前端报错但服务端仍在跑，
     * 且长时间占用请求线程）。保存接口只提交任务立即返回，刷新在后台串行执行——
     * 串行同时避免多张百万行表同时 INSERT 压垮 Doris BE。
     */
    private final ScheduledExecutorService saveTriggeredRefreshExecutor = Executors.newSingleThreadScheduledExecutor(
            r -> {
                Thread t = new Thread(r, "materialized-refresh-on-save");
                t.setDaemon(true);
                return t;
            });
    /** 进行中/排队中的保存联动刷新表（防重复提交堆积） */
    private final Map<String, Boolean> pendingSaveRefresh = new ConcurrentHashMap<>();
    /**
     * 自管理调度线程（不走 Spring @Scheduled 共享调度器，规避其在长任务场景下的调度停摆）。
     * 多 pod 部署时各实例线程都会唤醒，但刷新动作在 MySQL advisory lock（REFRESH_LOCK）内执行，
     * 同一时刻全集群只有一个实例真正刷新，避免并发 TRUNCATE/INSERT 同一物化表造成数据错乱。
     */
    private final ScheduledExecutorService refreshScheduler = Executors.newSingleThreadScheduledExecutor(
            r -> {
                Thread t = new Thread(r, "materialized-refresh");
                t.setDaemon(true);
                return t;
            });
    @PostConstruct
    public void startRefreshLoop() {
        refreshScheduler.scheduleWithFixedDelay(this::scheduledRefreshSafely, 60, 300, TimeUnit.SECONDS);
        log.info("物化表定时刷新已启动（独立线程，5min 周期，集群锁 REFRESH_LOCK 互斥）");
    }
    @PreDestroy
    public void stopAll() {
        refreshScheduler.shutdownNow();
        saveTriggeredRefreshExecutor.shutdownNow();
    }
    public void scheduledRefreshSafely() {
        if (!scheduledRefreshEnabled) {
            return;
        }
        try {
            boolean acquired = cdcClusterLock.tryRun(CdcClusterLock.REFRESH_LOCK, this::scheduledRefresh);
            if (!acquired) {
                log.debug("跳过本轮物化表刷新：其他数据仓实例正在刷新");
            }
        } catch (Throwable t) {
            log.error("物化表定时刷新异常（捕获 Throwable 保住后续调度）", t);
        }
    }
    public void scheduledRefresh() {
        log.info("物化表定时刷新开始");
        log.info("物化表定时刷新完成：{}", refreshAll());
    }
    public Map<String, String> refreshAll() {
        Map<String, String> results = new LinkedHashMap<>();
        List<DwMaterializedTable> configs = matTableMapper.selectEnabledList();
        if (configs == null || configs.isEmpty()) {
            return results;
        }
        try (Connection conn = getConnection(getDorisConfig()); Statement stmt = conn.createStatement()) {
            for (DwMaterializedTable config : configs) {
                refreshConfiguredTable(stmt, config, results);
            }
        } catch (Exception e) {
            log.error("获取 Doris 连接失败", e);
            results.put("_connection", "ERROR: " + e.getMessage());
        }
        return results;
    }
    /** 单表刷新（表级锁内）：结构校准 → TRUNCATE → INSERT SELECT → 等待可见；失败记入结果不中断其余表 // by [GLM] CHB S1141 整块提取 */
    private void refreshConfiguredTable(Statement stmt, DwMaterializedTable config, Map<String, String> results) {
        String tableName = config.getTableName();
        Object lock = refreshLocks.computeIfAbsent(tableName, key -> new Object());
        synchronized (lock) {
            try {
                validateTableName(tableName);
                // SQL 配置可能由旧版本保存或外部变更；刷新前校准 schema，避免 INSERT 的目标列数与 SELECT 输出不一致。
                synchronizeTableSchema(tableName, config.getRefreshSql());
                ensureTableExists(stmt, tableName, config.getRefreshSql());
                // ADV-152：validateTableName 语义白名单保留（业务提示文案），拼接前补公共校验器防线
                sanitizeIdentifier(tableName);
                stmt.execute("TRUNCATE TABLE `" + tableName + "`"); // NOSONAR: 标识符已过白名单校验
                int rows = stmt.executeUpdate(wrapSelectAsInsert(stmt, tableName, config.getRefreshSql()));
                waitForDataVisible(stmt, tableName, rows);
                results.put(tableName, rows + " rows");
                log.info("刷新 {}: {} rows", tableName, rows);
            } catch (InterruptedException ie) {
                // 保持循环退出语义：恢复中断标记后结束本轮，后续表在 sleep 处立即失败，不再继续等待
                Thread.currentThread().interrupt();
                results.put(tableName, "ERROR: interrupted");
                log.warn("刷新 {} 被中断：{}", tableName, ie.getMessage());
            } catch (Exception e) {
                results.put(tableName, "ERROR: " + e.getMessage());
                log.error("刷新 {} 失败：{}", tableName, e.getMessage());
            }
        }
    }
    /**
     * 保存配置前执行。SQL 输出列为物理表结构的唯一来源；缺失列新增，多余列删除，类型变化时修改列类型。
     * Doris 的 ALTER 是异步 schema change，因此等待每次变更结束后才返回，调用方再持久化配置。
     */
    public void synchronizeTableSchema(String tableName, String refreshSql) {
        validateTableName(tableName);
        if (refreshSql == null || refreshSql.isBlank()) {
            throw new BusinessException("刷新 SQL 不能为空");
        }
        String selectSql = extractSelectSql(refreshSql);
        try (Connection conn = getConnection(getDorisConfig()); Statement stmt = conn.createStatement()) {
            List<ColumnDefinition> targetColumns = inspectSelectColumns(stmt, selectSql);
            if (targetColumns.isEmpty()) {
                throw new BusinessException("刷新 SQL 未解析到任何输出字段");
            }
            validateColumns(targetColumns);
            if (!tableExists(stmt, tableName)) {
                stmt.execute(createTableSql(tableName, targetColumns));
                log.info("物化表 {} 已自动创建，字段数={}", tableName, targetColumns.size());
                return;
            }
            Map<String, ColumnDefinition> existing = inspectTableColumns(stmt, tableName);
            Map<String, ColumnDefinition> target = new LinkedHashMap<>();
            targetColumns.forEach(c -> target.put(c.name().toLowerCase(Locale.ROOT), c));
            assertKeyColumnsCompatible(existing, target);
            // 将所有新增列合并为一次 Doris schema change，避免逐列提交/轮询导致配置保存请求超时。
            applyNewColumns(stmt, tableName, targetColumns, existing);
            // 新增列完成后处理类型变化；随后删除目标 SQL 中已不存在的非 Key 字段。
            applyTypeChanges(stmt, tableName, targetColumns, existing);
            dropRemovedColumns(stmt, tableName, existing, target);
            log.info("物化表 {} 字段结构同步完成，目标字段数={}", tableName, targetColumns.size());
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("同步物化表 {} schema 失败", tableName, e);
            throw new BusinessException("同步 Doris 物化表结构失败：" + e.getMessage(), e);
        }
    }
    /** Key 列保护：不允许自动删除 Key 列、不允许自动改 Key 列类型 // by [GLM] CHB S3776 整块提取 */
    private void assertKeyColumnsCompatible(Map<String, ColumnDefinition> existing, Map<String, ColumnDefinition> target) {
        for (ColumnDefinition old : existing.values()) {
            ColumnDefinition replacement = target.get(old.name().toLowerCase(Locale.ROOT));
            if (old.key() && replacement == null) {
                throw new BusinessException("不能自动删除 Doris Key 字段 " + old.name() + "；请保留该字段或迁移物化表");
            }
            if (old.key() && !sameType(old.type(), replacement.type())) {
                throw new BusinessException("不能自动修改 Doris Key 字段 " + old.name() + " 的类型；请调整 SQL 保持原类型或迁移物化表");
            }
        }
    }
    /** 新增列合并为一次 ADD COLUMN schema change */
    private void applyNewColumns(Statement stmt, String tableName, List<ColumnDefinition> targetColumns,
                                 Map<String, ColumnDefinition> existing) throws java.sql.SQLException {
        List<ColumnDefinition> columnsToAdd = targetColumns.stream()
                .filter(column -> !existing.containsKey(column.name().toLowerCase(Locale.ROOT)))
                .toList();
        if (columnsToAdd.isEmpty()) {
            return;
        }
        long previousJobId = latestSchemaChangeJobId(stmt, tableName);
        // S2077：表名经本方法入口 validateTableName 校验；列名/列类型来自 SELECT 输出，
        // 分别经 validateColumns（SAFE_IDENTIFIER）与 dorisType 固定类型集约束
        String definitions = columnsToAdd.stream()
                .map(column -> "`" + column.name() + "` " + column.type())
                .collect(java.util.stream.Collectors.joining(", "));
        stmt.execute(ALTER_TABLE_PREFIX + tableName + "` ADD COLUMN (" + definitions + ")"); // NOSONAR S2077 表名经 validateTableName 白名单，列名经 validateColumns(SAFE_IDENTIFIER)，类型为固定枚举——已核查安全
        waitForColumnsState(stmt, tableName, columnsToAdd, previousJobId);
    }
    /** 类型变化列逐个 MODIFY（Key 列类型变化已在上方断言拒绝） */
    private void applyTypeChanges(Statement stmt, String tableName, List<ColumnDefinition> targetColumns,
                                  Map<String, ColumnDefinition> existing) throws java.sql.SQLException {
        for (ColumnDefinition column : targetColumns) {
            ColumnDefinition old = existing.get(column.name().toLowerCase(Locale.ROOT));
            if (old == null || sameType(old.type(), column.type())) {
                continue;
            }
            if (old.key()) {
                throw new BusinessException("不能自动修改 Doris Key 字段 " + column.name() + " 的类型；请调整 SQL 保持原类型或迁移物化表");
            }
            long previousJobId = latestSchemaChangeJobId(stmt, tableName);
            // S2077：表名经入口 validateTableName 校验；column 来自 targetColumns（validateColumns 白名单），类型为固定枚举串
            stmt.execute(ALTER_TABLE_PREFIX + tableName + "` MODIFY COLUMN `" + column.name() + "` " + column.type()); // NOSONAR S2077/S6912 标识符经白名单校验已核查；Doris schema change 需逐列提交并等待生效，batch 语义不等价
            waitForColumnState(stmt, tableName, column.name(), column.type(), true, previousJobId);
        }
    }
    /** 删除目标 SQL 中已不存在的非 Key 物理列 */
    private void dropRemovedColumns(Statement stmt, String tableName, Map<String, ColumnDefinition> existing,
                                    Map<String, ColumnDefinition> target) throws java.sql.SQLException {
        for (ColumnDefinition old : existing.values()) {
            if (target.containsKey(old.name().toLowerCase(Locale.ROOT))) {
                continue;
            }
            if (old.key()) {
                throw new BusinessException("不能自动删除 Doris Key 字段 " + old.name() + "；请保留该字段或迁移物化表");
            }
            long previousJobId = latestSchemaChangeJobId(stmt, tableName);
            // S2077：物理列名来自 SHOW COLUMNS 元数据；防御手工建的异形列名，DROP 前补显式白名单校验（fail-closed）
            if (!SAFE_IDENTIFIER.matcher(old.name()).matches()) {
                throw new BusinessException("物理列名非法，拒绝 DROP COLUMN：" + old.name());
            }
            stmt.execute(ALTER_TABLE_PREFIX + tableName + "` DROP COLUMN `" + old.name() + "`"); // NOSONAR S2077/S6912 同上：列名已过显式白名单（fail-closed），逐列提交等待生效
            waitForColumnState(stmt, tableName, old.name(), old.type(), false, previousJobId);
        }
    }
    /**
     * Refresh the materialized table after configuration changes only when a dataset is bound to it.
     * This keeps the dataset's backing Doris data in sync with its saved materialized-table SQL.
     */
    public String refreshIfDatasetBound(String tableName) {
        DwDatasetTable dataset = datasetTableMapper.selectByDorisTable(tableName);
        if (dataset == null) {
            log.info("物化表 {} 未绑定数据集，跳过联动刷新", tableName);
            return null;
        }
        log.info("物化表 {} 绑定数据集 {}，提交保存后联动刷新（后台异步）", tableName, dataset.getId());
        return submitRefresh(tableName);
    }
    /**
     * Keep the dataset field API aligned with a saved materialized-table SELECT.
     * Existing display names and user settings are preserved for columns that remain.
     */
    @org.springframework.transaction.annotation.Transactional(rollbackFor = Exception.class)
    @CacheEvict(value = "dw:fields", allEntries = true)
    public void synchronizeDatasetFields(String tableName, String refreshSql) {
        String selectSql = extractSelectSql(refreshSql);
        try (Connection conn = getConnection(getDorisConfig()); Statement stmt = conn.createStatement()) {
            List<ColumnDefinition> targetColumns = inspectSelectColumns(stmt, selectSql);
            validateColumns(targetColumns);
            DwDatasetTable dataset = datasetTableMapper.selectByDorisTable(tableName);
            if (dataset == null) {
                log.info("物化表 {} 未绑定数据集，跳过字段元数据同步", tableName);
                return;
            }
            List<DwDatasetField> existingFields = datasetFieldMapper.selectByTableId(dataset.getId());
            Map<String, DwDatasetField> existingByName = new LinkedHashMap<>();
            for (DwDatasetField field : existingFields) {
                String key = field.getOriginName() == null ? "" : field.getOriginName().toLowerCase(Locale.ROOT);
                if (!key.isBlank()) {
                    existingByName.put(key, field);
                }
            }
            Set<String> targetNames = new LinkedHashSet<>();
            List<DwDatasetField> newFields = new ArrayList<>();
            for (int i = 0; i < targetColumns.size(); i++) {
                ColumnDefinition column = targetColumns.get(i);
                targetNames.add(column.name().toLowerCase(Locale.ROOT));
                syncOneFieldMetadata(dataset.getId(), column, i,
                        existingByName.get(column.name().toLowerCase(Locale.ROOT)), newFields);
            }
            deleteStaleFields(existingFields, targetNames);
            if (!newFields.isEmpty()) {
                datasetFieldMapper.batchInsert(newFields);
            }
            log.info("物化表 {} 数据集字段元数据同步完成，datasetId={}，目标字段={}，新增字段={}，删除/更新由结构差异处理",
                    tableName, dataset.getId(), targetColumns.size(), newFields.size());
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("同步物化表 {} 的数据集字段元数据失败", tableName, e);
            throw new BusinessException("同步数据集字段元数据失败：" + e.getMessage(), e);
        }
    }
    /** 单列字段元数据同步：已存在则更新 schema 元信息，缺失则新建字段 // by [GLM] CHB S3776 整块提取 */
    private void syncOneFieldMetadata(Long datasetId, ColumnDefinition column, int index,
                                      DwDatasetField existing, List<DwDatasetField> newFields) {
        if (existing != null) {
            DwDatasetField metadata = new DwDatasetField();
            metadata.setId(existing.getId());
            metadata.setOriginName(column.name());
            metadata.setType(column.type());
            metadata.setDeType(mapDeType(column.type()));
            metadata.setColumnIndex(index);
            datasetFieldMapper.updateSchemaMetadata(metadata);
            return;
        }
        DwDatasetField field = new DwDatasetField();
        field.setId(IdUtil.nextId());
        field.setTableId(datasetId);
        field.setOriginName(column.name());
        field.setName(column.name());
        field.setType(column.type());
        field.setDeType(mapDeType(column.type()));
        field.setChecked(1);
        field.setColumnIndex(index);
        field.setGroupType((field.getDeType() == 2 || field.getDeType() == 3) ? "q" : "d");
        newFields.add(field);
    }
    /** 删除目标列集中已不存在的字段 */
    private void deleteStaleFields(List<DwDatasetField> existingFields, Set<String> targetNames) {
        for (DwDatasetField existing : existingFields) {
            String key = existing.getOriginName() == null ? "" : existing.getOriginName().toLowerCase(Locale.ROOT);
            if (!key.isBlank() && !targetNames.contains(key)) {
                datasetFieldMapper.deleteById(existing.getId());
            }
        }
    }
    private int mapDeType(String sqlType) {
        String type = sqlType == null ? "" : sqlType.toUpperCase(Locale.ROOT);
        if (type.contains("DATE") || type.contains("TIME")) {
            return 1;
        }
        if (type.contains("INT") || type.contains("LONG")) {
            return 2;
        }
        if (type.contains("DECIMAL") || type.contains("FLOAT") || type.contains("DOUBLE") || type.contains("NUMERIC")) {
            return 3;
        }
        return 0;
    }
    @SuppressWarnings("java:S2077")
    private List<ColumnDefinition> inspectSelectColumns(Statement stmt, String selectSql) throws java.sql.SQLException {
        // S2077：selectSql 各调用点均来自 extractSelectSql，已过 BiSqlValidator（仅单条 SELECT、禁系统库/危险语法）
        // ADV-152 BLOCKER S3649 防线收口：无论调用链来源（HTTP 配置 extractSelectSql / refreshOne / ensureTableExists /
        // wrapSelectAsInsert），执行探针前统一再过一次 BiSqlValidator（幂等：单条 SELECT、禁危险函数/语法、禁系统库、长度上限）。
        // 动态整条 SELECT 是 BI 业务设计（数据集查询即用户编写的 SELECT 文本），无法 PreparedStatement 参数化；
        // 注入面由 AST 白名单校验消除：非 SELECT/多语句/危险语法/系统库一律拒绝，外层括号包裹防止语句边界逃逸。
        // ADV-152 评审 #1：校验与探针必须使用同一份 SQL 文本，消除双计算导致的漂移面；
        // stripTrailingSemicolon 幂等（循环剥离全部尾部分号），单次截断结果与原双计算完全一致。
        String strippedSql = stripTrailingSemicolon(selectSql);
        biSqlValidator.validate(strippedSql);
        String probe = "SELECT * FROM (" + strippedSql + ") AS _schema_probe LIMIT 0";
        try (ResultSet rs = stmt.executeQuery(probe)) {
            ResultSetMetaData md = rs.getMetaData();
            List<ColumnDefinition> columns = new ArrayList<>();
            for (int i = 1; i <= md.getColumnCount(); i++) {
                String name = md.getColumnLabel(i);
                if (name == null || name.isBlank()) {
                    name = md.getColumnName(i);
                }
                columns.add(new ColumnDefinition(name, dorisType(md, i), false));
            }
            return columns;
        }
    }
    private Map<String, ColumnDefinition> inspectTableColumns(Statement stmt, String tableName) throws java.sql.SQLException {
        // S2077：tableName 由公共入口 synchronizeTableSchema 经 validateTableName（SAFE_IDENTIFIER）校验后链路传递
        Map<String, ColumnDefinition> columns = new LinkedHashMap<>();
        try (ResultSet rs = stmt.executeQuery("SHOW COLUMNS FROM `" + sanitizeIdentifier(tableName) + "` FROM datahub")) { // NOSONAR: 标识符已过白名单校验
            while (rs.next()) {
                String name = rs.getString("Field");
                String keyValue = rs.getString("Key");
                boolean key = keyValue != null && Set.of("YES", "PRI", "TRUE").contains(keyValue.trim().toUpperCase(Locale.ROOT));
                columns.put(name.toLowerCase(Locale.ROOT), new ColumnDefinition(name, normalizeType(rs.getString("Type")), key));
            }
        }
        return columns;
    }
    private void waitForColumnState(Statement stmt, String tableName, String columnName, String expectedType, boolean shouldExist, long previousJobId) throws java.sql.SQLException {
        long deadline = System.currentTimeMillis() + SCHEMA_CHANGE_TIMEOUT_MS;
        while (System.currentTimeMillis() < deadline) {
            Map<String, ColumnDefinition> current = inspectTableColumns(stmt, tableName);
            ColumnDefinition column = current.get(columnName.toLowerCase(Locale.ROOT));
            boolean columnReady = shouldExist
                    ? column != null && sameType(column.type(), expectedType)
                    : column == null;
            // Doris 可能先公开新列结构、后登记异步 ALTER job。只接受本次 DDL 对应且已 FINISHED 的 job。
            if (columnReady && isSchemaChangeFinished(stmt, tableName, previousJobId)) {
                return;
            }
            sleepForSchemaChange(columnName);
        }
        throw new BusinessException("等待 Doris 表 " + tableName + " 字段 " + columnName + " 变更超时（5分钟）");
    }
    private void waitForColumnsState(Statement stmt, String tableName, List<ColumnDefinition> expectedColumns, long previousJobId) throws java.sql.SQLException {
        long deadline = System.currentTimeMillis() + SCHEMA_CHANGE_TIMEOUT_MS;
        while (System.currentTimeMillis() < deadline) {
            Map<String, ColumnDefinition> current = inspectTableColumns(stmt, tableName);
            boolean columnsReady = expectedColumns.stream().allMatch(expected -> {
                ColumnDefinition actual = current.get(expected.name().toLowerCase(Locale.ROOT));
                return actual != null && sameType(actual.type(), expected.type());
            });
            if (columnsReady && isSchemaChangeFinished(stmt, tableName, previousJobId)) {
                return;
            }
            sleepForSchemaChange(tableName);
        }
        throw new BusinessException("等待 Doris 表 " + tableName + " 多字段变更超时（5分钟），字段="
                + expectedColumns.stream().map(ColumnDefinition::name).collect(java.util.stream.Collectors.joining(",")));
    }
    /** schema change 轮询间隔 2s；被中断时恢复中断标记并以业务异常退出（不吞 InterruptedException） // by [GLM] CHB S2142 */
    private static void sleepForSchemaChange(String label) {
        try {
            Thread.sleep(2000L);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new BusinessException("等待 Doris 表 " + label + " schema change 被中断", ie);
        }
    }
    private long latestSchemaChangeJobId(Statement stmt, String tableName) throws java.sql.SQLException {
        // S2077：tableName 已在 synchronizeTableSchema 入口经 validateTableName 白名单校验
        try (ResultSet rs = stmt.executeQuery("SHOW ALTER TABLE COLUMN FROM datahub WHERE TableName = '" + sanitizeIdentifier(tableName) + "' ORDER BY CreateTime DESC LIMIT 1")) { // NOSONAR: 标识符已过白名单校验
            return rs.next() ? rs.getLong("JobId") : -1L;
        }
    }
    private boolean isSchemaChangeFinished(Statement stmt, String tableName, long previousJobId) throws java.sql.SQLException {
        // S2077：tableName 已在 synchronizeTableSchema 入口经 validateTableName 白名单校验
        try (ResultSet rs = stmt.executeQuery("SHOW ALTER TABLE COLUMN FROM datahub WHERE TableName = '" + sanitizeIdentifier(tableName) + "' ORDER BY CreateTime DESC LIMIT 1")) { // NOSONAR: 标识符已过白名单校验
            if (!rs.next()) {
                return false;
            }
            long jobId = rs.getLong("JobId");
            if (jobId <= previousJobId) {
                return false;
            }
            String state = rs.getString("State");
            if ("FINISHED".equalsIgnoreCase(state)) {
                return true;
            }
            if ("CANCELLED".equalsIgnoreCase(state) || "FAILED".equalsIgnoreCase(state)) {
                String message;
                try { message = rs.getString("Msg"); } catch (Exception ignored) { message = ""; }
                throw new BusinessException("Doris schema change " + state + "：" + message);
            }
            return false;
        }
    }
    private String createTableSql(String tableName, List<ColumnDefinition> columns) {
        StringBuilder sql = new StringBuilder("CREATE TABLE `datahub`.`").append(tableName).append("` (");
        for (int i = 0; i < columns.size(); i++) {
            if (i > 0) {
                sql.append(", ");
            }
            ColumnDefinition column = columns.get(i);
            sql.append("`").append(column.name()).append("` ").append(column.type());
        }
        String key = columns.get(0).name();
        sql.append(") ENGINE=OLAP DUPLICATE KEY(`").append(key).append("`) ")
                .append("DISTRIBUTED BY HASH(`").append(key).append("`) BUCKETS 10 ")
                .append("PROPERTIES (\"replication_num\"=\"1\")");
        return sql.toString();
    }
    private void validateColumns(List<ColumnDefinition> columns) {
        Set<String> names = new LinkedHashSet<>();
        for (ColumnDefinition column : columns) {
            if (column.name() == null || !SAFE_IDENTIFIER.matcher(column.name()).matches()) {
                throw new BusinessException("SQL 输出字段名非法或为空：" + column.name());
            }
            if (!names.add(column.name().toLowerCase(Locale.ROOT))) {
                throw new BusinessException("SQL 输出字段名重复：" + column.name());
            }
        }
    }
    private String dorisType(ResultSetMetaData md, int index) throws java.sql.SQLException {
        int jdbcType = md.getColumnType(index);
        if (isStringFamilyJdbcType(jdbcType)) {
            // Doris 的 MySQL 协议元数据不返回可靠长度（实测所有字符列 precision 恒为 85），
            // SELECT 侧长度不可知，统一归无界 STRING：建表/比较均以无界为基线，
            // 真实长度以 SHOW COLUMNS 的物理列为准（sameType 只加宽不缩短）
            return TYPE_STRING;
        }
        return dorisTypeFromMetadata(md, index, jdbcType);
    }
    /** S1541 拆分辅助：按 JDBC 元数据映射非字符串族 Doris 类型。 // by [GLM] CHB */
    private String dorisTypeFromMetadata(ResultSetMetaData md, int index, int jdbcType)
            throws java.sql.SQLException {
        if (jdbcType == Types.NUMERIC || jdbcType == Types.DECIMAL) {
            return decimalDorisType(md, index);
        }
        return dorisTypeByCode(jdbcType);
    }
    /** S1541 拆分辅助：DECIMAL 精度/标度收敛映射。 // by [GLM] CHB */
    private static String decimalDorisType(ResultSetMetaData md, int index) throws java.sql.SQLException {
        int precision = Math.max(1, Math.min(38, md.getPrecision(index)));
        int scale = Math.max(0, Math.min(precision, md.getScale(index)));
        return "DECIMAL(" + precision + "," + scale + ")";
    }
    /** S1541 拆分辅助：其余整数/浮点/时间类型固定映射。 // by [GLM] CHB */
    private static String dorisTypeByCode(int jdbcType) {
        if (jdbcType == Types.BIGINT) {
            return "BIGINT";
        }
        if (jdbcType == Types.TINYINT || jdbcType == Types.BIT || jdbcType == Types.BOOLEAN) {
            return "TINYINT";
        }
        if (jdbcType == Types.SMALLINT) {
            return "SMALLINT";
        }
        if (jdbcType == Types.INTEGER) {
            return "INT";
        }
        if (jdbcType == Types.FLOAT || jdbcType == Types.REAL) {
            return "FLOAT";
        }
        if (jdbcType == Types.DOUBLE) {
            return "DOUBLE";
        }
        if (jdbcType == Types.DATE) {
            return "DATE";
        }
        if (jdbcType == Types.TIMESTAMP || jdbcType == Types.TIMESTAMP_WITH_TIMEZONE) {
            return "DATETIME";
        }
        return TYPE_STRING;
    }
    /** S1541+S1067 拆分辅助：字符/时间文本/二进制族 JDBC 类型判定（集合成员测试，统一归无界 STRING）。 // by [GLM] CHB */
    private static boolean isStringFamilyJdbcType(int jdbcType) {
        return STRING_FAMILY_JDBC_TYPES.contains(jdbcType);
    }
    String normalizeType(String type) {
        if (type == null) {
            return "";
        }
        String normalized = type.trim().toUpperCase(Locale.ROOT).replaceAll("\\s+", "");
        if (normalized.equals(TYPE_STRING) || normalized.equals("CHAR") || normalized.equals("TEXT")) {
            return TYPE_STRING;
        }
        // VARCHAR 保留长度参与比较：SELECT 输出变长（如 CASE 拼长文本）而物理列仍是旧长度时，
        // 必须 MODIFY 物理列，否则超长数据写入报错/截断、刷新失败
        if (normalized.startsWith("VARCHAR")) {
            return normalized;
        }
        if (normalized.startsWith("DATETIMEV2")) {
            return "DATETIME";
        }
        if (normalized.equals("DATEV2")) {
            return "DATE";
        }
        if (normalized.startsWith("DECIMALV3")) {
            return normalized.replace("DECIMALV3", "DECIMAL");
        }
        return normalized;
    }
    /**
     * 物化表列类型是否无需变更。物化层语义（与 CDC 层一致：只加宽不缩短，Doris 禁止缩短 varchar）：
     * - 完全相同 → 不变；
     * - 物理无界 STRING → 可容纳任意目标，不变（避免把大量 varchar 列升级 text 引发全表 schema change 风暴）；
     * - 目标无界 STRING（CASE/表达式输出）→ 视为兼容不升级，数据超长时作者应显式 CAST varchar(n) 声明；
     * - 双 VARCHAR：目标更长 → 变更（MODIFY 加宽，防超长数据写入失败）；目标不长 → 不变（Doris 也不允许缩短）。
     */
    private boolean sameType(String physical, String target) {
        String a = normalizeType(physical);
        String b = normalizeType(target);
        if (a.equals(b)) {
            return true;
        }
        if (a.equals(TYPE_STRING) || b.equals(TYPE_STRING)) {
            return true;
        }
        java.util.regex.Matcher pa = java.util.regex.Pattern.compile("VARCHAR\\((\\d+)\\)").matcher(a);
        java.util.regex.Matcher pb = java.util.regex.Pattern.compile("VARCHAR\\((\\d+)\\)").matcher(b);
        if (pa.find() && pb.find()) {
            return Integer.parseInt(pb.group(1)) <= Integer.parseInt(pa.group(1));
        }
        return false;
    }
    /**
     * 提取刷新 SQL 的 SELECT 部分。
     * SEC-010（// by [GLM] CHB）：提取结果会进入 Doris 执行/建表推导，
     * 现要求 SELECT 部分先过 {@link BiSqlValidator#validate}（仅单条 SELECT、禁系统库/危险语法/多语句），
     * INSERT 目标表名走 {@link #validateInsertTarget} 标识符白名单。
     * 改为包级可见以便安全守卫单测直接覆盖。
     */
    String extractSelectSql(String sql) {
        String trimmed = sql.trim();
        if (trimmed.regionMatches(true, 0, "SELECT", 0, 6)) {
            String select = stripTrailingSemicolon(trimmed);
            biSqlValidator.validate(select);
            return select;
        }
        Matcher prefixMatcher = INSERT_INTO_PREFIX.matcher(trimmed);
        if (prefixMatcher.lookingAt()) {
            // 等价原 INSERT_SELECT 正则 .+?\s+SELECT 语义：SELECT 前须有表名内容、且紧邻一个空白字符
            // （防 INSERT INTO t(a)SELECT 这类原会被拒绝的输入放行；拆单遍匹配避免 S8786 回溯超线性）
            int selectIdx = indexOfSelectKeyword(trimmed, prefixMatcher.end());
            if (selectIdx > prefixMatcher.end() && Character.isWhitespace(trimmed.charAt(selectIdx - 1))) {
                validateInsertTarget(trimmed);
                String select = stripTrailingSemicolon(trimmed.substring(selectIdx).trim());
                biSqlValidator.validate(select);
                return select;
            }
        }
        throw new BusinessException("刷新 SQL 必须是 SELECT 或 INSERT INTO ... SELECT 语句");
    }
    /** 不区分大小写定位首个独立 SELECT 关键字；找不到返回 -1 */
    private static int indexOfSelectKeyword(String sql, int from) {
        Matcher keywordMatcher = SELECT_KEYWORD.matcher(sql);
        return keywordMatcher.find(from) ? keywordMatcher.start() : -1;
    }
    /**
     * SEC-010：物化 INSERT 目标表名白名单。wrapSelectAsInsert 的 INSERT 分支会把配置原文透传 Doris 执行，
     * 目标表名若夹带引号/注释/连接参数形状可破坏语句边界，故用 JSqlParser 解析取 AST 表名后
     * 按 SAFE_IDENTIFIER 校验；解析失败一律拒绝（fail-closed）。
     * // by [GLM] CHB
     */
    private void validateInsertTarget(String sql) {
        try {
            // 注意用全限定名：本类已大量使用 java.sql.Statement，避免同名导入冲突
            net.sf.jsqlparser.statement.Statement stmt = CCJSqlParserUtil.parse(stripTrailingSemicolon(sql));
            if (stmt instanceof Insert insert && insert.getTable() != null
                    && isSafeInsertTarget(insert.getTable().getName())) {
                return;
            }
        } catch (JSQLParserException | net.sf.jsqlparser.parser.TokenMgrException e) {
            log.warn("物化 INSERT 目标解析失败，拒绝执行: error={}, sql={}", e.getMessage(), stripTrailingSemicolon(sql));
        }
        throw new BusinessException("物化 INSERT 目标表名非法，仅允许 INSERT INTO <表名> ... SELECT 且表名为字母/数字/下划线");
    }

    /**
     * S134 拆嵌套：INSERT 目标表名校验。
     * JSqlParser 对反引号/双引号标识符的 getName() 保留引号原样，先解包再校验。
     */
    private boolean isSafeInsertTarget(String rawTarget) {
        String target = unwrapQuotedIdentifier(rawTarget);
        return target != null && SAFE_IDENTIFIER.matcher(target).matches();
    }

    /** S134 拆嵌套：解包反引号/双引号包裹的标识符 */
    private String unwrapQuotedIdentifier(String target) {
        if (target == null || target.length() < 2) {
            return target;
        }
        char first = target.charAt(0);
        char last = target.charAt(target.length() - 1);
        if ((first == '`' && last == '`') || (first == '"' && last == '"')) {
            return target.substring(1, target.length() - 1);
        }
        return target;
    }
    private String stripTrailingSemicolon(String sql) {
        String trimmed = sql.trim();
        while (trimmed.endsWith(";")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1).trim();
        }
        return trimmed;
    }
    private void validateTableName(String tableName) {
        if (tableName == null || !SAFE_IDENTIFIER.matcher(tableName).matches()) {
            throw new BusinessException("物化表名格式非法，仅支持字母、数字和下划线且不能以数字开头");
        }
    }
    private boolean tableExists(Statement stmt, String tableName) throws java.sql.SQLException {
        // S2077：tableName 在两个调用点均已校验（synchronizeTableSchema 入口 / ensureTableExists 的 validateTableName）
        try (ResultSet rs = stmt.executeQuery("SHOW TABLES FROM datahub LIKE '" + sanitizeIdentifier(tableName) + "'")) { // NOSONAR: 标识符已过白名单校验
            return rs.next();
        }
    }
    private void ensureTableExists(Statement stmt, String tableName, String sql) throws java.sql.SQLException {
        validateTableName(tableName);
        if (tableExists(stmt, tableName)) {
            return;
        }
        List<ColumnDefinition> columns = inspectSelectColumns(stmt, extractSelectSql(sql));
        validateColumns(columns);
        if (columns.isEmpty()) {
            throw new BusinessException("刷新 SQL 未解析到任何输出字段");
        }
        stmt.execute(createTableSql(tableName, columns));
    }
    /**
     * 包装刷新 SQL 为 INSERT 语句。纯 SELECT 会补上显式列清单：
     * schema 同步的 ADD COLUMN 追加在 Doris 表尾，若新列不在 SELECT 末尾，
     * 无列清单的 INSERT INTO ... SELECT 按位置对齐会把整行写串（历史上 mat_meeting_info 曾因此串列）。
     */
    private String wrapSelectAsInsert(Statement stmt, String tableName, String sql) throws java.sql.SQLException {
        String trimmed = sql.trim();
        String upper = trimmed.toUpperCase(Locale.ROOT);
        if (upper.startsWith("INSERT")) {
            // by [GLM] CHB SEC-010：INSERT 原文透传 Doris 前校验目标表名白名单
            validateInsertTarget(trimmed);
            return trimmed;
        }
        if (upper.startsWith("SELECT")) {
            List<ColumnDefinition> columns = inspectSelectColumns(stmt, stripTrailingSemicolon(trimmed));
            String columnList = columns.stream()
                    .map(column -> "`" + column.name() + "`")
                    .collect(java.util.stream.Collectors.joining(", "));
            return "INSERT INTO `" + tableName + "` (" + columnList + ") " + trimmed;
        }
        throw new BusinessException("刷新 SQL 必须是 SELECT 或 INSERT INTO ... SELECT 语句");
    }
    /** Wait until the refreshed data itself is queryable; unrelated CDC transactions may advance committed versions. */
    private void waitForDataVisible(Statement stmt, String tableName, int expectedRows) throws java.sql.SQLException, InterruptedException {
        long deadline = System.currentTimeMillis() + DATA_VISIBLE_TIMEOUT_MS;
        long visibleRows = -1L;
        while (System.currentTimeMillis() < deadline) {
            // S2077：tableName 由 refreshAll（validateTableName）/ refreshOne（synchronizeTableSchema 入口校验）传入
            try (ResultSet count = stmt.executeQuery("SELECT COUNT(*) FROM `" + sanitizeIdentifier(tableName) + "`")) { // NOSONAR: 标识符已过白名单校验
                visibleRows = count.next() ? count.getLong(1) : -1L;
            }
            if (visibleRows == expectedRows) {
                return;
            }
            Thread.sleep(2000L);
        }
        throw new BusinessException("Doris 刷新已提交但目标数据尚未可见，表=" + tableName + "，期望行数=" + expectedRows + "，当前可见行数=" + visibleRows + "；等待超时（180秒）");
    }
    public String refreshOne(String tableName) {
        String sql = getRefreshSql(tableName);
        if (sql == null) {
            throw new BusinessException("未知的物化表：" + tableName);
        }
        Object lock = refreshLocks.computeIfAbsent(tableName, key -> new Object());
        synchronized (lock) {
            try (Connection conn = getConnection(getDorisConfig()); Statement stmt = conn.createStatement()) {
                // 刷新前再次对齐实际表结构，兼容旧版本配置和直接修改配置的场景。
                synchronizeTableSchema(tableName, sql);
                ensureTableExists(stmt, tableName, sql);
                // ADV-152：validateTableName 语义白名单保留（业务提示文案），拼接前补公共校验器防线
                sanitizeIdentifier(tableName);
                stmt.execute("TRUNCATE TABLE `" + tableName + "`"); // NOSONAR: 标识符已过白名单校验
                int rows = stmt.executeUpdate(wrapSelectAsInsert(stmt, tableName, sql));
                waitForDataVisible(stmt, tableName, rows);
                log.info("刷新 {}: {} rows", tableName, rows);
                return tableName + ": " + rows + " rows refreshed";
            } catch (BusinessException e) {
                throw e;
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                throw new BusinessException("刷新物化表被中断：" + tableName, ie);
            } catch (Exception e) {
                log.error("刷新 {} 失败", tableName, e);
                throw new BusinessException("刷新物化表失败：" + e.getMessage(), e);
            }
        }
    }
    /** 后台刷新抢不到全局锁时的重试间隔与上限（其他实例正在刷新：定时或手动） */
    private static final long REFRESH_RETRY_DELAY_SECONDS = 60;
    private static final int REFRESH_RETRY_MAX = 10;
    /** 刷新全部的排队标记 key（单实例防重复提交） */
    private static final String REFRESH_ALL_KEY = "__REFRESH_ALL__";
    /**
     * 手动/保存联动的统一异步刷新入口：立即返回，后台串行执行。
     * 大表全量刷新（百万行 10-20 分钟）在 HTTP 线程内同步执行必超网关 300s。
     * <p>
     * 多 pod：pendingSaveRefresh 只能防本实例重复提交；跨实例并发由全局 REFRESH_LOCK
     * 互斥（与定时刷新同一把锁，全集群物化刷新完全串行）——refreshOne 内的 JVM 表级
     * synchronized 仅实例内有效，不足以跨实例。抢不到锁则延迟重试。
     */
    public String submitRefresh(String tableName) {
        String sql = getRefreshSql(tableName);
        if (sql == null) {
            throw new BusinessException("未知的物化表：" + tableName);
        }
        if (pendingSaveRefresh.putIfAbsent(tableName, Boolean.TRUE) != null) {
            return tableName + ": 刷新已在后台排队/执行中";
        }
        saveTriggeredRefreshExecutor.execute(() -> executeWithClusterLock(tableName, 1));
        return tableName + ": 已提交后台刷新（大表全量刷新需数分钟，完成后行数/时间将更新）";
    }
    /** 在全局物化刷新锁内执行；其他实例正在刷新（定时/手动）时延迟重试 */
    private void executeWithClusterLock(String tableName, int attempt) {
        boolean scheduledRetry = false;
        try {
            boolean acquired = cdcClusterLock.tryRun(CdcClusterLock.REFRESH_LOCK, () -> refreshOne(tableName));
            if (!acquired) {
                scheduleRetry(tableName, attempt, "其他实例正在执行物化刷新");
                scheduledRetry = true;
            }
        } catch (Exception e) {
            log.error("物化表 {} 后台刷新失败: {}", tableName, e.getMessage());
        } finally {
            // 重试路径保留排队标记避免重复提交；成功/失败路径释放
            if (!scheduledRetry) {
                pendingSaveRefresh.remove(tableName);
            }
        }
    }
    private void scheduleRetry(String tableName, int attempt, String reason) {
        if (attempt >= REFRESH_RETRY_MAX) {
            log.error("物化表 {} 后台刷新重试次数用尽（{}），放弃本次并释放排队标记（下一轮定时刷新会再刷）", tableName, reason);
            pendingSaveRefresh.remove(tableName);
            return;
        }
        log.info("物化表 {} 刷新等待全局锁（{}），{} 秒后重试（第 {}/{} 次）",
                tableName, reason, REFRESH_RETRY_DELAY_SECONDS, attempt, REFRESH_RETRY_MAX);
        saveTriggeredRefreshExecutor.schedule(() -> executeWithClusterLock(tableName, attempt + 1),
                REFRESH_RETRY_DELAY_SECONDS, TimeUnit.SECONDS);
    }
    /**
     * 刷新全部（异步）：全部表串行全量刷新需数分钟到数十分钟，HTTP 同步执行必超网关 300s；
     * 多 pod 下与定时刷新/单表刷新共用全局 REFRESH_LOCK 互斥，拿不到锁延迟重试。
     */
    public Map<String, String> submitRefreshAll() {
        if (pendingSaveRefresh.putIfAbsent(REFRESH_ALL_KEY, Boolean.TRUE) != null) {
            return Map.of(REFRESH_ALL_KEY, "刷新全部已在后台排队/执行中");
        }
        saveTriggeredRefreshExecutor.execute(() -> executeRefreshAllLocked(1));
        return Map.of(REFRESH_ALL_KEY, "已提交后台刷新全部（全部表串行执行，完成后各表行数/时间将更新）");
    }
    private void executeRefreshAllLocked(int attempt) {
        boolean scheduledRetry = false;
        try {
            boolean acquired = cdcClusterLock.tryRun(CdcClusterLock.REFRESH_LOCK, this::refreshAll);
            if (!acquired) {
                scheduledRetry = true;
                if (attempt >= REFRESH_RETRY_MAX) {
                    log.error("刷新全部重试次数用尽（全局锁持续被其他实例占用），放弃本次并释放排队标记");
                } else {
                    log.info("刷新全部等待全局锁（其他实例正在刷新），{} 秒后重试（第 {}/{} 次）",
                            REFRESH_RETRY_DELAY_SECONDS, attempt, REFRESH_RETRY_MAX);
                    saveTriggeredRefreshExecutor.schedule(() -> executeRefreshAllLocked(attempt + 1),
                            REFRESH_RETRY_DELAY_SECONDS, TimeUnit.SECONDS);
                }
            }
        } catch (Exception e) {
            log.error("刷新全部后台执行失败: {}", e.getMessage());
        } finally {
            if (!scheduledRetry) {
                pendingSaveRefresh.remove(REFRESH_ALL_KEY);
            }
        }
    }
    private String getDorisConfig() {
        DwDatasource ds = datasourceMapper.selectById(DORIS_DATASOURCE_ID);
        if (ds == null) {
            List<DwDatasource> dorisList = datasourceMapper.selectList("doris", null, 0, 1);
            if (dorisList != null && !dorisList.isEmpty()) {
                ds = dorisList.get(0);
            }
        }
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
        // connectTimeout 防止 FE 不可达时长时间挂起；socketTimeout 兜底 30 分钟——
        // 全量 INSERT 正常最长 20 分钟，无超时则 FE 重启后连接可能永久挂死并占住表级刷新锁
        String url = "jdbc:mysql://" + host + ":" + port + "/" + database
                + "?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai"
                + "&connectTimeout=10000&socketTimeout=1800000&autoReconnect=false";
        return DriverManager.getConnection(url, username, password);
    }
    private String getRefreshSql(String tableName) {
        DwMaterializedTable table = matTableMapper.selectByTableName(tableName);
        return table == null ? null : table.getRefreshSql();
    }
    private record ColumnDefinition(String name, String type, boolean key) {}
}
