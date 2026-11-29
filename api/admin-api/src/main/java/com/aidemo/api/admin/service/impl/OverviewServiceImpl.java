// 首页概览实现：每段统计独立 try/catch，单库异常只降级该项（首页不白屏）
package com.aidemo.api.admin.service.impl;

import com.aidemo.api.admin.mapper.SysMicroAppMapper;
import com.aidemo.api.admin.service.OverviewService;
import com.aidemo.api.admin.vo.OverviewVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.function.Supplier;

/**
 * 首页概览聚合实现。
 *
 * <p>users/panels/datasets/alerts 来自三个库的独立统计，任一查询失败只把该项记 0；
 * dashboards 失败返回空列表。禁止把单库异常上抛成整体 500。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OverviewServiceImpl implements OverviewService {

    private final SysMicroAppMapper sysMicroAppMapper;

    @Override
    public OverviewVO overview() {
        OverviewVO vo = new OverviewVO();
        vo.setKpis(List.of(
                kpi("users", "平台用户", safeCount("users", sysMicroAppMapper::countOverviewUsers), "人"),
                kpi("panels", "在线驾驶舱", safeCount("panels", sysMicroAppMapper::countOverviewPanels), "个"),
                kpi("datasets", "数据资产", safeCount("datasets", sysMicroAppMapper::countOverviewDatasets), "项"),
                kpi("alerts", "今日告警", safeCount("alerts", sysMicroAppMapper::countOverviewAlerts), "条")
        ));
        vo.setDashboards(loadDashboards());
        return vo;
    }

    private static OverviewVO.KpiVO kpi(String key, String label, long value, String suffix) {
        OverviewVO.KpiVO item = new OverviewVO.KpiVO();
        item.setKey(key);
        item.setLabel(label);
        item.setValue(value);
        item.setSuffix(suffix);
        return item;
    }

    /** 单段统计容错：异常或 null 一律记 0，并打 warn 便于定位具体库 */
    private long safeCount(String metric, Supplier<Long> query) {
        try {
            Long value = query.get();
            return value != null ? value : 0L;
        } catch (Exception e) {
            log.warn("首页概览统计失败，按 0 处理: metric={}, error={}", metric, e.getMessage());
            return 0L;
        }
    }

    private List<OverviewVO.DashboardVO> loadDashboards() {
        try {
            List<OverviewVO.DashboardVO> list = sysMicroAppMapper.selectOverviewDashboards();
            return list != null ? list : List.of();
        } catch (Exception e) {
            log.warn("首页概览驾驶舱查询失败，返回空列表: error={}", e.getMessage());
            return List.of();
        }
    }
}
