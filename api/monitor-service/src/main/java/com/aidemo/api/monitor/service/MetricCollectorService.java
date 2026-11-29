//@AI-GEN:2026-11-19 [MOD] by [GLM] CHB 架构债 A7：手工 JSON mapper 收敛到 common JsonMapperFactory（统一 JavaTime/未知字段基线）
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S8688：.now() 显式传入项目统一时区 TimeZones.CN
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar 整改：S8688 .now() 显式 TimeZones.CN；
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - S1192 条件 JSON 键 field/metricName/datasourceId 常量化
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - S112 泛型 RuntimeException 改 BusinessException/IllegalStateException，上层 catch 不变
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - S112 补：queryTableData "无数据返回" 改 IllegalStateException
//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S103/S109/S1176/S1774/S1941/S1449/S2325/S2039/S1142/S126
package com.aidemo.api.monitor.service;
import com.aidemo.api.monitor.dto.MetricData;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.TimeZones;
import com.fasterxml.jackson.databind.JsonNode;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 指标数据采集服务
 * <p>负责调用 data-warehouse 服务的 API 获取数据集数据，并提取所需的指标值</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MetricCollectorService {

    /** 条件 JSON 键名（S1192 常量化；与前端 metricFields 配置契约一致） */
    private static final String FIELD_KEY = "field";
    private static final String METRIC_NAME_KEY = "metricName";
    private static final String DATASOURCE_ID_KEY = "datasourceId";

    /** 系统指标默认统计窗口（分钟，S109 常量化） */
    private static final int DEFAULT_WINDOW_MINUTES = 5;
    /** 数据集预览接口单页行数（S109 常量化） */
    private static final int DATASET_PREVIEW_ROWS = 10;
    /** 聚合函数名前缀长度，如 sum( / avg(（S109 常量化） */
    private static final int AGG_PREFIX_LENGTH = 4;
    /** 聚合函数名长度（去左括号），如 sum / avg（S109 常量化） */
    private static final int AGG_NAME_LENGTH = 3;

    private final RestClient.Builder loadBalancedRestClient;
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（系统指标表聚合查询）
    private final com.aidemo.api.monitor.mapper.MonitorSystemMetricMapper systemMetricMapper;
    //@AI-GEN:2026-10-22 [NEW] by [GLM] CHB（执行用户上下文：数据集 SQL 系统参数注入）
    private final MonitorUserContextService userContextService;
    private final ObjectMapper objectMapper = JsonMapperFactory.create();

    @Value("${spring.application.name}")
    private String serviceName;

    /**
     * 采集上下文：规则绑定关系与执行身份
     *
     * @param ruleId       规则 ID（日志用）
     * @param datasourceId 数据源 ID（历史字段，仅用于日志与兼容）
     * @param datasetId    数据集 ID（data-warehouse dw_dataset_table.id），取数的唯一依据
     * @param datasetName  数据集名称（日志用）
     * @param execUserId   执行用户 ID（数据集 SQL 系统参数注入所需的用户上下文）
     */
    //@AI-GEN:2026-10-22 [NEW] by [GLM] CHB
    public record CollectContext(Long ruleId, Long datasourceId, Long datasetId,
                                 String datasetName, Long execUserId) {
    }

    /**
     * 采集监控规则的指标数据（全部指标，供逐条件评估）
     *
     * @param ctx              采集上下文（规则与数据集绑定及执行用户身份）
     * @param metricFieldsJson 指标字段配置 JSON（数组，每项含 field/metricName 等键）
     * @param alertType        规则类型（SYSTEM 走系统指标聚合，其余走数据集取数）
     * @return 指标值列表；字段配置为空或非数组时返回空列表
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    //@AI-GEN:2026-10-22 [CHG] by [GLM] CHB（按 datasetId 取数，替代把数据集名称当表名）
    public List<MetricData> collectMetrics(CollectContext ctx, String metricFieldsJson, String alertType) {
        log.info("[collectMetrics] 采集监控规则指标，ruleId={}, alertType={}, datasourceId={}, "
                        + "datasetId={}, dataset={}, execUserId={}",
                ctx.ruleId(), alertType, ctx.datasourceId(), ctx.datasetId(), ctx.datasetName(), ctx.execUserId());

        try {
            // 1. 解析指标字段配置
            JsonNode conditions = objectMapper.readTree(metricFieldsJson);

            if (!conditions.isArray() || conditions.isEmpty()) {
                return new ArrayList<>();
            }

            // 2. 系统类规则：按指标键聚合 monitor_system_metric 时间窗数据
            //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（SYSTEM 评估支路）
            if ("SYSTEM".equalsIgnoreCase(alertType)) {
                return collectSystemMetrics(conditions);
            }

            // 3. 数据集类规则：一次查询取数，所有条件共用同一快照
            TableData tableData = queryTableData(ctx);

            List<MetricData> metrics = new ArrayList<>();

            for (JsonNode condition : conditions) {
                String field;
                if (condition.has(FIELD_KEY)) {
                    field = condition.get(FIELD_KEY).asText();
                } else {
                    field = "*";
                }
                String fieldName;
                if (condition.has(METRIC_NAME_KEY)) {
                    fieldName = condition.get(METRIC_NAME_KEY).asText();
                } else {
                    fieldName = field;
                }

                // 3. 计算指标值
                Object value = calculateMetric(tableData, field);

                MetricData metric = MetricData.builder()
                    .field(field)
                    .metricName(fieldName)
                    .value(value)
                    .valueType(calculateValueType(field))
                    .collectTime(System.currentTimeMillis())
                    .snapshot(tableData.firstRow)
                    .build();

                metrics.add(metric);
            }

            return metrics;

        } catch (IOException | RuntimeException e) {
            log.error("[collectMetrics] 采集失败，ruleId={}: {}", ctx.ruleId(), e.getMessage(), e);
            throw new BusinessException("指标采集失败：" + e.getMessage(), e);
        }
    }

    /**
     * 系统类规则采集：按条件中的指标键 + 时间窗 + 聚合方式查询 monitor_system_metric
     * 条件格式：[{"field":"CONNECTION_FAIL","operator":">","threshold":0,
     *             "metricName":"连接失败","windowMinutes":5,"aggFunc":"SUM"}]
     */
    private List<MetricData> collectSystemMetrics(JsonNode conditions) {
        List<MetricData> metrics = new ArrayList<>();
        // 所有条件共用同一时间窗快照，避免逐条评估时窗口终点漂移
        LocalDateTime end = LocalDateTime.now(TimeZones.CN);
        for (JsonNode condition : conditions) {
            metrics.add(buildSystemMetric(condition, end));
        }
        return metrics;
    }

    /**
     * 构建单条系统指标（S1941 声明就近化拆分）
     */
    //@AI-GEN:2026-11-29 [FIX] by [GLM] CHB
    private MetricData buildSystemMetric(JsonNode condition, LocalDateTime end) {
        String metricKey;
        if (condition.has(FIELD_KEY)) {
            metricKey = condition.get(FIELD_KEY).asText();
        } else {
            metricKey = "";
        }
        int windowMinutes;
        if (condition.has("windowMinutes")) {
            windowMinutes = condition.get("windowMinutes").asInt(DEFAULT_WINDOW_MINUTES);
        } else {
            windowMinutes = DEFAULT_WINDOW_MINUTES;
        }
        String aggFunc;
        if (condition.has("aggFunc")) {
            aggFunc = condition.get("aggFunc").asText("SUM");
        } else {
            aggFunc = "SUM";
        }
        Long dsId = null;
        if (condition.has(DATASOURCE_ID_KEY) && condition.get(DATASOURCE_ID_KEY).isNumber()) {
            dsId = condition.get(DATASOURCE_ID_KEY).asLong();
        }

        Map<String, Object> agg = systemMetricMapper.aggregate(metricKey, dsId,
                sanitizeAggFunc(aggFunc), end.minusMinutes(Math.max(windowMinutes, 1)), end);
        // Sonar S2259：agg 可能为 null（Mapper 无聚合行时返回 null），先判空再取值防 NPE
        double value = 0.0;
        if (agg != null && agg.get("metricValue") instanceof Number) {
            value = ((Number) agg.get("metricValue")).doubleValue();
        }

        String metricName;
        if (condition.has(METRIC_NAME_KEY)) {
            metricName = condition.get(METRIC_NAME_KEY).asText();
        } else {
            metricName = metricKey;
        }

        return MetricData.builder()
                .field(metricKey)
                .metricName(metricName)
                .value(value)
                .valueType(aggFunc.toLowerCase(Locale.ROOT))
                .collectTime(System.currentTimeMillis())
                .snapshot(agg)
                .build();
    }

    /** 聚合函数白名单，防注入 */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    private static String sanitizeAggFunc(String aggFunc) {
        String normalized = "";
        if (aggFunc != null) {
            normalized = aggFunc.toUpperCase(Locale.ROOT);
        }
        return switch (normalized) {
            case "AVG", "MAX", "COUNT" -> aggFunc.toUpperCase(Locale.ROOT);
            default -> "SUM";
        };
    }

    /**
     * 表数据快照：行列表、总行数与首行
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    private static class TableData {
        private List<Map<String, Object>> rows = new ArrayList<>();
        private long total;
        private Map<String, Object> firstRow = new HashMap<>();
    }

    /**
     * 查询数据集数据（一次查询）
     * <p>按数据集 ID 调用 data-warehouse 的预览接口，由 data-warehouse 依据数据集自身类型
     * （db / sql / api / excel）与字段定义执行查询；<b>不再由本服务拼装表名</b>。</p>
     * <p>SQL 类型数据集的系统参数（如 CURRENT_USER_DEPT）依赖用户上下文，
     * 因此以规则的执行用户身份（X-User-Id）调用。</p>
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    //@AI-GEN:2026-10-22 [CHG] by [GLM] CHB（改为按 datasetId 取数）
    private TableData queryTableData(CollectContext ctx) {
        if (ctx.datasetId() == null) {
            // 历史规则只把数据集名称写进 dataset_table_name，无法据此确定取数方式。
            // 明确报错要求重新绑定数据集，而不是继续用名称猜表名。
            throw new IllegalStateException("规则未绑定数据集（dataset_id 为空），请编辑规则重新选择数据集后保存");
        }

        // 每次调用数据集都带上执行用户的完整上下文：
        // 用户 ID / 账号 / 本部门 / 本部门及下级部门，供数据集 SQL 的系统参数注入
        Map<String, Object> userContext = buildUserContext(ctx);

        Map<String, Object> requestBody = new HashMap<>();
        requestBody.put("tableId", ctx.datasetId());
        requestBody.put("userContext", userContext);
        requestBody.put("limit", DATASET_PREVIEW_ROWS);
        requestBody.put("pageNum", 1);
        requestBody.put("pageSize", DATASET_PREVIEW_ROWS);

        // 通过服务发现直连 data-warehouse，容器内不能使用宿主机网关 localhost:8080
        String previewUrl = "http://data-warehouse:9087/api/warehouse/dataset/preview";
        try {
            RestClient.RequestBodySpec spec = loadBalancedRestClient.build().post().uri(previewUrl);

            var response = spec.body(requestBody).retrieve().body(Map.class);

            if (response == null || !response.containsKey("data")) {
                throw new IllegalStateException("API 响应异常");
            }

            Map<String, Object> data = (Map<String, Object>) response.get("data");
            //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（判空：preview 业务失败时 data 为 null，此前直接 NPE）
            if (data == null) {
                Object message = response.get("message");
                throw new IllegalStateException("数据查询失败：" + (message != null ? message : "无数据返回"));
            }
            if (!data.containsKey("rows")) {
                throw new IllegalStateException("无数据返回");
            }

            TableData tableData = new TableData();
            List<Map<String, Object>> rows = (List<Map<String, Object>>) data.get("rows");
            if (rows != null) {
                tableData.rows = rows;
                if (!rows.isEmpty()) {
                    tableData.firstRow = rows.get(0);
                }
            }
            // 优先使用接口返回的总行数（count(*) 语义），缺失时退化为当前页行数
            Object totalObj = data.get("total");
            if (totalObj instanceof Number) {
                tableData.total = ((Number) totalObj).longValue();
            } else {
                tableData.total = tableData.rows.size();
            }
            return tableData;

        } catch (RuntimeException e) {
            log.error("[queryTableData] 查询数据失败，datasetId={}, dataset={}: {}",
                    ctx.datasetId(), ctx.datasetName(), e.getMessage());
            throw new IllegalStateException("数据查询失败：" + e.getMessage());
        }
    }

    /**
     * 构建数据集调用所需的用户上下文
     *
     * <p>四类系统参数均依赖该上下文：
     * CURRENT_USER_ID（userId）、CURRENT_USER_NAME（username）、
     * CURRENT_USER_DEPT（deptId）、CURRENT_DEPT_AND_CHILDREN（deptIds）。</p>
     */
    //@AI-GEN:2026-10-22 [NEW] by [GLM] CHB
    private Map<String, Object> buildUserContext(CollectContext ctx) {
        if (ctx.execUserId() == null) {
            throw new IllegalStateException("规则未配置执行用户（exec_user_id 为空），无法确定数据集的数据范围，请编辑规则重新保存");
        }
        MonitorUserContextService.UserScope scope = userContextService.load(ctx.execUserId());
        if (scope == null) {
            throw new IllegalStateException("规则执行用户不存在或已删除（execUserId=" + ctx.execUserId()
                    + "），请编辑规则重新选择执行用户后保存");
        }
        Map<String, Object> userContext = new HashMap<>();
        userContext.put("userId", scope.userId());
        userContext.put("username", scope.username());
        userContext.put("realName", scope.realName());
        userContext.put("deptId", scope.deptId());
        userContext.put("deptIds", scope.deptIds());
        log.debug("[buildUserContext] ruleId={}, userId={}, username={}, deptId={}, deptCount={}",
                ctx.ruleId(), scope.userId(), scope.username(), scope.deptId(), scope.deptIds().size());
        return userContext;
    }

    /**
     * 计算指标值
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    private static Object calculateMetric(TableData tableData, String field) {
        if ("*".equals(field) || "count(*)".equalsIgnoreCase(field)) {
            // 总行数计数
            return tableData.total;
        } else if (tableData.firstRow.containsKey(field)) {
            // 字段值
            return tableData.firstRow.get(field);
        } else {
            // 默认返回值
            return 0;
        }
    }

    /**
     * 计算指标类型（S1142 收敛返回数，S126 以兜底返回替代悬挂 if-else-if）
     */
    //@AI-GEN:2026-11-29 [FIX] by [GLM] CHB
    private static String calculateValueType(String field) {
        if ("*".equals(field) || "count(*)".equalsIgnoreCase(field)) {
            return "count";
        }
        // 与原实现保持一致：非通配且长度不足 4 时 substring 抛出，由上层统一兜底
        String prefix = field.substring(0, AGG_PREFIX_LENGTH).toLowerCase(Locale.ROOT);
        if ("sum(".equals(prefix) || "avg(".equals(prefix)
                || "max(".equals(prefix) || "min(".equals(prefix)) {
            return prefix.substring(0, AGG_NAME_LENGTH);
        }
        return "value";
    }
}
