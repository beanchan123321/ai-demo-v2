// by [GLM] CHB 架构债 A7：手工 JSON mapper 收敛到 common JsonMapperFactory（统一 JavaTime/未知字段基线）
// by [GLM] CHB - Sonar S2245：副本 server-id 随机兜底由 ThreadLocalRandom 换 SecureRandom（非安全用途，行为不变，消除伪随机数告警）
// by [GLM] CHB - Sonar S1192/S1141/S3776/S8688：HOCON/JSON 键名与方言提常量、副本查询与提交响应解析/留痕提取为独立方法、.now() 显式时区
package com.aidemo.api.warehouse.seatunnel;
import com.aidemo.api.warehouse.config.DorisConfig;
import com.aidemo.api.warehouse.config.SeaTunnelConfig;
import com.aidemo.api.warehouse.entity.DwDatasetField;
import com.aidemo.api.warehouse.entity.DwSeaTunnelJob;
import com.aidemo.api.warehouse.entity.DwSyncTask;
import com.aidemo.api.warehouse.mapper.DwDatasourceMapper;
import com.aidemo.api.warehouse.mapper.DwSeaTunnelJobMapper;
import com.aidemo.api.warehouse.provider.JdbcUrlSanitizer;
import com.fasterxml.jackson.databind.JsonNode;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.springframework.stereotype.Component;
import java.time.LocalDateTime;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.IdUtil;
import com.aidemo.common.util.TimeZones;
import java.io.IOException;
/**
 * SeaTunnel Job 管理器
 * 使用 Hazelcast REST API（V1）+ 结构化 JSON 格式提交/监控/停止作业
 * SeaTunnel 2.3.13+ 支持结构化 JSON，绕过旧 HOCON config 的 ConfigShadeUtils NPE
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SeaTunnelJobManager {
    private final SeaTunnelConfig seaTunnelConfig;
    private final DorisConfig dorisConfig;
    private final ObjectMapper objectMapper = JsonMapperFactory.create();
    private final DwDatasourceMapper datasourceMapper;
    private final DwSeaTunnelJobMapper jobMapper;
    /**
     * 副本 server-id 随机兜底用。非密钥/令牌等安全用途（仅 MySQL replication 标识避让），
     * 用 SecureRandom 属低成本合规选择，行为与原 ThreadLocalRandom 一致（S2245）。
     * SecureRandom 线程安全，可静态共享。 // by [GLM] CHB
     */
    private static final java.security.SecureRandom SERVER_ID_RANDOM = new java.security.SecureRandom();
    /** 方言标识、HOCON/JSON 键名与模式常量（S1192） */
    private static final String DIALECT_OPENGAUSS = "opengauss";
    private static final String DIALECT_POSTGRESQL = "postgresql";
    private static final String IDENTIFIER_REGEX = "[A-Za-z0-9_$]+";
    private static final String FIELD_DATABASE = "database";
    private static final String FIELD_USERNAME = "username";
    private static final String FIELD_PASSWORD = "password";
    private static final String FIELD_PARALLELISM = "parallelism";
    private static final String FIELD_JOB_MODE = "job.mode";
    private static final String MODE_STREAMING = "STREAMING";
    private static final String NODE_SOURCE = "source";
    private static final String FIELD_PLUGIN_NAME = "plugin_name";
    private static final String FIELD_PLUGIN_INPUT = "plugin_input";
    private static final String FIELD_PLUGIN_OUTPUT = "plugin_output";
    private static final String PLUGIN_OUTPUT_CDC = "cdc_source";
    private static final String PLUGIN_OUTPUT_BATCH = "batch_source";
    private static final String FIELD_JOB_ID = "jobId";
    private static final String FIELD_STATUS = "status";
    /** 作业状态查询的 jobStatus 字段（S1192） */
    private static final String FIELD_JOB_STATUS = "jobStatus";
    private static final String JDBC_MYSQL_PREFIX = "jdbc:mysql://";
    private static final String JDBC_PG_PREFIX = "jdbc:postgresql://";
    /** Reuse one OkHttp client so each status poll shares connection pools and dispatcher threads. */
    private volatile OkHttpClient client;
    /** 状态轮询专用短超时客户端：引擎挂死时 38 作业 × readTimeout(120s) 会让 POLL_LOCK 空转 76 分钟（REST 挂死有前科）。
     *  // by [GLM] CHB 轮询短超时 */
    private volatile OkHttpClient pollClient;
    private OkHttpClient getPollClient() {
        OkHttpClient current = pollClient;
        if (current == null) {
            synchronized (this) {
                current = pollClient;
                if (current == null) {
                    current = getClient().newBuilder()
                            .readTimeout(15, TimeUnit.SECONDS)
                            .callTimeout(20, TimeUnit.SECONDS)
                            .build();
                    pollClient = current;
                }
            }
        }
        return current;
    }
    private OkHttpClient getClient() {
        OkHttpClient current = client;
        if (current == null) {
            synchronized (this) {
                current = client;
                if (current == null) {
                    current = new OkHttpClient.Builder()
                            .connectTimeout(seaTunnelConfig.getConnectTimeout(), TimeUnit.SECONDS)
                            .readTimeout(seaTunnelConfig.getReadTimeout(), TimeUnit.SECONDS)
                            .build();
                    client = current;
                }
            }
        }
        return current;
    }
    /**
     * 提交 CDC 同步 Job 到 SeaTunnel
     * @return SeaTunnel 分配的 jobId
     */
    public String submitCdcJob(DwSyncTask task) {
        try {
            var datasource = datasourceMapper.selectById(task.getSourceDatasourceId());
            if (datasource == null) {
                throw new BusinessException("源数据源不存在: id=" + task.getSourceDatasourceId());
            }
            JsonNode sourceConfig = objectMapper.readTree(datasource.getConfiguration());
            String dialect = datasource.getType() == null ? "mysql" : datasource.getType().toLowerCase();
            ObjectNode jobConfig = "cdc".equals(task.getSyncMode())
                    ? buildCdcJobConfig(task, sourceConfig, dialect)
                    : buildJdbcBatchJobConfig(task, sourceConfig, dialect);
            return submitJob(jobConfig, task.getName());
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException("构建 CDC 同步作业失败: " + e.getMessage(), e);
        }
    }
    /** 按数据源类型分发作业构建；包级可见供单测直验配置生成 */
    ObjectNode buildJobConfig(DwSyncTask task, JsonNode sourceConfig, String dialect) {
        return "cdc".equals(task.getSyncMode())
                ? buildCdcJobConfig(task, sourceConfig, dialect)
                : buildJdbcBatchJobConfig(task, sourceConfig, dialect);
    }

    /** 按数据源类型分发 CDC 作业构建；未识别类型按 MySQL 处理（历史行为） */
    private ObjectNode buildCdcJobConfig(DwSyncTask task, JsonNode sourceConfig, String dialect) {
        return switch (dialect) {
            case DIALECT_OPENGAUSS -> buildPgFamilyCdcJobConfig(task, sourceConfig, "Opengauss-CDC", "og");
            case DIALECT_POSTGRESQL -> buildPgFamilyCdcJobConfig(task, sourceConfig, "Postgres-CDC", "pg");
            default -> buildMysqlCdcJobConfig(task, sourceConfig);
        };
    }
    private ObjectNode buildMysqlCdcJobConfig(DwSyncTask task, JsonNode sourceConfig) {
        String hostname = sourceConfig.path("host").asText("");
        String database = sourceConfig.path(FIELD_DATABASE).asText("");
        String username = sourceConfig.path(FIELD_USERNAME).asText("");
        String password = sourceConfig.path(FIELD_PASSWORD).asText("");
        int port = sourceConfig.path("port").asInt(3306);
        if (hostname.isBlank() || database.isBlank() || username.isBlank()) {
            throw new BusinessException("MySQL CDC 数据源缺少 host/database/username 配置");
        }
        // by [GLM] CHB SEC-009：hostname 原样拼进 base-url/hostname 与 SHOW REPLICAS 直连串，
        //提交引擎前走与 JDBC 数据源一致的 SSRF 黑名单（环回/内网/链路本地/CGNAT 拒绝，内网白名单可放行）
        JdbcUrlSanitizer.requireHost(hostname, "host");
        String sourceTable = task.getSourceTable();
        if (sourceTable == null || !sourceTable.matches(IDENTIFIER_REGEX)) {
            throw new BusinessException("源表名包含非法字符");
        }
        String targetTable = task.getTargetTable().replace(dorisConfig.getDatabase() + ".", "").toLowerCase();
        // CDC 初始快照先写入独立 Unique Key staging 表，避免把历史数据追加到旧 DUPLICATE KEY 表。
        targetTable = targetTable + "_cdc_data";
        if (!targetTable.matches(IDENTIFIER_REGEX)) {
            throw new BusinessException("Doris 目标表名包含非法字符");
        }
        ObjectNode root = objectMapper.createObjectNode();
        ObjectNode env = root.putObject("env");
        env.put(FIELD_PARALLELISM, 1);
        env.put(FIELD_JOB_MODE, MODE_STREAMING);
        env.put("checkpoint.interval", 60000);
        // by [GLM] CHB 大表全量快照反压期 checkpoint 实测 70~86s > 引擎默认 60s 超时，
        //作业必死（26 实锤 6 次重灌失败循环，死亡点恒在开跑 ~35 分钟）；env 级 timeout 提到 600s 容忍反压。
        //引擎镜像内置 seatunnel.yaml 的 checkpoint.timeout:60000 仅为兜底默认，作业级 env 优先生效。
        env.put("checkpoint.timeout", 600000);
        ArrayNode sources = root.putArray(NODE_SOURCE);
        ObjectNode mysqlCdc = sources.addObject();
        mysqlCdc.put(FIELD_PLUGIN_NAME, "MySQL-CDC");
        // ADV-170：MySQL 8.4 默认 caching_sha2_password，服务端密码缓存为冷时 Debezium
        // 首次握手需要 RSA 公钥；缺少 allowPublicKeyRetrieval 会直接报
        // "Public Key Retrieval is not allowed" 并让作业 FAILED。与 MysqlProvider 保持一致。
        mysqlCdc.put("base-url", JDBC_MYSQL_PREFIX + hostname + ":" + port + "/" + database
                + "?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true");
        mysqlCdc.put("hostname", hostname);
        mysqlCdc.put("port", port);
        mysqlCdc.putArray("database-names").add(database);
        mysqlCdc.putArray("table-names").add(database + "." + sourceTable);
        mysqlCdc.put(FIELD_USERNAME, username);
        mysqlCdc.put(FIELD_PASSWORD, password);
        mysqlCdc.put("startup.mode", "initial");
        // server-id 由 taskId 稳定派生，提交前查询 SHOW REPLICAS 避开当前已占用的 id
        // （含孤儿作业未释放的 reader），消除两个作业撞号导致的 MySQL 1236。
        mysqlCdc.put("server-id", allocateReplicationServerId(task, hostname, port, username, password));
        mysqlCdc.put(FIELD_PLUGIN_OUTPUT, PLUGIN_OUTPUT_CDC);
        appendDorisCdcSink(root, task, "mysql_cdc_" + task.getId(), targetTable);
        return root;
    }
    /**
     * Doris Stream Load Sink。连接参数与 CDC 各源共用（DorisConfig + 环境变量覆盖），
     * 2PC 的 pre-commit 阶段在 FE→BE 307 重定向时偶发失败（connector 已知问题），
     * 导致整个 CDC 作业 FAILED。关闭 2PC：Stream Load 按 label 幂等 + 快照重放兜底，语义足够。
     */
    private void appendDorisCdcSink(ObjectNode root, DwSyncTask task, String labelPrefix, String targetTable) {
        String sinkInput = appendTransformAndResolveSinkInput(root, task, PLUGIN_OUTPUT_CDC);
        ArrayNode sinks = root.putArray("sink");
        ObjectNode dorisSink = sinks.addObject();
        dorisSink.put(FIELD_PLUGIN_NAME, "Doris");
        dorisSink.put(FIELD_PLUGIN_INPUT, sinkInput);
        String dorisHost = java.net.URI.create(dorisConfig.getJdbcUrl().replaceFirst("^jdbc:", "")).getHost();
        String streamLoadHost = System.getenv().getOrDefault("DORIS_STREAM_LOAD_BE_HOST", dorisHost);
        dorisSink.put("fenodes", streamLoadHost + ":8030");
        dorisSink.put(FIELD_USERNAME, dorisConfig.getUsername());
        dorisSink.put(FIELD_PASSWORD, dorisConfig.getPassword());
        dorisSink.put(FIELD_DATABASE, dorisConfig.getDatabase());
        dorisSink.put("table", targetTable);
        dorisSink.put("sink.label-prefix", labelPrefix);
        dorisSink.put("sink.enable-delete", true);
        dorisSink.put("sink.enable-2pc", false);
        ObjectNode dorisSinkConfig = dorisSink.putObject("doris.config");
        dorisSinkConfig.put("format", "json");
        dorisSinkConfig.put("read_json_by_line", "true");
    }
    /**
     * PostgreSQL / openGauss 系 CDC 作业（Debezium 逻辑复制 + pgoutput）。
     * 服务端前置：wal_level=logical、max_replication_slots≥1；无主键表需在服务端补主键，
     * 否则 Doris upsert 无法去重（与 MySQL CDC 同样约束）。
     * 表名来自数据源表列表（public schema），Debezium 按区分大小写的表名匹配。
     */
    private ObjectNode buildPgFamilyCdcJobConfig(DwSyncTask task, JsonNode sourceConfig,
                                                 String pluginName, String slotTag) {
        String hostname = sourceConfig.path("host").asText("");
        String database = sourceConfig.path(FIELD_DATABASE).asText("");
        String username = sourceConfig.path(FIELD_USERNAME).asText("");
        String password = sourceConfig.path(FIELD_PASSWORD).asText("");
        int port = sourceConfig.path("port").asInt(5432);
        if (hostname.isBlank() || database.isBlank() || username.isBlank()) {
            throw new BusinessException(pluginName + " 数据源缺少 host/database/username 配置");
        }
        // by [GLM] CHB SEC-009：同 MySQL CDC 路径，host 落作业配置前过 SSRF 黑名单
        JdbcUrlSanitizer.requireHost(hostname, "host");
        String sourceTable = task.getSourceTable();
        if (sourceTable == null || !sourceTable.matches(IDENTIFIER_REGEX)) {
            throw new BusinessException("源表名包含非法字符");
        }
        String targetTable = task.getTargetTable().replace(dorisConfig.getDatabase() + ".", "").toLowerCase();
        targetTable = targetTable + "_cdc_data";
        if (!targetTable.matches(IDENTIFIER_REGEX)) {
            throw new BusinessException("Doris 目标表名包含非法字符");
        }
        ObjectNode root = objectMapper.createObjectNode();
        ObjectNode env = root.putObject("env");
        env.put(FIELD_PARALLELISM, 1);
        env.put(FIELD_JOB_MODE, MODE_STREAMING);
        env.put("checkpoint.interval", 60000);
        // by [GLM] CHB 大表全量快照反压期 checkpoint 实测 70~86s > 引擎默认 60s 超时，
        //作业必死（26 实锤 6 次重灌失败循环，死亡点恒在开跑 ~35 分钟）；env 级 timeout 提到 600s 容忍反压。
        //引擎镜像内置 seatunnel.yaml 的 checkpoint.timeout:60000 仅为兜底默认，作业级 env 优先生效。
        env.put("checkpoint.timeout", 600000);
        ArrayNode sources = root.putArray(NODE_SOURCE);
        ObjectNode pgCdc = sources.addObject();
        pgCdc.put(FIELD_PLUGIN_NAME, pluginName);
        // openGauss JDBC 驱动沿用 org.postgresql 包名，jdbc:postgresql:// 前缀两种服务端都接受
        pgCdc.put("url", JDBC_PG_PREFIX + hostname + ":" + port + "/" + database + "?loggerLevel=OFF");
        pgCdc.put(FIELD_USERNAME, username);
        pgCdc.put(FIELD_PASSWORD, password);
        pgCdc.putArray("database-names").add(database);
        pgCdc.putArray("schema-names").add("public");
        pgCdc.putArray("table-names").add(database + ".public." + sourceTable);
        pgCdc.put("decoding.plugin.name", "pgoutput");
        // 每任务独立逻辑复制槽（默认 "seatunnel" 会撞槽；openGauss max_replication_slots=8）
        pgCdc.put("slot.name", "st_" + slotTag + "_" + task.getId());
        pgCdc.put("startup.mode", "initial");
        pgCdc.put("server-time-zone", "Asia/Shanghai");
        pgCdc.put(FIELD_PLUGIN_OUTPUT, PLUGIN_OUTPUT_CDC);
        appendDorisCdcSink(root, task, "cdc_" + task.getId(), targetTable);
        return root;
    }
    /**
     * 为 CDC 作业分配 MySQL 副本 server-id。
     * 优先用 taskId 派生的稳定值（重启后不变，可从 SHOW REPLICAS 反查是哪个任务），
     * 并实时避开当前已连接副本占用的 id（含本服务失控的孤儿作业 reader 与库自身 server_id）；
     * 查询失败（权限/版本）时退回随机分配——与旧行为一致，仅剩极小概率碰撞。
     */
    private String allocateReplicationServerId(DwSyncTask task, String hostname, int port, String username, String password) {
        long base = deriveServerIdBase(task.getId());
        java.util.Set<Long> used = readUsedReplicaServerIds(hostname, port, username, password);
        if (used == null) {
            // S2245：非安全用途（仅 replication server-id 避让），SecureRandom 满足告警要求且行为不变
            long random = SERVER_ID_RANDOM.nextLong(2L, 0x1_0000_0000L);
            log.warn("无法查询 MySQL 已占用 server-id，退回随机分配: taskId={}, serverId={}", task.getId(), random);
            return Long.toUnsignedString(random);
        }
        long serverId = pickFreeServerId(base, used);
        if (serverId != base) {
            log.info("taskId {} 的派生 server-id {} 已被占用，顺延分配 {}（当前占用 {} 个）",
                    task.getId(), base, serverId, used.size());
        }
        return Long.toUnsignedString(serverId);
    }
    /** taskId → 稳定 server-id 基准值，落在 [2, 9e8) 的 uint32 安全区 */
    public static long deriveServerIdBase(Long taskId) {
        return 2L + Math.floorMod(taskId, 900_000_000L);
    }
    /** 从 base 起顺延寻找未被占用的 server-id；高位区间耗尽时退回随机（S2245：同上换 SecureRandom，行为不变） */
    public static long pickFreeServerId(long base, java.util.Set<Long> used) {
        for (long candidate = Math.max(2L, base); candidate < 0x1_0000_0000L; candidate++) {
            if (!used.contains(candidate)) {
                return candidate;
            }
        }
        return SERVER_ID_RANDOM.nextLong(2L, 0x1_0000_0000L);
    }
    /**
     * 查询源 MySQL 当前已注册的副本 server-id（SHOW REPLICAS，8.0.22+；旧语法兜底），
     * 并附带库自身 @@server_id（副本与主库同 id 会被直接拒绝）。
     *
     * @return null 表示查询失败（权限不足/版本不支持/连接失败），调用方需退回随机分配
     */
    private java.util.Set<Long> readUsedReplicaServerIds(String hostname, int port, String username, String password) {
        String url = JDBC_MYSQL_PREFIX + hostname + ":" + port
                + "?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true"
                + "&connectTimeout=2000&socketTimeout=3000";
        try (java.sql.Connection conn = java.sql.DriverManager.getConnection(url, username, password);
             java.sql.Statement stmt = conn.createStatement()) {
            java.util.Set<Long> used = readReplicaServerIds(stmt);
            try (java.sql.ResultSet rs = stmt.executeQuery("SELECT @@server_id")) {
                if (rs.next()) {
                    used.add(rs.getLong(1));
                }
            }
            return used;
        } catch (Exception e) {
            log.warn("查询 MySQL 已占用 server-id 失败: host={}, error={}", hostname, e.getMessage());
            return null;
        }
    }
    /** SHOW REPLICAS（8.0.22+）→ SHOW SLAVE HOSTS 旧语法兜底 // by [GLM] CHB S1141 提取 */
    private java.util.Set<Long> readReplicaServerIds(java.sql.Statement stmt) throws java.sql.SQLException {
        java.util.Set<Long> used = new java.util.HashSet<>();
        try (java.sql.ResultSet rs = stmt.executeQuery("SHOW REPLICAS")) {
            while (rs.next()) {
                used.add(rs.getLong(1));
            }
        } catch (java.sql.SQLException newerSyntaxUnsupported) {
            // 旧版本 MySQL 不识别 SHOW REPLICAS，退回旧语法
            try (java.sql.ResultSet rs = stmt.executeQuery("SHOW SLAVE HOSTS")) {
                while (rs.next()) {
                    used.add(rs.getLong(1));
                }
            }
        }
        return used;
    }
    /** 构建 SeaTunnel JDBC Batch 全量作业配置（MySQL / PostgreSQL 系按数据源类型分支）。 // by [GLM] CHB S1541 拆分 */
    private ObjectNode buildJdbcBatchJobConfig(DwSyncTask task, JsonNode sourceConfig, String dialect) {
        if (sourceConfig == null) {
            throw new BusinessException("批量同步缺少源数据源配置");
        }
        String hostname = sourceConfig.path("host").asText("");
        String database = sourceConfig.path(FIELD_DATABASE).asText("");
        String username = sourceConfig.path(FIELD_USERNAME).asText("");
        String password = sourceConfig.path(FIELD_PASSWORD).asText("");
        boolean pgFamily = isPgFamily(dialect);
        int port = sourceConfig.path("port").asInt(pgFamily ? 5432 : 3306);
        // sourceTable(task) 兼具源表名合法性校验副作用，保留调用
        sourceTable(task);
        assertBatchSourceValid(hostname, database, username);
        JdbcUrlSanitizer.requireHost(hostname, "host");
        String targetTable = assertBatchTargetTable(task);
        String jdbcUrl = buildBatchJdbcUrl(pgFamily, hostname, port, database);
        ObjectNode root = objectMapper.createObjectNode();
        appendBatchEnv(root);
        appendBatchSource(root, pgFamily, jdbcUrl, username, password, database, sourceTable(task));
        appendBatchSink(root, task, targetTable);
        return root;
    }

    /** PG/OpenGauss 方言族判定 */
    private static boolean isPgFamily(String dialect) {
        return DIALECT_OPENGAUSS.equals(dialect) || DIALECT_POSTGRESQL.equals(dialect);
    }

    /** 源表名提取与合法性校验 */
    private static String sourceTable(DwSyncTask task) {
        String sourceTable = task.getSourceTable();
        if (sourceTable == null || !sourceTable.matches(IDENTIFIER_REGEX)) {
            throw new BusinessException("源表名包含非法字符");
        }
        return sourceTable;
    }

    /** 批量源数据源基础校验：host/database/username 非空 */
    private static void assertBatchSourceValid(String hostname, String database, String username) {
        if (hostname.isBlank() || database.isBlank() || username.isBlank()) {
            throw new BusinessException("批量同步数据源缺少 host/database/username 配置");
        }
    }

    /** 批量目标表名提取（去库名前缀、小写）与合法性校验 */
    private String assertBatchTargetTable(DwSyncTask task) {
        String targetTable = task.getTargetTable().replace(dorisConfig.getDatabase() + ".", "").toLowerCase();
        if (!targetTable.matches(IDENTIFIER_REGEX)) {
            throw new BusinessException("Doris 目标表名包含非法字符");
        }
        return targetTable;
    }

    /** 批量 JDBC URL 构建：PG 系带 currentSchema=public，MySQL 系带时区与编码参数 */
    private static String buildBatchJdbcUrl(boolean pgFamily, String hostname, int port, String database) {
        if (pgFamily) {
            return JDBC_PG_PREFIX + hostname + ":" + port + "/" + database + "?currentSchema=public";
        }
        return JDBC_MYSQL_PREFIX + hostname + ":" + port + "/" + database
                + "?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai"
                + "&useSSL=false&allowPublicKeyRetrieval=true";
    }

    /** env 节点：BATCH 模式并行度 1 */
    private void appendBatchEnv(ObjectNode root) {
        ObjectNode env = root.putObject("env");
        env.put(FIELD_PARALLELISM, 1);
        env.put(FIELD_JOB_MODE, "BATCH");
    }

    /** source 节点：JDBC 批量读取（PG 系表名区分大小写，必须加双引号限定符） */
    private void appendBatchSource(ObjectNode root, boolean pgFamily, String jdbcUrl, String username,
                                   String password, String database, String sourceTable) {
        ArrayNode sourceArray = root.putArray(NODE_SOURCE);
        ObjectNode jdbcSource = sourceArray.addObject();
        jdbcSource.put(FIELD_PLUGIN_NAME, "Jdbc");
        jdbcSource.put("url", jdbcUrl);
        jdbcSource.put("driver", pgFamily ? "org.postgresql.Driver" : "com.mysql.cj.jdbc.Driver");
        jdbcSource.put("user", username);
        jdbcSource.put(FIELD_PASSWORD, password);
        jdbcSource.put("query", pgFamily
                ? "SELECT * FROM public.\"" + sourceTable + "\""
                : "SELECT * FROM " + database + "." + sourceTable);
        jdbcSource.put("fetch_size", 5000);
        jdbcSource.put(FIELD_PLUGIN_OUTPUT, PLUGIN_OUTPUT_BATCH);
    }

    /** 配置字段级同步/脱敏 Transform（如有），并返回 Sink 应消费的 plugin_input 名称 */
    private String appendTransformAndResolveSinkInput(ObjectNode root, DwSyncTask task, String sourceOutput) {
        ArrayNode transforms = root.putArray("transform");
        java.util.List<com.aidemo.api.warehouse.vo.ColumnPolicyDTO> policies = parseColumnPolicies(task.getColumnPolicies());
        java.util.List<String> excluded = parseExcludeFields(task.getExcludeColumns());
        java.util.Map<String, String> envSalts = resolveEnvSalts(policies);
        return SeaTunnelMaskSqlBuilder.appendTransforms(
                objectMapper,
                transforms,
                sourceOutput,
                policies,
                task.getSchemaChangePolicy(),
                excluded,
                envSalts);
    }

    private java.util.List<com.aidemo.api.warehouse.vo.ColumnPolicyDTO> parseColumnPolicies(String raw) {
        if (raw == null || raw.isBlank()) {
            return java.util.List.of();
        }
        try {
            return objectMapper.readValue(raw,
                    new com.fasterxml.jackson.core.type.TypeReference<java.util.List<com.aidemo.api.warehouse.vo.ColumnPolicyDTO>>() {});
        } catch (Exception e) {
            throw new BusinessException("解析字段同步策略失败: " + e.getMessage(), e);
        }
    }

    /** 仅在作业提交时按 saltKeyRef 从环境变量动态读取盐值，不落库、不记日志 */
    private java.util.Map<String, String> resolveEnvSalts(java.util.List<com.aidemo.api.warehouse.vo.ColumnPolicyDTO> policies) {
        if (policies == null || policies.isEmpty()) {
            return java.util.Map.of();
        }
        java.util.Map<String, String> salts = new java.util.LinkedHashMap<>();
        for (var p : policies) {
            if (p != null && "MASK".equalsIgnoreCase(p.getAction())
                    && "HASH_SHA256".equalsIgnoreCase(p.getMaskRule())) {
                String ref = SeaTunnelMaskSqlBuilder.extractSaltRef(p);
                salts.putIfAbsent(ref, System.getenv().getOrDefault(ref, ""));
            }
        }
        return salts;
    }

    private static java.util.List<String> parseExcludeFields(String excludeColumns) {
        if (excludeColumns == null || excludeColumns.isBlank()) {
            return java.util.List.of();
        }
        java.util.LinkedHashSet<String> cols = new java.util.LinkedHashSet<>();
        for (String part : excludeColumns.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                cols.add(trimmed);
            }
        }
        return java.util.List.copyOf(cols);
    }

    /** sink 节点：Doris Stream Load，连接参数与 CDC 路径同源（DorisConfig + 环境变量覆盖） */
    private void appendBatchSink(ObjectNode root, DwSyncTask task, String targetTable) {
        String sinkInput = appendTransformAndResolveSinkInput(root, task, PLUGIN_OUTPUT_BATCH);
        ArrayNode sinkArray = root.putArray("sink");
        ObjectNode dorisSink = sinkArray.addObject();
        dorisSink.put(FIELD_PLUGIN_NAME, "Doris");
        dorisSink.put(FIELD_PLUGIN_INPUT, sinkInput);
        String dorisHost = java.net.URI.create(dorisConfig.getJdbcUrl().replaceFirst("^jdbc:", "")).getHost();
        String streamLoadHost = System.getenv().getOrDefault("DORIS_STREAM_LOAD_BE_HOST", dorisHost);
        dorisSink.put("fenodes", streamLoadHost + ":8030");
        dorisSink.put(FIELD_USERNAME, dorisConfig.getUsername());
        dorisSink.put(FIELD_PASSWORD, dorisConfig.getPassword());
        dorisSink.put(FIELD_DATABASE, dorisConfig.getDatabase());
        dorisSink.put("table", targetTable);
        // 用 taskId 而非表名做 label 前缀，避免多任务同步同名表时 Stream Load label 冲突
        dorisSink.put("sink.label-prefix", "batch_" + task.getId());
        dorisSink.put("sink.enable-2pc", false);
        ObjectNode sinkConfig = dorisSink.putObject("doris.config");
        sinkConfig.put("format", "json");
        sinkConfig.put("read_json_by_line", "true");
    }
    /**
     * 构建 ETL 转换 Job
     */
    public String submitEtlJob(ObjectNode jobConfig, String jobName) {
        return submitJob(jobConfig, jobName);
    }
    /**
     * 停止 Job
     */
    public void stopJob(String jobId) {
        String url = seaTunnelConfig.getRestUrl() + "/hazelcast/rest/maps/stop-job";
        try {
            String jsonBody = objectMapper.writeValueAsString(
                    java.util.Map.of(FIELD_JOB_ID, jobId));
            Request request = new Request.Builder()
                    .url(url)
                    .post(RequestBody.create(jsonBody, MediaType.parse("application/json")))
                    .build();
            try (Response response = getClient().newCall(request).execute()) {
                String responseBody = response.body() == null ? "" : response.body().string();
                if (!response.isSuccessful()) {
                    throw new BusinessException("SeaTunnel stop 返回 HTTP " + response.code());
                }
                JsonNode result = responseBody.isBlank() ? objectMapper.createObjectNode()
                        : objectMapper.readTree(responseBody);
                if ("fail".equalsIgnoreCase(result.path(FIELD_STATUS).asText(""))) {
                    throw new BusinessException("SeaTunnel 停止失败: "
                            + result.path("message").asText("未提供错误信息"));
                }
                log.info("SeaTunnel stop 已接受：jobId={}", jobId);
            }
        } catch (Exception e) {
            log.error("停止 SeaTunnel 作业失败：jobId={}", jobId, e);
            throw new BusinessException("停止作业失败：" + e.getMessage(), e);
        }
    }
    /**
     * 请求停止 Job，并等待 SeaTunnel 确认进入终态后再允许同一 CDC 源重新连接。
     * stop-job REST 返回成功只表示停止请求已接受，不代表 MySQL binlog reader 已释放 server-id。
     */
    public void stopJobAndWait(String jobId) {
        stopJob(jobId);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
        while (System.nanoTime() < deadline) {
            JsonNode status = getJobStatus(jobId);
            // null = SeaTunnel 明确表示作业不存在（含被清理的终态作业），
            // 不可能再持有 MySQL binlog 连接，直接视为已停止。
            if (status == null) {
                log.info("SeaTunnel 作业已不存在，视为停止完成：jobId={}", jobId);
                return;
            }
            String value = status.path(FIELD_JOB_STATUS).asText(
                    status.path(FIELD_STATUS).asText("")).toUpperCase();
            if ("FINISHED".equals(value) || "FAILED".equals(value)
                    || "CANCELED".equals(value) || "CANCELLED".equals(value)) {
                log.info("SeaTunnel 作业已停止并确认终态：jobId={}, status={}", jobId, value);
                return;
            }
            try {
                Thread.sleep(500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new BusinessException("等待 SeaTunnel 作业停止时被中断: jobId=" + jobId, e);
            }
        }
        throw new BusinessException("等待 SeaTunnel 作业停止超时，拒绝启动同源新作业: jobId=" + jobId);
    }
    /**
     * 查询 Job 状态。
     *
     * @return null 表示 SeaTunnel 明确表示作业不存在（HTTP 404 或空响应体）；
     * 网络中断、超时、响应解析失败属于"状态未知"，抛 BusinessException 由调用方决定重试或拒绝操作。
     */
    public JsonNode getJobStatus(String jobId) {
        String url = seaTunnelConfig.getRestUrl() + "/hazelcast/rest/maps/job-info/" + jobId;
        Request request = new Request.Builder().url(url).get().build();
        try (Response response = getPollClient().newCall(request).execute()) {
            if (response.code() == 404) {
                return null;
            }
            String responseBody = response.body() == null ? "" : response.body().string();
            // 作业不存在时部分版本返回 200 + 空 body，同样视为明确不存在
            if (responseBody.isBlank()) {
                return null;
            }
            return objectMapper.readTree(responseBody);
        } catch (Exception e) {
            log.error("查询 SeaTunnel 作业状态失败：jobId={}", jobId, e);
            throw new BusinessException("查询 SeaTunnel 作业状态失败（无法区分作业是否存活）：jobId=" + jobId
                    + "，error=" + e.getMessage(), e);
        }
    }
    /**
     * 列出所有运行中的 Job
     */
    public JsonNode getRunningJobs() {
        String url = seaTunnelConfig.getRestUrl() + "/hazelcast/rest/maps/running-jobs";
        try {
            Request request = new Request.Builder().url(url).get().build();
            try (Response response = getPollClient().newCall(request).execute()) {
                if (response.body() != null) {
                    return objectMapper.readTree(response.body().string());
                }
                return null;
            }
        } catch (Exception e) {
            log.error("查询运行中作业列表失败", e);
            return null;
        }
    }
    /** 引擎内视为"占用中"的作业状态（同任务存在这些状态的作业时禁止重复提交） */
    private static final java.util.Set<String> ACTIVE_JOB_STATUSES = java.util.Set.of(
            "RUNNING", "CREATED", "SCHEDULED", "STARTING", "DOING_SAVEPOINT");
    /**
     * 查询同一同步任务的存活作业 ID（提交幂等护栏）。
     *
     * <p>自动重启守卫/手工启动/批量子重试都可能对同一任务重复触发提交：调度器读到
     * CANCELED 将任务置 error 后自动重启，但引擎侧旧作业可能实际仍在运行（取消确认有
     * 反查时延或取消未生效）。直接再提交会造成<b>同一目标表两个作业双写</b>，且
     * {@code startInternal} 在提交前会 TRUNCATE 目标表，把正在流式的数据清空——
     * 因此必须在建表/清空/提交之前先做本检查，命中则接管而不再提交。
     *
     * <p>匹配依据（双通道，兼容历史作业）：
     * <ol>
     *   <li>{@code env.job.name} 等于 jobName（本改造起写入提交体，此前提交体不带自定义名）；</li>
     *   <li>作业 DAG 的 tablePaths 中出现目标表（{@code <db>.<targetTable>}）——历史批 38 作业
     *       的引擎侧 jobName 全是通用的 "SeaTunnel_Job"，只能按目标表识别。</li>
     * </ol>
     *
     * @param jobName     任务名（CDC 任务为 "CDC-<db>-<table>"）
     * @param targetTable Doris 目标表名（如 sys_user_role_group_cdc_data），全局唯一
     * @return 活跃作业 ID；无活跃作业或查询失败返回 null（失败时保持原有提交行为并告警）
     */
    // by [GLM] CHB 同任务双作业护栏
    public String findActiveJobIdByTask(String jobName, String targetTable) {
        boolean byName = jobName != null && !jobName.isBlank();
        boolean byTable = targetTable != null && !targetTable.isBlank();
        if (!byName && !byTable) {
            return null;
        }
        JsonNode jobs = getRunningJobs();
        if (jobs == null || !jobs.isArray()) {
            log.warn("无法获取 SeaTunnel 运行中作业列表，跳过幂等护栏检查: jobName={}, targetTable={}",
                    jobName, targetTable);
            return null;
        }
        for (JsonNode job : jobs) {
            String jobId = matchActiveJob(job, jobName, targetTable, byName, byTable);
            if (jobId != null) {
                return jobId;
            }
        }
        return null;
    }
    /** 单个作业是否命中本任务：活跃状态 + (作业名一致 或 DAG tablePaths 含目标表) // by [GLM] CHB S3776 提取 */
    private String matchActiveJob(JsonNode job, String jobName, String targetTable, boolean byName, boolean byTable) {
        String status = job.path(FIELD_JOB_STATUS).asText("").toUpperCase(); // by [GLM] CHB S1192 字面量改既有常量
        if (!ACTIVE_JOB_STATUSES.contains(status)) {
            return null;
        }
        boolean hit = byName && jobName.equals(job.path("jobName").asText(""));
        if (!hit && byTable) {
            hit = containsTablePath(job, targetTable);
        }
        if (!hit) {
            return null;
        }
        String jobId = job.path(FIELD_JOB_ID).asText("");
        return jobId.isBlank() ? null : jobId;
    }
    /** 作业 DAG 的 tablePaths 是否包含指定目标表（形如 datahub.xxx / db.xxx） */
    private boolean containsTablePath(JsonNode job, String targetTable) {
        JsonNode vertexInfoMap = job.path("jobDag").path("vertexInfoMap");
        if (!vertexInfoMap.isArray()) {
            return false;
        }
        for (JsonNode vertex : vertexInfoMap) {
            for (JsonNode path : vertex.path("tablePaths")) {
                String text = path.asText("");
                if (text.equals(targetTable) || text.endsWith("." + targetTable)) {
                    return true;
                }
            }
        }
        return false;
    }
    /**
     * 提交作业到 SeaTunnel（Hazelcast REST API + 结构化 JSON）
     */
    private String submitJob(ObjectNode jobConfig, String jobName) {
        String url = seaTunnelConfig.getRestUrl() + "/hazelcast/rest/maps/submit-job";
        try {
            // 引擎侧作业名此前是通用 "SeaTunnel_Job"，无法反查归属任务；
            // env.job.name 让 running-jobs/job-info 可读。
            // 注意必须带唯一后缀：Zeta 对「刚终止的作业」存在 JobMaster 清理时延，
            // 同名作业在该窗口内再提交会被拒（HTTP 500），批量重启 38 任务时每次
            // stop→submit 都撞这个窗口，必现零星失败。后缀保证全局唯一，
            // 幂等护栏改由目标表（tablePaths）匹配，不依赖作业名。
            // by [GLM] CHB 提交体写入唯一作业名
            JsonNode envNode = jobConfig.path("env");
            if (envNode instanceof ObjectNode envObj && jobName != null && !jobName.isBlank()) {
                envObj.put("job.name", jobName + "-" + Long.toString(System.currentTimeMillis(), 36));
            }
            String jsonBody = objectMapper.writeValueAsString(jobConfig);
            log.debug("SeaTunnel 提交请求已构造：jobName={}, streaming={}", jobName,
                    jobConfig.path("env").path(FIELD_JOB_MODE).asText().equalsIgnoreCase(MODE_STREAMING));
            Request request = new Request.Builder()
                    .url(url)
                    .post(RequestBody.create(jsonBody, MediaType.parse("application/json")))
                    .build();
            try (Response response = getClient().newCall(request).execute()) {
                if (response.body() == null) {
                    throw new BusinessException("SeaTunnel 返回空响应");
                }
                return parseSubmitResponse(response, jsonBody, jobName, jobConfig);
            }
        } catch (RuntimeException re) {
            throw re;
        } catch (Exception e) {
            log.error("提交 SeaTunnel 作业失败：jobName={}", jobName, e);
            throw new BusinessException("提交作业失败：" + e.getMessage(), e);
        }
    }
    /** 解析提交响应：非 2xx/fail/无效 jobId 一律拒绝；成功后落 dw_seatunnel_job 留痕 // by [GLM] CHB S3776/S1141 提取 */
    private String parseSubmitResponse(Response response, String jsonBody, String jobName, ObjectNode jobConfig) throws IOException {
        String responseBody = response.body().string();
        if (!response.isSuccessful()) {
            throw new BusinessException("SeaTunnel 提交返回 HTTP " + response.code());
        }
        JsonNode result = objectMapper.readTree(responseBody);
        String status = result.path(FIELD_STATUS).asText("");
        if ("fail".equalsIgnoreCase(status)) {
            String msg = result.path("message").asText("SeaTunnel 拒绝作业");
            throw new BusinessException("SeaTunnel 提交失败: " + msg);
        }
        String jobId = result.path(FIELD_JOB_ID).asText("");
        if (jobId.isBlank() || "unknown".equalsIgnoreCase(jobId)) {
            throw new BusinessException("SeaTunnel 响应未提供有效 jobId，拒绝标记任务为运行中");
        }
        log.info("SeaTunnel 作业提交成功：jobName={}, jobId={}", jobName, jobId);
        persistJobRecord(jobId, jobName, jsonBody, jobConfig);
        scheduleEarlyStatusRefresh(jobId);
        return jobId;
    }
    /** 写入 dw_seatunnel_job 供监控页面展示（失败不影响作业提交；S8688 时间取值显式时区） */
    private void persistJobRecord(String jobId, String jobName, String jsonBody, ObjectNode jobConfig) {
        try {
            DwSeaTunnelJob job = new DwSeaTunnelJob();
            job.setId(IdUtil.nextId());
            job.setJobId(jobId);
            job.setJobName(jobName);
            boolean streaming = jobConfig.path("env").path(FIELD_JOB_MODE).asText().equalsIgnoreCase(MODE_STREAMING);
            job.setJobType(streaming ? "cdc_sync" : "BATCH");
            job.setStatus("CREATED");
            job.setStartTime(LocalDateTime.now(TimeZones.CN));
            job.setConfig(jsonBody);
            jobMapper.insert(job);
        } catch (Exception ex) {
            log.warn("写入 dw_seatunnel_job 失败（不影响作业提交）: {}", ex.getMessage());
        }
    }
    /**
     * 提交后提前回查引擎状态并回写 dw_seatunnel_job（UXP-11 完成反馈真实性）。
     * <p>落库初始状态固定为 CREATED，而 30s 轮询守卫对 CREATED/SCHEDULED 引擎态是空操作
     * （SyncTaskScheduler.applyJobStatus 的 case 只等待），要等引擎转 RUNNING 后的下一轮才回写——
     * 作业页最长约 1 分钟显示 CREATED，用户会误读为"提交卡住/失败"（2026-11-19 现场实测）。
     * 此处提交后延迟数秒主动回查一次，把真实状态回写窗口压到 ~10s；查询失败仅 WARN
     * （轮询守卫会兜底），不影响提交结果；实例重启丢失该任务也无碍（守卫覆盖）。
     * // by [GLM] CHB
     */
    private void scheduleEarlyStatusRefresh(String jobId) {
        CompletableFuture.delayedExecutor(8, TimeUnit.SECONDS).execute(() -> {
            try {
                JsonNode status = getJobStatus(jobId);
                String value = status == null ? ""
                        : status.path(FIELD_JOB_STATUS).asText(status.path(FIELD_STATUS).asText("")).toUpperCase();
                if (value.isBlank()) {
                    return;
                }
                jobMapper.updateStatus(jobId, value);
            } catch (Exception e) {
                log.warn("提交后回查作业状态失败（轮询守卫会兜底）: jobId={}, {}", jobId, e.getMessage());
            }
        });
    }
}
