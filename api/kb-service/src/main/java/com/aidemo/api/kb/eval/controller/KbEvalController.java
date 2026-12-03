package com.aidemo.api.kb.eval.controller;

import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.eval.entity.KbEvalCase;
import com.aidemo.api.kb.eval.entity.KbEvalRun;
import com.aidemo.api.kb.eval.service.KbEvalService;
import com.aidemo.api.kb.retrieval.trace.KbRagTraceService;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.Result;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * RAG 黄金评测集与回归对比控制器。
 */
@OperationLog(module = "知识库评测", operation = "RAG黄金评测集管理")
@RestController
@RequestMapping("/api/kb/eval")
@RequiredArgsConstructor
public class KbEvalController {

    private final KbEvalService evalService;
    private KbRagTraceService ragTraceService;

    @Autowired(required = false)
    public void setRagTraceService(KbRagTraceService ragTraceService) {
        this.ragTraceService = ragTraceService;
    }

    @OperationLog(module = "知识库评测", operation = "从Trace沉淀用例", description = "点踩后一键将trace_id沉淀为RAG回归评测用例")
    @PostMapping("/cases/from-trace")
    public Result<KbEvalCase> createCaseFromTrace(@RequestBody TraceToCaseReq req) {
        return Result.success(evalService.createCaseFromTrace(
                req.getKbId(), req.getTraceId(), req.getExpectedDocIds(), req.getExpectedKeywords()));
    }

    @OperationLog(module = "知识库评测", operation = "初始化25类标准评测集", description = "一键生成覆盖25类RAG核心场景的标准回归评测集")
    @PostMapping("/cases/seed-25")
    public Result<List<KbEvalCase>> seedStandard25(@RequestBody EvalRunReq req) {
        return Result.success(evalService.seedStandard25Scenarios(req.getKbId()));
    }

    @OperationLog(module = "知识库评测", operation = "查询RAG全链路Trace", description = "按traceId查询检索与生成全链路观测详情")
    @GetMapping("/traces/{traceId}")
    public Result<Map<String, Object>> getTrace(@PathVariable String traceId) {
        if (ragTraceService == null) {
            return Result.success(null);
        }
        return Result.success(ragTraceService.getByTraceId(TenantContext.tenantId(), traceId));
    }

    @OperationLog(module = "知识库评测", operation = "查询最近RAG Trace列表", description = "查询最近问答全链路观测列表")
    @GetMapping("/traces")
    public Result<List<Map<String, Object>>> listTraces(@RequestParam(defaultValue = "20") int limit) {
        if (ragTraceService == null) {
            return Result.success(List.of());
        }
        return Result.success(ragTraceService.listRecent(TenantContext.tenantId(), limit));
    }

    @OperationLog(module = "知识库评测", operation = "查询评测用例", description = "查询指定知识库的RAG黄金评测用例")
    @PostMapping("/cases/list")
    public Result<List<KbEvalCase>> listCases(@RequestBody EvalRunReq req) {
        return Result.success(evalService.listCases(req.getKbId()));
    }

    @OperationLog(module = "知识库评测", operation = "新增评测用例", description = "创建RAG黄金评测用例及期望命中文档/关键词")
    @PostMapping("/cases")
    public Result<KbEvalCase> createCase(@RequestBody EvalCaseReq req) {
        return Result.success(evalService.createCase(
                req.getKbId(), req.getQuestion(), req.getExpectedDocIds(), req.getExpectedKeywords(), req.getEnabled()));
    }

    @OperationLog(module = "知识库评测", operation = "更新评测用例", description = "修改RAG黄金评测用例")
    @PostMapping("/cases/{id}/update")
    public Result<KbEvalCase> updateCase(@PathVariable long id, @RequestBody EvalCaseReq req) {
        return Result.success(evalService.updateCase(
                id, req.getQuestion(), req.getExpectedDocIds(), req.getExpectedKeywords(), req.getEnabled()));
    }

    @OperationLog(module = "知识库评测", operation = "删除评测用例", description = "删除RAG黄金评测用例")
    @PostMapping("/cases/{id}/delete")
    public Result<Void> deleteCase(@PathVariable long id) {
        evalService.deleteCase(id);
        return Result.success();
    }

    @OperationLog(module = "知识库评测", operation = "执行RAG评测", description = "一键跑批计算Hit Rate@5与关键词命中率")
    @PostMapping("/runs")
    public Result<KbEvalRun> runEval(@RequestBody EvalRunReq req) {
        return Result.success(evalService.runEval(req.getKbId()));
    }

    @OperationLog(module = "知识库评测", operation = "查询评测历史", description = "查询知识库历史RAG评测记录")
    @PostMapping("/runs/list")
    public Result<List<KbEvalRun>> listRuns(@RequestBody EvalRunReq req) {
        return Result.success(evalService.listRuns(req.getKbId()));
    }

    @OperationLog(module = "知识库评测", operation = "对比评测记录", description = "对比两次RAG评测的指标变化与参数快照")
    @PostMapping("/runs/compare")
    public Result<Map<String, Object>> compareRuns(@RequestBody EvalCompareReq req) {
        return Result.success(evalService.compareRuns(req.getBaseRunId(), req.getTargetRunId()));
    }

    @Getter
    @Setter
    public static class EvalCaseReq {
        private long kbId;
        private String question;
        private List<Long> expectedDocIds;
        private List<String> expectedKeywords;
        private Boolean enabled;
    }

    @Getter
    @Setter
    public static class EvalRunReq {
        private long kbId;
    }

    @Getter
    @Setter
    public static class EvalCompareReq {
        private long baseRunId;
        private long targetRunId;
    }

    @Getter
    @Setter
    public static class TraceToCaseReq {
        private long kbId;
        private String traceId;
        private List<Long> expectedDocIds;
        private List<String> expectedKeywords;
    }
}
