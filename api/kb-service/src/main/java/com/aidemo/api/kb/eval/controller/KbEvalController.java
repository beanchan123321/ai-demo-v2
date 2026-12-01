package com.aidemo.api.kb.eval.controller;

import com.aidemo.api.kb.eval.entity.KbEvalCase;
import com.aidemo.api.kb.eval.entity.KbEvalRun;
import com.aidemo.api.kb.eval.service.KbEvalService;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.Result;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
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
}
