//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET /page（ruleId 属 ID 类参数 + 时间/分页筛选）
// 整体翻转为 POST + JSON body MonitorLogPageQuery（字段名不变，时间格式 Jackson 自动解析 ISO；
// api_path /api/monitor/* 裸路径条目方法无关，零种子改动）
//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S1176 类/方法 Javadoc / S109 分页与计数常量化 / S1774 三元拆解
package com.aidemo.api.monitor.controller;

import com.aidemo.api.monitor.dto.MonitorLogPageQuery;
import com.aidemo.api.monitor.entity.MonitorLog;
import com.aidemo.api.monitor.mapper.MonitorLogMapper;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 监控执行记录接口
 */
@Tag(name = "监控执行记录")
@RestController
@RequestMapping("/api/monitor/log")
@RequiredArgsConstructor
public class MonitorLogController {

    /** 页码上限：超过按上限截断，防止深翻页放大查询 */
    private static final int MAX_PAGE_NUM = 2000;

    /** 每页条数上限：超过按上限截断 */
    private static final int MAX_PAGE_SIZE = 200;

    /** 每页条数缺省值 */
    private static final int DEFAULT_PAGE_SIZE = 50;

    /** 有界 COUNT 封顶值：深表不再全量计数 */
    private static final int COUNT_LIMIT = 10000;

    private final MonitorLogMapper monitorLogMapper;

    /**
     * 分页查询规则执行记录（分页化改造，避免数千条记录无界返回）
     *
     * @param query 分页查询条件（ruleId/时间范围/页码/条数）
     * @return 分页结果
     */
    //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET ruleId+时间+分页 → POST body MonitorLogPageQuery
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    @Operation(summary = "分页查询规则执行记录")
    @OperationLog(module = "监控执行记录", operation = "查询", description = "分页查询监控规则执行记录")
    @PostMapping("/page")
    public Result<PageResult<MonitorLog>> page(@Valid @RequestBody MonitorLogPageQuery query) {
        Long ruleId = query.getRuleId();
        LocalDateTime startTime = query.getStartTime();
        LocalDateTime endTime = query.getEndTime();
        Integer pageNum = query.getPageNum();
        Integer pageSize = query.getPageSize();
        int actualPageNum;
        if (pageNum != null && pageNum > 0) {
            actualPageNum = Math.min(pageNum, MAX_PAGE_NUM);
        } else {
            actualPageNum = 1;
        }
        int actualPageSize;
        if (pageSize != null && pageSize > 0) {
            actualPageSize = Math.min(pageSize, MAX_PAGE_SIZE);
        } else {
            actualPageSize = DEFAULT_PAGE_SIZE;
        }
        int offset = (actualPageNum - 1) * actualPageSize;
        //@AI-GEN:2026-11-07 [MOD] by [GLM] CHB 有界 COUNT（封顶 10000），深表不再全量计数
        Long total = monitorLogMapper.countByRuleId(ruleId, startTime, endTime, COUNT_LIMIT);
        List<MonitorLog> records = monitorLogMapper.selectByRuleIdPage(
                ruleId, startTime, endTime, offset, actualPageSize);
        long totalValue;
        if (total == null) {
            totalValue = 0;
        } else {
            totalValue = total;
        }
        return Result.success(PageResult.of(records, totalValue, actualPageNum, actualPageSize));
    }
}