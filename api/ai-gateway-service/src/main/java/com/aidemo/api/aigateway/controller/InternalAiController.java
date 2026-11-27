package com.aidemo.api.aigateway.controller;

import com.aidemo.api.aigateway.config.InternalAiHeaderInterceptor;
import com.aidemo.api.aigateway.dto.ChatCompletionRequest;
import com.aidemo.api.aigateway.dto.ChatCompletionResponse;
import com.aidemo.api.aigateway.dto.EmbeddingRequest;
import com.aidemo.api.aigateway.dto.EmbeddingResponse;
import com.aidemo.api.aigateway.dto.RerankRequest;
import com.aidemo.api.aigateway.dto.RerankResponse;
import com.aidemo.api.aigateway.service.AiInvokeService;
import com.aidemo.common.result.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

/**
 * 对内统一 AI 调用接口（网关不暴露外部）。
 */
@RestController
@RequestMapping("/internal/ai/v1")
@RequiredArgsConstructor
public class InternalAiController {

    private final AiInvokeService aiInvokeService;

    @PostMapping("/embeddings")
    public Result<EmbeddingResponse> embeddings(
            @RequestHeader(InternalAiHeaderInterceptor.HEADER_TENANT_ID) Long tenantId,
            @RequestHeader(InternalAiHeaderInterceptor.HEADER_CALLER_SERVICE) String callerService,
            @RequestHeader(InternalAiHeaderInterceptor.HEADER_BIZ_SCENE) String bizScene,
            @Valid @RequestBody EmbeddingRequest request) {
        return Result.success(aiInvokeService.embed(tenantId, callerService, bizScene, request));
    }

    @PostMapping("/chat/completions")
    public Result<ChatCompletionResponse> chatCompletions(
            @RequestHeader(InternalAiHeaderInterceptor.HEADER_TENANT_ID) Long tenantId,
            @RequestHeader(InternalAiHeaderInterceptor.HEADER_CALLER_SERVICE) String callerService,
            @RequestHeader(InternalAiHeaderInterceptor.HEADER_BIZ_SCENE) String bizScene,
            @Valid @RequestBody ChatCompletionRequest request) {
        return Result.success(aiInvokeService.chat(tenantId, callerService, bizScene, request));
    }

    @PostMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> chatStream(
            @RequestHeader(InternalAiHeaderInterceptor.HEADER_TENANT_ID) Long tenantId,
            @RequestHeader(InternalAiHeaderInterceptor.HEADER_CALLER_SERVICE) String callerService,
            @RequestHeader(InternalAiHeaderInterceptor.HEADER_BIZ_SCENE) String bizScene,
            @Valid @RequestBody ChatCompletionRequest request) {
        return aiInvokeService.stream(tenantId, callerService, bizScene, request);
    }

    @PostMapping("/rerank")
    public Result<RerankResponse> rerank(
            @RequestHeader(InternalAiHeaderInterceptor.HEADER_TENANT_ID) Long tenantId,
            @RequestHeader(InternalAiHeaderInterceptor.HEADER_CALLER_SERVICE) String callerService,
            @RequestHeader(InternalAiHeaderInterceptor.HEADER_BIZ_SCENE) String bizScene,
            @Valid @RequestBody RerankRequest request) {
        return Result.success(aiInvokeService.rerank(tenantId, callerService, bizScene, request));
    }
}
