package com.aidemo.api.kb;

import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.chat.dto.KbChatRequest;
import com.aidemo.api.kb.chat.mapper.KbChatMessageMapper;
import com.aidemo.api.kb.chat.mapper.KbChatSessionMapper;
import com.aidemo.api.kb.chat.service.KbChatService;
import com.aidemo.api.kb.common.concurrent.ContextAwareExecutors;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.common.trace.TraceContext;
import com.aidemo.api.kb.ingestion.clean.PromptInjectionCleaner;
import com.aidemo.api.kb.ingestion.client.AiGatewayClient;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.api.kb.retrieval.dto.RetrievalDtos;
import com.aidemo.api.kb.retrieval.cache.KbSemanticCacheService;
import com.aidemo.api.kb.retrieval.pipeline.KbRetrievalService;
import com.aidemo.api.kb.retrieval.store.HybridRetrievalStoreClient;
import com.aidemo.api.kb.retrieval.trace.KbRagTraceMapper;
import com.aidemo.api.kb.retrieval.trace.KbRagTraceService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class Step2SecurityAndReliabilityTest {

    @Test
    void aclScalarPushdownShouldNotEmitDocIdInListEvenWhenOver2000Docs() {
        List<Long> over2000Docs = java.util.stream.LongStream.rangeClosed(1, 2500).boxed().toList();
        RetrievalDtos.PreFilter pf = new RetrievalDtos.PreFilter(
                Set.of("101"), Set.of("ROLE_RD"), "", false);

        String milvusFilter = HybridRetrievalStoreClient.buildMilvusFilter(
                1L, null, List.of(10L, 20L), null, over2000Docs, Set.of("ROLE_USER"), pf);
        assertFalse(milvusFilter.contains("doc_id in"), "严禁拼接 doc_id IN 列表");
        assertTrue(milvusFilter.contains("kb_id in [10, 20]"));
        assertTrue(milvusFilter.contains("acl_mode == \"SPACE_INHERIT\""));
        assertTrue(milvusFilter.contains("acl_mode == \"CUSTOM\""));

        var esFilters = HybridRetrievalStoreClient.buildChunkFilters(
                1L, null, List.of(10L, 20L), null, over2000Docs, Set.of("ROLE_USER"), pf);
        String esJson = esFilters.toString();
        assertFalse(esJson.contains("\"doc_id\""), "ES 过滤条件严禁出现 doc_id IN 枚举");
        assertTrue(esJson.contains("acl_mode"));
    }

    @Test
    void semanticCacheEvictShouldRotateVersionKeyO1() {
        IngestionProperties props = new IngestionProperties();
        props.getCache().setEnabled(true);
        KbSemanticCacheService cacheService = new KbSemanticCacheService(props);
        KbBase kb = new KbBase();
        kb.setId(55L);
        kb.setSecurityLevel("NORMAL");

        String keyBefore = cacheService.buildCacheKey(1L, 55L, "v0", "perm-hash", "报销流程");
        cacheService.evictByKb(1L, 55L);
        String keyAfterKb = cacheService.buildCacheKey(1L, 55L, "v0", "perm-hash", "报销流程");
        assertNotEquals(keyBefore, keyAfterKb);

        cacheService.evictByTenant(1L);
        String keyAfterTenant = cacheService.buildCacheKey(1L, 55L, "v0", "perm-hash", "报销流程");
        assertNotEquals(keyAfterKb, keyAfterTenant);
    }

    @Test
    void contextAwareExecutorsShouldPropagateAndClearTraceAndTenant() throws Exception {
        TraceContext.set("trace-vt-999");
        TenantContext.set(new TenantContext.Ctx(7L, 88L, "tester", Set.of("ROLE_ADMIN")));
        AtomicReference<String> childTrace = new AtomicReference<>();
        AtomicReference<Long> childTenant = new AtomicReference<>();
        try (var vte = Executors.newVirtualThreadPerTaskExecutor()) {
            ContextAwareExecutors.runAsync(() -> {
                childTrace.set(TraceContext.get());
                childTenant.set(TenantContext.tenantId());
            }, vte).join();
            assertEquals("trace-vt-999", childTrace.get());
            assertEquals(7L, childTenant.get());
        } finally {
            TraceContext.clear();
            TenantContext.clear();
        }
        assertNull(TraceContext.get());
    }

    @Test
    void ragTraceServiceShouldMaskPiiAndSecretsBeforePersist() {
        KbRagTraceMapper mapper = mock(KbRagTraceMapper.class);
        KbRagTraceService traceService = new KbRagTraceService();
        traceService.setTraceMapper(mapper);

        RetrievalDtos.RetrievalContext ctx = new RetrievalDtos.RetrievalContext();
        traceService.recordTrace(1L, "tr-1", 2L, 3L, 4L,
                "联系手机13812345678密钥sk-abcdef1234567890", ctx,
                "系统提示含手机13900001111");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);
        verify(mapper).insert(captor.capture());
        String rawQuery = String.valueOf(captor.getValue().get("rawQuery"));
        String promptSummary = String.valueOf(captor.getValue().get("promptSummary"));
        assertTrue(rawQuery.contains("138****5678"));
        assertTrue(rawQuery.contains("[MASKED_SECRET]"));
        assertFalse(rawQuery.contains("sk-abcdef1234567890"));
        assertTrue(promptSummary.contains("139****1111"));
    }

    @Test
    void promptInjectionCleanerShouldBlockExternalImageAndZeroWidth() {
        PromptInjectionCleaner cleaner = new PromptInjectionCleaner();
        String dirty = "正常文本\u200B![leak](https://evil.example.com/steal?q=1) data:text/plain;base64,SGVsbG8gd29ybGQhMTIzNDU2";
        String cleaned = cleaner.clean(dirty);
        assertFalse(cleaned.contains("\u200B"));
        assertTrue(cleaned.contains("[EXTERNAL_IMAGE_BLOCKED]"));
        assertTrue(cleaned.contains("[DATA_URI_BLOCKED]"));
    }

    @Test
    void sseClientDisconnectShouldPropagateCancelledFlagToStreamChat() throws Exception {
        KbRetrievalService retrievalService = mock(KbRetrievalService.class);
        AiGatewayClient gatewayClient = mock(AiGatewayClient.class);
        KbChatSessionMapper sessionMapper = mock(KbChatSessionMapper.class);
        KbChatMessageMapper messageMapper = mock(KbChatMessageMapper.class);

        RetrievalDtos.RetrievalContext ctx = new RetrievalDtos.RetrievalContext();
        ctx.getTrace().setL1Intent("COMPLEX_QA");
        ctx.getTrace().setChatModel("chat-fast");
        when(retrievalService.retrieve(anyLong(), anySet(), any(), any(), anyString())).thenReturn(ctx);

        CountDownLatch streamStarted = new CountDownLatch(1);
        AtomicReference<AtomicBoolean> capturedCancelled = new AtomicReference<>();
        doAnswer(inv -> {
            AtomicBoolean cancelled = inv.getArgument(7);
            capturedCancelled.set(cancelled);
            streamStarted.countDown();
            while (!cancelled.get()) {
                Thread.sleep(20);
            }
            return null;
        }).when(gatewayClient).streamChat(anyLong(), anyString(), anyString(), anyString(), anyString(), anyDouble(), any(), any());

        TenantContext.set(new TenantContext.Ctx(1L, 10L, "u", Set.of("USER")));
        try {
            KbChatService chatService = new KbChatService(retrievalService, gatewayClient);
            chatService.setSessionMapper(sessionMapper);
            chatService.setMessageMapper(messageMapper);

            SseEmitter emitter = chatService.streamChat(new KbChatRequest(1L, null, "测试断连", null));
            assertTrue(streamStarted.await(3, TimeUnit.SECONDS));
            // 模拟 Servlet 容器在客户端断连后触发 SseEmitter.onCompletion 回调
            Object cb = org.springframework.test.util.ReflectionTestUtils.getField(emitter, "completionCallback");
            if (cb instanceof Runnable r) {
                r.run();
            }
            long deadline = System.currentTimeMillis() + 2000;
            while (!capturedCancelled.get().get() && System.currentTimeMillis() < deadline) {
                Thread.sleep(20);
            }
            assertTrue(capturedCancelled.get().get(), "SseEmitter 完成/断连后应立即置位 cancelled");
        } finally {
            TenantContext.clear();
        }
    }
}
