package com.aidemo.api.kb.retrieval.pipeline;

import com.aidemo.api.kb.base.entity.KbAsyncTask;
import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbAsyncTaskMapper;
import com.aidemo.api.kb.base.mapper.KbBaseMapper;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.base.service.KbBaseService;
import com.aidemo.api.kb.base.service.KbCategoryService;
import com.aidemo.api.kb.base.service.KbDocumentService;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.ingestion.chunk.WindowTextChunker;
import com.aidemo.api.kb.ingestion.client.AiGatewayClient;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.api.kb.ingestion.graph.OntologySchemaBuilder;
import com.aidemo.api.kb.ingestion.pipeline.KbDualLaneDispatcher;
import com.aidemo.api.kb.ingestion.pipeline.KbDualLaneMessage;
import com.aidemo.api.kb.ingestion.pipeline.KbIngestionOrchestrator;
import com.aidemo.api.kb.ingestion.pipeline.KbSyncCompensationJob;
import com.aidemo.api.kb.ingestion.store.EsStoreWriter;
import com.aidemo.api.kb.ingestion.store.GraphStoreWriter;
import com.aidemo.api.kb.ingestion.store.VectorStoreWriter;
import com.aidemo.api.kb.retrieval.dto.IntentResult;
import com.aidemo.api.kb.retrieval.dto.RetrievalDtos;
import com.aidemo.api.kb.retrieval.intent.IntentFunnelService;
import com.aidemo.api.kb.retrieval.merge.WindowIntervalMerger;
import com.aidemo.api.kb.retrieval.store.RetrievalStoreClient;
import com.aidemo.api.kb.retrieval.trace.KbRagTraceMapper;
import com.aidemo.api.kb.retrieval.trace.KbRagTraceService;
import com.aidemo.common.id.SnowflakeIdGenerator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class KbBoundaryFixesTest {

    @Mock
    private IntentFunnelService intentFunnelService;
    @Mock
    private RetrievalStoreClient storeClient;
    @Mock
    private AiGatewayClient aiGatewayClient;
    @Mock
    private KbDocumentMapper documentMapper;
    @Mock
    private KbBaseMapper kbBaseMapper;
    @Mock
    private KbChunkMapper chunkMapper;
    @Mock
    private GraphStoreWriter graphStoreWriter;
    @Mock
    private VectorStoreWriter vectorStoreWriter;
    @Mock
    private EsStoreWriter esStoreWriter;
    @Mock
    private OntologySchemaBuilder ontologySchemaBuilder;

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void emptyRecall_shouldShortCircuitRejectedWithoutCallingRerank() {
        IngestionProperties props = new IngestionProperties();
        KbRetrievalService service = new KbRetrievalService(
                intentFunnelService, storeClient, aiGatewayClient, new WindowIntervalMerger(), props);

        IntentResult intent = new IntentResult();
        intent.setL1Intent(IntentResult.L1Intent.COMPLEX_QA);
        intent.setRewrittenQuery("不存在的火星政策");
        when(intentFunnelService.analyze(1L, "不存在的火星政策")).thenReturn(intent);
        when(storeClient.searchWiki(anyLong(), anySet(), any(), anyList(), anyString(), anyInt()))
                .thenReturn(List.of());
        when(storeClient.searchBm25(anyLong(), anySet(), any(), anyList(), anyString(), anyInt()))
                .thenReturn(List.of());
        AiGatewayClient.EmbeddingResult emb = new AiGatewayClient.EmbeddingResult();
        emb.setVectors(List.of(new float[]{0.1f, 0.2f}));
        when(aiGatewayClient.embed(eq(1L), eq("kb-query-embed"), anyList())).thenReturn(emb);
        when(storeClient.searchVector(anyLong(), anySet(), any(), anyList(), any(), anyInt()))
                .thenReturn(List.of());

        RetrievalDtos.RetrievalContext ctx = service.retrieve(1L, Set.of("USER"), null, null, "不存在的火星政策");

        assertTrue(ctx.getTrace().isRejected());
        assertFalse(ctx.getTrace().isRerankTriggered());
        assertTrue(ctx.getMergedPassages().isEmpty());
        verify(aiGatewayClient, never()).rerank(anyLong(), anyString(), anyString(), anyList(), anyInt());
    }

    @Test
    void rerankDegraded_shouldSetDegradedFlagAndRejectLowVectorScore_andRecordTrace() {
        IngestionProperties props = new IngestionProperties();
        props.getRetrieval().setRerankThreshold(0.35);
        KbRetrievalService service = new KbRetrievalService(
                intentFunnelService, storeClient, aiGatewayClient, new WindowIntervalMerger(), props);

        IntentResult intent = new IntentResult();
        intent.setL1Intent(IntentResult.L1Intent.COMPLEX_QA);
        intent.setRewrittenQuery("低相关度问题");
        when(intentFunnelService.analyze(1L, "低相关度问题")).thenReturn(intent);
        when(storeClient.searchWiki(anyLong(), anySet(), any(), anyList(), anyString(), anyInt()))
                .thenReturn(List.of());
        when(storeClient.searchBm25(anyLong(), anySet(), any(), anyList(), anyString(), anyInt()))
                .thenReturn(List.of());
        AiGatewayClient.EmbeddingResult emb = new AiGatewayClient.EmbeddingResult();
        emb.setVectors(List.of(new float[]{0.1f, 0.2f}));
        when(aiGatewayClient.embed(eq(1L), eq("kb-query-embed"), anyList())).thenReturn(emb);
        when(storeClient.searchVector(anyLong(), anySet(), any(), anyList(), any(), anyInt()))
                .thenReturn(List.of(new RetrievalDtos.ChunkCandidate(10L, 100L, "c", "w", 0, 5, 0.20)));
        when(aiGatewayClient.rerank(eq(1L), eq("kb-rerank"), anyString(), anyList(), anyInt()))
                .thenThrow(new RuntimeException("Rerank timeout"));

        RetrievalDtos.RetrievalContext ctx = service.retrieve(1L, Set.of("USER"), null, null, "低相关度问题");

        assertTrue(ctx.getTrace().isRerankTriggered());
        assertTrue(ctx.getTrace().isRerankDegraded());
        assertTrue(ctx.getTrace().isRejected());
        assertTrue(ctx.getMergedPassages().isEmpty());

        KbRagTraceMapper traceMapper = mock(KbRagTraceMapper.class);
        KbRagTraceService traceService = new KbRagTraceService();
        traceService.setTraceMapper(traceMapper);
        traceService.recordTrace(1L, "tr-1", 10L, 20L, 30L, "低相关度问题", ctx, "sys");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);
        verify(traceMapper).insert(captor.capture());
        String rerankDetailJson = String.valueOf(captor.getValue().get("rerankDetailJson"));
        assertTrue(rerankDetailJson.contains("\"rerankDegraded\":true"));
    }

    @Test
    void documentDeleteAndArchive_shouldDispatchCleanupTask_andCursorReconcileShouldPaginate() {
        TenantContext.set(new TenantContext.Ctx(1L, 7L, "tester", Set.of("ROLE_USER")));
        KbBaseService baseService = mock(KbBaseService.class);
        KbCategoryService categoryService = mock(KbCategoryService.class);
        KbDualLaneDispatcher dispatcher = mock(KbDualLaneDispatcher.class);

        KbDocumentService docService = new KbDocumentService(
                documentMapper, chunkMapper, baseService, categoryService, new SnowflakeIdGenerator(1, 1));
        docService.setVectorStoreWriter(vectorStoreWriter);
        docService.setEsStoreWriter(esStoreWriter);
        docService.setGraphStoreWriter(graphStoreWriter);
        docService.setDualLaneDispatcher(dispatcher);

        KbDocument doc = new KbDocument();
        doc.setId(88L);
        doc.setTenantId(1L);
        doc.setKbId(10L);
        doc.setDocVersion(2);
        doc.setApprovalStatus("DRAFT");
        doc.setLifecycleStatus("ACTIVE");
        when(documentMapper.selectById(1L, 88L)).thenReturn(doc);

        docService.delete(88L);
        verify(dispatcher).dispatchDocCleanup(1L, 88L, 2, 7L);

        KbIngestionOrchestrator orchestrator = mock(KbIngestionOrchestrator.class);
        KbSyncCompensationJob job = new KbSyncCompensationJob(documentMapper, orchestrator);
        job.setVectorStoreWriter(vectorStoreWriter);
        job.setEsStoreWriter(esStoreWriter);
        job.setGraphStoreWriter(graphStoreWriter);

        when(documentMapper.selectActiveDocIdsPage(1L, 0L, 500)).thenReturn(List.of(10L));
        when(vectorStoreWriter.listIndexedDocIdsPage(1L, 0L, 500))
                .thenReturn(new VectorStoreWriter.DocIdPage(Set.of(10L, 1001L), 500L, true));
        when(vectorStoreWriter.listIndexedDocIdsPage(1L, 500L, 500))
                .thenReturn(new VectorStoreWriter.DocIdPage(Set.of(2002L), 900L, false));
        when(esStoreWriter.listIndexedDocIdsPage(1L, 0L, 500))
                .thenReturn(new VectorStoreWriter.DocIdPage(Set.of(10L), 100L, false));

        int cleaned = job.reconcileTenantOrphans(1L);
        assertEquals(2, cleaned);
        verify(vectorStoreWriter).deleteByDoc(1L, 1001L);
        verify(vectorStoreWriter).deleteByDoc(1L, 2002L);
    }

    @Test
    void compensationJob_shouldDelegateToDualLaneDispatcherWithoutRunningSlowLane() {
        KbDocumentMapper docMapper = mock(KbDocumentMapper.class);
        KbIngestionOrchestrator orchestrator = mock(KbIngestionOrchestrator.class);
        KbAsyncTaskMapper taskMapper = mock(KbAsyncTaskMapper.class);

        KbDualLaneDispatcher dispatcher = new KbDualLaneDispatcher(
                taskMapper, orchestrator, new SnowflakeIdGenerator(1, 1), new ObjectMapper());
        KbSyncCompensationJob job = new KbSyncCompensationJob(docMapper, orchestrator);
        job.setDualLaneDispatcher(dispatcher);

        KbDocument doc = new KbDocument();
        doc.setId(500L);
        doc.setTenantId(1L);
        doc.setDocVersion(3);
        doc.setUpdatedBy(10L);
        when(docMapper.selectPendingCompensation(5, 15, 20)).thenReturn(List.of(doc));

        KbAsyncTask stuck = new KbAsyncTask();
        stuck.setId(9001L);
        stuck.setStatus("RUNNING");
        stuck.setRetryCount(1);
        when(taskMapper.selectByIdemKey(1L, KbDualLaneMessage.LANE_FAST, KbDualLaneMessage.TYPE_DOC_INGEST, 500L, 3, 0L))
                .thenReturn(stuck);

        job.compensate();

        verify(taskMapper).resetStaleToPending(9001L);
        verify(orchestrator, never()).ingestApprovedDocument(anyLong(), anyLong(), anyLong());
    }

    @Test
    void parallelWriteVectorStores_shouldFailIfEsThrows() {
        IngestionProperties props = new IngestionProperties();
        KbIngestionOrchestrator orchestrator = new KbIngestionOrchestrator(
                documentMapper, kbBaseMapper, chunkMapper, new WindowTextChunker(),
                aiGatewayClient, ontologySchemaBuilder, vectorStoreWriter, esStoreWriter,
                graphStoreWriter, props, new SnowflakeIdGenerator(1, 1), new ObjectMapper());

        KbDocument doc = new KbDocument();
        doc.setId(300L);
        doc.setTenantId(1L);
        doc.setKbId(10L);
        doc.setTitle("测试文档");
        doc.setContentText("这是一段用于测试并行写入的完整知识库正文内容，长度足够通过质量过滤。");
        when(documentMapper.selectById(1L, 300L)).thenReturn(doc);

        KbBase kbBase = new KbBase();
        kbBase.setId(10L);
        kbBase.setAclRoles("ROLE_USER");
        when(kbBaseMapper.selectById(1L, 10L)).thenReturn(kbBase);

        AiGatewayClient.EmbeddingResult embRes = new AiGatewayClient.EmbeddingResult();
        embRes.setVectors(List.of(new float[]{0.1f, 0.2f}));
        when(aiGatewayClient.embed(eq(1L), eq("kb-chunk-embed"), anyList())).thenReturn(embRes);
        doThrow(new IllegalStateException("ES bulk error")).when(esStoreWriter).indexChunks(anyList());

        assertThrows(IllegalStateException.class, () -> orchestrator.ingestFastIndex(1L, 300L, 1L));
        verify(vectorStoreWriter).upsertChunks(anyList());
        verify(documentMapper).updateSyncError(eq(1L), eq(300L), eq("FAILED"), eq(1), contains("ES bulk error"));
    }
}
