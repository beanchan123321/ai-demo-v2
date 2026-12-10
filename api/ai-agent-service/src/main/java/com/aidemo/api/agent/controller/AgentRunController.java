package com.aidemo.api.agent.controller;

import com.aidemo.api.agent.dto.AgentDtos;
import com.aidemo.api.agent.entity.AiAgentRun;
import com.aidemo.api.agent.entity.AiAgentStep;
import com.aidemo.api.agent.service.AgentOrchestratorService;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.result.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;

@OperationLog(module = "智能体工作台", operation = "多Agent编排执行")
@RestController
@RequestMapping("/api/agent/runs")
@RequiredArgsConstructor
public class AgentRunController {

    private final AgentOrchestratorService orchestratorService;

    @OperationLog(module = "智能体工作台", operation = "发起流式对话", description = "发起多Agent与渐进式Skill流式编排对话")
    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@Valid @RequestBody AgentDtos.RunStreamReq req) {
        return orchestratorService.streamRun(req);
    }

    @OperationLog(module = "智能体工作台", operation = "断线重连回放SSE", description = "按runId断线重连回放已完成步骤与待审批卡片")
    @GetMapping(value = "/{runId}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter reconnect(@PathVariable long runId,
                                @RequestHeader(value = "Last-Event-ID", required = false) String lastEventId) {
        return orchestratorService.reconnectStream(runId, lastEventId);
    }

    @OperationLog(module = "智能体工作台", operation = "单步重跑分支", description = "基于历史Checkpoint从指定步骤创建分支重跑")
    @PostMapping("/{runId}/replay")
    public Result<AiAgentRun> replay(@PathVariable long runId, @RequestParam(defaultValue = "1") int fromStepNo) {
        return Result.success(orchestratorService.replayRun(runId, fromStepNo));
    }

    @OperationLog(module = "智能体工作台", operation = "审批高危工具", description = "确认或拒绝挂起的WRITE级别工具执行")
    @PostMapping("/approve")
    public Result<AiAgentRun> approve(@Valid @RequestBody AgentDtos.RunApproveReq req) {
        return Result.success(orchestratorService.approveRun(req));
    }

    @OperationLog(module = "智能体工作台", operation = "流式审批续跑", description = "确认或拒绝挂起工具后通过SSE流式续跑后续步骤")
    @PostMapping(value = "/approve/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter approveStream(@Valid @RequestBody AgentDtos.RunApproveReq req) {
        return orchestratorService.approveRunStream(req);
    }

    @OperationLog(module = "智能体工作台", operation = "流中补充输入", description = "向运行中的智能体任务追加补充输入，隔离主SSE生命周期")
    @PostMapping("/{runId}/supplement")
    public Result<AgentDtos.RunSupplementResp> supplement(@PathVariable long runId,
                                                          @Valid @RequestBody AgentDtos.RunSupplementReq req) {
        return Result.success(orchestratorService.supplementRun(runId, req));
    }

    @OperationLog(module = "智能体工作台", operation = "停止生成", description = "主动中止正在执行的智能体任务")
    @PostMapping("/cancel")
    public Result<Void> cancel(@Valid @RequestBody AgentDtos.RunCancelReq req) {
        orchestratorService.cancelRun(req.runId());
        return Result.success();
    }

    @OperationLog(module = "智能体工作台", operation = "停止生成", description = "按runId主动中止正在执行的智能体任务")
    @PostMapping("/{runId}/cancel")
    public Result<Void> cancelById(@PathVariable long runId) {
        orchestratorService.cancelRun(runId);
        return Result.success();
    }

    @OperationLog(module = "智能体工作台", operation = "查询执行历史", description = "分页查询当前用户的智能体运行历史")
    @PostMapping("/list")
    public Result<PageResult<AiAgentRun>> list(@RequestBody(required = false) AgentDtos.RunQueryReq req) {
        return Result.success(orchestratorService.listRuns(req));
    }

    @OperationLog(module = "智能体工作台", operation = "回放步骤轨迹", description = "查询指定运行会话的思考、Skill加载与工具调用步骤轨迹")
    @PostMapping("/steps")
    public Result<List<AiAgentStep>> steps(@Valid @RequestBody AgentDtos.RunStepsReq req) {
        return Result.success(orchestratorService.listSteps(req.runId()));
    }

    @OperationLog(module = "智能体工作台", operation = "分派本体Action", description = "接收Ontology Action调度并委托PlatformToolExecutor幂等执行")
    @PostMapping("/dispatch-action")
    public Result<Map<String, Object>> dispatchAction(
            @RequestHeader(value = "X-Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody AgentDtos.DispatchActionReq req) {
        return Result.success(orchestratorService.dispatchAction(req, idempotencyKey));
    }
}
