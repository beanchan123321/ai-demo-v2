//@AI-GEN:2026-11-13 [MOD] by [GLM] CHB 审计操作名规范化：@OperationLog.operation 去英文裸名，统一中文业务描述
//@AI-GEN:2026-10-25 [MOD] by [GLM] CHB（补齐等保操作审计注解）
//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar 整改：S8688 .now() 显式 TimeZones.CN；S3776/S135 单条指标转换提取为私有方法（丢弃口径不变）
//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S1213 静态常量前移 / S1176 方法 Javadoc /
// S2221 catch 收窄 / S1166 异常记日志 / S2325 static / S1774 三元拆解
package com.aidemo.api.monitor.controller;

import com.aidemo.api.monitor.entity.MonitorSystemMetric;
import com.aidemo.api.monitor.mapper.MonitorSystemMetricMapper;
import com.aidemo.common.result.Result;
import com.aidemo.common.util.IdUtil;
import com.aidemo.common.util.TimeZones;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import com.aidemo.common.annotation.OperationLog;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 系统指标上报接口（内部服务间调用，data-warehouse 埋点上报性能指标）
 */
@Slf4j
@RestController
@RequestMapping("/api/monitor/metric")
@RequiredArgsConstructor
public class MetricReportController {

    /** 允许上报的指标键白名单 */
    private static final Set<String> ALLOWED_KEYS = Set.of(
            "QUERY_RESPONSE_TIME", "CONN_ACQUIRE_WAIT", "QUERY_EXEC_TIME", "TRANSFER_RATE",
            "CONNECTION_FAIL", "CONNECTION_TIMEOUT", "CONNECTION_BROKEN", "POOL_EXHAUSTED",
            "AUTH_FAIL", "PERMISSION_CHANGE", "ABNORMAL_ACCESS", "PWD_EXPIRING");

    /** 指标上报操作日志的操作人描述（Java 常量，避免经 HTTP 头传输中文被 ISO-8859-1 读成乱码） */
    //@AI-GEN:2026-11-10 [NEW] by [GLM] CHB
    private static final String METRIC_REPORT_OPERATOR = "data-warehouse定时上报";

    private final MonitorSystemMetricMapper metricMapper;

    /**
     * 批量上报指标：[{metricKey, datasourceId?, value, unit?, context?, eventTime?}]
     *
     * @param items   指标条目列表（键不在白名单/数值非法的条目被丢弃）
     * @param request HTTP 请求（用于回填操作人 attribute 供审计切面读取）
     * @return 成功入库的指标条数
     */
    //@AI-GEN:2026-11-10 [FIX] by [GLM] CHB 操作人改 request attribute 提供：原先 data-warehouse 把中文放
    // X-Operator-Name 头（HTTP 头仅允许 ASCII，Tomcat 按 ISO-8859-1 读 UTF-8 字节→库内乱码）。
    // 现发送端只带 ASCII 身份头 X-Internal-Report，本端用 Java 常量回填操作人（不经传输，无编码问题）
    @PostMapping("/report")
    @OperationLog(module = "智能监控告警", operation = "上报监控指标")
    //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S3776/S135：单条转换拆分 toMetric（白名单外/数值非法丢弃口径不变）
    public Result<Integer> report(@RequestBody List<Map<String, Object>> items,
                                  jakarta.servlet.http.HttpServletRequest request) {
        // @OperationLog 切面在方法返回后回读 request attribute「X-Operator-Name」（与 admin-api 登录接口同机制）
        request.setAttribute("X-Operator-Name", METRIC_REPORT_OPERATOR);
        if (items == null || items.isEmpty()) {
            return Result.success(0);
        }
        List<MonitorSystemMetric> metrics = new ArrayList<>();
        for (Map<String, Object> item : items) {
            MonitorSystemMetric metric = toMetric(item);
            if (metric != null) {
                metrics.add(metric);
            }
        }
        if (!metrics.isEmpty()) {
            metricMapper.insertBatch(metrics);
        }
        log.debug("[report] 接收指标 {} 条", metrics.size());
        return Result.success(metrics.size());
    }

    /**
     * 单条指标转换：键不在白名单 / value 非法数值时返回 null（丢弃该条）
     *
     * @param item 单条指标原始 Map
     * @return 转换后的指标实体；非法条目返回 null
     */
    private MonitorSystemMetric toMetric(Map<String, Object> item) {
        String key = String.valueOf(item.get("metricKey"));
        if (!ALLOWED_KEYS.contains(key)) {
            log.warn("[report] 拒绝未知指标键: {}", key);
            return null;
        }
        double value;
        try {
            value = Double.parseDouble(String.valueOf(item.get("value")));
        } catch (NumberFormatException e) {
            log.warn("[report] 指标数值非法已丢弃: key={}, value={}", key, item.get("value"));
            return null;
        }
        MonitorSystemMetric metric = new MonitorSystemMetric();
        metric.setId(IdUtil.nextId());
        metric.setMetricKey(key);
        applyDatasourceId(metric, item.get("datasourceId"));
        metric.setMetricValue(value);
        metric.setUnit(textOrNull(item.get("unit")));
        metric.setContext(textOrNull(item.get("context")));
        metric.setEventTime(LocalDateTime.now(TimeZones.CN));
        return metric;
    }

    /**
     * 【等保2.0 B3-25】上报的 datasourceId 非数字时留空（指标仍可入库）
     *
     * @param metric 目标指标实体
     * @param dsId   上报的原始 datasourceId 值
     */
    private static void applyDatasourceId(MonitorSystemMetric metric, Object dsId) {
        if (dsId != null && !String.valueOf(dsId).isBlank()) {
            try {
                metric.setDatasourceId(Long.parseLong(String.valueOf(dsId)));
            } catch (NumberFormatException ignored) {
                // 留空
            }
        }
    }

    /**
     * 空安全字符串化：null 返回 null（保留"未提供"与空串的语义差异）
     *
     * @param value 原始值
     * @return 字符串形式；原始值 null 时返回 null
     */
    private static String textOrNull(Object value) {
        if (value != null) {
            return String.valueOf(value);
        }
        return null;
    }
}
