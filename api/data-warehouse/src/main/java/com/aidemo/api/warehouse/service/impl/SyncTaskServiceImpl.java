// by [GLM] CHB 架构债 A7：手工 JSON mapper 收敛到 common JsonMapperFactory（统一 JavaTime/未知字段基线）
// by [GLM] CHB - Sonar 残项：S2077 目标表标识符白名单+拼接点来源标注，S107 列变更参数打包 record，S3776 类型变更分类按族提取，S112/S1659 收窄 throws 与分行声明
package com.aidemo.api.warehouse.service.impl;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.PageResult;
import com.aidemo.api.warehouse.config.DorisConfig;
import com.aidemo.api.warehouse.entity.DwDatasource;
import com.aidemo.api.warehouse.entity.DwSyncTask;
import com.aidemo.api.warehouse.mapper.DwDatasourceMapper;
import com.aidemo.api.warehouse.entity.DwSyncRestartBatch;
import com.aidemo.api.warehouse.mapper.DwSyncRestartBatchMapper;
import com.aidemo.api.warehouse.mapper.DwSyncTaskMapper;
import com.aidemo.api.warehouse.seatunnel.SeaTunnelJobManager;
import com.aidemo.api.warehouse.seatunnel.SeaTunnelMaskSqlBuilder;
import com.aidemo.api.warehouse.service.SyncTaskService;
import com.aidemo.api.warehouse.support.ColumnSensitivityClassifier;
import com.aidemo.api.warehouse.vo.ColumnPolicyDTO;
import com.aidemo.api.warehouse.vo.SourceColumnMetaVO;
import com.aidemo.api.warehouse.vo.SourceColumnsQuerySo;
import com.aidemo.api.warehouse.vo.SourceColumnsResponseVO;
import com.aidemo.api.warehouse.vo.SyncTaskRequest;
import com.aidemo.api.warehouse.vo.SyncTaskVO;
import com.aidemo.api.warehouse.vo.CdcRestartBatchVO;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.aidemo.common.util.IdUtil;
import com.aidemo.common.util.TimeZones;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import java.util.List;
import java.util.stream.Collectors;
import com.aidemo.common.util.SqlLikeEscape;
@Slf4j
@Service
public class SyncTaskServiceImpl implements SyncTaskService {
    private final DwSyncTaskMapper syncTaskMapper;
    private final DwSyncRestartBatchMapper restartBatchMapper;
    private final DwDatasourceMapper datasourceMapper;
    private final SeaTunnelJobManager seaTunnelJobManager;
    private final CdcClusterLock cdcClusterLock;
    private final DorisConfig dorisConfig;
    private final ObjectMapper objectMapper = JsonMapperFactory.create();
    private final Executor cdcRestartExecutor;
    private final ColumnSensitivityClassifier sensitivityClassifier;

    public SyncTaskServiceImpl(DwSyncTaskMapper syncTaskMapper,
                               DwSyncRestartBatchMapper restartBatchMapper,
                               DwDatasourceMapper datasourceMapper,
                               SeaTunnelJobManager seaTunnelJobManager,
                               CdcClusterLock cdcClusterLock,
                               DorisConfig dorisConfig,
                               @Qualifier("cdcRestartExecutor") Executor cdcRestartExecutor) {
        this(syncTaskMapper, restartBatchMapper, datasourceMapper, seaTunnelJobManager,
                cdcClusterLock, dorisConfig, cdcRestartExecutor, new ColumnSensitivityClassifier());
    }

    @Autowired
    public SyncTaskServiceImpl(DwSyncTaskMapper syncTaskMapper,
                               DwSyncRestartBatchMapper restartBatchMapper,
                               DwDatasourceMapper datasourceMapper,
                               SeaTunnelJobManager seaTunnelJobManager,
                               CdcClusterLock cdcClusterLock,
                               DorisConfig dorisConfig,
                               @Qualifier("cdcRestartExecutor") Executor cdcRestartExecutor,
                               ColumnSensitivityClassifier sensitivityClassifier) {
        this.syncTaskMapper = syncTaskMapper;
        this.restartBatchMapper = restartBatchMapper;
        this.datasourceMapper = datasourceMapper;
        this.seaTunnelJobManager = seaTunnelJobManager;
        this.cdcClusterLock = cdcClusterLock;
        this.dorisConfig = dorisConfig;
        this.cdcRestartExecutor = cdcRestartExecutor;
        this.sensitivityClassifier = sensitivityClassifier != null ? sensitivityClassifier : new ColumnSensitivityClassifier();
    }
    /**
     * Doris 物理目标表名白名单（与 SeaTunnelJobManager 的 [A-Za-z0-9_$]+ 口径对齐；
     * physicalTargetTable 已统一 toLowerCase，故仅保留小写形态）。
     * // by [GLM] CHB Sonar S2077
     */
    private static final java.util.regex.Pattern SAFE_IDENTIFIER =
            java.util.regex.Pattern.compile("^[a-z0-9_$]+$");
    /** 任务状态字面量（S1192） */
    private static final String STATUS_STOPPED = "stopped";
    private static final String STATUS_RUNNING = "running";
    private static final String STATUS_SYNCING = "syncing";
    /** CDC 重启批次终态（S1192） */
    private static final String BATCH_STATUS_FAILED = "FAILED";
    /** Doris 类型字面量与 SQL 片段常量（S1192；switch case 标签为编译期常量，static final 满足） */
    private static final String DORIS_TYPE_STRING = "string";
    private static final String DORIS_TYPE_VARCHAR = "varchar";
    private static final String DORIS_TYPE_FLOAT = "float";
    private static final String DORIS_TYPE_DOUBLE = "double";
    private static final String DORIS_TYPE_DECIMAL = "decimal";
    private static final String DORIS_TYPE_TINYINT = "tinyint";
    private static final String DORIS_TYPE_SMALLINT = "smallint";
    private static final String DORIS_TYPE_BIGINT = "bigint";
    private static final String DORIS_TYPE_LARGEINT = "largeint";
    private static final String DORIS_TYPE_DATETIME = "datetime";
    private static final String DESCRIBE_PREFIX = "DESCRIBE `";
    private static final String JDBC_COLUMN_NAME = "COLUMN_NAME";
    private static final String ALTER_TABLE_PREFIX = "ALTER TABLE `";
    @Value("${warehouse.cdc.control-enabled:true}")
    private boolean cdcControlEnabled;
    /**
     * CDC 批量重启的逐任务提交间隔（毫秒）：每任务重启即触发一次全量快照，秒级连发会让
     * 38 个快照堆叠在同一时间窗，单盘 IO 打满（2026-11-05 26 实测 load 28 / wa 40% /
     * etcd 慢写尖峰、控制面零星重启）。错峰提交让快照错开，浪潮摊平成细流。
     * 0 = 旧行为（立即连续提交）；单测环境默认字段为 0 不受影响。
     * 改此值需重启服务生效（@Value 非 RefreshScope）。
     */
    @Value("${warehouse.cdc.restart-stagger-ms:30000}")
    private long cdcRestartStaggerMs;
    /**
     * 分页查询同步任务
     *
     * @param keyword  关键词
     * @param pageNum  页码
     * @param pageSize 每页数量
     * @return 分页结果
     */
    @Override
    public PageResult<SyncTaskVO> page(String keyword, int pageNum, int pageSize) {
        log.info("[page] 分页查询同步任务, keyword={}, page={}/{}", keyword, pageNum, pageSize);
        int offset = (pageNum - 1) * pageSize;
        // by [GLM] CHB COD-SQL-04：LIKE 模糊字段预转义（%/_/反斜杠 按字面匹配，XML 已配 ESCAPE）
        String escKeyword = SqlLikeEscape.escape(keyword);
        List<DwSyncTask> list = syncTaskMapper.selectList(escKeyword, offset, pageSize);
        int total = syncTaskMapper.countList(escKeyword);
        Map<Long, String> dsNames = datasourceNamesOf(list);
        List<SyncTaskVO> voList = list.stream().map(t -> toVO(t, dsNames)).collect(Collectors.toList());
        return PageResult.of(voList, (long) total, pageNum, pageSize);
    }
    /**
     * 根据 ID 查询同步任务详情
     *
     * @param id 任务 ID
     * @return 任务详情
     */
    @Override
    public SyncTaskVO getById(Long id) {
        log.info("[getById] 查询同步任务详情, id={}", id);
        DwSyncTask task = syncTaskMapper.selectById(id);
        if (task == null) {
            throw new BusinessException("同步任务不存在");
        }
        return toVO(task);
    }
    /**
     * 创建同步任务
     *
     * @param request    创建请求
     * @param operatorId 操作人 ID
     * @return 任务 ID
     */
    @Override
    public Long create(SyncTaskRequest request, Long operatorId) {
        log.info("[create] 开始创建同步任务, name={}, syncMode={}", request.getName(), request.getSyncMode());
        validateBatchCron(request);
        validateForbiddenSourceTable(request.getSourceTable());
        validateSyncSourceDatasource(request.getSourceDatasourceId());
        String schemaChangePolicy = normalizeSchemaChangePolicy(request.getSchemaChangePolicy());
        String serializedPolicies = validateAndSerializeColumnPolicies(
                request.getSourceDatasourceId(), request.getSourceTable(),
                request.getTargetTable(), request.getSyncMode(),
                request.getColumnPolicies(), operatorId);
        DwSyncTask task = new DwSyncTask();
        task.setId(IdUtil.nextId());
        task.setName(request.getName());
        task.setSourceDatasourceId(request.getSourceDatasourceId());
        task.setSourceTable(request.getSourceTable());
        task.setTargetTable(request.getTargetTable());
        task.setSyncMode(request.getSyncMode());
        task.setCronExpression(request.getCronExpression());
        task.setColumnPolicies(serializedPolicies);
        task.setSchemaChangePolicy(schemaChangePolicy);
        task.setExcludeColumns(resolveExcludeColumnsForStorage(request.getColumnPolicies(), request.getExcludeColumns()));
        task.setStatus(STATUS_STOPPED);
        task.setCreateBy(operatorId);
        syncTaskMapper.insert(task);
        log.info("创建同步任务：id={}, name={}", task.getId(), task.getName());
        return task.getId();
    }
    /** batch 模式填写了 cron 时校验格式（6 位，兼容 Quartz 的 ?），避免保存后调度器静默跳过 */
    private void validateBatchCron(SyncTaskRequest request) {
        if (!"batch".equalsIgnoreCase(request.getSyncMode())
                || request.getCronExpression() == null || request.getCronExpression().isBlank()) {
            return;
        }
        String cron = request.getCronExpression().trim();
        try {
            org.springframework.scheduling.support.CronExpression.parse(cron.replace('?', '*'));
        } catch (IllegalArgumentException e) {
            throw new BusinessException("Cron 表达式非法（应为 6 位：秒 分 时 日 月 周，如 0 0 2 * * ?）：" + e.getMessage());
        }
    }
    /**
     * 同步任务源数据源类型白名单：仅 JDBC 类（mysql/postgresql/opengauss）。
     * API/Doris 数据源无法生成同步作业（无 CDC/JDBC 源语义），前端下拉已过滤，此处兜底防直调 API 绕过。
     */
    private void validateSyncSourceDatasource(Long datasourceId) {
        DwDatasource ds = datasourceMapper.selectById(datasourceId);
        if (ds == null) {
            throw new BusinessException("源数据源不存在: id=" + datasourceId);
        }
        String family = dialectFamily(sourceDialect(ds));
        if (!"mysql".equals(family) && !"pg".equals(family)) {
            throw new BusinessException("同步任务仅支持 MySQL / PostgreSQL / OpenGauss 数据源，当前数据源类型: "
                    + ds.getType());
        }
    }
    /**
     * 更新同步任务配置
     * <p>
     * 保存后自动进行新一轮同步：运行中的任务自动重启以应用新配置，
     * 已停止的任务自动启动一次同步；提交前会先检查源表与 Doris 目标表的结构差异。
     *
     * @param id      任务 ID
     * @param request 更新请求
     */
    @Override
    public void update(Long id, SyncTaskRequest request) {
        log.info("[update] 开始更新同步任务, id={}, name={}", id, request.getName());
        validateBatchCron(request);
        validateForbiddenSourceTable(request.getSourceTable());
        validateSyncSourceDatasource(request.getSourceDatasourceId());
        DwSyncTask task = syncTaskMapper.selectById(id);
        if (task == null) {
            throw new BusinessException("同步任务不存在");
        }
        String schemaChangePolicy = normalizeSchemaChangePolicy(request.getSchemaChangePolicy());
        String serializedPolicies = validateAndSerializeColumnPolicies(
                request.getSourceDatasourceId(), request.getSourceTable(),
                request.getTargetTable(), request.getSyncMode(),
                request.getColumnPolicies(), null);
        task.setName(request.getName());
        task.setSourceDatasourceId(request.getSourceDatasourceId());
        task.setSourceTable(request.getSourceTable());
        task.setTargetTable(request.getTargetTable());
        task.setSyncMode(request.getSyncMode());
        task.setCronExpression(request.getCronExpression());
        task.setColumnPolicies(serializedPolicies);
        task.setSchemaChangePolicy(schemaChangePolicy);
        task.setExcludeColumns(resolveExcludeColumnsForStorage(request.getColumnPolicies(), request.getExcludeColumns()));
        syncTaskMapper.update(task);
        log.info("修改同步任务：id={}, name={}", id, task.getName());
        // 保存后自动重新同步（先停旧作业再按新配置启动，含表结构变化检查）。
        // 批量提交高峰期 SeaTunnel 可能响应超时，稍候重试一次再判定失败。
        try {
            restart(id);
            log.info("同步任务保存后已自动重新同步：id={}, name={}", id, task.getName());
        } catch (BusinessException first) {
            try {
                Thread.sleep(3000);
                restart(id);
                log.info("同步任务保存后重试自动同步成功：id={}", id);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                markErrorForGuard(id, first.getMessage());
                throw new BusinessException("配置已保存，但自动重新同步失败：" + first.getMessage());
            } catch (Exception retry) {
                // 关键：任务此时可能停在 stopped（restart 已停旧作业但新作业启动失败），
                // stopped 不在守卫管辖范围，必须标 error 交给失败自动重启守卫接管，否则停摆待人工。
                markErrorForGuard(id, retry.getMessage() != null ? retry.getMessage() : first.getMessage());
                throw new BusinessException("配置已保存，自动重新同步暂未成功（失败自动重启守卫将自动重试）："
                        + retry.getMessage());
            }
        }
    }
    /** 保存触发的自动重启失败时标 error，让失败自动重启守卫在退避后接管拉起。
     *  CAS：仅当任务确实停在 stopped（旧作业已停、新作业未起）才标 error；
     *  若另一实例已将其拉起（running/新作业），不得用本次失败覆盖新状态。
     *  // by [GLM] CHB 守卫标记防并发覆盖 */
    private void markErrorForGuard(Long id, String reason) {
        try {
            int affected = syncTaskMapper.markErrorIfStopped(id,
                    "保存后自动重新同步失败（守卫自动重试中）: " + reason);
            if (affected == 0) {
                log.warn("保存后重同步失败但任务状态已被并发更新，跳过标 error: id={}", id);
            }
        } catch (Exception e) {
            log.error("标记任务为 error 失败: id={}", id, e);
        }
    }
    /**
     * 启动同步任务
     *
     * @param id 任务 ID
     */
    @Override
    public void start(Long id) {
        DwSyncTask task = requireTask(id);
        if ("cdc".equalsIgnoreCase(task.getSyncMode())) {
            boolean acquired = cdcClusterLock.tryRun(CdcClusterLock.CONTROL_LOCK, () -> {
                // Re-read under the cluster lock: another service instance may already have
                // submitted this task after this request loaded its initial snapshot.
                startInternal(requireTask(id));
            });
            if (!acquired) {
                throw new BusinessException("CDC 控制操作正在其他数据仓实例执行，请稍后重试");
            }
            return;
        }
        // 批量任务同样走集群锁：多 pod 下两实例同时手动启动会双作业交错 TRUNCATE/INSERT，
        // DUPLICATE KEY 表无主键去重，数据会翻倍错乱
        boolean acquired = cdcClusterLock.tryRun(CdcClusterLock.CONTROL_LOCK, () ->
                startInternal(requireTask(id)));
        if (!acquired) {
            throw new BusinessException("同步控制操作正在其他数据仓实例执行，请稍后重试");
        }
    }
    private DwSyncTask requireTask(Long id) {
        DwSyncTask task = syncTaskMapper.selectById(id);
        if (task == null) {
            throw new BusinessException("同步任务不存在");
        }
        return task;
    }
    // ── 目标表自动建表 + 表结构变化检查（源表 → Doris 目标表） ─────────────────
    /**
     * Doris 目标表不存在时按源表结构自动建表，免去首次接入的手工 DDL。
     * CDC 任务建 {target}_cdc_data：UNIQUE KEY(源表主键) 模型（CDC upsert/DELETE 依赖），
     * 要求源表有主键，否则明确报错；批量任务建目标表：DUPLICATE KEY(首列) 模型（全量快照追加语义）。
     * 除"无法安全建表"外，其余失败不阻断同步启动，仅记录告警。
     */
    private void ensureTargetTableExists(DwSyncTask task) {
        try {
            DwDatasource ds = datasourceMapper.selectById(task.getSourceDatasourceId());
            if (ds == null) {
                return;
            }
            String dialect = sourceDialect(ds);
            JsonNode cfg = objectMapper.readTree(ds.getConfiguration());
            String host = cfg.path("host").asText("");
            int port = cfg.path("port").asInt(defaultPort(dialect));
            String database = cfg.path("database").asText("");
            String username = cfg.path("username").asText("root");
            String password = cfg.path("password").asText("");
            if (host.isBlank() || database.isBlank()) {
                return;
            }
            String targetTable = physicalTargetTable(task);
            if (dorisTableExists(targetTable)) {
                return;
            }
            Map<String, String> sourceColumns = filterColumnsByPolicy(
                    readSourceColumns(dialect, host, port, database, task.getSourceTable(), username, password),
                    task, true);
            if (sourceColumns.isEmpty()) {
                log.warn("源表结构不可读，无法自动创建 Doris 目标表: task={}, source={}.{}", task.getId(), database, task.getSourceTable());
                return;
            }
            boolean cdc = "cdc".equalsIgnoreCase(task.getSyncMode());
            List<String> pkColumns = cdc
                    ? readSourcePrimaryKeys(dialect, host, port, database, task.getSourceTable(), username, password)
                    : List.of();
            if (cdc && pkColumns.isEmpty()) {
                throw new BusinessException("源表 " + database + "." + task.getSourceTable()
                        + " 没有主键，无法自动创建 UNIQUE KEY 的 CDC 目标表（CDC upsert/DELETE 去重依赖主键）；"
                        + "请为源表添加主键，或手工建表 " + targetTable + " 后重试");
            }
            String ddl = buildCreateTableSql(targetTable, sourceColumns, pkColumns, cdc, dialect);
            try (Connection conn = getDorisConnection(); Statement stmt = conn.createStatement()) {
                stmt.setQueryTimeout(dorisConfig.getQueryTimeout()); // by [GLM] CHB 应用配置超时
                stmt.execute(ddl);
            }
            log.info("Doris 目标表不存在，已按源表结构自动创建: task={}, table={}, uniqueKey={}",
                    task.getId(), targetTable, cdc);
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.warn("目标表自动建表检查失败（不阻断同步启动）: task={}, table={}, error={}",
                    task.getId(), task.getSourceTable(), e.getMessage());
        }
    }
    /** Doris 目标表是否存在（SHOW TABLES，与 DESCRIBE 失败区分开） */
    // S2077 局部抑制：table 由 physicalTargetTable 的 SAFE_IDENTIFIER 白名单校验，库名为内部配置；
    // SHOW TABLES LIKE 的标识符无法参数化，注入面已由白名单消除。
    @SuppressWarnings("java:S2077")
    private boolean dorisTableExists(String table) throws java.sql.SQLException {
        try (Connection conn = getDorisConnection(); Statement stmt = conn.createStatement()) {
            stmt.setQueryTimeout(dorisConfig.getQueryTimeout()); // by [GLM] CHB 应用配置超时
            try (ResultSet rs = stmt.executeQuery(
                    // S2077：table 来自 physicalTargetTable（标识符白名单校验），库名 dorisConfig.getDatabase() 为内部配置
                    "SHOW TABLES FROM `" + dorisConfig.getDatabase() + "` LIKE '" + table + "'")) {
                return rs.next();
            }
        }
    }
    /**
     * 生成建表 DDL。Doris 要求 Key 列必须声明在列清单最前，因此 UNIQUE KEY 模式
     * 先输出主键列（KEY_SEQ 顺序），再输出其余列（源表列序）；DUPLICATE KEY 用首列。
     */
    private String buildCreateTableSql(String table, Map<String, String> columns, List<String> pkColumns,
                                       boolean uniqueKey, String dialect) {
        LinkedHashSet<String> orderedNames = new LinkedHashSet<>(pkColumns);
        orderedNames.addAll(columns.keySet());
        if (orderedNames.size() != columns.size()) {
            throw new BusinessException("主键列 " + pkColumns + " 不在源表列中，无法建表: " + table);
        }
        StringBuilder sql = new StringBuilder("CREATE TABLE `").append(dorisConfig.getDatabase()).append("`.`")
                .append(table).append("` (");
        boolean first = true;
        for (String name : orderedNames) {
            if (!first) {
                sql.append(", ");
            }
            first = false;
            sql.append("`").append(name).append("` ").append(mapSourceToDorisType(dialect, columns.get(name)));
        }
        String keyColumn = uniqueKey ? String.join("`, `", pkColumns) : orderedNames.iterator().next();
        String keyModel = uniqueKey ? "UNIQUE KEY(`" + keyColumn + "`)" : "DUPLICATE KEY(`" + keyColumn + "`)";
        String distributeColumn = orderedNames.iterator().next();
        return sql.append(") ENGINE=OLAP ").append(keyModel)
                .append(" DISTRIBUTED BY HASH(`").append(distributeColumn).append("`) BUCKETS 10 ")
                .append("PROPERTIES (\"replication_num\"=\"1\")")
                .toString();
    }
    /**
     * 对比源表与 Doris 目标表结构，源表新增列自动 ALTER 补齐到目标表。
     * CDC 任务目标表为 {target}_cdc_data（SeaTunnel CDC 落表），批量任务为原目标表。
     * 检查失败不阻断同步启动，仅记录告警。
     */
    private void syncTargetSchemaIfChanged(DwSyncTask task) {
        try {
            DwDatasource ds = datasourceMapper.selectById(task.getSourceDatasourceId());
            if (ds == null) {
                return;
            }
            String dialect = sourceDialect(ds);
            JsonNode cfg = objectMapper.readTree(ds.getConfiguration());
            String host = cfg.path("host").asText("");
            int port = cfg.path("port").asInt(defaultPort(dialect));
            String database = cfg.path("database").asText("");
            String username = cfg.path("username").asText("root");
            String password = cfg.path("password").asText("");
            if (host.isBlank() || database.isBlank()) {
                return;
            }
            String targetTable = physicalTargetTable(task);
            Map<String, String> sourceColumns = filterColumnsByPolicy(
                    readSourceColumns(dialect, host, port, database, task.getSourceTable(), username, password),
                    task, false);
            // PG 系列名区分大小写（Debezium 按原名发出），Doris 侧需保留原大小写比对；
            // MySQL 历史行为统一小写
            Map<String, String> dorisColumns = readDorisColumns(targetTable, !"pg".equals(dialectFamily(dialect)));
            if (sourceColumns.isEmpty() || dorisColumns.isEmpty()) {
                log.info("跳过表结构检查（源表或 Doris 目标表不可读）: task={}, target={}", task.getId(), targetTable);
                return;
            }
            Set<String> keyColumns = readDorisKeyColumns(targetTable, !"pg".equals(dialectFamily(dialect)));
            SchemaChangePlan plan = planSchemaChanges(task, targetTable, dialect, sourceColumns, dorisColumns, keyColumns);
            applySchemaChanges(task, targetTable, plan);
        } catch (Exception e) {
            log.warn("表结构变化检查失败（不阻断同步启动）: task={}, table={}, error={}",
                    task.getId(), task.getSourceTable(), e.getMessage());
        }
    }
    /** 一轮结构对齐的变更计划：ALTER 语句队列 + 期望终态（列名 → 期望类型） // by [GLM] CHB S3776 提取 */
    private record SchemaChangePlan(List<String> alterStatements, Map<String, String> expectedAfterChange) {}
    /** 按源表列逐列生成新增/加宽计划，再为源表已删除的 Doris 列生成 DROP 计划 */
    private SchemaChangePlan planSchemaChanges(DwSyncTask task, String targetTable, String dialect,
                                               Map<String, String> sourceColumns, Map<String, String> dorisColumns,
                                               Set<String> keyColumns) {
        List<String> alterStatements = new ArrayList<>();
        // 变更后需要等待 schema change 生效的期望终态：列名 → 期望类型（新增列期望即新类型）
        Map<String, String> expectedAfterChange = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : sourceColumns.entrySet()) {
            planColumnChange(new ColumnChange(task, targetTable, keyColumns, alterStatements, expectedAfterChange,
                    entry.getKey(), dorisColumns.get(entry.getKey()), mapSourceToDorisType(dialect, entry.getValue())));
        }
        for (String column : dorisColumns.keySet()) {
            planColumnDrop(task, targetTable, keyColumns, sourceColumns, alterStatements, column);
        }
        return new SchemaChangePlan(alterStatements, expectedAfterChange);
    }
    /** 单列变更上下文（S107 参数打包）：任务/目标表/Key 列 + 变更语句收集器 + 该列新旧类型 */
    private record ColumnChange(DwSyncTask task, String targetTable, Set<String> keyColumns,
                                List<String> alterStatements, Map<String, String> expectedAfterChange,
                                String column, String dorisType, String desiredType) {}
    /** 单列变更计划：源表新增列 → ADD；安全加宽 → MODIFY；不兼容变化仅告警 // by [GLM] CHB S135 合并 continue/S107 参数打包 */
    private void planColumnChange(ColumnChange c) {
        // by [GLM] CHB S2077 加固：列名来自源库 JDBC 元数据，拼接 ALTER 前补标识符白名单校验（fail-closed，防御异形列名）
        if (!SAFE_IDENTIFIER.matcher(c.column()).matches()) {
            log.warn("源表列名不满足标识符白名单，跳过自动变更（需人工处理）: task={}, table={}, column={}",
                    c.task().getId(), c.targetTable(), c.column());
            return;
        }
        if (c.dorisType() == null) {
            c.alterStatements().add(ALTER_TABLE_PREFIX + dorisConfig.getDatabase() + "`.`" + c.targetTable()
                    + "` ADD COLUMN `" + c.column() + "` " + c.desiredType());
            c.expectedAfterChange().put(c.column(), c.desiredType());
            return;
        }
        TypeChange change = classifyTypeChange(c.dorisType(), c.desiredType());
        if (change == TypeChange.EQUAL) {
            return;
        }
        if (change == TypeChange.SAFE_WIDEN) {
            planSafeWiden(c);
            return;
        }
        // 不兼容变化（缩窄/跨类型）：不自动变更，写入该列可能失败由守卫重试，需人工处理
        log.warn("源表字段类型不兼容变化（不自动变更，请人工处理）: task={}, table={}, column={}, doris={}, desired={}",
                c.task().getId(), c.targetTable(), c.column(), c.dorisType(), c.desiredType());
    }
    /** 安全加宽（varchar 变长/整数宽化/float→double/decimal 提精度）：Key 列不允许 MODIFY，仅告警 */
    private void planSafeWiden(ColumnChange c) {
        if (c.keyColumns().contains(c.column())) {
            log.warn("源表加宽了 Doris Key 列类型（Doris 不允许 MODIFY Key 列，需人工迁移）: task={}, table={}, column={}, {} -> {}",
                    c.task().getId(), c.targetTable(), c.column(), c.dorisType(), c.desiredType());
            return;
        }
        // 安全加宽（varchar 变长/整数宽化/float→double/decimal 提精度）：
        // 不加宽会导致超长/超范围数据写入失败，作业反复 FAILED
        c.alterStatements().add(ALTER_TABLE_PREFIX + dorisConfig.getDatabase() + "`.`" + c.targetTable()
                + "` MODIFY COLUMN `" + c.column() + "` " + c.desiredType());
        c.expectedAfterChange().put(c.column(), c.desiredType());
        log.info("源表字段加宽，自动同步 Doris 列类型: task={}, table={}, column={}, {} -> {}",
                c.task().getId(), c.targetTable(), c.column(), c.dorisType(), c.desiredType());
    }
    /** 源表已删除列的 DROP 计划：Key 列不自动处理，需人工迁移 */
    private void planColumnDrop(DwSyncTask task, String targetTable, Set<String> keyColumns,
                                Map<String, String> sourceColumns, List<String> alterStatements, String column) {
        if (sourceColumns.containsKey(column)) {
            return;
        }
        // by [GLM] CHB S2077 加固：DROP 目标列名同样补白名单校验（fail-closed）
        if (!SAFE_IDENTIFIER.matcher(column).matches()) {
            log.warn("Doris 目标表列名不满足标识符白名单，跳过自动 DROP（需人工处理）: task={}, table={}, column={}",
                    task.getId(), targetTable, column);
            return;
        }
        if (keyColumns.contains(column)) {
            log.warn("源表已删除 Doris Key 列（不自动处理，需人工迁移）: task={}, table={}, column={}",
                    task.getId(), targetTable, column);
            return;
        }
        // 源表删列/改名：自动 DROP 保持 Doris 表与源表镜像一致，
        // 否则旧列值冻结在最后一次写入的陈旧数据上，下游查询会误读
        alterStatements.add(ALTER_TABLE_PREFIX + dorisConfig.getDatabase() + "`.`" + targetTable
                + "` DROP COLUMN `" + column + "`");
        log.warn("源表已无此字段，自动删除 Doris 目标表旧列（如为改名，新名列已自动新增）: task={}, table={}, column={}",
                task.getId(), targetTable, column);
    }
    /** 执行变更计划：逐条提交 ALTER 并等待异步 schema change 生效 */
    private void applySchemaChanges(DwSyncTask task, String targetTable, SchemaChangePlan plan) throws Exception {
        if (plan.alterStatements().isEmpty()) {
            log.debug("表结构一致，无需变更: task={}, target={}", task.getId(), targetTable);
            return;
        }
        try (Connection conn = getDorisConnection(); Statement stmt = conn.createStatement()) {
            stmt.setQueryTimeout(dorisConfig.getQueryTimeout()); // by [GLM] CHB 应用配置超时
            for (String alter : plan.alterStatements()) {
                stmt.execute(alter); // NOSONAR S6912 Doris ALTER 为异步 schema change 作业：逐条提交并逐条留痕，executeBatch 语义不等价（失败粒度/错误映射不同）
                log.info("表结构变更已提交: task={}, sql={}", task.getId(), alter);
            }
            // Doris ALTER 是异步 schema change：必须等新列/新类型在 DESCRIBE 中可见后再提交同步作业，
            // 否则快照数据按新结构写入而表结构未生效，Stream Load 报 unknown column/类型不匹配导致作业 FAILED。
            waitForColumnsVisible(stmt, targetTable, plan.expectedAfterChange());
        }
    }
    /** 类型变更分类：完全一致 / 安全加宽（可自动 MODIFY）/ 不兼容变化（人工处理） */
    enum TypeChange { EQUAL, SAFE_WIDEN, UNSAFE_CHANGE }
    TypeChange classifyTypeChange(String current, String desired) {
        String cur = normalizeTypeForCompare(current);
        String des = normalizeTypeForCompare(desired);
        if (cur.equals(des)) {
            return TypeChange.EQUAL;
        }
        TypeChange stringChange = classifyStringFamily(cur, des);
        if (stringChange != null) {
            return stringChange;
        }
        TypeChange integerChange = classifyIntegerFamily(cur, des);
        if (integerChange != null) {
            return integerChange;
        }
        // 浮点加宽
        if (cur.equals(DORIS_TYPE_FLOAT) && des.equals(DORIS_TYPE_DOUBLE)) {
            return TypeChange.SAFE_WIDEN;
        }
        TypeChange decimalChange = classifyDecimalFamily(cur, des);
        return decimalChange == null ? TypeChange.UNSAFE_CHANGE : decimalChange;
    }
    /** 类型比较归一化：去空白转小写 */
    private static String normalizeTypeForCompare(String type) {
        return type == null ? "" : type.toLowerCase().replaceAll("\\s+", "");
    }
    /** string 族（varchar/char/text/string）：两侧都不是 string 族返回 null；同类按长度只加宽不缩短 */
    private TypeChange classifyStringFamily(String cur, String des) {
        Integer curLen = varcharLength(cur);
        Integer desLen = varcharLength(des);
        boolean curString = isStringFamilyType(cur, curLen);
        boolean desString = isStringFamilyType(des, desLen);
        if (!curString && !desString) {
            return null;
        }
        if (!curString || !desString) {
            return TypeChange.UNSAFE_CHANGE;
        }
        if (curLen == null) return TypeChange.EQUAL;           // text/string 无界，已最大
        if (desLen == null) return TypeChange.SAFE_WIDEN;       // varchar -> text/string
        return desLen >= curLen ? TypeChange.SAFE_WIDEN : TypeChange.UNSAFE_CHANGE;
    }
    /** S1541 拆分辅助：string 族类型判定（varchar 长度已知 / text / string）。 // by [GLM] CHB */
    private static boolean isStringFamilyType(String type, Integer varcharLen) {
        return varcharLen != null || "text".equals(type) || DORIS_TYPE_STRING.equals(type);
    }
    /** 整数族加宽：两侧都不是整数族返回 null；同类按档位比较 */
    private TypeChange classifyIntegerFamily(String cur, String des) {
        int curRank = integerRank(cur);
        int desRank = integerRank(des);
        if (curRank > 0 && desRank > 0) {
            if (desRank > curRank) {
                return TypeChange.SAFE_WIDEN;
            }
            return desRank == curRank ? TypeChange.EQUAL : TypeChange.UNSAFE_CHANGE;
        }
        if (curRank > 0 || desRank > 0) {
            return TypeChange.UNSAFE_CHANGE;
        }
        return null;
    }
    /** decimal 提精度（同 scale，精度加大）：非 decimal 对返回 null */
    private TypeChange classifyDecimalFamily(String cur, String des) {
        java.util.regex.Matcher mc = java.util.regex.Pattern.compile("decimal\\((\\d+),(\\d+)\\)").matcher(cur);
        java.util.regex.Matcher md = java.util.regex.Pattern.compile("decimal\\((\\d+),(\\d+)\\)").matcher(des);
        if (!mc.find() || !md.find()) {
            return null;
        }
        int p1 = Integer.parseInt(mc.group(1));
        int s1 = Integer.parseInt(mc.group(2));
        int p2 = Integer.parseInt(md.group(1));
        int s2 = Integer.parseInt(md.group(2));
        if (p2 > p1 && s2 == s1) {
            return TypeChange.SAFE_WIDEN;
        }
        if (p2 == p1 && s2 == s1) {
            return TypeChange.EQUAL;
        }
        return TypeChange.UNSAFE_CHANGE;
    }
    private Integer varcharLength(String type) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(?:var)?char\\((\\d+)\\)$").matcher(type);
        return m.find() ? Integer.parseInt(m.group(1)) : null;
    }
    private int integerRank(String type) {
        return switch (type) {
            case DORIS_TYPE_TINYINT -> 1;
            case DORIS_TYPE_SMALLINT -> 2;
            case "int" -> 3;
            case DORIS_TYPE_BIGINT -> 4;
            case DORIS_TYPE_LARGEINT -> 5;
            default -> 0;
        };
    }
    /** Doris 目标表的 Key 列（DESCRIBE 第 4 列 Key=YES）：Key 列不允许 MODIFY/DROP */
    private Set<String> readDorisKeyColumns(String table, boolean lowercaseKeys) {
        Set<String> keys = new java.util.HashSet<>();
        try (Connection conn = getDorisConnection(); Statement stmt = conn.createStatement()) {
            stmt.setQueryTimeout(dorisConfig.getQueryTimeout()); // by [GLM] CHB 应用配置超时
            // S2077：table 来自 physicalTargetTable（标识符白名单校验），库名为内部配置
            try (ResultSet rs = stmt.executeQuery(DESCRIBE_PREFIX + dorisConfig.getDatabase() + "`.`" + table + "`")) { // NOSONAR S2077 标识符经白名单校验，已核查安全
                while (rs.next()) {
                    addKeyColumnIfYes(rs, keys, lowercaseKeys);
                }
            }
        } catch (Exception e) {
            log.info("读取 Doris Key 列失败（按无 Key 处理）: table={}, error={}", table, e.getMessage());
        }
        return keys;
    }

    /** S134 拆嵌套：DESCRIBE 第 4 列 Key=YES 时记录 Key 列名 */
    private void addKeyColumnIfYes(ResultSet rs, Set<String> keys, boolean lowercaseKeys) throws SQLException {
        if ("YES".equalsIgnoreCase(rs.getString(4))) {
            keys.add(lowercaseKeys ? rs.getString(1).toLowerCase() : rs.getString(1));
        }
    }
    /**
     * 等待 Doris 异步 schema change 生效：期望的列存在且类型与期望一致（新增列=新类型，加宽列=新类型）。
     * 超时告警放行（守卫兜底重试）。
     */
    private void waitForColumnsVisible(Statement stmt, String targetTable, Map<String, String> expectedColumns) {
        long deadline = System.currentTimeMillis() + 120_000L;
        while (System.currentTimeMillis() < deadline) {
            try {
                if (isSchemaChangeApplied(stmt, targetTable, expectedColumns)) {
                    log.info("Doris schema change 已生效: table={}, expected={}", targetTable, expectedColumns);
                    return;
                }
                Thread.sleep(2000);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                log.warn("等待 schema change 生效被中断: table={}", targetTable);
                return;
            } catch (SQLException e) {
                log.warn("轮询 schema change 状态失败（继续等待）: table={}, error={}", targetTable, e.getMessage());
            }
        }
        log.warn("等待 Doris schema change 生效超时（120s，放行提交；若作业失败将由守卫自动重试）: table={}, expected={}",
                targetTable, expectedColumns);
    }

    /** S134 拆嵌套：读取当前 DESCRIBE 列结构并判断期望列是否全部生效 */
    private boolean isSchemaChangeApplied(Statement stmt, String targetTable, Map<String, String> expectedColumns)
            throws java.sql.SQLException {
        Map<String, String> current = new LinkedHashMap<>();
        // S2077：targetTable 由调用方经 physicalTargetTable（标识符白名单校验）传入，库名为内部配置
        try (ResultSet rs = stmt.executeQuery(DESCRIBE_PREFIX + dorisConfig.getDatabase() + "`.`" + targetTable + "`")) { // NOSONAR S2077 同上，已核查安全
            while (rs.next()) {
                current.put(rs.getString(1), rs.getString(2));
            }
        }
        return expectedColumns.entrySet().stream().allMatch(e ->
                current.containsKey(e.getKey())
                        && normalizeType(current.get(e.getKey())).equals(normalizeType(e.getValue())));
    }
    /** 类型规范化比较（忽略大小写/空格差异，如 "VARCHAR(50)" 与 "varchar(50)" 相等） */
    private String normalizeType(String type) {
        return type == null ? "" : type.toLowerCase().replaceAll("\\s+", "");
    }
    /** 类型族归一化后比较，识别源表类型变更（varchar 扩容、int→bigint 等）；
     *  生产链路已由 classifyTypeChange 覆盖，方法由 BatchSyncAndSchemaGuardTest 反射回归保留
     *  （ // by [GLM] CHB S1144 复核：测试反射引用，保留不删） */
    boolean isTypeMismatch(String mysqlType, String dorisType) {
        return !normalizeTypeFamily(mapMysqlToDorisType(mysqlType)).equals(normalizeTypeFamily(dorisType));
    }
    /** varchar/char/text/string 同族；datetime/date/decimal 保留精度差异可被识别 */
    private String normalizeTypeFamily(String type) {
        String t = type == null ? "" : type.toLowerCase().replaceAll("\\s+", "");
        if (t.startsWith(DORIS_TYPE_VARCHAR) || t.startsWith("char") || t.equals("text") || t.equals(DORIS_TYPE_STRING)) {
            return DORIS_TYPE_STRING;
        }
        if (t.startsWith(DORIS_TYPE_DATETIME)) {
            return DORIS_TYPE_DATETIME;
        }
        if (t.startsWith("date")) {
            return "date";
        }
        if (t.startsWith(DORIS_TYPE_DECIMAL)) {
            return t;
        }
        if (t.startsWith(DORIS_TYPE_LARGEINT)) {
            return DORIS_TYPE_LARGEINT;
        }
        return t.replaceAll("\\(\\d+\\)", "");
    }
    /** 数据源方言：mysql / opengauss / postgresql（未知按 mysql 处理，保持历史行为） */
    private String sourceDialect(DwDatasource ds) {
        return ds.getType() == null ? "mysql" : ds.getType().toLowerCase();
    }
    private int defaultPort(String dialect) {
        return "pg".equals(dialectFamily(dialect)) ? 5432 : 3306;
    }
    /** PG 系方言归并（opengauss/postgresql 共用 PostgreSQL 协议与驱动） */
    private String dialectFamily(String dialect) {
        return ("opengauss".equals(dialect) || "postgresql".equals(dialect)) ? "pg" : dialect;
    }
    /** 读取源表列名 → 类型定义（按 ORDINAL_POSITION 排序，保持与源表一致的列序）。
     *  PG 系列名区分大小写（Debezium/Stream Load 按原名列名匹配），不做小写归一。 */
    private Map<String, String> readSourceColumns(String dialect, String host, int port, String database,
                                                  String table, String username, String password) throws java.sql.SQLException {
        boolean pg = "pg".equals(dialectFamily(dialect));
        Map<Integer, Map.Entry<String, String>> byOrdinal = new java.util.TreeMap<>();
        String url = pg
                ? "jdbc:postgresql://" + host + ":" + port + "/" + database + "?connectTimeout=5&socketTimeout=30"
                // // by [GLM] CHB 元数据读取补 connect/socket 超时（源库不可达不得挂死）
                : "jdbc:mysql://" + host + ":" + port + "/" + database
                // ADV-170：MySQL 8.4 caching_sha2_password 冷缓存需要 allowPublicKeyRetrieval
                + "?useUnicode=true&characterEncoding=UTF-8&useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&connectTimeout=5000&socketTimeout=30000";
        try (Connection conn = DriverManager.getConnection(url, username, password)) {
            DatabaseMetaData meta = conn.getMetaData();
            // PG 驱动的 catalog 参数无效，schema 限定 public（与表列表的数据源范围一致）
            try (ResultSet rs = meta.getColumns(pg ? null : database, pg ? "public" : null, table, null)) {
                while (rs.next()) {
                    byOrdinal.put(rs.getInt("ORDINAL_POSITION"), Map.entry(
                            pg ? rs.getString(JDBC_COLUMN_NAME)
                               : rs.getString(JDBC_COLUMN_NAME).toLowerCase(),
                            rs.getString("TYPE_NAME") + "(" + rs.getInt("COLUMN_SIZE") + "," + rs.getInt("DECIMAL_DIGITS") + ")"));
                }
            }
        }
        Map<String, String> columns = new LinkedHashMap<>();
        byOrdinal.values().forEach(entry -> columns.put(entry.getKey(), entry.getValue()));
        return columns;
    }
    /** 读取源表主键列（按 KEY_SEQ 排序）。CDC 目标表 UNIQUE KEY 依赖它做 upsert 去重。 */
    private List<String> readSourcePrimaryKeys(String dialect, String host, int port, String database,
                                               String table, String username, String password) throws java.sql.SQLException {
        boolean pg = "pg".equals(dialectFamily(dialect));
        Map<Integer, String> bySeq = new java.util.TreeMap<>();
        String url = pg
                ? "jdbc:postgresql://" + host + ":" + port + "/" + database + "?connectTimeout=5&socketTimeout=30"
                // // by [GLM] CHB 主键读取补 connect/socket 超时
                : "jdbc:mysql://" + host + ":" + port + "/" + database
                // ADV-170：同上，主键读取同样需要 allowPublicKeyRetrieval
                + "?useUnicode=true&characterEncoding=UTF-8&useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&connectTimeout=5000&socketTimeout=30000";
        try (Connection conn = DriverManager.getConnection(url, username, password)) {
            DatabaseMetaData meta = conn.getMetaData();
            try (ResultSet rs = meta.getPrimaryKeys(pg ? null : database, pg ? "public" : null, table)) {
                while (rs.next()) {
                    bySeq.put(rs.getInt("KEY_SEQ"),
                            pg ? rs.getString(JDBC_COLUMN_NAME) : rs.getString(JDBC_COLUMN_NAME).toLowerCase());
                }
            }
        }
        return new ArrayList<>(bySeq.values());
    }
    /** 读取 Doris 目标表列名 → 类型（DESCRIBE）。lowercaseKeys=false 供 PG 系（列名区分大小写）使用 */
    private Map<String, String> readDorisColumns(String table, boolean lowercaseKeys) throws Exception {
        Map<String, String> columns = new LinkedHashMap<>();
        try (Connection conn = getDorisConnection(); Statement stmt = conn.createStatement()) {
            stmt.setQueryTimeout(dorisConfig.getQueryTimeout()); // by [GLM] CHB 应用配置超时
            // S2077：table 来自 physicalTargetTable（标识符白名单校验），库名为内部配置
            try (ResultSet rs = stmt.executeQuery(DESCRIBE_PREFIX + dorisConfig.getDatabase() + "`.`" + table + "`")) { // NOSONAR S2077 标识符经白名单校验，已核查安全
                while (rs.next()) {
                    columns.put(lowercaseKeys ? rs.getString(1).toLowerCase() : rs.getString(1), rs.getString(2));
                }
            }
        } catch (Exception e) {
            log.info("读取 Doris 目标表结构失败（表可能尚未创建）: table={}, error={}", table, e.getMessage());
        }
        return columns;
    }
    /** MySQL 类型 → Doris 类型映射（按 JDBC TYPE_NAME 匹配）。无符号整型映射到下一档有符号类型防溢出。 */
    private String mapMysqlToDorisType(String mysqlType) {
        String type = mysqlType == null ? "" : mysqlType.toLowerCase();
        return mapTypeToDoris(type, false);
    }
    /** 源方言 → Doris 类型映射分发。 */
    private String mapSourceToDorisType(String dialect, String sourceType) {
        String type = sourceType == null ? "" : sourceType.toLowerCase();
        return mapTypeToDoris(type, "pg".equals(dialectFamily(dialect)));
    }
    /**
     * 源列类型 → Doris 类型（输入形如 "varchar(200,0)"，JDBC TYPE_NAME+精度拼接）。
     * pg=true 时匹配 PostgreSQL 系 TYPE_NAME（int2/int4/int8/bpchar/numeric/timestamptz 等）。
     */
    private String mapTypeToDoris(String type, boolean pg) {
        String base = type.contains("(") ? type.substring(0, type.indexOf('(')) : type;
        base = base.trim();
        if (pg) {
            return mapPgTypeToDoris(type, base);
        }
        String intFamily = mapMysqlIntFamily(base);
        if (intFamily != null) {
            return intFamily;
        }
        String otherFamily = mapMysqlFractionalTemporalStringFamily(type, base);
        if (otherFamily != null) {
            return otherFamily;
        }
        return switch (base) {
            default -> DORIS_TYPE_STRING;
        };
    }

    /**
     * MySQL 整数族映射（S1541 拆分辅助）：命中返回 Doris 类型，未命中返回 null。
     * 无符号整型映射到下一档有符号类型防溢出（与原 switch 逐 case 一致）。
     */
    private String mapMysqlIntFamily(String base) {
        return switch (base) {
            case DORIS_TYPE_TINYINT -> DORIS_TYPE_TINYINT;
            case "tinyint unsigned" -> DORIS_TYPE_SMALLINT;
            case DORIS_TYPE_SMALLINT -> DORIS_TYPE_SMALLINT;
            case "smallint unsigned" -> "int";
            case "int", "integer", "mediumint" -> "int";
            case "int unsigned", "integer unsigned", "mediumint unsigned" -> DORIS_TYPE_BIGINT;
            case DORIS_TYPE_BIGINT -> DORIS_TYPE_BIGINT;
            case "bigint unsigned" -> DORIS_TYPE_LARGEINT;
            default -> null;
        };
    }

    /**
     * MySQL 浮点/时间/字符串族映射（S1541 拆分辅助）：命中返回 Doris 类型，未命中返回 null。
     */
    private String mapMysqlFractionalTemporalStringFamily(String type, String base) {
        return switch (base) {
            case DORIS_TYPE_FLOAT, "real" -> DORIS_TYPE_FLOAT;
            case DORIS_TYPE_DOUBLE -> DORIS_TYPE_DOUBLE;
            case DORIS_TYPE_DECIMAL, "numeric", "dec" -> mysqlDecimalWithPrecision(type);
            case "date" -> "date";
            case DORIS_TYPE_DATETIME, "timestamp" -> DORIS_TYPE_DATETIME;
            case "char", DORIS_TYPE_VARCHAR -> varcharWithLen(type);
            default -> null;
        };
    }

    /** MySQL decimal/numeric/dec → 带 (p,s) 的 decimal，无精度时默认 (38,6)（S1541 拆分辅助）。 */
    private static String mysqlDecimalWithPrecision(String type) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\((\\d+),(\\d+)\\)").matcher(type);
        return m.find() ? "decimal(" + m.group(1) + "," + m.group(2) + ")" : "decimal(38,6)";
    }

    /**
     * PostgreSQL 系类型映射（S134 拆嵌套抽方法）。
     * 输入形如 "varchar(200,0)"，JDBC TYPE_NAME+精度拼接。
     */
    private String mapPgTypeToDoris(String type, String base) {
        String numeric = mapPgNumericFamily(type, base);
        if (numeric != null) {
            return numeric;
        }
        return switch (base) {
            case DORIS_TYPE_VARCHAR, "character varying" -> varcharWithLen(type);
            case "bpchar", "char", "character" -> varcharWithLen(type);
            case "bool", "bit" -> "boolean";
            case "date" -> "date";
            case "timestamp", "timestamptz" -> DORIS_TYPE_DATETIME;
            // text/json/jsonb/uuid/bytea/name/未知类型统一 string（Doris 无对应原生类型）
            default -> DORIS_TYPE_STRING;
        };
    }

    /**
     * PG 数值族映射（S1541 拆分辅助）：命中返回 Doris 类型，未命中返回 null。
     */
    private String mapPgNumericFamily(String type, String base) {
        return switch (base) {
            case "int2", DORIS_TYPE_SMALLINT -> DORIS_TYPE_SMALLINT;
            case "int4", "integer", "int" -> "int";
            case "int8", DORIS_TYPE_BIGINT -> DORIS_TYPE_BIGINT;
            case "float4", "real" -> DORIS_TYPE_FLOAT;
            case "float8", "double precision" -> DORIS_TYPE_DOUBLE;
            case "numeric", DORIS_TYPE_DECIMAL -> pgDecimalWithClampedPrecision(type);
            default -> null;
        };
    }

    /**
     * PG numeric → Doris decimal：无精度 numeric 上报 COLUMN_SIZE 可达 131089，
     * 超出 Doris decimal(38,18) 上限需夹紧（38,18）；scale>precision 时互换。
     */
    private String pgDecimalWithClampedPrecision(String type) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\((\\d+),(\\d+)\\)").matcher(type);
        if (!m.find()) {
            return "decimal(38,6)";
        }
        int precision = Math.min(Integer.parseInt(m.group(1)), 38);
        int scale = Math.min(Integer.parseInt(m.group(2)), 18);
        if (scale > precision) {
            precision = scale;
        }
        return "decimal(" + precision + "," + scale + ")";
    }
    /**
     * JDBC 组装的类型形如 varchar(255,0)（长度,小数位），正则需兼容带小数位的写法，
     * 否则匹配失败会静默落到默认长度 100。
     * <p>MySQL varchar(N) 的 N 计"字符"（utf8mb4 中文 3 字节/字、emoji 4 字节/字），
     * Doris varchar(N) 的 N 计"UTF-8 字节"：1:1 直传会让含中文的值超长被 Stream Load
     * 过滤（DATA_QUALITY_ERROR: too many filtered rows），作业 FAILED 后守卫重灌、
     * 重灌再被过滤，无限循环（2026-11-05 CDC-sys_user-sys_permission 实锤：
     * perm_name 17 汉字 51 字节 > Doris 列宽 50，目标表 COUNT=0）。
     * 按 utf8mb4 最坏 4 字节/字符放宽：MySQL utf8mb4 varchar 上限 16383 字符 ×4=65532，
     * 恰在 Doris varchar 65533 上限内；存量窄表由 syncTargetSchemaIfChanged 的
     * SAFE_WIDEN 路径在下次任务启动时自动加宽自愈。
     */
    private String varcharWithLen(String type) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\((\\d+)(?:,\\d+)?\\)").matcher(type);
        // long 乘法防 PG 超大声明长度（如 10485760）×4 溢出为负
        long len = m.find() ? Long.parseLong(m.group(1)) : 100L;
        return DORIS_TYPE_VARCHAR + "(" + (int) Math.min(len * 4, 65533L) + ")"; // by [GLM] CHB MySQL字符长度→Doris字节长度乘utf8mb4系数4，防中文值超长被Stream Load过滤
    }
    /** Doris JDBC 连接（执行 ALTER 等结构变更）；带兜底 connect/socket 超时，
     *  防止 Doris 不可达时无限挂起并占死 CONTROL_LOCK // by [GLM] CHB */
    private Connection getDorisConnection() throws java.sql.SQLException {
        return DriverManager.getConnection(
                dorisConfig.getSafeJdbcUrl(), dorisConfig.getUsername(), dorisConfig.getPassword());
    }
    /** CDC 落 {target}_cdc_data staging 表，批量任务直接写目标表。
     *  // by [GLM] CHB Sonar S2077：target_table 为用户输入（SyncTaskRequest 仅 @NotBlank），
     *  其结果被拼接进 SHOW TABLES / DESCRIBE / TRUNCATE / CREATE TABLE 等 DDL，落配置前补标识符白名单（fail-closed），
     *  与 SeaTunnelJobManager.submitCdcJob 的目标表名守卫同口径。 */
    String physicalTargetTable(DwSyncTask task) {
        String target = task.getTargetTable().replace(dorisConfig.getDatabase() + ".", "").toLowerCase();
        String physical = "cdc".equalsIgnoreCase(task.getSyncMode()) ? target + "_cdc_data" : target;
        if (!SAFE_IDENTIFIER.matcher(physical).matches()) {
            throw new BusinessException("目标表名非法（仅允许字母、数字、下划线、$），已拒绝执行 SQL：" + physical);
        }
        return physical;
    }
    /** 提交前清空目标表。CDC 清 staging 表（失败可忽略：UNIQUE KEY 幂等，重灌覆盖）；
     *  批量任务清业务表——失败必须阻断提交：DUPLICATE KEY 表无主键去重，TRUNCATE 失败后
     *  全量 SELECT 追加到旧数据上会把行数翻倍（静默数据错误）。 */
    // S2077 局部抑制：targetTable 由 physicalTargetTable 的 SAFE_IDENTIFIER 白名单校验，库名为内部配置；
    // TRUNCATE 的标识符无法参数化，注入面已由白名单消除。
    @SuppressWarnings("java:S2077")
    private void truncateTargetTable(DwSyncTask task) {
        String targetTable = physicalTargetTable(task);
        boolean cdc = "cdc".equalsIgnoreCase(task.getSyncMode());
        try (Connection conn = getDorisConnection(); Statement stmt = conn.createStatement()) {
            // S2077：targetTable 来自 physicalTargetTable（标识符白名单校验），库名为内部配置
            stmt.execute("TRUNCATE TABLE `" + dorisConfig.getDatabase() + "`.`" + targetTable + "`");
            log.info("提交前已清空目标表，等待全量快照重建: task={}, table={}", task.getId(), targetTable);
        } catch (Exception e) {
            if (cdc) {
                log.warn("清空 CDC 目标表失败（表可能尚未创建，忽略）: table={}, error={}", targetTable, e.getMessage());
            } else {
                throw new BusinessException("批量同步清空目标表失败（为防数据重复追加已阻断启动，请检查 Doris 表状态）: "
                        + targetTable + "，" + e.getMessage());
            }
        }
    }
    private void startInternal(DwSyncTask task) {
        Long id = task.getId();
        log.info("[start] 开始启动同步任务, id={}", id);
        if (STATUS_RUNNING.equals(task.getStatus()) || STATUS_SYNCING.equals(task.getStatus())) {
            throw new BusinessException("任务已在运行中");
        }
        if ("cdc".equalsIgnoreCase(task.getSyncMode()) && !cdcControlEnabled) {
            throw new BusinessException("当前实例已禁用 CDC 控制面，请在 1.29 数据仓实例上执行启动");
        }
        // 【同任务双作业护栏】调度器读到 CANCELED 会把任务置 error 并自动重启，但引擎侧
        // 旧作业可能实际仍在运行（取消确认有反查时延/取消未生效）；手工启动、批量子重试
        // 同理。此时若继续走建表→TRUNCATE→提交，会出现同一目标表两个作业双写，且
        // TRUNCATE 会清掉正在流式的数据。因此先于建表/清空按 jobName 查引擎：
        // 已有活跃作业则直接接管（修正任务状态），不再重复提交。
        // by [GLM] CHB 同任务双作业护栏
        // 2026-11-05 [FIX] by [GLM] CHB：target_table 存逻辑名（datahub.dm_xxx），引擎 sink 是
        // dm_xxx_cdc_data 物理名——必须传 physicalTargetTable，否则护栏对 CDC 永远 0 命中
        String activeJobId = seaTunnelJobManager.findActiveJobIdByTask(task.getName(), physicalTargetTable(task));
        if (activeJobId != null) {
            String activeStatus = "cdc".equalsIgnoreCase(task.getSyncMode()) ? STATUS_RUNNING : STATUS_SYNCING;
            syncTaskMapper.updateStatus(id, activeStatus, activeJobId);
            log.warn("检测到同任务活跃作业，跳过重复提交并接管现有作业：id={}, table={}, jobId={}",
                    id, task.getSourceTable(), activeJobId);
            return;
        }
        // 启动前二次校验字段同步策略（防止绕过创建接口或源表主键/目标表结构变化后启动异常）
        List<ColumnPolicyDTO> policies = parseColumnPoliciesJson(task.getColumnPolicies());
        if (!policies.isEmpty()) {
            validateAndSerializeColumnPolicies(task.getSourceDatasourceId(), task.getSourceTable(),
                    task.getTargetTable(), task.getSyncMode(), policies, null);
        }
        // 目标表不存在时按源表结构自动建表（CDC 需 UNIQUE KEY + 源表主键）
        ensureTargetTableExists(task);
        // 每次同步启动前检查源表与 Doris 目标表结构：源表新增列自动补齐到目标表
        syncTargetSchemaIfChanged(task);
        // CDC 作业 startup.mode=initial 本身就是全量快照；批量任务也是全量 SELECT：
        // 提交前清空目标表，使快照后与源表完全一致。CDC 侧同时清除作业离线期间
        // 丢失 DELETE 事件造成的幽灵行；批量侧防止 DUPLICATE KEY 表重复追加翻倍。
        truncateTargetTable(task);
        try {
            String jobId = seaTunnelJobManager.submitCdcJob(task);
            String status = "cdc".equalsIgnoreCase(task.getSyncMode()) ? STATUS_RUNNING : STATUS_SYNCING;
            syncTaskMapper.updateStatus(id, status, jobId);
            log.info("SeaTunnel {} 作业已提交：id={}, table={}, jobId={}",
                    "cdc".equalsIgnoreCase(task.getSyncMode()) ? "MySQL binlog CDC" : "JDBC batch", id, task.getSourceTable(), jobId);
        } catch (Exception e) {
            log.error("同步任务启动失败：id={}", id, e);
            throw new BusinessException("启动同步任务失败：" + e.getMessage());
        }
    }
    /**
     * 停止同步任务
     *
     * @param id 任务 ID
     */
    @Override
    public void stop(Long id) {
        DwSyncTask task = requireTask(id);
        boolean cdc = "cdc".equalsIgnoreCase(task.getSyncMode());
        if (!cdc) {
            // by [GLM] CHB 批量任务停止同样走集群锁（与 start/restart 对齐）
            boolean acquired = cdcClusterLock.tryRun(CdcClusterLock.CONTROL_LOCK, () -> {
                stopInternal(requireTask(id));
            });
            if (!acquired) {
                throw new BusinessException("同步控制操作正在其他数据仓实例执行，请稍后重试");
            }
            return;
        }
        boolean acquired = cdcClusterLock.tryRun(CdcClusterLock.CONTROL_LOCK, () -> {
            stopInternal(requireTask(id));
        });
        if (!acquired) {
            throw new BusinessException("CDC 控制操作正在其他数据仓实例执行，请稍后重试");
        }
    }
    private void stopInternal(DwSyncTask task) {
        Long id = task.getId();
        log.info("[stop] 开始停止同步任务, id={}", id);
        if (!STATUS_RUNNING.equals(task.getStatus()) && !STATUS_SYNCING.equals(task.getStatus())) {
            throw new BusinessException("任务未在运行");
        }
        if ("cdc".equalsIgnoreCase(task.getSyncMode()) && !cdcControlEnabled) {
            throw new BusinessException("当前实例已禁用 CDC 控制面，请在 1.29 数据仓实例上执行停止");
        }
        try {
            if (task.getSeatunnelJobId() != null && !task.getSeatunnelJobId().isBlank()) {
                seaTunnelJobManager.stopJobAndWait(task.getSeatunnelJobId());
            }
            syncTaskMapper.updateStatus(id, STATUS_STOPPED, null);
            log.info("同步任务停止：id={}", id);
        } catch (Exception e) {
            log.error("同步任务停止失败：id={}", id, e);
            throw new BusinessException("停止同步任务失败：" + e.getMessage());
        }
    }
    /**
     * 删除同步任务
     *
     * @param id 任务 ID
     */
    @Override
    public void delete(Long id) {
        log.info("[delete] 开始删除同步任务, id={}", id);
        // by [GLM] CHB 删除同样走集群锁（与 start/stop/restart 对齐，防与其它实例启停竞态）
        boolean acquired = cdcClusterLock.tryRun(CdcClusterLock.CONTROL_LOCK, () -> {
            DwSyncTask task = syncTaskMapper.selectById(id);
            if (task == null) {
                throw new BusinessException("同步任务不存在");
            }
            if (STATUS_RUNNING.equals(task.getStatus()) || STATUS_SYNCING.equals(task.getStatus())) {
                throw new BusinessException("请先停止任务再删除");
            }
            syncTaskMapper.deleteById(id);
            log.info("同步任务删除：id={}", id);
        });
        if (!acquired) {
            throw new BusinessException("同步控制操作正在其他数据仓实例执行，请稍后重试");
        }
    }
    /**
     * 重启同步任务（先停后启）
     *
     * @param id 任务 ID
     */
    @Override
    public CdcRestartBatchVO submitRestartAllCdcTasks() {
        if (!cdcControlEnabled) {
            throw new BusinessException("当前实例已禁用 CDC 控制面，请在 1.29 数据仓实例上执行重启");
        }
        CdcRestartBatchVO[] out = new CdcRestartBatchVO[1];
        boolean acquired = cdcClusterLock.tryRun(CdcClusterLock.RESTART_BATCH_SUBMIT_LOCK, () -> out[0] = doSubmitRestartBatch());
        if (!acquired) {
            throw new BusinessException("CDC 批次提交锁冲突（其他实例正在提交），请稍后重试");
        }
        return out[0];
    }
    /**
     * 批次提交（短锁内执行）：批次进度落 DB（多 pod 共享），执行在线程池内推进并持续写库。
     * 提交前先把心跳停更的 RUNNING 批次标记为 INTERRUPTED（执行实例崩溃/重启的残留）。
     */
    private CdcRestartBatchVO doSubmitRestartBatch() {
        // 执行实例存活心跳：RUNNING 且 15 分钟无进度更新视为中断（单任务重启含 SeaTunnel 停启最多分钟级）
        restartBatchMapper.interruptStaleRunning(LocalDateTime.now(TimeZones.CN).minusMinutes(15),
                "执行实例心跳停更，判定为实例中断");
        if (restartBatchMapper.countActive() > 0) {
            throw new BusinessException("已有 CDC 批量重启正在执行，请稍后重试");
        }
        List<DwSyncTask> tasks = syncTaskMapper.selectAllCdcTasks();
        DwSyncRestartBatch batch = new DwSyncRestartBatch();
        String batchId = UUID.randomUUID().toString();
        batch.setBatchId(batchId);
        batch.setStatus("QUEUED");
        batch.setTotal(tasks.size());
        batch.setSubmittedAt(LocalDateTime.now(TimeZones.CN));
        restartBatchMapper.insert(batch);
        try {
            cdcRestartExecutor.execute(() -> runRestartBatch(batchId, tasks));
        } catch (RejectedExecutionException e) {
            batch.setStatus(BATCH_STATUS_FAILED);
            batch.setFinishedAt(LocalDateTime.now(TimeZones.CN));
            restartBatchMapper.updateProgress(batch);
            throw new BusinessException("CDC 重启队列已满，请稍后重试");
        }
        return toBatchVO(restartBatchMapper.selectByBatchId(batchId));
    }
    @Override
    public CdcRestartBatchVO getCdcRestartBatch(String batchId) {
        // 惰性中断治理：执行实例崩溃后批次会停在 RUNNING，这里按心跳兜底判定
        restartBatchMapper.interruptStaleRunning(LocalDateTime.now(TimeZones.CN).minusMinutes(15),
                "执行实例心跳停更，判定为实例中断");
        DwSyncRestartBatch batch = restartBatchMapper.selectByBatchId(batchId);
        if (batch == null) {
            throw new BusinessException("CDC 重启批次不存在或已过期清理，batchId=" + batchId);
        }
        return toBatchVO(batch);
    }
    private void runRestartBatch(String batchId, List<DwSyncTask> tasks) {
        DwSyncRestartBatch batch = new DwSyncRestartBatch();
        batch.setBatchId(batchId);
        batch.setStatus("RUNNING");
        batch.setTotal(tasks.size());
        List<String> errors = new CopyOnWriteArrayList<>();
        int[] started = {0};
        int[] failed = {0};
        try {
            boolean acquired = cdcClusterLock.tryRun(CdcClusterLock.CONTROL_LOCK, () ->
                    restartAllBatchTasks(batchId, tasks, batch, started, failed, errors));
            if (!acquired) {
                batch.setStatus(BATCH_STATUS_FAILED);
                errors.add("另一数据仓实例正在执行 CDC 控制操作");
            }
        } catch (Exception e) {
            batch.setStatus(BATCH_STATUS_FAILED);
            errors.add("批次异常: " + e.getMessage());
            log.error("CDC 批量重启批次异常: batchId={}", batchId, e);
        } finally {
            batch.setActiveTaskId(null);
            batch.setActiveTable(null);
            batch.setFinishedAt(LocalDateTime.now(TimeZones.CN));
            batch.setErrors(toErrorsJson(errors));
            restartBatchMapper.updateProgress(batch);
            restartBatchMapper.deleteOldFinished(20);
        }
    }
    /** 批次内逐任务重启并推进 DB 心跳进度 // by [GLM] CHB S3776 整块提取（原 tryRun lambda 体） */
    private void restartAllBatchTasks(String batchId, List<DwSyncTask> tasks, DwSyncRestartBatch batch,
                                      int[] started, int[] failed, List<String> errors) {
        int processed = 0;
        for (DwSyncTask taskSnapshot : tasks) {
            DwSyncTask task = requireTask(taskSnapshot.getId());
            batch.setActiveTaskId(task.getId());
            batch.setActiveTable(task.getSourceTable());
            try {
                restartCdcTaskInternal(task);
                started[0]++;
            } catch (Exception e) {
                failed[0]++;
                errors.add(task.getSourceTable() + ": " + e.getMessage());
                log.warn("重启 CDC 任务失败: batchId={}, taskId={}, table={}, error={}",
                        batchId, task.getId(), task.getSourceTable(), e.getMessage());
            }
            processed++;
            // 每个任务推进一次 DB 进度（update_time 即心跳），多实例下前端可实时轮询
            batch.setProcessed(processed);
            batch.setStarted(started[0]);
            batch.setFailed(failed[0]);
            restartBatchMapper.updateProgress(batch);
            // 错峰提交：见 cdcRestartStaggerMs 的 javadoc——最后一个任务后不再等待。
            // 心跳安全：每任务推进一次 DB（间隔远小于 interruptStaleRunning 的 15 分钟阈值）。
            if (cdcRestartStaggerMs > 0 && processed < tasks.size()) {
                try {
                    Thread.sleep(cdcRestartStaggerMs);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    int remaining = tasks.size() - processed;
                    failed[0] += remaining;
                    errors.add("批次被中断：已处理 " + processed + "/" + tasks.size()
                            + "，剩余 " + remaining + " 个任务未重启");
                    break;
                }
            }
        }
        batch.setStatus(failed[0] == 0 ? "SUCCEEDED" : "COMPLETED_WITH_ERRORS");
    }
    /** 批次实体 → 对外 VO（errors 为 JSON 数组字符串，还原为列表 // by [GLM] CHB S3077 配套改 CopyOnWriteArrayList） */
    private CdcRestartBatchVO toBatchVO(DwSyncRestartBatch batch) {
        CdcRestartBatchVO vo = new CdcRestartBatchVO();
        vo.setBatchId(batch.getBatchId());
        vo.setStatus(batch.getStatus());
        vo.setTotal(batch.getTotal());
        vo.setProcessed(batch.getProcessed());
        vo.setStarted(batch.getStarted());
        vo.setFailed(batch.getFailed());
        vo.setActiveTaskId(batch.getActiveTaskId());
        vo.setActiveTable(batch.getActiveTable());
        vo.setErrors(new CopyOnWriteArrayList<>(fromErrorsJson(batch.getErrors())));
        vo.setSubmittedAt(batch.getSubmittedAt());
        vo.setFinishedAt(batch.getFinishedAt());
        return vo;
    }
    private String toErrorsJson(List<String> errors) {
        if (errors == null || errors.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(errors);
        } catch (Exception e) {
            return String.join("；", errors);
        }
    }
    private List<String> fromErrorsJson(String json) {
        if (json == null || json.isBlank()) {
            return new ArrayList<>();
        }
        try {
            return objectMapper.readValue(json, objectMapper.getTypeFactory().constructCollectionType(List.class, String.class));
        } catch (Exception e) {
            return new ArrayList<>(List.of(json));
        }
    }
    private void restartCdcTaskInternal(DwSyncTask task) {
        String oldJobId = task.getSeatunnelJobId();
        if (oldJobId != null && !oldJobId.isBlank() && !oldJobId.startsWith("cdc-")) {
            JsonNode oldStatus = seaTunnelJobManager.getJobStatus(oldJobId);
            if (oldStatus == null) {
                // SeaTunnel 明确表示旧作业不存在（如集群重启后丢失）：无需停止，直接提交新作业。
                // 网络类"状态未知"会在 getJobStatus 内抛异常，仍然拒绝提交，防止双作业并写。
                log.warn("旧 SeaTunnel 作业已不存在，直接提交新作业: taskId={}, oldJobId={}", task.getId(), oldJobId);
            } else {
                String jobStatus = oldStatus.path("jobStatus").asText(
                        oldStatus.path("status").asText("")).toUpperCase();
                if ("RUNNING".equals(jobStatus) || "CREATED".equals(jobStatus)
                        || "SCHEDULED".equals(jobStatus) || "STARTING".equals(jobStatus)) {
                    seaTunnelJobManager.stopJobAndWait(oldJobId);
                }
            }
        }
        syncTaskMapper.updateStatus(task.getId(), STATUS_STOPPED, null);
        DwSyncTask latestTask = requireTask(task.getId());
        startInternal(latestTask);
    }
    @Override
    public void restart(Long id) {
        DwSyncTask task = requireTask(id);
        boolean cdc = "cdc".equalsIgnoreCase(task.getSyncMode());
        if (!cdc) {
            // by [GLM] CHB 批量任务重启同样走集群锁：
            // 双实例并发 TRUNCATE/INSERT 对 DUPLICATE KEY 表会行数翻倍，与 CDC 同等防护
            boolean acquired = cdcClusterLock.tryRun(CdcClusterLock.CONTROL_LOCK,
                    () -> restartCdcTaskInternal(requireTask(id)));
            if (!acquired) {
                throw new BusinessException("同步控制操作正在其他数据仓实例执行，请稍后重试");
            }
            log.info("同步任务重启成功：id={}", id);
            return;
        }
        boolean acquired = cdcClusterLock.tryRun(CdcClusterLock.CONTROL_LOCK,
                () -> restartCdcTaskInternal(requireTask(id)));
        if (!acquired) {
            throw new BusinessException("CDC 控制操作正在其他数据仓实例执行，请稍后重试");
        }
        log.info("同步任务重启成功：id={}", id);
    }
    private SyncTaskVO toVO(DwSyncTask task) {
        SyncTaskVO vo = new SyncTaskVO();
        vo.setId(task.getId());
        vo.setName(task.getName());
        vo.setSourceDatasourceId(task.getSourceDatasourceId());
        vo.setSourceTable(task.getSourceTable());
        vo.setTargetTable(task.getTargetTable());
        vo.setSyncMode(task.getSyncMode());
        vo.setCronExpression(task.getCronExpression());
        vo.setSeatunnelJobId(task.getSeatunnelJobId());
        vo.setStatus(task.getStatus());
        vo.setLastSyncTime(task.getLastSyncTime());
        vo.setSyncCount(task.getSyncCount());
        vo.setErrorMessage(task.getErrorMessage());
        vo.setExcludeColumns(parseExcludeColumns(task));
        vo.setColumnPolicies(parseColumnPoliciesJson(task.getColumnPolicies()));
        vo.setSchemaChangePolicy(normalizeSchemaChangePolicy(task.getSchemaChangePolicy()));
        vo.setCreateTime(task.getCreateTime());
        // 填充数据源名称（单实体路径保持逐条查询：详情/创建后返回等低频场景）
        if (task.getSourceDatasourceId() != null) {
            try {
                DwDatasource ds = datasourceMapper.selectById(task.getSourceDatasourceId());
                if (ds != null) {
                    vo.setSourceDatasourceName(ds.getName());
                }
            } catch (Exception e) {
                log.warn("查询数据源名称失败: id={}", task.getSourceDatasourceId(), e);
            }
        }
        return vo;
    }
    /** // by [GLM] CHB - 列表页专用：数据源名称由批量查询的 Map 回填 */
    private SyncTaskVO toVO(DwSyncTask task, Map<Long, String> nameById) {
        SyncTaskVO vo = new SyncTaskVO();
        vo.setId(task.getId());
        vo.setName(task.getName());
        vo.setSourceDatasourceId(task.getSourceDatasourceId());
        vo.setSourceDatasourceName(task.getSourceDatasourceId() != null
                ? nameById.get(task.getSourceDatasourceId()) : null);
        vo.setSourceTable(task.getSourceTable());
        vo.setTargetTable(task.getTargetTable());
        vo.setSyncMode(task.getSyncMode());
        vo.setCronExpression(task.getCronExpression());
        vo.setSeatunnelJobId(task.getSeatunnelJobId());
        vo.setStatus(task.getStatus());
        vo.setLastSyncTime(task.getLastSyncTime());
        vo.setSyncCount(task.getSyncCount());
        vo.setErrorMessage(task.getErrorMessage());
        vo.setExcludeColumns(parseExcludeColumns(task));
        vo.setColumnPolicies(parseColumnPoliciesJson(task.getColumnPolicies()));
        vo.setSchemaChangePolicy(normalizeSchemaChangePolicy(task.getSchemaChangePolicy()));
        vo.setCreateTime(task.getCreateTime());
        return vo;
    }
    /**
     * // by [GLM] CHB - 批量收集任务引用的数据源名称（一次 IN 查询）
     */
    private Map<Long, String> datasourceNamesOf(List<DwSyncTask> tasks) {
        List<Long> ids = tasks.stream()
                .map(DwSyncTask::getSourceDatasourceId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        if (ids.isEmpty()) {
            return Map.of();
        }
        try {
            Map<Long, String> nameById = new LinkedHashMap<>();
            for (DwDatasource ds : datasourceMapper.selectByIds(ids)) {
                nameById.put(ds.getId(), ds.getName());
            }
            return nameById;
        } catch (Exception e) {
            log.warn("批量查询数据源名称失败: {}", e.getMessage());
            return Map.of();
        }
    }

    /** 严禁同步密码历史表，防止历史凭据外泄进数仓 */
    private static void validateForbiddenSourceTable(String sourceTable) {
        if (sourceTable == null) {
            return;
        }
        String normalized = sourceTable.trim().toLowerCase();
        int dotIdx = normalized.lastIndexOf('.');
        String tableOnly = dotIdx >= 0 ? normalized.substring(dotIdx + 1) : normalized;
        if ("sys_user_password_history".equals(tableOnly)) {
            throw new BusinessException("出于安全基线要求，禁止同步 sys_user_password_history 表");
        }
    }

    /** 规范化并校验排除列名列表，序列化为逗号分隔串（空列表返回 null） */
    static String serializeExcludeColumns(List<String> excludeColumns) {
        if (excludeColumns == null || excludeColumns.isEmpty()) {
            return null;
        }
        LinkedHashSet<String> normalized = new LinkedHashSet<>();
        for (String col : excludeColumns) {
            if (col == null || col.isBlank()) {
                continue;
            }
            String lower = col.trim().toLowerCase();
            if (!SAFE_IDENTIFIER.matcher(lower).matches()) {
                throw new BusinessException("排除列名非法（仅允许字母、数字、下划线、$）：" + col);
            }
            normalized.add(lower);
        }
        return normalized.isEmpty() ? null : String.join(",", normalized);
    }

    static List<String> parseExcludeColumns(DwSyncTask task) {
        if (task == null || task.getExcludeColumns() == null || task.getExcludeColumns().isBlank()) {
            return List.of();
        }
        LinkedHashSet<String> cols = new LinkedHashSet<>();
        for (String part : task.getExcludeColumns().split(",")) {
            String trimmed = part.trim().toLowerCase();
            if (!trimmed.isEmpty()) {
                cols.add(trimmed);
            }
        }
        return List.copyOf(cols);
    }

    /** 按任务 excludeColumns 过滤源表列映射（大小写不敏感） */
    static Map<String, String> filterExcludedColumns(Map<String, String> sourceColumns, DwSyncTask task) {
        if (sourceColumns == null || sourceColumns.isEmpty()) {
            return sourceColumns;
        }
        List<String> excluded = parseExcludeColumns(task);
        if (excluded.isEmpty()) {
            return sourceColumns;
        }
        Set<String> excludedSet = new LinkedHashSet<>(excluded);
        Map<String, String> filtered = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : sourceColumns.entrySet()) {
            if (!excludedSet.contains(entry.getKey().toLowerCase())) {
                filtered.put(entry.getKey(), entry.getValue());
            }
        }
        return filtered;
    }

    // ── 字段级同步与脱敏策略：元数据分级查询、双端校验与 Doris 类型适配 ──────────

    @Override
    public SourceColumnsResponseVO getSourceColumns(SourceColumnsQuerySo so) {
        validateSyncSourceDatasource(so.getDatasourceId());
        DwDatasource ds = datasourceMapper.selectById(so.getDatasourceId());
        String dialect = sourceDialect(ds);
        JsonNode cfg;
        try {
            cfg = objectMapper.readTree(ds.getConfiguration());
        } catch (Exception e) {
            throw new BusinessException("数据源配置解析失败");
        }
        String host = cfg.path("host").asText("");
        int port = cfg.path("port").asInt(defaultPort(dialect));
        String database = cfg.path("database").asText("");
        String username = cfg.path("username").asText("root");
        String password = cfg.path("password").asText("");
        if (host.isBlank() || database.isBlank()) {
            throw new BusinessException("数据源缺少 host 或 database 配置");
        }
        try {
            List<RawColumnMeta> rawCols = readSourceColumnMetas(dialect, host, port, database, so.getTableName(), username, password);
            Set<String> pkSet = new LinkedHashSet<>();
            for (String pk : readSourcePrimaryKeys(dialect, host, port, database, so.getTableName(), username, password)) {
                pkSet.add(pk.toLowerCase());
            }
            boolean targetExists = false;
            Set<String> dorisNotNullNoDefault = Set.of();
            if (so.getTargetTable() != null && !so.getTargetTable().isBlank()) {
                DwSyncTask tmp = new DwSyncTask();
                tmp.setTargetTable(so.getTargetTable());
                tmp.setSyncMode(so.getSyncMode() != null ? so.getSyncMode() : "cdc");
                String physical = physicalTargetTable(tmp);
                targetExists = dorisTableExists(physical);
                if (targetExists) {
                    dorisNotNullNoDefault = readDorisNotNullWithoutDefaultColumns(physical);
                }
            }
            List<SourceColumnMetaVO> result = new ArrayList<>();
            for (RawColumnMeta col : rawCols) {
                boolean isPk = pkSet.contains(col.columnName().toLowerCase());
                ColumnSensitivityClassifier.ClassificationResult cls =
                        sensitivityClassifier.classify(col.columnName(), col.comment());
                String action = isPk ? ColumnSensitivityClassifier.ACTION_SYNC : cls.recommendedAction();
                String level = cls.sensitiveLevel();
                boolean notNullConflict = dorisNotNullNoDefault.contains(col.columnName().toLowerCase());
                result.add(new SourceColumnMetaVO(
                        col.columnName(),
                        col.dataType(),
                        col.comment(),
                        isPk,
                        col.nullable(),
                        col.defaultValue(),
                        level,
                        cls.sensitiveTag(),
                        action,
                        isPk ? null : cls.recommendedMaskRule(),
                        notNullConflict
                ));
            }
            return new SourceColumnsResponseVO(targetExists, result);
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.warn("读取源表字段元数据失败: datasourceId={}, table={}, error={}",
                    so.getDatasourceId(), so.getTableName(), e.getMessage());
            throw new BusinessException("读取源表字段元数据失败：" + e.getMessage());
        }
    }

    private record RawColumnMeta(String columnName, String dataType, String comment, boolean nullable, String defaultValue) {}

    private List<RawColumnMeta> readSourceColumnMetas(String dialect, String host, int port, String database,
                                                      String table, String username, String password) throws SQLException {
        boolean pg = "pg".equals(dialectFamily(dialect));
        Map<Integer, RawColumnMeta> byOrdinal = new java.util.TreeMap<>();
        String url = pg
                ? "jdbc:postgresql://" + host + ":" + port + "/" + database + "?connectTimeout=5&socketTimeout=30"
                : "jdbc:mysql://" + host + ":" + port + "/" + database
                + "?useUnicode=true&characterEncoding=UTF-8&useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&connectTimeout=5000&socketTimeout=30000";
        try (Connection conn = DriverManager.getConnection(url, username, password)) {
            DatabaseMetaData meta = conn.getMetaData();
            try (ResultSet rs = meta.getColumns(pg ? null : database, pg ? "public" : null, table, null)) {
                while (rs.next()) {
                    String name = pg ? rs.getString(JDBC_COLUMN_NAME) : rs.getString(JDBC_COLUMN_NAME).toLowerCase();
                    String type = rs.getString("TYPE_NAME");
                    int size = rs.getInt("COLUMN_SIZE");
                    int digits = rs.getInt("DECIMAL_DIGITS");
                    String fullType = size > 0 ? (digits > 0 ? type + "(" + size + "," + digits + ")" : type + "(" + size + ")") : type;
                    String remarks = rs.getString("REMARKS");
                    int nullableFlag = rs.getInt("NULLABLE");
                    boolean nullable = nullableFlag != DatabaseMetaData.columnNoNulls;
                    String defVal = rs.getString("COLUMN_DEF");
                    byOrdinal.put(rs.getInt("ORDINAL_POSITION"), new RawColumnMeta(name, fullType, remarks, nullable, defVal));
                }
            }
        }
        return new ArrayList<>(byOrdinal.values());
    }

    @SuppressWarnings("java:S2077")
    private Set<String> readDorisNotNullWithoutDefaultColumns(String physicalTable) {
        Set<String> cols = new LinkedHashSet<>();
        try (Connection conn = getDorisConnection(); Statement stmt = conn.createStatement()) {
            stmt.setQueryTimeout(dorisConfig.getQueryTimeout());
            try (ResultSet rs = stmt.executeQuery(DESCRIBE_PREFIX + dorisConfig.getDatabase() + "`.`" + physicalTable + "`")) {
                while (rs.next()) {
                    String colName = rs.getString(1);
                    String isNull = rs.getString(3);
                    String defaultVal = rs.getString(5);
                    if ("NO".equalsIgnoreCase(isNull) && (defaultVal == null || "NULL".equalsIgnoreCase(defaultVal))) {
                        cols.add(colName.toLowerCase());
                    }
                }
            }
        } catch (Exception e) {
            log.debug("读取 Doris 目标表 NOT NULL 列失败（忽略）: table={}, error={}", physicalTable, e.getMessage());
        }
        return cols;
    }

    static String normalizeSchemaChangePolicy(String policy) {
        if (policy == null || policy.isBlank()) {
            return "WHITELIST";
        }
        String upper = policy.trim().toUpperCase();
        if (!"WHITELIST".equals(upper) && !"BLACKLIST".equals(upper)) {
            throw new BusinessException("不支持的源表新增列策略（仅支持 WHITELIST 或 BLACKLIST）：" + policy);
        }
        return upper;
    }

    private String validateAndSerializeColumnPolicies(Long datasourceId,
                                                       String sourceTable,
                                                       String targetTable,
                                                       String syncMode,
                                                       List<ColumnPolicyDTO> policies,
                                                       Long operatorId) {
        if (policies == null || policies.isEmpty()) {
            return null;
        }
        Set<String> seen = new LinkedHashSet<>();
        int keptCount = 0;
        Map<String, ColumnPolicyDTO> policyByLower = new LinkedHashMap<>();
        for (ColumnPolicyDTO p : policies) {
            if (p == null || p.getColumnName() == null || p.getColumnName().isBlank()) {
                continue;
            }
            String col = SeaTunnelMaskSqlBuilder.requireSafeIdentifier(p.getColumnName(), "字段名");
            String lower = col.toLowerCase();
            if (!seen.add(lower)) {
                throw new BusinessException("字段策略配置存在重复列：" + col);
            }
            String action = p.getAction() == null || p.getAction().isBlank()
                    ? ColumnSensitivityClassifier.ACTION_SYNC
                    : p.getAction().trim().toUpperCase();
            if (!ColumnSensitivityClassifier.ACTION_SYNC.equals(action)
                    && !ColumnSensitivityClassifier.ACTION_MASK.equals(action)
                    && !ColumnSensitivityClassifier.ACTION_EXCLUDE.equals(action)) {
                throw new BusinessException("不支持的字段同步策略：" + p.getAction());
            }
            p.setColumnName(col);
            p.setAction(action);
            if (ColumnSensitivityClassifier.ACTION_MASK.equals(action)) {
                String rule = SeaTunnelMaskSqlBuilder.normalizeMaskRule(p.getMaskRule());
                p.setMaskRule(rule);
                if (ColumnSensitivityClassifier.MASK_HASH_SHA256.equals(rule)) {
                    SeaTunnelMaskSqlBuilder.extractSaltRef(p);
                }
            } else {
                p.setMaskRule(null);
            }
            if (!ColumnSensitivityClassifier.ACTION_EXCLUDE.equals(action)) {
                keptCount++;
            }
            policyByLower.put(lower, p);
        }
        if (keptCount == 0) {
            throw new BusinessException("至少需要保留一个同步列，不能将所有列设为忽略同步");
        }

        DwDatasource ds = datasourceMapper.selectById(datasourceId);
        if (ds != null && ds.getConfiguration() != null && !ds.getConfiguration().isBlank()) {
            validateAgainstSourceAndTarget(ds, sourceTable, targetTable, syncMode, policyByLower);
        }

        for (ColumnPolicyDTO p : policyByLower.values()) {
            ColumnSensitivityClassifier.ClassificationResult cls = sensitivityClassifier.classify(p.getColumnName(), null);
            String level = p.getSensitiveLevel() != null ? p.getSensitiveLevel() : cls.sensitiveLevel();
            if (ColumnSensitivityClassifier.LEVEL_CREDENTIAL.equalsIgnoreCase(level)
                    && !ColumnSensitivityClassifier.ACTION_EXCLUDE.equals(p.getAction())) {
                log.warn("[AUDIT][CDC-COLUMN-POLICY] 高危凭证字段已按用户确认放行同步: table={}, column={}, action={}, operatorId={}",
                        sourceTable, p.getColumnName(), p.getAction(), operatorId);
            }
        }

        try {
            return objectMapper.writeValueAsString(new ArrayList<>(policyByLower.values()));
        } catch (Exception e) {
            throw new BusinessException("序列化字段同步策略失败：" + e.getMessage());
        }
    }

    private void validateAgainstSourceAndTarget(DwDatasource ds,
                                                String sourceTable,
                                                String targetTable,
                                                String syncMode,
                                                Map<String, ColumnPolicyDTO> policyByLower) {
        String dialect = sourceDialect(ds);
        JsonNode cfg;
        try {
            cfg = objectMapper.readTree(ds.getConfiguration());
        } catch (Exception e) {
            return;
        }
        String host = cfg.path("host").asText("");
        int port = cfg.path("port").asInt(defaultPort(dialect));
        String database = cfg.path("database").asText("");
        String username = cfg.path("username").asText("root");
        String password = cfg.path("password").asText("");
        if (host.isBlank() || database.isBlank()) {
            return;
        }
        try {
            Map<String, String> sourceCols = readSourceColumns(dialect, host, port, database, sourceTable, username, password);
            if (!sourceCols.isEmpty()) {
                Set<String> sourceLower = sourceCols.keySet().stream().map(String::toLowerCase).collect(Collectors.toSet());
                for (String colLower : policyByLower.keySet()) {
                    if (!sourceLower.contains(colLower)) {
                        throw new BusinessException("字段不存在于源表当前 Schema 中：" + policyByLower.get(colLower).getColumnName());
                    }
                }
            }
            List<String> pkCols = readSourcePrimaryKeys(dialect, host, port, database, sourceTable, username, password);
            for (String pk : pkCols) {
                ColumnPolicyDTO pkPolicy = policyByLower.get(pk.toLowerCase());
                if (pkPolicy != null && !ColumnSensitivityClassifier.ACTION_SYNC.equals(pkPolicy.getAction())) {
                    throw new BusinessException("主键列 [" + pk + "] 必须保持原值同步(SYNC)，禁止忽略或脱敏");
                }
            }
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.warn("源表 Schema/主键校验跳过（源库暂不可达）: table={}, error={}", sourceTable, e.getMessage());
        }

        if (targetTable != null && !targetTable.isBlank()) {
            try {
                DwSyncTask tmp = new DwSyncTask();
                tmp.setTargetTable(targetTable);
                tmp.setSyncMode(syncMode != null ? syncMode : "cdc");
                String physical = physicalTargetTable(tmp);
                if (dorisTableExists(physical)) {
                    Set<String> notNullCols = readDorisNotNullWithoutDefaultColumns(physical);
                    for (ColumnPolicyDTO p : policyByLower.values()) {
                        if (ColumnSensitivityClassifier.ACTION_EXCLUDE.equals(p.getAction())
                                && notNullCols.contains(p.getColumnName().toLowerCase())) {
                            throw new BusinessException("目标 Doris 表 [" + physical + "] 中列 ["
                                    + p.getColumnName() + "] 为 NOT NULL 且无默认值，忽略同步将导致写入失败，请调整目标表约束或改为原值/脱敏同步");
                        }
                    }
                }
            } catch (BusinessException e) {
                throw e;
            } catch (Exception e) {
                log.debug("Doris 目标表冲突预检跳过: error={}", e.getMessage());
            }
        }
    }

    private String resolveExcludeColumnsForStorage(List<ColumnPolicyDTO> policies, List<String> legacyExcludeColumns) {
        if (policies != null && !policies.isEmpty()) {
            List<String> excluded = policies.stream()
                    .filter(p -> p != null && ColumnSensitivityClassifier.ACTION_EXCLUDE.equalsIgnoreCase(p.getAction()))
                    .map(ColumnPolicyDTO::getColumnName)
                    .toList();
            return serializeExcludeColumns(excluded);
        }
        return serializeExcludeColumns(legacyExcludeColumns);
    }

    private List<ColumnPolicyDTO> parseColumnPoliciesJson(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(raw, new TypeReference<List<ColumnPolicyDTO>>() {});
        } catch (Exception e) {
            log.warn("解析 column_policies JSON 失败: {}", e.getMessage());
            return List.of();
        }
    }

    /**
     * 按任务字段策略过滤并适配列类型（HASH_SHA256 需确保目标列至少 VARCHAR(64)）。
     */
    private Map<String, String> filterColumnsByPolicy(Map<String, String> sourceColumns, DwSyncTask task, boolean isCreate) {
        List<ColumnPolicyDTO> policies = parseColumnPoliciesJson(task.getColumnPolicies());
        if (policies.isEmpty()) {
            return filterExcludedColumns(sourceColumns, task);
        }
        Map<String, ColumnPolicyDTO> policyMap = new LinkedHashMap<>();
        for (ColumnPolicyDTO p : policies) {
            if (p != null && p.getColumnName() != null) {
                policyMap.put(p.getColumnName().toLowerCase(), p);
            }
        }
        boolean whitelist = !"BLACKLIST".equalsIgnoreCase(task.getSchemaChangePolicy());
        Map<String, String> result = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : sourceColumns.entrySet()) {
            String lower = entry.getKey().toLowerCase();
            ColumnPolicyDTO p = policyMap.get(lower);
            if (p == null) {
                if (!whitelist) {
                    result.put(entry.getKey(), entry.getValue());
                }
                continue;
            }
            if (ColumnSensitivityClassifier.ACTION_EXCLUDE.equalsIgnoreCase(p.getAction())) {
                continue;
            }
            String colType = entry.getValue();
            if (ColumnSensitivityClassifier.ACTION_MASK.equalsIgnoreCase(p.getAction())
                    && ColumnSensitivityClassifier.MASK_HASH_SHA256.equalsIgnoreCase(p.getMaskRule())) {
                colType = "varchar(64)";
            }
            result.put(entry.getKey(), colType);
        }
        return result;
    }
}
