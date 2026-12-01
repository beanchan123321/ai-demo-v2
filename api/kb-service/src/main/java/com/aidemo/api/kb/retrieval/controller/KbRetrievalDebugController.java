package com.aidemo.api.kb.retrieval.controller;

import com.aidemo.api.kb.retrieval.pipeline.KbRetrievalDebugService;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.Result;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * RAG 检索命中调试控制器。
 */
@OperationLog(module = "知识库检索", operation = "RAG 调试")
@RestController
@RequestMapping("/api/kb/retrieval")
public class KbRetrievalDebugController {

    private final KbRetrievalDebugService debugService;

    public KbRetrievalDebugController(KbRetrievalDebugService debugService) {
        this.debugService = debugService;
    }

    @OperationLog(module = "知识库检索", operation = "执行RAG命中调试", description = "调试指定空间的多路召回、RRF融合与Rerank结果")
    @PostMapping("/debug")
    public Result<KbRetrievalDebugService.DebugRespVO> debug(@Valid @RequestBody KbRetrievalDebugService.DebugReq req) {
        return Result.success(debugService.debug(req));
    }
}
