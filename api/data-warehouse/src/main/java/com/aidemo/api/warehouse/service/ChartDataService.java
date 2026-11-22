package com.aidemo.api.warehouse.service;

import com.aidemo.api.warehouse.vo.ChartDataRequest;
import com.aidemo.api.warehouse.vo.ChartDataVO;

public interface ChartDataService {
    /**
     * 执行图表数据查询（从 data-bi 迁移的核心查询引擎）
     */
    ChartDataVO getChartData(ChartDataRequest request);

    /** 带用户上下文（SQL 参数系统注入需要） //@AI-GEN:2026-10-16 [NEW] by [GLM] ZR */
    ChartDataVO getChartData(ChartDataRequest request, Long userId);

    ChartDataVO getChartData(ChartDataRequest request, Long userId, com.aidemo.api.warehouse.vo.DatasetUserContext userContext);
}
