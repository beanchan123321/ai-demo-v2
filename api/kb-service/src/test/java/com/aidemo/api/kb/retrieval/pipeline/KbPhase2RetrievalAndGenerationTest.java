package com.aidemo.api.kb.retrieval.pipeline;

import com.aidemo.api.kb.base.entity.KbChunk;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbBaseMapper;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.chat.service.KbChatService;
import com.aidemo.api.kb.ingestion.chunk.WindowTextChunker;
import com.aidemo.api.kb.ingestion.client.AiGatewayClient;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.api.kb.ingestion.graph.OntologySchemaBuilder;
import com.aidemo.api.kb.ingestion.pipeline.KbIngestionOrchestrator;
import com.aidemo.api.kb.ingestion.store.EsStoreWriter;
import com.aidemo.api.kb.ingestion.store.GraphStoreWriter;
import com.aidemo.api.kb.ingestion.store.VectorStoreWriter;
import com.aidemo.api.kb.retrieval.dto.IntentResult;
import com.aidemo.api.kb.retrieval.dto.RetrievalDtos;
import com.aidemo.api.kb.retrieval.intent.IntentFunnelService;
import com.aidemo.api.kb.retrieval.intent.QuerySynonymService;
import com.aidemo.api.kb.retrieval.mapper.KbKnowledgeGapMapper;
import com.aidemo.api.kb.retrieval.merge.WindowIntervalMerger;
import com.aidemo.api.kb.retrieval.store.RetrievalStoreClient;
import com.aidemo.common.id.SnowflakeIdGenerator;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class KbPhase2RetrievalAndGenerationTest {

    @Test
    void intentFunnelSplitsComparisonSubQueriesAndRoutesRealtimeCalc() {
        AiGatewayClient aiClient = mock(AiGatewayClient.class);
        OntologySchemaBuilder schemaBuilder = mock(OntologySchemaBuilder.class);
        when(schemaBuilder.buildForTenant(1L)).thenReturn(new OntologySchemaBuilder.OntologySnapshot("{}", "", true));
        AiGatewayClient.ChatResult l1 = new AiGatewayClient.ChatResult();
        l1.setContent("{\"intent\":\"COMPLEX_QA\"}");
        AiGatewayClient.ChatResult l2 = new AiGatewayClient.ChatResult();
        l2.setContent("{\"rewrittenQuery\":\"年假和病假的区别\",\"entities\":[],\"categoryIds\":[],\"needGraph\":false,\"needDetail\":true}");
        when(aiClient.chatCompletion(eq(1L), eq("kb-intent-l1"), anyString(), anyString(), anyString(), anyDouble(), anyString()))
                .thenReturn(l1);
        when(aiClient.chatCompletion(eq(1L), eq("kb-intent-l2"), anyString(), anyString(), anyString(), anyDouble(), anyString()))
                .thenReturn(l2);

        IntentFunnelService funnel = new IntentFunnelService(aiClient, schemaBuilder, new IngestionProperties(), new ObjectMapper());
        IntentResult cmp = funnel.analyze(1L, "年假和病假的区别");
        assertTrue(cmp.isNeedGraph());
        assertEquals("WIKI_GRAPH", cmp.getRouteTarget());
        assertTrue(cmp.getSubQueries().size() >= 2);

        AiGatewayClient.ChatResult l2Calc = new AiGatewayClient.ChatResult();
        l2Calc.setContent("{\"rewrittenQuery\":\"计算我的当前剩余年假天数\",\"entities\":[],\"categoryIds\":[],\"needGraph\":false,\"needDetail\":true}");
        when(aiClient.chatCompletion(eq(1L), eq("kb-intent-l2"), anyString(), anyString(), eq("计算我的当前剩余年假天数"), anyDouble(), anyString()))
                .thenReturn(l2Calc);
        IntentResult calc = funnel.analyze(1L, "计算我的当前剩余年假天数");
        assertTrue(calc.isNeedRealtimeData());
        assertEquals("CALC_TOOL", calc.getRouteTarget());
    }

    @Test
    void querySynonymExpandsEnterpriseJargon() {
        QuerySynonymService synService = new QuerySynonymService();
        String expanded = synService.expandQuery(1L, 10L, "怎么申请年假和报销");
        assertTrue(expanded.contains("带薪年休假"));
        assertTrue(expanded.contains("差旅报销"));
    }

    @Test
    void mmrDeduplicatesNearIdenticalPassagesAndReordersLostInMiddle() {
        MmrReranker mmr = new MmrReranker();
        List<RetrievalDtos.ChunkCandidate> list = List.of(
                new RetrievalDtos.ChunkCandidate(1L, 10L, "员工出差住宿标准一线城市每日600元", "员工出差住宿标准一线城市每日600元", 0, 20, 0.95),
                new RetrievalDtos.ChunkCandidate(2L, 11L, "员工出差住宿标准一线城市每日600元。", "员工出差住宿标准一线城市每日600元。", 0, 20, 0.94),
                new RetrievalDtos.ChunkCandidate(3L, 12L, "高铁二等座可全额报销需附电子客票", "高铁二等座可全额报销需附电子客票", 0, 20, 0.85),
                new RetrievalDtos.ChunkCandidate(4L, 13L, "出差补助每日100元按自然日计算", "出差补助每日100元按自然日计算", 0, 20, 0.75)
        );
        List<RetrievalDtos.ChunkCandidate> selected = mmr.selectWithMmr(list, 3, 0.65);
        assertEquals(3, selected.size());
        assertEquals(1L, selected.getFirst().chunkId());
        assertEquals(3L, selected.get(1).chunkId());

        List<RetrievalDtos.ChunkCandidate> reordered = mmr.reorderLostInMiddle(selected);
        assertEquals(1L, reordered.getFirst().chunkId());
        assertEquals(3L, reordered.getLast().chunkId());
    }

    @Test
    void rerankBelowThresholdTriggersRejectionAndRecordsKnowledgeGap() {
        IntentFunnelService funnel = mock(IntentFunnelService.class);
        RetrievalStoreClient storeClient = mock(RetrievalStoreClient.class);
        AiGatewayClient aiClient = mock(AiGatewayClient.class);
        KbKnowledgeGapMapper gapMapper = mock(KbKnowledgeGapMapper.class);
        IngestionProperties props = new IngestionProperties();
        props.getRetrieval().setRerankMinCandidates(1);
        props.getRetrieval().setRerankThreshold(0.5);

        KbRetrievalService service = new KbRetrievalService(
                funnel, storeClient, aiClient, new WindowIntervalMerger(), props);
        service.setGapMapper(gapMapper);

        IntentResult intent = new IntentResult();
        intent.setL1Intent(IntentResult.L1Intent.COMPLEX_QA);
        intent.setRewrittenQuery("火星基地员工补贴标准");
        when(funnel.analyze(eq(1L), anyString())).thenReturn(intent);
        when(storeClient.searchWiki(anyLong(), anySet(), any(), any(), anyString(), anyInt())).thenReturn(List.of());

        AiGatewayClient.EmbeddingResult emb = new AiGatewayClient.EmbeddingResult();
        emb.setVectors(List.of(new float[]{0.1f, 0.2f}));
        when(aiClient.embed(eq(1L), anyString(), anyList())).thenReturn(emb);

        when(storeClient.searchBm25(anyLong(), anySet(), any(), anyList(), anyString(), anyInt()))
                .thenReturn(List.of(
                        new RetrievalDtos.ChunkCandidate(1L, 10L, "无关内容A", "无关内容A", 0, 10, 0.3),
                        new RetrievalDtos.ChunkCandidate(2L, 11L, "无关内容B", "无关内容B", 0, 10, 0.2)
                ));
        when(storeClient.searchVector(anyLong(), anySet(), any(), anyList(), any(), anyInt()))
                .thenReturn(List.of());

        AiGatewayClient.RerankResult rr = new AiGatewayClient.RerankResult();
        rr.setResults(List.of(new AiGatewayClient.RerankItem(0, 0.12)));
        when(aiClient.rerank(eq(1L), anyString(), anyString(), anyList(), anyInt())).thenReturn(rr);

        RetrievalDtos.RetrievalContext ctx = service.retrieve(1L, Set.of("USER"), 10L, null, "火星基地员工补贴标准");
        assertTrue(ctx.getTrace().isRejected());
        assertTrue(ctx.getMergedPassages().isEmpty());
        verify(gapMapper).insertGap(anyLong(), eq(1L), eq(10L), eq("火星基地员工补贴标准"), anyString(), eq(0.12), eq(0.5));
    }

    @Test
    void crossReferenceExpansionAndConflictPromptAndCitationVerification() {
        IntentFunnelService funnel = mock(IntentFunnelService.class);
        RetrievalStoreClient storeClient = mock(RetrievalStoreClient.class);
        AiGatewayClient aiClient = mock(AiGatewayClient.class);
        KbDocumentMapper docMapper = mock(KbDocumentMapper.class);
        KbChunkMapper chunkMapper = mock(KbChunkMapper.class);

        IngestionProperties props = new IngestionProperties();
        KbRetrievalService service = new KbRetrievalService(
                funnel, storeClient, aiClient, new WindowIntervalMerger(), props);
        service.setDocumentMapper(docMapper);
        service.setChunkMapper(chunkMapper);

        IntentResult intent = new IntentResult();
        intent.setL1Intent(IntentResult.L1Intent.COMPLEX_QA);
        intent.setRewrittenQuery("报销标准");
        when(funnel.analyze(eq(1L), anyString())).thenReturn(intent);
        when(storeClient.searchWiki(anyLong(), anySet(), any(), any(), anyString(), anyInt())).thenReturn(List.of());
        when(aiClient.embed(eq(1L), anyString(), anyList())).thenReturn(new AiGatewayClient.EmbeddingResult());

        when(storeClient.searchBm25(anyLong(), anySet(), any(), anyList(), anyString(), anyInt()))
                .thenReturn(List.of(
                        new RetrievalDtos.ChunkCandidate(101L, 10L, "详见附件中的最新标准", "详见附件中的最新标准", 0, 12, 5.0),
                        new RetrievalDtos.ChunkCandidate(201L, 20L, "研发部报销上限800元", "研发部报销上限800元", 0, 12, 4.5)
                ));

        KbDocument doc10 = new KbDocument();
        doc10.setId(10L);
        doc10.setTitle("财务部报销制度");
        doc10.setDeptId(100L);
        doc10.setAuthorityScore(3.0);
        KbDocument doc20 = new KbDocument();
        doc20.setId(20L);
        doc20.setTitle("研发部补充说明");
        doc20.setDeptId(200L);
        doc20.setAuthorityScore(1.0);
        when(docMapper.selectActiveDocIds(eq(1L), anyList())).thenReturn(List.of(10L, 20L));
        when(docMapper.selectByIds(eq(1L), anyList())).thenReturn(List.of(doc10, doc20));

        KbChunk attachChunk = new KbChunk();
        attachChunk.setId(102L);
        attachChunk.setDocId(10L);
        attachChunk.setContent("附件1：财务部标准为600元");
        attachChunk.setWindowContent("附件1：财务部标准为600元");
        attachChunk.setWindowStart(20);
        attachChunk.setWindowEnd(40);
        when(chunkMapper.selectByDoc(1L, 10L)).thenReturn(List.of(attachChunk));

        RetrievalDtos.RetrievalContext ctx = service.retrieve(1L, Set.of("USER"), null, null, "报销标准");
        assertTrue(ctx.getTrace().isConflictDetected());
        assertTrue(ctx.getMergedPassages().stream().anyMatch(p -> p.chunkIds().contains(102L)));

        // 验证 KbChatService 冲突提示与切片引用一致性核验
        KbChatService chatService = new KbChatService(service, aiClient);
        KbChatService.CitationCheckResult validCheck = chatService.verifyCitationConsistency(
                "财务部标准为600元 [10:102]。", ctx);
        assertTrue(validCheck.verified());

        KbChatService.CitationCheckResult fakeCheck = chatService.verifyCitationConsistency(
                "伪造引用 [999:888]。", ctx);
        assertFalse(fakeCheck.verified());
        assertEquals(List.of("[999:888]"), fakeCheck.invalidRefs());
    }

    @Test
    void foreignLanguageDocumentGeneratesChineseSummaryIndex() {
        KbDocumentMapper docMapper = mock(KbDocumentMapper.class);
        KbBaseMapper baseMapper = mock(KbBaseMapper.class);
        KbChunkMapper chunkMapper = mock(KbChunkMapper.class);
        AiGatewayClient aiClient = mock(AiGatewayClient.class);
        OntologySchemaBuilder schemaBuilder = mock(OntologySchemaBuilder.class);
        when(schemaBuilder.buildForTenant(1L)).thenReturn(new OntologySchemaBuilder.OntologySnapshot("{}", "", true));

        AiGatewayClient.ChatResult zhSum = new AiGatewayClient.ChatResult();
        zhSum.setContent("本文档规定了Kubernetes生产集群的节点驱逐与安全基线。");
        when(aiClient.chatCompletion(eq(1L), eq("kb-foreign-summary"), anyString(), anyString(), anyString(), eq(0.0), isNull()))
                .thenReturn(zhSum);

        when(aiClient.embed(eq(1L), anyString(), anyList())).thenAnswer(inv -> {
            List<String> inputs = inv.getArgument(2);
            AiGatewayClient.EmbeddingResult embRes = new AiGatewayClient.EmbeddingResult();
            embRes.setVectors(inputs.stream().map(s -> new float[]{0.1f, 0.2f}).toList());
            return embRes;
        });

        KbIngestionOrchestrator orchestrator = new KbIngestionOrchestrator(
                docMapper, baseMapper, chunkMapper, new WindowTextChunker(),
                aiClient, schemaBuilder, mock(VectorStoreWriter.class),
                mock(EsStoreWriter.class), mock(GraphStoreWriter.class),
                new IngestionProperties(), new SnowflakeIdGenerator(1, 1), new ObjectMapper());

        KbDocument doc = new KbDocument();
        doc.setId(500L);
        doc.setTenantId(1L);
        doc.setKbId(10L);
        doc.setCategoryId(20L);
        doc.setTitle("K8s Security Guide");

        String enText = "# Kubernetes Node Security\n\nAll production nodes must enforce RBAC, pod security admission, "
                + "and network policy isolation to prevent lateral movement inside the cluster.";
        orchestrator.ingestText(1L, doc, enText, 9L);

        verify(docMapper).updateSummaryZh(eq(1L), eq(500L), contains("Kubernetes"));
    }
}
