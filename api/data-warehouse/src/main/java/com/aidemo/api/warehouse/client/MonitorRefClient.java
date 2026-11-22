//@AI-GEN:2026-11-13 [MOD] by [GLM] CHB - A6：出站客户端改走 common RestClients 统一超时入口
package com.aidemo.api.warehouse.client;

import com.aidemo.common.http.RestClients;
import com.aidemo.common.result.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 监控服务（monitor-service）客户端：查询数据集在监控侧的引用。
 *
 * <p>占用数据集的监控资源有两条通道：监控规则 {@code monitor_rule.dataset_id}、
 * AI 报告任务 {@code ai_monitor_task.dataset_ids}。查询口径由 monitor-service 维护，
 * data-warehouse 只负责汇总展示与删除拦截。</p>
 *
 * <p>弱依赖：monitor-service 未启动时返回空列表并记 WARN，不阻断数据仓库主流程。</p>
 *
 * //@AI-GEN:2026-10-22 [NEW] by CHB
 * //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID
 */
@Slf4j
@Component
public class MonitorRefClient {


    private final RestClient restClient;

    public MonitorRefClient(@Value("${warehouse.monitor.base-url:http://monitor-service:8091}") String baseUrl,
                 @org.springframework.beans.factory.annotation.Value("${aidemo.internal-token:}") String internalToken) {
        this.restClient = RestClients.builder(Duration.ofSeconds(2), Duration.ofSeconds(5))
                .baseUrl(baseUrl)
                .defaultHeader("X-Internal-Token", internalToken) //@AI-GEN:2026-10-27 [MOD] by [GLM] ZR 等保服务间鉴权
                .build();
        log.info("[monitor] 数据集引用客户端初始化, baseUrl={}", baseUrl);
    }

    /**
     * 查询引用指定数据集的监控资源。
     * //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID（Wave B 锁步）：对端 GET /api/monitor/refs/by-dataset?datasetId=
     * 翻转为 POST + JSON body {"datasetId":…}（与 monitor-service DatasetRefController 同批改）。
     *
     * @param datasetId 数据集 ID
     * @return 每项含 type(MONITOR_RULE/REPORT_TASK)、id、name、status；<b>确认无引用返回空列表，
     *         服务不可用返回 {@code null}（未知）</b>——调用方必须区分两者 //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB（P1修 fail-open，COD-GEN-02）
     */
    public List<Map<String, Object>> listDatasetRefs(Long datasetId) {
        if (datasetId == null) {
            return Collections.emptyList();
        }
        try {
            Result<List<Map<String, Object>>> result = restClient.post()
                    .uri("/api/monitor/refs/by-dataset")
                    .body(Map.of("datasetId", datasetId))
                    .retrieve()
                    .body(new ParameterizedTypeReference<Result<List<Map<String, Object>>>>() {
                    });
            if (result != null && Integer.valueOf(200).equals(result.getCode())) {
                return result.getData() == null ? Collections.emptyList() : result.getData();
            }
            log.warn("[monitor] 查询数据集监控引用返回非成功结果, datasetId={}, code={}, message={}",
                    datasetId, result == null ? null : result.getCode(),
                    result == null ? "无响应" : result.getMessage());
        } catch (Exception e) {
            // monitor-service 可能未启动（只启动部分模块）：返回 null 表示"引用状态未知"，
            // 由调用方决定降级策略（删除防护默认 fail-closed，可配置放行）
            log.warn("[monitor] 调用 monitor-service 引用查询不可用, datasetId={}, 原因: {}", datasetId, e.toString());
        }
        return null;
    }
}
