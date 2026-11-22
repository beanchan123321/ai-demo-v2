//@AI-GEN:2026-11-19 [MOD] by [GLM] CHB 架构债 A7：手工 JSON mapper 收敛到 common JsonMapperFactory（统一 JavaTime/未知字段基线）
//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S9395/S1192/S108：long→double 显式强转、datasourceId 提常量、空 catch 补注释
package com.aidemo.api.warehouse.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;


/**
 * 查询性能指标上报器（需求 5.9 性能指标类系统告警的数据来源）
 * <p>将查询耗时/连接获取等待/传输速率异步上报到 monitor-service 的指标接口。</p>
 */
@Slf4j
@Component
public class WarehouseMetricReporter {

    private final ObjectMapper objectMapper = JsonMapperFactory.create();
    // 上报专用 RestClient 必须带超时：否则 monitor 侧抖动会让唯一消费线程挂起，
    // 队列无限堆积最终打爆堆（2026-10-15 OOM 事故根因） //@AI-GEN:2026-10-15 [MOD] by [GLM] ZR
    private final RestClient restClient = createReportClient();

    @Value("${warehouse.metric-report.enabled:true}")
    private boolean enabled;

    @Value("${aidemo.internal-token:}")
    private String internalToken; //@AI-GEN:2026-10-27 [NEW] by [GLM] ZR
    @Value("${warehouse.metric-report.url:http://monitor-service:8091/api/monitor/metric/report}")
    private String reportUrl;

    /**
     * 单线程异步上报，避免阻塞查询链路。
     * 队列必须有界（500）+ 打满丢弃：指标是尽力而为的遥测数据，
     * 上游堆积时丢弃新任务优于 OOM 崩进程。 //@AI-GEN:2026-10-15 [MOD] by [GLM] ZR
     */
    private final ThreadPoolExecutor executor = new ThreadPoolExecutor(
            1, 1, 60L, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(500),
            r -> {
                Thread t = new Thread(r, "warehouse-metric-report");
                t.setDaemon(true);
                return t;
            },
            new ThreadPoolExecutor.DiscardPolicy());

    /**
     * 上报一次查询的性能指标（异步，失败静默）
     *
     * @param configuration 数据源配置 JSON（提取 datasourceId）
     * @param acquireMs     获取连接耗时（CONN_ACQUIRE_WAIT）
     * @param execMs        SQL 执行+取数耗时（QUERY_EXEC_TIME）
     * @param rowCount      返回行数
     * @param columnCount   返回列数
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    public void reportQueryMetrics(String configuration, long acquireMs, long execMs, int rowCount, int columnCount) {
        if (!enabled) {
            return;
        }
        executor.submit(() -> {
            try {
                Long datasourceId = extractDatasourceId(configuration);
                long totalMs = acquireMs + execMs;

                List<Map<String, Object>> items = new ArrayList<>();
                items.add(item("QUERY_RESPONSE_TIME", datasourceId, (double) totalMs, "ms", null));
                items.add(item("CONN_ACQUIRE_WAIT", datasourceId, (double) acquireMs, "ms", null));
                items.add(item("QUERY_EXEC_TIME", datasourceId, (double) execMs, "ms", null));
                // 传输速率估算：行×列×16B / 执行耗时
                if (execMs > 0 && rowCount > 0) {
                    double mbps = rowCount * Math.max(columnCount, 1) * 16.0 / 1024 / 1024 / (execMs / 1000.0);
                    items.add(item("TRANSFER_RATE", datasourceId, Math.round(mbps * 1000) / 1000.0, "MB/s", "rows=" + rowCount));
                }

                restClient.post()
                        .uri(reportUrl)
                        .headers(h -> {
                            h.set("X-Internal-Report", "data-warehouse");
                            //@AI-GEN:2026-11-10 [FIX] by [GLM] CHB 移除 X-Operator-Name 中文头：HTTP 头仅允许 ASCII/obs-text，
                            // 中文经 UTF-8 写出、Tomcat 按 ISO-8859-1 读入即成乱码（DB 里的「data-warehouseå®æ¶ä¸æ¥」）。
                            // 操作人描述改由 monitor 侧 request attribute 提供（MetricReportController 常量，不经传输）
                        })
                        .body(items)
                        .retrieve()
                        .toBodilessEntity();
            } catch (Exception e) {
                // 上报失败不影响业务查询，静默降级
                log.debug("[reportQueryMetrics] 指标上报失败: {}", e.getMessage());
            }
        });
    }

    /** 构建带连接/读取超时的上报客户端 */
    //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S1192：item 的 datasourceId map key 改用文件内已定义 FIELD_DATASOURCE_ID 常量
//@AI-GEN:2026-10-15 [NEW] by [GLM] ZR
    //@AI-GEN:2026-10-27 [MOD] by [GLM] ZR 等保服务间鉴权：static→instance 注入共享密钥
    private RestClient createReportClient() {
        org.springframework.http.client.SimpleClientHttpRequestFactory factory =
                new org.springframework.http.client.SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) Duration.ofSeconds(3).toMillis());
        factory.setReadTimeout((int) Duration.ofSeconds(5).toMillis());
        return RestClient.builder().requestFactory(factory)
                .defaultHeader("X-Internal-Token", internalToken).build();
    }

    /** configuration JSON 字段名（S1192） */
    private static final String FIELD_DATASOURCE_ID = "datasourceId";

    private Map<String, Object> item(String key, Long datasourceId, double value, String unit, String context) {
        return Map.of(
                "metricKey", key,
                FIELD_DATASOURCE_ID, datasourceId == null ? "" : String.valueOf(datasourceId),
                "value", value,
                "unit", unit,
                "context", context == null ? "" : context);
    }

    private Long extractDatasourceId(String configuration) {
        try {
            JsonNode config = objectMapper.readTree(configuration);
            if (config.has(FIELD_DATASOURCE_ID)) {
                return config.get(FIELD_DATASOURCE_ID).asLong();
            }
        } catch (Exception ignored) {
            // configuration 非 JSON 时按"无 datasourceId"处理（ //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S108）
        }
        return null;
    }
}
