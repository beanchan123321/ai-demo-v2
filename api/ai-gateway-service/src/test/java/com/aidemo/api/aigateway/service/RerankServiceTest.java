package com.aidemo.api.aigateway.service;

import com.aidemo.api.aigateway.dto.RerankRequest;
import com.aidemo.api.aigateway.dto.RerankResponse;
import com.aidemo.api.aigateway.entity.AiModelConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RerankServiceTest {

    @Mock
    private DynamicModelFactory dynamicModelFactory;
    @Mock
    private UsageLogService usageLogService;

    @Test
    void rerankShouldSortDescendingTruncateTopNAndLogUsage() {
        AiModelConfig cfg = new AiModelConfig();
        cfg.setActualModelName("bge-reranker-v2-m3");
        when(dynamicModelFactory.getRerankTarget(1L, "rerank-default"))
                .thenReturn(new DynamicModelFactory.RerankTarget(cfg, "https://rerank.example.com/v1", "sk-test"));

        AiInvokeService service = new AiInvokeService(dynamicModelFactory, usageLogService) {
            @Override
            protected Map<String, Object> invokeRerankEndpoint(DynamicModelFactory.RerankTarget target,
                                                               Map<String, Object> body) {
                return Map.of("results", List.of(
                        Map.of("index", 0, "relevance_score", 0.35),
                        Map.of("index", 2, "relevance_score", 0.92),
                        Map.of("index", 1, "relevance_score", 0.71)
                ));
            }
        };

        RerankRequest req = new RerankRequest();
        req.setLogicCode("rerank-default");
        req.setQuery("向量检索原理");
        req.setDocuments(List.of("doc0", "doc1", "doc2"));
        req.setTopN(2);

        RerankResponse resp = service.rerank(1L, "kb-service", "kb-rerank", req);

        assertEquals("bge-reranker-v2-m3", resp.getModel());
        assertEquals(2, resp.getResults().size());
        assertEquals(2, resp.getResults().get(0).getIndex());
        assertEquals(0.92, resp.getResults().get(0).getScore());
        assertEquals(1, resp.getResults().get(1).getIndex());
        verify(usageLogService).recordAsync(
                eq(1L), isNull(), eq("kb-service"), eq("kb-rerank"), eq("rerank-default"),
                eq("bge-reranker-v2-m3"), eq(0), eq(0), anyLong(), eq("SUCCESS"), isNull());
    }
}
