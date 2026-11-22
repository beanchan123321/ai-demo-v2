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
 * 数据大屏（data-bi）服务客户端。
 *
 * <p>数据集引用关系原先由 data-warehouse 跨库直查 data_bi.bi_chart_view / bi_panel_filter /
 * bi_panel_group，导致单独启动数据仓库（无 data_bi 库或权限）时直接报错。改为调用 data-bi
 * 的引用查询接口，库归属与查询口径都留在 data-bi。</p>
 *
 * <p>服务间依赖是弱依赖：data-bi 未启动或不可用时返回空列表并记 WARN，不阻断数据集列表、
 * 预览、删除等主流程。</p>
 *
 * //@AI-GEN:2026-10-22 [NEW] by CHB
 * //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID
 */
@Slf4j
@Component
public class DataBiClient {


    private final RestClient restClient;

    public DataBiClient(@Value("${warehouse.bi.base-url:http://data-bi:9086}") String baseUrl,
             @org.springframework.beans.factory.annotation.Value("${aidemo.internal-token:}") String internalToken) {
        this.restClient = RestClients.builder(Duration.ofSeconds(2), Duration.ofSeconds(5))
                .baseUrl(baseUrl)
                .defaultHeader("X-Internal-Token", internalToken) //@AI-GEN:2026-10-27 [MOD] by [GLM] ZR 等保服务间鉴权
                .build();
        log.info("[data-bi] 引用查询客户端初始化, baseUrl={}", baseUrl);
    }

    /**
     * 查询引用指定数据集的大屏清单（图表绑定 / 过滤组件 / 画布组件三条通道）。
     * //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：对端 GET /api/bi/panel/refs/by-dataset?datasetId=
     * 翻转为 POST + JSON body {"datasetId":…}（Wave A 同批，与 data-bi PanelController 同步改）。
     *
     * @param datasetId 数据集 ID
     * @return 大屏清单（id/name/status）；<b>确认无引用返回空列表，服务不可用返回 {@code null}（未知）</b>
     *         ——调用方（删除防护）必须区分两者，禁止把"查不到"当"无引用" //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB（P1修 fail-open：删除防护曾把服务不可用当无引用，COD-GEN-02）
     */
    public List<Map<String, Object>> listRefPanels(Long datasetId) {
        if (datasetId == null) {
            return Collections.emptyList();
        }
        try {
            Result<List<Map<String, Object>>> result = restClient.post()
                    .uri("/api/bi/panel/refs/by-dataset")
                    .body(Map.of("datasetId", datasetId))
                    .retrieve()
                    .body(new ParameterizedTypeReference<Result<List<Map<String, Object>>>>() {
                    });
            if (result != null && Integer.valueOf(200).equals(result.getCode())) {
                return result.getData() == null ? Collections.emptyList() : result.getData();
            }
            log.warn("[data-bi] 查询数据集引用返回非成功结果, datasetId={}, code={}, message={}",
                    datasetId, result == null ? null : result.getCode(),
                    result == null ? "无响应" : result.getMessage());
        } catch (Exception e) {
            // data-bi 可能未启动（只启动部分模块）：返回 null 表示"引用状态未知"，
            // 由调用方决定降级策略（删除防护默认 fail-closed，可配置放行）
            log.warn("[data-bi] 调用 data-bi 引用查询不可用, datasetId={}, 原因: {}", datasetId, e.toString());
        }
        return null;
    }
}
