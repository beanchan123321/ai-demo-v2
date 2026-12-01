package com.aidemo.api.agent.controller;

import com.aidemo.api.agent.dto.AgentDtos;
import com.aidemo.api.agent.entity.AiRouteEvalCase;
import com.aidemo.api.agent.entity.AiRouteEvalRun;
import com.aidemo.api.agent.service.RouteEvalService;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@OperationLog(module = "智能体路由评测", operation = "路由回归评测")
@RestController
@RequestMapping("/api/agent/eval")
@RequiredArgsConstructor
public class RouteEvalController {

    private final RouteEvalService evalService;

    @OperationLog(module = "智能体路由评测", operation = "查询评测用例", description = "查询Agent与Skill路由回归评测标准用例")
    @PostMapping("/cases/list")
    public Result<List<AiRouteEvalCase>> listCases() {
        return Result.success(evalService.listCases());
    }

    @OperationLog(module = "智能体路由评测", operation = "新增评测用例", description = "新增一条问句到期望Agent/Skill的回归评测用例")
    @PostMapping("/cases")
    public Result<AiRouteEvalCase> createCase(@Valid @RequestBody RouteEvalService.CaseSaveReq req) {
        return Result.success(evalService.createCase(req));
    }

    @OperationLog(module = "智能体路由评测", operation = "删除评测用例", description = "删除指定的路由评测用例")
    @PostMapping("/cases/delete")
    public Result<Void> deleteCase(@Valid @RequestBody AgentDtos.IdReq req) {
        evalService.deleteCase(req.id());
        return Result.success();
    }

    @OperationLog(module = "智能体路由评测", operation = "执行路由回归评测", description = "使用快模型批量跑测并计算Agent与Skill命中准确率")
    @PostMapping("/runs")
    public Result<AiRouteEvalRun> runEval() {
        return Result.success(evalService.runEval());
    }

    @OperationLog(module = "智能体路由评测", operation = "查询评测历史", description = "查询历史路由回归评测运行记录与准确率趋势")
    @PostMapping("/runs/list")
    public Result<List<AiRouteEvalRun>> listRuns() {
        return Result.success(evalService.listRuns());
    }
}
