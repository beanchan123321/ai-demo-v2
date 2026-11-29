//@AI-GEN:2026-11-19 [MOD] by [GLM] CHB 架构债 A7：手工 JSON mapper 收敛到 common JsonMapperFactory（统一 JavaTime/未知字段基线）
//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar 整改：S8688 .now() 显式 TimeZones.CN；S3776/S1141 单数据源探测/单连接探测/健康与失败记录拆分私有方法；
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - S1192 单位 "count" 常量化；S899 latch.await 返回值记录日志
//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S103/S109/S1941/S1449/S1774/S2325/S1166/S2221 行为保持整改
package com.aidemo.api.monitor.service;

import com.aidemo.api.monitor.entity.MonitorSystemMetric;
import com.aidemo.api.monitor.mapper.MonitorSystemMetricMapper;
import com.aidemo.common.util.IdUtil;
import com.aidemo.common.util.TimeZones;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * 系统指标采集服务（需求 5.9 三大类预置系统告警的数据来源）
 *
 * <p>连接状态类：JDBC 探测数据仓库各数据源（连接失败/超时/断开/并发探测连接池耗尽）。
 * 安全与权限类：跨库只读查询 sys_user_log（认证失败/权限变更/异常访问）。
 * 密码过期：查询 sys_user 用户密码时效。
 * 性能指标类由 data-warehouse 埋点上报（见 MetricReportController）。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SystemMetricCollectorService {

    /** 指标单位：次数型指标统一记 count（S1192 常量化） */
    private static final String UNIT_COUNT = "count";
    /** 分布式锁时间桶长度（毫秒，S109 常量化） */
    private static final long LOCK_SLOT_MS = 300_000L;
    /** 分布式锁过期窗口（分钟，S109 常量化） */
    private static final int LOCK_WINDOW_MINUTES = 10;
    /** 时序指标保留天数（S109 常量化） */
    private static final int RETENTION_DAYS = 7;
    /** 安全类指标统计窗口（分钟，S109 常量化） */
    private static final int SECURITY_WINDOW_MINUTES = 6;
    /** 连接池并发探测宽限时长（毫秒，S109 常量化） */
    private static final long POOL_PROBE_GRACE_MS = 2000L;
    /** JDBC isValid 探测超时（秒，S109 常量化） */
    private static final int JDBC_VALID_TIMEOUT_SECONDS = 2;
    /** data-warehouse 响应码：成功（S109 常量化） */
    private static final int HTTP_OK_CODE = 200;
    /** 数据源默认 MySQL 端口（S109 常量化） */
    private static final int DEFAULT_MYSQL_PORT = 3306;
    /** socketTimeout 在探测超时基础上的附加余量（毫秒，S109 常量化） */
    private static final int SOCKET_TIMEOUT_EXTRA_MS = 1000;

    private final MonitorSystemMetricMapper metricMapper;
    private final RestClient.Builder loadBalancedRestClient;
    private final DataSource dataSource;
    //@AI-GEN:2026-10-22 [NEW] by CHB（集群判重：多节点不会重复采集同一周期的系统指标）
    private final com.aidemo.common.cluster.ClusterJobLock clusterJobLock;
    private final ObjectMapper objectMapper = JsonMapperFactory.create();

    @Value("${monitor.system-metric.datasource-probe-timeout-ms:2000}")
    private int probeTimeoutMs;

    @Value("${monitor.system-metric.pool-probe-size:4}")
    private int poolProbeSize;

    @Value("${monitor.system-metric.abnormal-access-threshold:10}")
    private int abnormalAccessThreshold;

    @Value("${monitor.system-metric.pwd-expire-days:90}")
    private int pwdExpireDays;

    /** 数据源上次探测是否成功（判定“连接断开”：由通转断） */
    private final Map<String, Boolean> lastProbeOk = new ConcurrentHashMap<>();

    private volatile JdbcTemplate logJdbcTemplate;

    /**
     * 周期采集入口（默认每 5 分钟）
     */
    @Scheduled(cron = "${monitor.system-metric.cron:0 */5 * * * ?}")
    public void collectAll() {
        // 五分钟桶判重：多节点部署时只有一个节点采集，避免指标重复入库、告警重复触发
        if (!clusterJobLock.tryAcquirePeriodSlot(
                "monitor:system-metric", LOCK_SLOT_MS, java.time.Duration.ofMinutes(LOCK_WINDOW_MINUTES))) {
            log.debug("[collectAll] 本时间桶已由其他节点执行，跳过");
            return;
        }
        try {
            probeDatasources();
        } catch (RuntimeException e) {
            log.error("[collectAll] 数据源探测失败: {}", e.getMessage());
        }
        try {
            collectSecurityMetrics();
        } catch (RuntimeException e) {
            log.error("[collectAll] 安全指标采集失败: {}", e.getMessage());
        }
        try {
            collectPwdExpiring();
        } catch (RuntimeException e) {
            log.error("[collectAll] 密码过期采集失败: {}", e.getMessage());
        }
        try {
            // 时序表容量控制：仅保留 7 天
            metricMapper.purgeBefore(LocalDateTime.now(TimeZones.CN).minusDays(RETENTION_DAYS));
        } catch (RuntimeException e) {
            log.warn("[collectAll] 指标清理失败: {}", e.getMessage());
        }
    }

    /**
     * 连接状态探测：对数据仓库全部数据源做 JDBC 连接探测
     */
    //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S3776：逐数据源探测拆分 probeDatasource（探测顺序与指标口径不变）
    private void probeDatasources() {
        List<Map<String, Object>> records = fetchDatasources();
        if (records == null || records.isEmpty()) {
            return;
        }
        LocalDateTime now = LocalDateTime.now(TimeZones.CN);
        List<MonitorSystemMetric> metrics = new ArrayList<>();

        for (Map<String, Object> ds : records) {
            probeDatasource(ds, metrics);
        }

        if (!metrics.isEmpty()) {
            stampAndInsert(metrics, now);
            log.info("[probeDatasources] 连接状态异常指标 {} 条", metrics.size());
        }
    }

    /** 单数据源探测：仅 mysql/doris；解析配置失败记 WARN 不中断其余数据源（S1941 声明就近化） */
    //@AI-GEN:2026-11-29 [FIX] by [GLM] CHB
    private void probeDatasource(Map<String, Object> ds, List<MonitorSystemMetric> metrics) {
        String type = String.valueOf(ds.get("type"));
        if (!"mysql".equalsIgnoreCase(type) && !"doris".equalsIgnoreCase(type)) {
            return;
        }
        try {
            JsonNode config = objectMapper.readTree(String.valueOf(ds.get("configuration")));
            String url = jdbcUrl(config);
            String username = config.path("username").asText("");
            String password = config.path("password").asText("");
            String dsId = String.valueOf(ds.get("id"));
            String name = String.valueOf(ds.get("name"));

            //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S1141：内层连接 try 提取为 probeConnection
            ProbeResult result = probeConnection(url, username, password);

            Boolean previous = lastProbeOk.get(dsId);
            if (result.ok()) {
                recordHealthyProbe(dsId, name, url, username, password, metrics);
            } else {
                recordFailedProbe(dsId, name, result, previous, metrics);
            }
        } catch (JsonProcessingException | RuntimeException e) {
            log.warn("[probeDatasources] 数据源配置解析失败: id={}, {}", ds.get("id"), e.getMessage());
        }
    }

    /** 连接正常：更新状态，并在启用连接池探测时追加耗尽指标 */
    private void recordHealthyProbe(String dsId, String name, String url, String username,
                                    String password, List<MonitorSystemMetric> metrics) {
        lastProbeOk.put(dsId, true);
        // 连接池耗尽探测仅在单连接正常时执行（对已失联数据源做并发探测只会产生噪音）
        if (poolProbeSize > 0) {
            int exhausted = probePool(url, username, password);
            if (exhausted > 0) {
                metrics.add(build("POOL_EXHAUSTED", dsId, exhausted, UNIT_COUNT, name));
            }
        }
    }

    /** 连接异常：更新状态并按超时/失败归类，恢复为断链时追加 CONNECTION_BROKEN */
    private void recordFailedProbe(String dsId, String name, ProbeResult result, Boolean previous,
                                   List<MonitorSystemMetric> metrics) {
        lastProbeOk.put(dsId, false);
        boolean timeout = result.elapsedMs() >= probeTimeoutMs
                || (result.failReason() != null
                        && result.failReason().toLowerCase(Locale.ROOT).contains("timeout"));
        String metricKey;
        if (timeout) {
            metricKey = "CONNECTION_TIMEOUT";
        } else {
            metricKey = "CONNECTION_FAIL";
        }
        metrics.add(build(metricKey, dsId, 1, UNIT_COUNT, name));
        if (Boolean.TRUE.equals(previous)) {
            metrics.add(build("CONNECTION_BROKEN", dsId, 1, UNIT_COUNT, name));
        }
    }

    /** 单连接探测结果：耗时 / 是否可用 / 失败原因 */
    //@AI-GEN:2026-11-18 [NEW] by [GLM] CHB - Sonar S1141 参数对象
    private record ProbeResult(long elapsedMs, boolean ok, String failReason) {
    }

    /** JDBC 单连接探测：isValid 判定，连接异常按不可用处理并记录原因（S2325 static 化、S1166 补日志） */
    //@AI-GEN:2026-11-29 [FIX] by [GLM] CHB
    private static ProbeResult probeConnection(String url, String username, String password) {
        long start = System.currentTimeMillis();
        boolean ok;
        String failReason = null;
        try (Connection conn = DriverManager.getConnection(url, username, password)) {
            ok = conn.isValid(JDBC_VALID_TIMEOUT_SECONDS);
        } catch (Exception e) {
            ok = false;
            failReason = e.getMessage();
            log.debug("[probeConnection] JDBC 探测异常: {}", failReason);
        }
        return new ProbeResult(System.currentTimeMillis() - start, ok, failReason);
    }

    /** 并发探测连接池：返回并发获取失败的连接数（近似连接池耗尽判定） */
    private int probePool(String url, String username, String password) {
        CountDownLatch latch = new CountDownLatch(poolProbeSize);
        List<Boolean> results = new java.util.concurrent.CopyOnWriteArrayList<>();
        ExecutorService pool = Executors.newFixedThreadPool(poolProbeSize);
        try {
            for (int i = 0; i < poolProbeSize; i++) {
                pool.submit(() -> {
                    try (Connection conn = DriverManager.getConnection(url, username, password)) {
                        results.add(conn.isValid(1));
                    } catch (Exception e) {
                        log.debug("[probePool] 并发连接失败: {}", e.getMessage());
                        results.add(false);
                    } finally {
                        latch.countDown();
                    }
                });
            }
            if (!latch.await(probeTimeoutMs + POOL_PROBE_GRACE_MS, TimeUnit.MILLISECONDS)) {
                log.warn("[probePool] 连接池并发探测超时，按已完成的 {} 个结果判定", results.size());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            pool.shutdownNow();
        }
        return (int) results.stream().filter(r -> !r).count();
    }

    /**
     * 安全与权限类指标：跨库只读查询日志库
     */
    private void collectSecurityMetrics() {
        LocalDateTime since = LocalDateTime.now(TimeZones.CN).minusMinutes(SECURITY_WINDOW_MINUTES);
        JdbcTemplate jdbc = logJdbc();
        List<MonitorSystemMetric> metrics = new ArrayList<>();

        // 认证失败：窗口内 401 数量
        Integer authFail = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_user_log.access_audit_log WHERE create_time >= ? "
                        + "AND success = 0 AND status_code = 401",
                Integer.class, since);
        if (authFail != null && authFail > 0) {
            metrics.add(build("AUTH_FAIL", null, authFail, UNIT_COUNT, null));
        }

        // 异常访问：窗口内失败请求超过阈值的高频 IP 数
        Integer abnormal = jdbc.queryForObject(
                "SELECT COUNT(*) FROM (SELECT ip FROM sys_user_log.access_audit_log WHERE create_time >= ? "
                        + "AND success = 0 GROUP BY ip HAVING COUNT(*) > ?) t",
                Integer.class, since, abnormalAccessThreshold);
        if (abnormal != null && abnormal > 0) {
            metrics.add(build("ABNORMAL_ACCESS", null, abnormal, UNIT_COUNT, null));
        }

        // 权限变更：窗口内权限域写操作数量
        Integer permChange = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_user_log.user_operation_log WHERE create_time >= ? "
                        + "AND http_method IN ('POST','PUT','DELETE') "
                        + "AND module IN ('用户管理','角色管理','菜单管理','权限管理','角色组管理')",
                Integer.class, since);
        if (permChange != null && permChange > 0) {
            metrics.add(build("PERMISSION_CHANGE", null, permChange, UNIT_COUNT, null));
        }

        if (!metrics.isEmpty()) {
            stampAndInsert(metrics, LocalDateTime.now(TimeZones.CN));
        }
    }

    /**
     * 密码即将过期：超过阈值天数未改密的用户数（gauge 型指标，规则聚合建议 MAX）
     */
    private void collectPwdExpiring() {
        JdbcTemplate jdbc = logJdbc();
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_user.sys_user WHERE deleted = 0 "
                        + "AND (pwd_reset_time IS NULL OR pwd_reset_time < DATE_SUB(NOW(), INTERVAL ? DAY))",
                Integer.class, pwdExpireDays);
        if (count != null) {
            stampAndInsert(List.of(build("PWD_EXPIRING", null, count, UNIT_COUNT, "阈值" + pwdExpireDays + "天")),
                    LocalDateTime.now(TimeZones.CN));
        }
    }

    /**
     * 从 data-warehouse 拉取数据源列表（服务间直调）
     */
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> fetchDatasources() {
        try {
            Map<String, Object> response = loadBalancedRestClient.build()
                    .get()
                    .uri("http://data-warehouse:9087/api/warehouse/datasource/list?pageNum=1&pageSize=100")
                    .retrieve()
                    .body(Map.class);
            if (response == null || !Integer.valueOf(HTTP_OK_CODE).equals(response.get("code"))
                    || response.get("data") == null) {
                return List.of();
            }
            Map<String, Object> data = (Map<String, Object>) response.get("data");
            return (List<Map<String, Object>>) data.getOrDefault("records", List.of());
        } catch (Exception e) {
            log.warn("[fetchDatasources] 拉取数据源列表失败: {}", e.getMessage());
            return List.of();
        }
    }

    private String jdbcUrl(JsonNode config) {
        return String.format(
                "jdbc:mysql://%s:%d/%s?connectTimeout=%d&socketTimeout=%d&useSSL=false&allowPublicKeyRetrieval=true",
                config.path("host").asText(), config.path("port").asInt(DEFAULT_MYSQL_PORT),
                config.path("database").asText(), probeTimeoutMs, probeTimeoutMs + SOCKET_TIMEOUT_EXTRA_MS);
    }

    private static MonitorSystemMetric build(String metricKey, String datasourceId, double value,
            String unit, String dsName) {
        MonitorSystemMetric metric = new MonitorSystemMetric();
        if (datasourceId != null) {
            try {
                metric.setDatasourceId(Long.parseLong(datasourceId));
            } catch (NumberFormatException ignored) {
                // 【等保2.0 B3-25】datasourceId 非数字时留空（指标仍可入库，不阻塞采集）
            }
        }
        metric.setMetricKey(metricKey);
        metric.setMetricValue(value);
        metric.setUnit(unit);
        if (dsName != null) {
            metric.setContext("{\"datasource\":\"" + dsName.replace("\"", "'") + "\"}");
        }
        return metric;
    }

    private void stampAndInsert(List<MonitorSystemMetric> metrics, LocalDateTime eventTime) {
        for (MonitorSystemMetric metric : metrics) {
            metric.setId(IdUtil.nextId());
            metric.setEventTime(eventTime);
        }
        try {
            metricMapper.insertBatch(metrics);
        } catch (RuntimeException e) {
            log.error("[stampAndInsert] 指标写入失败: {}", e.getMessage());
        }
    }

    /**
     * 日志库 JDBC 模板（跨库同实例，延迟初始化）
     */
    private JdbcTemplate logJdbc() {
        if (logJdbcTemplate == null) {
            synchronized (this) {
                if (logJdbcTemplate == null) {
                    logJdbcTemplate = new JdbcTemplate(dataSource);
                }
            }
        }
        return logJdbcTemplate;
    }
}
