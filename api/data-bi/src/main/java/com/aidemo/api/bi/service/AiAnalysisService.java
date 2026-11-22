package com.aidemo.api.bi.service;

import java.util.Map;

//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB COD-AUTH：AI 分析端点补数据集归属校验入口（datasetId 直传原无归属判定）
public interface AiAnalysisService {
    /** 图表类型推荐 */
    Map<String, Object> recommendChartType(Long datasetId);

    /** 数据洞察（统计、趋势、分布） */
    Map<String, Object> generateInsights(Long datasetId);

    /** 异常检测 */
    Map<String, Object> detectAnomalies(Long datasetId, String fieldName);

    /**
     * 数据集可读性守卫（三个 AI 端点共用，全部只读查询）：
     * 1) operatorName 缺失 401；2) 查 bi_chart_view 按 dataset_id 反查引用看板集合（单条查询），
     * 任一看板通过 PanelService#assureDraftReadAccess（published 公开读、草稿仅创建者）即放行；
     * 一个都没引用或全部不通过 → 403。 //@AI-GEN:2026-11-15 [NEW] by [GLM] CHB COD-AUTH
     */
    void assureDatasetAccessible(Long datasetId, String operatorName);
}
