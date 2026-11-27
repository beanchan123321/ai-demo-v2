package com.aidemo.api.kb.retrieval.pipeline;

import com.aidemo.api.kb.ingestion.client.AiGatewayClient;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.api.kb.ingestion.graph.OntologySchemaBuilder;
import com.aidemo.api.kb.retrieval.dto.RetrievalDtos;
import com.aidemo.api.kb.retrieval.intent.IntentFunnelService;
import com.aidemo.api.kb.retrieval.merge.WindowIntervalMerger;
import com.aidemo.api.kb.retrieval.store.RetrievalStoreClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class KbRetrievalPipelineTest {

    @Mock
    private AiGatewayClient aiGatewayClient;
    @Mock
    private OntologySchemaBuilder ontologySchemaBuilder;
    @Mock
    private RetrievalStoreClient storeClient;

    private KbRetrievalService retrievalService;

    @BeforeEach
    void setUp() {
        IngestionProperties props = new IngestionProperties();
        props.getRetrieval().setWikiHitThreshold(0.78);
        props.getRetrieval().setRerankMinCandidates(5);
        props.getRetrieval().setRerankAmbiguityGap(0.03);

        IntentFunnelService intentFunnel = new IntentFunnelService(
                aiGatewayClient, ontologySchemaBuilder, props, new ObjectMapper());
        retrievalService = new KbRetrievalService(
                intentFunnel, storeClient, aiGatewayClient, new WindowIntervalMerger(), props);
    }

    @Test
    void chitchatShouldShortCircuitWithoutQueryingAnyStore() {
        RetrievalDtos.RetrievalContext ctx = retrievalService.retrieve(
                1L, Set.of("ROLE_USER"), null, null, "你好");

        assertEquals("CHITCHAT", ctx.getTrace().getL1Intent());
        assertFalse(ctx.getTrace().isL2Triggered());
        assertFalse(ctx.getTrace().isVectorFallback());
        assertEquals("chat-fast", ctx.getTrace().getChatModel());
        verifyNoInteractions(storeClient);
        verifyNoInteractions(aiGatewayClient);
    }

    @Test
    void highScoreWikiHitWithoutDetailShouldShortCircuitVectorAndRerank() {
        when(ontologySchemaBuilder.buildForTenant(1L))
                .thenReturn(new OntologySchemaBuilder.OntologySnapshot(null, "", true));

        AiGatewayClient.ChatResult l1Res = new AiGatewayClient.ChatResult();
        l1Res.setContent("{\"intent\":\"WIKI_LOOKUP\"}");
        AiGatewayClient.ChatResult l2Res = new AiGatewayClient.ChatResult();
        l2Res.setContent("""
                {"rewrittenQuery":"企业智能中枢定位","entities":["企业智能中枢"],"categoryIds":[],"needGraph":true,"needDetail":false}
                """);

        when(aiGatewayClient.chatCompletion(eq(1L), eq("kb-intent-l1"), eq("intent-fast"), anyString(), anyString(), eq(0.0), anyString()))
                .thenReturn(l1Res);
        when(aiGatewayClient.chatCompletion(eq(1L), eq("kb-intent-l2"), eq("intent-router"), anyString(), anyString(), eq(0.0), anyString()))
                .thenReturn(l2Res);

        when(storeClient.searchWiki(eq(1L), anySet(), isNull(), anyList(), eq("企业智能中枢定位"), eq(3)))
                .thenReturn(List.of(new RetrievalDtos.WikiHit(101L, "企业智能中枢", "统一智能平台...", 0.91)));
        when(storeClient.queryGraphPaths(eq(1L), eq(List.of("企业智能中枢")), eq(2)))
                .thenReturn(List.of("企业智能中枢 -[INCLUDES]-> kb-service"));

        RetrievalDtos.RetrievalContext ctx = retrievalService.retrieve(
                1L, Set.of("ROLE_USER"), null, null, "什么是企业智能中枢？");

        assertTrue(ctx.getTrace().isWikiShortCircuit());
        assertFalse(ctx.getTrace().isVectorFallback());
        assertFalse(ctx.getTrace().isRerankTriggered());
        assertEquals("chat-fast", ctx.getTrace().getChatModel());
        assertEquals(1, ctx.getWikiHits().size());
        assertEquals(1, ctx.getGraphPaths().size());
        verify(storeClient, never()).searchBm25(anyLong(), anySet(), any(), any(), anyString(), anyInt());
        verify(storeClient, never()).searchVector(anyLong(), anySet(), any(), any(), any(), anyInt());
        verify(aiGatewayClient, never()).rerank(anyLong(), anyString(), anyString(), anyList(), anyInt());
    }

    @Test
    void wikiMissShouldTriggerVectorFallbackAndConditionalRerankAndMergeWindows() {
        when(ontologySchemaBuilder.buildForTenant(1L))
                .thenReturn(new OntologySchemaBuilder.OntologySnapshot(null, "", true));

        AiGatewayClient.ChatResult l1Res = new AiGatewayClient.ChatResult();
        l1Res.setContent("{\"intent\":\"COMPLEX_QA\"}");
        AiGatewayClient.ChatResult l2Res = new AiGatewayClient.ChatResult();
        l2Res.setContent("""
                {"rewrittenQuery":"Small-to-Big 切片重叠与窗口大小","entities":["WindowTextChunker"],"categoryIds":[],"needGraph":false,"needDetail":true}
                """);

        when(aiGatewayClient.chatCompletion(eq(1L), eq("kb-intent-l1"), eq("intent-fast"), anyString(), anyString(), eq(0.0), anyString()))
                .thenReturn(l1Res);
        when(aiGatewayClient.chatCompletion(eq(1L), eq("kb-intent-l2"), eq("intent-router"), anyString(), anyString(), eq(0.0), anyString()))
                .thenReturn(l2Res);

        when(storeClient.searchWiki(anyLong(), anySet(), any(), anyList(), anyString(), anyInt()))
                .thenReturn(List.of());

        AiGatewayClient.EmbeddingResult embRes = new AiGatewayClient.EmbeddingResult();
        embRes.setVectors(List.of(new float[]{0.1f, 0.2f}));
        when(aiGatewayClient.embed(eq(1L), eq("kb-query-embed"), anyList())).thenReturn(embRes);

        // 构造 6 条候选（> rerankMinCandidates=5），触发按需 Rerank
        List<RetrievalDtos.ChunkCandidate> bm25 = List.of(
                new RetrievalDtos.ChunkCandidate(1L, 50L, "c1", "ABCDEF", 0, 6, 5.0),
                new RetrievalDtos.ChunkCandidate(2L, 50L, "c2", "DEFGHI", 3, 9, 4.5),
                new RetrievalDtos.ChunkCandidate(3L, 60L, "c3", "XYZ", 0, 3, 4.0)
        );
        List<RetrievalDtos.ChunkCandidate> vec = List.of(
                new RetrievalDtos.ChunkCandidate(4L, 70L, "c4", "MNO", 0, 3, 0.9),
                new RetrievalDtos.ChunkCandidate(5L, 80L, "c5", "PQR", 0, 3, 0.8),
                new RetrievalDtos.ChunkCandidate(6L, 90L, "c6", "STU", 0, 3, 0.7)
        );
        when(storeClient.searchBm25(anyLong(), anySet(), any(), anyList(), anyString(), anyInt())).thenReturn(bm25);
        when(storeClient.searchVector(anyLong(), anySet(), any(), anyList(), any(), anyInt())).thenReturn(vec);

        AiGatewayClient.RerankResult rr = new AiGatewayClient.RerankResult();
        rr.setResults(List.of(
                new AiGatewayClient.RerankItem(0, 0.95),
                new AiGatewayClient.RerankItem(2, 0.90)
        ));
        when(aiGatewayClient.rerank(eq(1L), eq("kb-rerank"), anyString(), anyList(), eq(5))).thenReturn(rr);

        RetrievalDtos.RetrievalContext ctx = retrievalService.retrieve(
                1L, Set.of("ROLE_USER"), null, null, "Small-to-Big 切片怎么合并？");

        assertFalse(ctx.getTrace().isWikiShortCircuit());
        assertTrue(ctx.getTrace().isVectorFallback());
        assertTrue(ctx.getTrace().isRerankTriggered());
        assertEquals("chat-strong", ctx.getTrace().getChatModel());
        assertEquals(1, ctx.getMergedPassages().size());
        assertEquals("ABCDEFGHI", ctx.getMergedPassages().getFirst().text());
        assertEquals(List.of(1L, 2L), ctx.getMergedPassages().getFirst().chunkIds());
    }
}
