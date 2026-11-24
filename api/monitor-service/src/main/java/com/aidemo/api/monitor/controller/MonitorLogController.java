//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET /page（ruleId 属 ID 类参数 + 时间/分页筛选）
// 整体翻转为 POST + JSON body MonitorLogPageQuery（字段名不变，时间格式 Jackson 自动解析 ISO；
// api_path /api/monitor/* 裸路径条目方法无关，零种子改动）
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

@Tag(name = "监控执行记录")
@RestController
@RequestMapping("/api/monitor/log")
@RequiredArgsConstructor
public class MonitorLogController {
    private final MonitorLogMapper monitorLogMapper;

    /**
     * 分页查询规则执行记录（分页化改造，避免数千条记录无界返回）
     * //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET ruleId+时间+分页 → POST body MonitorLogPageQuery
     */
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
        int actualPageNum = pageNum != null && pageNum > 0 ? Math.min(pageNum, 2000) : 1;
        int actualPageSize = pageSize != null && pageSize > 0 ? Math.min(pageSize, 200) : 50;
        int offset = (actualPageNum - 1) * actualPageSize;
        // //@AI-GEN:2026-11-07 [MOD] by [GLM] CHB 有界 COUNT（封顶 10000），深表不再全量计数
        Long total = monitorLogMapper.countByRuleId(ruleId, startTime, endTime, 10000);
        List<MonitorLog> records = monitorLogMapper.selectByRuleIdPage(ruleId, startTime, endTime, offset, actualPageSize);
        return Result.success(PageResult.of(records, total == null ? 0 : total, actualPageNum, actualPageSize));
    }
}
