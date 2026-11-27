package com.aidemo.api.kb.chat.service;

import com.aidemo.api.kb.chat.dto.KbChatRequest;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.ingestion.client.AiGatewayClient;
import com.aidemo.api.kb.retrieval.dto.RetrievalDtos;
import com.aidemo.api.kb.retrieval.pipeline.KbRetrievalService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 流式 AI 对话服务：执行检索漏斗后流式转发网关响应，并在末尾推送 citations 溯源事件。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KbChatService {

    private static final String BIZ_SCENE_CHAT = "kb-chat-stream";

    private final KbRetrievalService retrievalService;
    private final AiGatewayClient aiGatewayClient;
    private final ExecutorService virtualExecutor = Executors.newVirtualThreadPerTaskExecutor();

    public SseEmitter streamChat(KbChatRequest req) {
        long tenantId = TenantContext.tenantId();
        Set<String> aclRoles = TenantContext.get() != null && TenantContext.get().aclRoles() != null
                ? TenantContext.get().aclRoles() : Set.of();
        SseEmitter emitter = new SseEmitter(120_000L);

        virtualExecutor.submit(() -> {
            try {
                RetrievalDtos.RetrievalContext ctx = retrievalService.retrieve(
                        tenantId, aclRoles, req.kbId(), req.categoryIds(), req.query());
                String modelCode = ctx.getTrace().getChatModel();
                String systemPrompt = buildSystemPrompt(ctx);

                aiGatewayClient.streamChat(tenantId, BIZ_SCENE_CHAT, modelCode,
                        systemPrompt, req.query(), 0.2, delta -> sendEvent(emitter, "delta", delta));

                Map<String, Object> citationPayload = new LinkedHashMap<>();
                citationPayload.put("wikiIds", ctx.getWikiHits().stream().map(RetrievalDtos.WikiHit::wikiId).toList());
                citationPayload.put("graphPaths", ctx.getGraphPaths());
                citationPayload.put("citations", ctx.getMergedPassages().stream()
                        .map(p -> new RetrievalDtos.CitationItem(p.docId(), p.chunkIds(), p.windowStart(), p.windowEnd()))
                        .toList());
                citationPayload.put("trace", ctx.getTrace());
                sendEvent(emitter, "citations", citationPayload);
                emitter.complete();
            } catch (Exception ex) {
                log.error("流式知识问答异常: tenantId={}, err={}", tenantId, ex.getMessage(), ex);
                emitter.completeWithError(ex);
            }
        });
        return emitter;
    }

    private String buildSystemPrompt(RetrievalDtos.RetrievalContext ctx) {
        if ("CHITCHAT".equals(ctx.getTrace().getL1Intent())) {
            return "你是企业智能中枢助手，请礼貌、简洁地回应用户问候。";
        }
        StringBuilder sb = new StringBuilder("你是企业智能中枢知识助手。请严格依据以下检索到的权威上下文回答用户问题，若无足够依据请明确说明：\n\n");
        if (!ctx.getWikiHits().isEmpty()) {
            sb.append("【企业百科】\n");
            for (RetrievalDtos.WikiHit wiki : ctx.getWikiHits()) {
                sb.append("- ").append(wiki.title()).append("：").append(wiki.summary()).append("\n");
            }
        }
        if (!ctx.getGraphPaths().isEmpty()) {
            sb.append("\n【知识图谱关系路径】\n");
            ctx.getGraphPaths().forEach(p -> sb.append("- ").append(p).append("\n"));
        }
        if (!ctx.getMergedPassages().isEmpty()) {
            sb.append("\n【文档原文片段】\n");
            for (RetrievalDtos.MergedPassage p : ctx.getMergedPassages()) {
                sb.append("[docId=").append(p.docId()).append("] ").append(p.text()).append("\n---\n");
            }
        }
        return sb.toString();
    }

    private void sendEvent(SseEmitter emitter, String eventName, Object data) {
        try {
            emitter.send(SseEmitter.event().name(eventName).data(data));
        } catch (IOException ex) {
            throw new IllegalStateException("SSE 发送失败: " + ex.getMessage(), ex);
        }
    }
}
