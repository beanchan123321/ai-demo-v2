package com.aidemo.api.kb.retrieval.pipeline;

import com.aidemo.api.kb.base.entity.KbChunk;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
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
        AiGatewayClient.RerankResult wikiRr = new AiGatewayClient.RerankResult();
        wikiRr.setResults(List.of(new AiGatewayClient.RerankItem(0, 0.91)));
        when(aiGatewayClient.rerank(eq(1L), anyString(), eq("企业智能中枢定位"), anyList(), eq(1)))
                .thenReturn(wikiRr);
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
        verify(aiGatewayClient, times(1)).rerank(anyLong(), anyString(), anyString(), anyList(), anyInt());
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
        when(storeClient.searchBm25(anyLong(), anySet(), any(), any(), anyList(), any(), any(), anyString(), anyInt())).thenReturn(bm25);
        when(storeClient.searchVector(anyLong(), anySet(), any(), any(), anyList(), any(), any(), any(), anyInt())).thenReturn(vec);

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

    @Test
    void exactTitleQueryShouldRecallDocumentFirstChunkEvenWhenVectorAndBm25Miss() {
        KbChunkMapper chunkMapper = mock(KbChunkMapper.class);
        retrievalService.setChunkMapper(chunkMapper);

        when(ontologySchemaBuilder.buildForTenant(1L))
                .thenReturn(new OntologySchemaBuilder.OntologySnapshot(null, "", true));

        AiGatewayClient.ChatResult l1Res = new AiGatewayClient.ChatResult();
        l1Res.setContent("{\"intent\":\"COMPLEX_QA\"}");
        AiGatewayClient.ChatResult l2Res = new AiGatewayClient.ChatResult();
        l2Res.setContent("""
                {"rewrittenQuery":"2026年差旅报销规范","entities":[],"categoryIds":[],"needGraph":false,"needDetail":true}
                """);

        when(aiGatewayClient.chatCompletion(eq(1L), eq("kb-intent-l1"), eq("intent-fast"), anyString(), anyString(), eq(0.0), anyString()))
                .thenReturn(l1Res);
        when(aiGatewayClient.chatCompletion(eq(1L), eq("kb-intent-l2"), eq("intent-router"), anyString(), anyString(), eq(0.0), anyString()))
                .thenReturn(l2Res);

        when(storeClient.searchWiki(anyLong(), anySet(), any(), anyList(), anyString(), anyInt()))
                .thenReturn(List.of());
        when(storeClient.searchBm25(anyLong(), anySet(), any(), anyList(), anyString(), anyInt()))
                .thenReturn(List.of());

        AiGatewayClient.EmbeddingResult embRes = new AiGatewayClient.EmbeddingResult();
        embRes.setVectors(List.of(new float[]{0.1f, 0.2f}));
        when(aiGatewayClient.embed(eq(1L), eq("kb-query-embed"), anyList())).thenReturn(embRes);
        when(storeClient.searchVector(anyLong(), anySet(), any(), anyList(), any(), anyInt()))
                .thenReturn(List.of());

        KbChunk firstChunk = new KbChunk();
        firstChunk.setId(888L);
        firstChunk.setDocId(777L);
        firstChunk.setContent("一线城市住宿标准每日不超过 600 元。");
        firstChunk.setWindowContent("一线城市住宿标准每日不超过 600 元。");
        firstChunk.setWindowStart(0);
        firstChunk.setWindowEnd(22);
        when(chunkMapper.selectTitleMatchedFirstChunks(eq(1L), isNull(), anyList(), anySet(), eq("2026年差旅报销规范")))
                .thenReturn(List.of(firstChunk));

        RetrievalDtos.RetrievalContext ctx = retrievalService.retrieve(
                1L, Set.of("ROLE_USER"), null, null, "2026年差旅报销规范");

        assertEquals(1, ctx.getMergedPassages().size());
        assertEquals(777L, ctx.getMergedPassages().getFirst().docId());
        assertEquals(List.of(888L), ctx.getMergedPassages().getFirst().chunkIds());
        assertTrue(ctx.getMergedPassages().getFirst().text().contains("600"));
    }

    @Test
    void scopedRetrievalShouldPushReadableDocIdsToStoresAndFilterUnreadableWikiHits() {
        com.aidemo.api.kb.common.tenant.TenantContext.set(
                new com.aidemo.api.kb.common.tenant.TenantContext.Ctx(1L, 200L, "alice", Set.of("ROLE_USER")));
        try {
            when(ontologySchemaBuilder.buildForTenant(1L))
                    .thenReturn(new OntologySchemaBuilder.OntologySnapshot(null, "", true));

            AiGatewayClient.ChatResult l1Res = new AiGatewayClient.ChatResult();
            l1Res.setContent("{\"intent\":\"KNOWLEDGE_SEARCH\"}");
            AiGatewayClient.ChatResult l2Res = new AiGatewayClient.ChatResult();
            l2Res.setContent("{\"rewrittenQuery\":\"权限校验\",\"entities\":[],\"categoryIds\":[],\"needGraph\":false,\"needDetail\":true}");
            when(aiGatewayClient.chatCompletion(eq(1L), eq("kb-intent-l1"), eq("intent-fast"), anyString(), anyString(), eq(0.0), anyString()))
                    .thenReturn(l1Res);
            when(aiGatewayClient.chatCompletion(eq(1L), eq("kb-intent-l2"), eq("intent-router"), anyString(), anyString(), eq(0.0), anyString()))
                    .thenReturn(l2Res);

            com.aidemo.api.kb.common.org.OrgScopeService orgScopeService = mock(com.aidemo.api.kb.common.org.OrgScopeService.class);
            when(orgScopeService.resolveScope(eq(200L), anySet()))
                    .thenReturn(new com.aidemo.api.kb.common.org.OrgScopeService.UserOrgScope(
                            200L, 10L, "技术中心", Set.of(10L), Set.of(10L), Set.of("ROLE_USER"), java.util.Map.of(10L, "技术中心")));
            com.aidemo.api.kb.base.service.KbBaseService kbBaseService = mock(com.aidemo.api.kb.base.service.KbBaseService.class);
            when(kbBaseService.visibleBaseIds(1L)).thenReturn(List.of(1001L));

            com.aidemo.api.kb.base.mapper.KbDocumentMapper docMapper = mock(com.aidemo.api.kb.base.mapper.KbDocumentMapper.class);
            when(docMapper.selectReadableApprovedDocIds(1L, List.of(1001L), 200L, 10L))
                    .thenReturn(List.of(5001L));

            com.aidemo.api.kb.base.mapper.KbWikiPageMapper wikiMapper = mock(com.aidemo.api.kb.base.mapper.KbWikiPageMapper.class);
            com.aidemo.api.kb.base.entity.KbWikiPage allowedWiki = new com.aidemo.api.kb.base.entity.KbWikiPage();
            allowedWiki.setId(901L);
            allowedWiki.setKbId(1001L);
            allowedWiki.setSourceDocIds("[5001]");
            com.aidemo.api.kb.base.entity.KbWikiPage forbiddenWiki = new com.aidemo.api.kb.base.entity.KbWikiPage();
            forbiddenWiki.setId(902L);
            forbiddenWiki.setKbId(1001L);
            forbiddenWiki.setSourceDocIds("[5001, 5002]");
            when(wikiMapper.selectByIds(eq(1L), anyList())).thenReturn(List.of(allowedWiki, forbiddenWiki));

            when(storeClient.searchWiki(eq(1L), anySet(), isNull(), eq(List.of(1001L)), anyList(), eq("权限校验"), eq(3)))
                    .thenReturn(List.of(
                            new RetrievalDtos.WikiHit(901L, "可读词条", "摘要1", 0.5),
                            new RetrievalDtos.WikiHit(902L, "越权词条", "摘要2", 0.95)));
            when(storeClient.searchBm25(eq(1L), anySet(), isNull(), eq(List.of(1001L)), anyList(), isNull(), any(), eq("权限校验"), anyInt()))
                    .thenReturn(List.of(new RetrievalDtos.ChunkCandidate(11L, 5001L, "内容", "窗口", 0, 10, 0.8)));

            AiGatewayClient.EmbeddingResult embRes = new AiGatewayClient.EmbeddingResult();
            embRes.setVectors(List.of(new float[]{0.1f, 0.2f}));
            when(aiGatewayClient.embed(eq(1L), eq("kb-query-embed"), anyList())).thenReturn(embRes);
            when(storeClient.searchVector(eq(1L), anySet(), isNull(), eq(List.of(1001L)), anyList(), isNull(), any(), any(), anyInt()))
                    .thenReturn(List.of());

            com.aidemo.api.kb.base.entity.KbDocument readableDoc = new com.aidemo.api.kb.base.entity.KbDocument();
            readableDoc.setId(5001L);
            readableDoc.setKbId(1001L);
            readableDoc.setDeptId(10L);
            readableDoc.setShareType("SELF_DEPT");
            when(docMapper.selectActiveDocsByIds(1L, List.of(5001L))).thenReturn(List.of(readableDoc));
            when(orgScopeService.isDocReadable(eq(readableDoc), any())).thenReturn(true);

            retrievalService.setOrgScopeService(orgScopeService);
            retrievalService.setKbBaseService(kbBaseService);
            retrievalService.setDocumentMapper(docMapper);
            retrievalService.setWikiPageMapper(wikiMapper);

            RetrievalDtos.RetrievalContext ctx = retrievalService.retrieve(
                    1L, Set.of("ROLE_USER"), null, null, "权限校验");

            assertEquals(1, ctx.getWikiHits().size());
            assertEquals(901L, ctx.getWikiHits().getFirst().wikiId());
            assertEquals(1, ctx.getMergedPassages().size());
            assertEquals(5001L, ctx.getMergedPassages().getFirst().docId());
            verify(storeClient).searchBm25(eq(1L), anySet(), isNull(), eq(List.of(1001L)), anyList(), isNull(), any(), eq("权限校验"), anyInt());
            verify(storeClient).searchVector(eq(1L), anySet(), isNull(), eq(List.of(1001L)), anyList(), isNull(), any(), any(), anyInt());
        } finally {
            com.aidemo.api.kb.common.tenant.TenantContext.clear();
        }
    }
}
