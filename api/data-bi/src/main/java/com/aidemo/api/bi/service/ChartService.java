package com.aidemo.api.bi.service;

import com.aidemo.api.bi.vo.ChartSaveRequest;
import com.aidemo.api.bi.vo.ChartVO;
import java.util.List;

public interface ChartService {

    /**
     * 保存/更新图表。
     * //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB P0-4 IDOR（COD-GEN-11，渗透用例 406）：
     * 目标大屏与被更新图表实际所属大屏都必须可写（创建者本人或 admin），防止越权保存/改写他人大屏图表。
     */
    Long saveChart(Long panelId, ChartSaveRequest request, String operatorName);

    /**
     * 批量保存图表（编辑器保存批量化）：单请求+单事务+一条操作日志替代 N 次串行 chart/save。
     * deletedIds 中的图表在同事务内删除（前端延迟删除，保存失败可回滚）。
     * //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB P0-4：事务内删除前先反查图表所属大屏并做所有权校验
     * （operatorName：创建者本人或 admin），拦截越权删除他人大屏图表。
     * 返回与 charts 入参顺序一致的 ID 列表（字符串，雪花精度；新建图表回填真实 ID）。
     * //@AI-GEN:2026-11-09 [NEW] by [GLM] ZR
     */
    List<String> batchSaveCharts(Long panelId, List<ChartSaveRequest> charts, List<String> deletedIds, String operatorName);

    /** 获取图表详情 */
    ChartVO getById(Long id);

    /** 获取大屏下所有图表 */
    List<ChartVO> listByPanelId(Long panelId);

    /**
     * 删除图表。
     * //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB P0-4：先反查图表所属大屏并做所有权校验
     * （operatorName：创建者本人或 admin），原实现为裸 deleteById（IDOR）。
     */
    void delete(Long id, String operatorName);
}
