package com.aidemo.api.kb.retrieval.pipeline;

import com.aidemo.api.kb.ingestion.client.AiGatewayClient;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.api.kb.ontology.client.OntologyChangedConsumer;
import com.aidemo.api.kb.ontology.client.OntologyClient;
import com.aidemo.api.kb.retrieval.dto.IntentResult;
import com.aidemo.api.kb.retrieval.dto.RetrievalDtos;
import com.aidemo.api.kb.retrieval.intent.IntentFunnelService;
import com.aidemo.api.kb.retrieval.merge.WindowIntervalMerger;
import com.aidemo.api.kb.retrieval.store.RetrievalStoreClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KbRetrievalOntologyBoostTest {

    @Mock
    private IntentFunnelService intentFunnelService;
    @Mock
    private RetrievalStoreClient storeClient;
    @Mock
    private AiGatewayClient aiGatewayClient;
    @Mock
    private OntologyClient ontologyClient;

    @Test
    void retrieveShouldExpandOntologyAliasesAndBoostBoundKnowledgeDoc() {
        IngestionProperties props = new IngestionProperties();
        KbRetrievalService service = new KbRetrievalService(
                intentFunnelService, storeClient, aiGatewayClient, new WindowIntervalMerger(), props);
        service.setOntologyClient(ontologyClient);

        IntentResult intent = new IntentResult();
        intent.setL1Intent(IntentResult.L1Intent.COMPLEX_QA);
        intent.setRewrittenQuery("订单退款流程");
        intent.setEntities(List.of("order"));
        when(intentFunnelService.analyze(1L, "订单退款流程")).thenReturn(intent);

        when(ontologyClient.resolveSemanticContext(1L, "order")).thenReturn(
                new OntologyClient.SemanticContextRef(
                        "order", "订单", List.of("销售单"),
                        List.of(new OntologyClient.KnowledgeBindingRef("KB_DOCUMENT", 200L, 5.0d))));

        when(storeClient.searchWiki(anyLong(), any(), any(), any(), any(), anyInt())).thenReturn(List.of());
        when(storeClient.queryGraphPaths(anyLong(), anyList(), anyInt())).thenReturn(List.of());
        // docId=100 原始排名第 1，docId=200 原始排名第 2 但绑定权重 5.0 应反超
        when(storeClient.searchBm25(eq(1L), any(), any(), any(), any(), any(), any(), contains("销售单"), anyInt())).thenReturn(List.of(
                new RetrievalDtos.ChunkCandidate(1L, 100L, "doc100", "doc100", 0, 10, 1.0),
                new RetrievalDtos.ChunkCandidate(2L, 200L, "doc200", "doc200", 0, 10, 0.9)));
        when(aiGatewayClient.embed(anyLong(), any(), anyList())).thenReturn(new AiGatewayClient.EmbeddingResult());
        AiGatewayClient.RerankResult rrRes = new AiGatewayClient.RerankResult();
        rrRes.setResults(List.of(
                new AiGatewayClient.RerankItem(0, 0.85),
                new AiGatewayClient.RerankItem(1, 0.80)));
        when(aiGatewayClient.rerank(eq(1L), any(), any(), anyList(), anyInt())).thenReturn(rrRes);

        RetrievalDtos.RetrievalContext ctx = service.retrieve(1L, Set.of("USER"), null, List.of(), "订单退款流程");
        assertEquals(2, ctx.getMergedPassages().size());
        assertEquals(200L, ctx.getMergedPassages().getFirst().docId());
    }

    @Test
    void consumerShouldEvictOntologyCacheOnRocketMqEvent() {
        OntologyChangedConsumer consumer = new OntologyChangedConsumer(ontologyClient, new ObjectMapper());
        consumer.onMessage("{\"tenantId\":1,\"eventType\":\"PUBLISHED\"}");
        verify(ontologyClient).evictTenant(1L);
    }
}
