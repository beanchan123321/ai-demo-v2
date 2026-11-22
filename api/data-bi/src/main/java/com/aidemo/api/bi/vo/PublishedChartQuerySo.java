//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB URL去ID
package com.aidemo.api.bi.vo;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 发布态图表数据查询请求体：GET /api/bi/panel/published/chart-data（panelId+chartId+customFilter）
 * 翻转为 POST + JSON body，字段名与原 query 参数一致（契约第 2 条）。
 */
@Data
public class PublishedChartQuerySo {

    @NotNull(message = "看板ID不能为空")
    private Long panelId;

    @NotNull(message = "图表ID不能为空")
    private Long chartId;

    /** 自定义过滤条件（可选，透传取数） */
    private String customFilter;
}
