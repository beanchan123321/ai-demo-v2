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
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

import java.util.UUID;

/**
 * 对内统一 AI 调用接口（透传 X-Trace-Id，不对外暴露）。
 */
@RestController
@RequestMapping("/internal/ai/v1")
@RequiredArgsConstructor
public class InternalAiController {

    private final AiInvokeService aiInvokeService;

    /**
     * Embedding 调用接口。
     *
     * @param tenantId 租户 ID
     * @param callerService 调用方服务标识
     * @param bizScene 业务场景标识
     * @param traceId 追踪 ID（可空）
     * @param request Embedding 请求
     * @return Embedding 响应
     */
    @PostMapping("/embeddings")
    public Result<EmbeddingResponse> embeddings(
            @RequestHeader(InternalAiHeaderInterceptor.HEADER_TENANT_ID) Long tenantId,
            @RequestHeader(InternalAiHeaderInterceptor.HEADER_CALLER_SERVICE) String callerService,
            @RequestHeader(InternalAiHeaderInterceptor.HEADER_BIZ_SCENE) String bizScene,
            @RequestHeader(value = "X-Trace-Id", required = false) String traceId,
            @Valid @RequestBody EmbeddingRequest request) {
        return Result.success(aiInvokeService.embed(tenantId, resolveTrace(traceId), callerService, bizScene, request));
    }

    /**
     * 同步 Chat 调用接口。
     *
     * @param tenantId 租户 ID
     * @param callerService 调用方服务标识
     * @param bizScene 业务场景标识
     * @param traceId 追踪 ID（可空）
     * @param request Chat 请求
     * @return Chat 响应
     */
    @PostMapping("/chat/completions")
    public Result<ChatCompletionResponse> chatCompletions(
            @RequestHeader(InternalAiHeaderInterceptor.HEADER_TENANT_ID) Long tenantId,
            @RequestHeader(InternalAiHeaderInterceptor.HEADER_CALLER_SERVICE) String callerService,
            @RequestHeader(InternalAiHeaderInterceptor.HEADER_BIZ_SCENE) String bizScene,
            @RequestHeader(value = "X-Trace-Id", required = false) String traceId,
            @RequestHeader(value = "X-Ai-Priority", required = false) String priority,
            @Valid @RequestBody ChatCompletionRequest request) {
        return Result.success(aiInvokeService.chat(tenantId, resolveTrace(traceId), callerService, bizScene, priority, request));
    }

    /**
     * 流式 Chat 调用接口（SSE）。
     *
     * @param tenantId 租户 ID
     * @param callerService 调用方服务标识
     * @param bizScene 业务场景标识
     * @param traceId 追踪 ID（可空）
     * @param request Chat 请求
     * @return SSE 事件流
     */
    @PostMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> chatStream(
            @RequestHeader(InternalAiHeaderInterceptor.HEADER_TENANT_ID) Long tenantId,
            @RequestHeader(InternalAiHeaderInterceptor.HEADER_CALLER_SERVICE) String callerService,
            @RequestHeader(InternalAiHeaderInterceptor.HEADER_BIZ_SCENE) String bizScene,
            @RequestHeader(value = "X-Trace-Id", required = false) String traceId,
            @RequestHeader(value = "X-Ai-Priority", required = false) String priority,
            @Valid @RequestBody ChatCompletionRequest request) {
        return aiInvokeService.stream(tenantId, resolveTrace(traceId), callerService, bizScene, priority, request);
    }

    /**
     * 精排调用接口。
     *
     * @param tenantId 租户 ID
     * @param callerService 调用方服务标识
     * @param bizScene 业务场景标识
     * @param traceId 追踪 ID（可空）
     * @param request 精排请求
     * @return 精排响应
     */
    @PostMapping("/rerank")
    public Result<RerankResponse> rerank(
            @RequestHeader(InternalAiHeaderInterceptor.HEADER_TENANT_ID) Long tenantId,
            @RequestHeader(InternalAiHeaderInterceptor.HEADER_CALLER_SERVICE) String callerService,
            @RequestHeader(InternalAiHeaderInterceptor.HEADER_BIZ_SCENE) String bizScene,
            @RequestHeader(value = "X-Trace-Id", required = false) String traceId,
            @Valid @RequestBody RerankRequest request) {
        return Result.success(aiInvokeService.rerank(tenantId, resolveTrace(traceId),
                callerService, bizScene, request));
    }

    private String resolveTrace(String traceId) {
        if (StringUtils.hasText(traceId)) {
            return traceId.trim();
        }
        return UUID.randomUUID().toString().replace("-", "");
    }
}
