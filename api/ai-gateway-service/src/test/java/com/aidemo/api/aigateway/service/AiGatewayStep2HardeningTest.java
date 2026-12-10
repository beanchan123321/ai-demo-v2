package com.aidemo.api.aigateway.service;

import com.aidemo.api.aigateway.dto.ChatCompletionRequest;
import com.aidemo.api.aigateway.dto.ChatCompletionResponse;
import com.aidemo.api.aigateway.entity.AiModelConfig;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.SensitiveTextMasker;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AiGatewayStep2HardeningTest {

    @Test
    void threePoolIsolationShouldNotBlockInteractiveWhenOfflinePoolSaturated() throws Exception {
        DynamicModelFactory factory = mock(DynamicModelFactory.class);
        UsageLogService usageLog = mock(UsageLogService.class);
        AiInvokeService service = new AiInvokeService(factory, usageLog);
        service.setOfflineSemanticConcurrency(1);
        service.setInteractiveConcurrentChats(2);

        CountDownLatch offlineEntered = new CountDownLatch(1);
        CountDownLatch releaseOffline = new CountDownLatch(1);

        OpenAiChatModel offlineModel = mock(OpenAiChatModel.class);
        when(offlineModel.call(any(Prompt.class))).thenAnswer(inv -> {
            offlineEntered.countDown();
            releaseOffline.await(5, TimeUnit.SECONDS);
            return new ChatResponse(List.of(new Generation(new AssistantMessage("offline-ok"))));
        });
        AiModelConfig offlineCfg = new AiModelConfig();
        offlineCfg.setActualModelName("qwen-wiki");
        when(factory.getChatModel(anyLong(), eq("wiki-synthesizer")))
                .thenReturn(new DynamicModelFactory.CachedChatEntry(offlineCfg, offlineModel));

        OpenAiChatModel fastModel = mock(OpenAiChatModel.class);
        when(fastModel.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage("fast-ok")))));
        AiModelConfig fastCfg = new AiModelConfig();
        fastCfg.setActualModelName("qwen-fast");
        when(factory.getChatModel(anyLong(), eq("chat-fast")))
                .thenReturn(new DynamicModelFactory.CachedChatEntry(fastCfg, fastModel));

        Thread offlineThread = Thread.ofVirtual().start(() -> {
            ChatCompletionRequest req = new ChatCompletionRequest();
            req.setLogicCode("wiki-synthesizer");
            req.setUserPrompt("synthesize");
            service.chat(1L, "t1", "kb-service", "kb-wiki-synthesize", req);
        });
        assertTrue(offlineEntered.await(3, TimeUnit.SECONDS));

        ChatCompletionRequest interactiveReq = new ChatCompletionRequest();
        interactiveReq.setLogicCode("chat-fast");
        interactiveReq.setUserPrompt("hello");
        ChatCompletionResponse res = service.chat(1L, "t2", "kb-service", "kb-chat-stream", interactiveReq);
        assertEquals("fast-ok", res.getContent());

        releaseOffline.countDown();
        offlineThread.join(3000);
    }

    @Test
    void perLogicCodeCircuitBreakerShouldNotTripChatFast() {
        DynamicModelFactory factory = mock(DynamicModelFactory.class);
        UsageLogService usageLog = mock(UsageLogService.class);
        AiInvokeService service = new AiInvokeService(factory, usageLog);

        OpenAiChatModel badWiki = mock(OpenAiChatModel.class);
        when(badWiki.call(any(Prompt.class))).thenThrow(new RuntimeException("vLLM timeout"));
        AiModelConfig wikiCfg = new AiModelConfig();
        wikiCfg.setActualModelName("wiki-model");
        when(factory.getChatModel(anyLong(), eq("wiki-synthesizer")))
                .thenReturn(new DynamicModelFactory.CachedChatEntry(wikiCfg, badWiki));

        OpenAiChatModel goodFast = mock(OpenAiChatModel.class);
        when(goodFast.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage("alive")))));
        AiModelConfig fastCfg = new AiModelConfig();
        fastCfg.setActualModelName("fast-model");
        when(factory.getChatModel(anyLong(), eq("chat-fast")))
                .thenReturn(new DynamicModelFactory.CachedChatEntry(fastCfg, goodFast));

        ChatCompletionRequest wikiReq = new ChatCompletionRequest();
        wikiReq.setLogicCode("wiki-synthesizer");
        wikiReq.setUserPrompt("test");
        for (int i = 0; i < 5; i++) {
            final int idx = i;
            assertThrows(RuntimeException.class,
                    () -> service.chat(1L, "t" + idx, "kb-service", "kb-wiki-synthesize", wikiReq));
        }
        BusinessException circuitEx = assertThrows(BusinessException.class,
                () -> service.chat(1L, "t5", "kb-service", "kb-wiki-synthesize", wikiReq));
        assertEquals(503, circuitEx.getCode());

        ChatCompletionRequest fastReq = new ChatCompletionRequest();
        fastReq.setLogicCode("chat-fast");
        fastReq.setUserPrompt("hi");
        ChatCompletionResponse ok = service.chat(1L, "t-fast", "kb-service", "kb-chat-stream", fastReq);
        assertEquals("alive", ok.getContent());
    }

    @Test
    void streamCancelShouldReleaseInteractiveSlotAndHoldPartialCitation() {
        DynamicModelFactory factory = mock(DynamicModelFactory.class);
        UsageLogService usageLog = mock(UsageLogService.class);
        AiInvokeService service = new AiInvokeService(factory, usageLog);
        service.setInteractiveConcurrentChats(1);

        OpenAiChatModel streamModel = mock(OpenAiChatModel.class);
        String citation = "[1234567890123456789:9876543210987654321]";
        String longPrefix = "A".repeat(70);
        when(streamModel.stream(any(Prompt.class))).thenReturn(Flux.just(
                new ChatResponse(List.of(new Generation(new AssistantMessage(longPrefix + "[1234567890123456789:")))),
                new ChatResponse(List.of(new Generation(new AssistantMessage("9876543210987654321] end"))))
        ));
        AiModelConfig cfg = new AiModelConfig();
        cfg.setActualModelName("fast-model");
        when(factory.getChatModel(anyLong(), eq("chat-fast")))
                .thenReturn(new DynamicModelFactory.CachedChatEntry(cfg, streamModel));

        ChatCompletionRequest req = new ChatCompletionRequest();
        req.setLogicCode("chat-fast");
        req.setUserPrompt("query");

        // 1. 取消流订阅，验证信号量槽位被立即释放
        List<ServerSentEvent<String>> partial = service.stream(1L, "t-cancel", "kb-service", "kb-chat-stream", req)
                .take(1)
                .collectList()
                .block();
        assertTrue(partial != null && partial.size() == 1);
        assertFalse(partial.getFirst().data().contains("[1234567890123456789:"), "未闭合的引用角标不应提前泄露");

        // 2. 槽位已释放，可立即发起第二次流式请求并完整输出 41 字符引用
        List<ServerSentEvent<String>> full = service.stream(1L, "t-full", "kb-service", "kb-chat-stream", req)
                .collectList()
                .block();
        String joined = full.stream().map(e -> e.data() != null ? e.data() : "").reduce("", String::concat);
        assertTrue(joined.contains(citation));
    }

    @Test
    void sensitiveTextMaskerShouldExemptTicketNoAndMaskRealPhone() {
        String input = "请排查工单13812345678与SN:13900001111，联系手机13688889999。";
        String masked = SensitiveTextMasker.maskPhone(input);
        assertTrue(masked.contains("工单13812345678"));
        assertTrue(masked.contains("SN:13900001111"));
        assertTrue(masked.contains("136****9999"));
        assertFalse(masked.contains("13688889999"));
    }
}
