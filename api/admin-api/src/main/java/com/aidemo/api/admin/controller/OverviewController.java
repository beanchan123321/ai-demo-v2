// 首页概览接口：shell Home.vue 调用 GET /api/overview
package com.aidemo.api.admin.controller;

import com.aidemo.api.admin.service.OverviewService;
import com.aidemo.api.admin.vo.OverviewVO;
import com.aidemo.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 首页概览控制器。
 */
@Slf4j
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@Tag(name = "首页概览", description = "首页 KPI 与已发布驾驶舱聚合")
public class OverviewController {

    private final OverviewService overviewService;

    /** 首页概览：单项统计失败降级为 0/空，不整体 500（高频只读接口，不写审计日志） */
    @Operation(summary = "首页概览（KPI + 已发布驾驶舱）")
    @GetMapping("/overview")
    public Result<OverviewVO> overview() {
        OverviewVO vo = overviewService.overview();
        log.debug("首页概览查询完成, dashboards: {}, kpis: {}",
                vo.getDashboards().size(), vo.getKpis().size());
        return Result.success(vo);
    }
}
