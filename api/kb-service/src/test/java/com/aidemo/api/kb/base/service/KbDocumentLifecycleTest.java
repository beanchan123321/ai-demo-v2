package com.aidemo.api.kb.base.service;

import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.dto.DocumentReq;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.base.mapper.KbWikiPageMapper;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.ingestion.client.AiGatewayClient;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.api.kb.ingestion.pipeline.KbIngestionOrchestrator;
import com.aidemo.api.kb.ingestion.pipeline.KbSyncCompensationJob;
import com.aidemo.api.kb.ingestion.store.EsStoreWriter;
import com.aidemo.api.kb.ingestion.store.GraphStoreWriter;
import com.aidemo.api.kb.ingestion.store.VectorStoreWriter;
import com.aidemo.api.kb.retrieval.dto.IntentResult;
import com.aidemo.api.kb.retrieval.dto.RetrievalDtos;
import com.aidemo.api.kb.retrieval.intent.IntentFunnelService;
import com.aidemo.api.kb.retrieval.merge.WindowIntervalMerger;
import com.aidemo.api.kb.retrieval.pipeline.KbRetrievalService;
import com.aidemo.api.kb.retrieval.store.RetrievalStoreClient;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KbDocumentLifecycleTest {

    @Mock private KbDocumentMapper documentMapper;
    @Mock private KbChunkMapper chunkMapper;
    @Mock private KbBaseService baseService;
    @Mock private KbCategoryService categoryService;
    @Mock private SnowflakeIdGenerator idGenerator;
    @Mock private KbWikiPageMapper wikiPageMapper;
    @Mock private VectorStoreWriter vectorStoreWriter;
    @Mock private EsStoreWriter esStoreWriter;
    @Mock private GraphStoreWriter graphStoreWriter;
    @Mock private KbIngestionOrchestrator orchestrator;
    @Mock private IntentFunnelService intentFunnelService;
    @Mock private RetrievalStoreClient retrievalStoreClient;
    @Mock private AiGatewayClient aiGatewayClient;

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void updateArchivedDocRejected() {
        TenantContext.set(new TenantContext.Ctx(1L, 10L, Set.of("USER")));
        KbDocument archived = new KbDocument();
        archived.setId(100L);
        archived.setTenantId(1L);
        archived.setKbId(20L);
        archived.setTitle("旧版制度");
        archived.setApprovalStatus("DRAFT");
        archived.setLifecycleStatus("ARCHIVED");
        when(documentMapper.selectById(1L, 100L)).thenReturn(archived);

        KbDocumentService service = new KbDocumentService(
                documentMapper, chunkMapper, baseService, categoryService, idGenerator);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.update(100L, new DocumentReq(null, null, "改名", null, null)));
        assertEquals(409, ex.getCode());
        verify(documentMapper, never()).update(any(KbDocument.class));
    }

    @Test
    void deleteExpiredDocRejected() {
        TenantContext.set(new TenantContext.Ctx(1L, 10L, Set.of("USER")));
        KbDocument expired = new KbDocument();
        expired.setId(101L);
        expired.setTenantId(1L);
        expired.setKbId(20L);
        expired.setApprovalStatus("DRAFT");
        expired.setLifecycleStatus("EXPIRED");
        when(documentMapper.selectById(1L, 101L)).thenReturn(expired);

        KbDocumentService service = new KbDocumentService(
                documentMapper, chunkMapper, baseService, categoryService, idGenerator);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.delete(101L));
        assertEquals(409, ex.getCode());
        verifyNoInteractions(chunkMapper);
        verify(documentMapper, never()).softDelete(anyLong(), anyLong(), anyLong());
    }

    @Test
    void newVersionArchivedDocRejected() {
        TenantContext.set(new TenantContext.Ctx(1L, 10L, Set.of("USER")));
        KbDocument archived = new KbDocument();
        archived.setId(102L);
        archived.setTenantId(1L);
        archived.setKbId(20L);
        archived.setApprovalStatus("DRAFT");
        archived.setLifecycleStatus("ARCHIVED");
        when(documentMapper.selectById(1L, 102L)).thenReturn(archived);

        KbDocumentService service = new KbDocumentService(
                documentMapper, chunkMapper, baseService, categoryService, idGenerator);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.newVersion(102L, null, null, null, "v.txt", "x".getBytes(), null));
        assertEquals(409, ex.getCode());
        verify(documentMapper, never()).insert(any(KbDocument.class));
    }

    @Test
    void archiveIsIdempotent() {
        TenantContext.set(new TenantContext.Ctx(1L, 10L, Set.of("USER")));
        KbDocument archived = new KbDocument();
        archived.setId(103L);
        archived.setTenantId(1L);
        archived.setKbId(20L);
        archived.setApprovalStatus("APPROVED");
        archived.setLifecycleStatus("ARCHIVED");
        when(documentMapper.selectById(1L, 103L)).thenReturn(archived);

        KbDocumentService service = new KbDocumentService(
                documentMapper, chunkMapper, baseService, categoryService, idGenerator);

        KbDocument result = service.archive(103L);
        assertEquals("ARCHIVED", result.getLifecycleStatus());
        verifyNoInteractions(chunkMapper);
    }

    @Test
    void listVersionsTracesBothDirectionsInVersionOrder() {
        TenantContext.set(new TenantContext.Ctx(1L, 10L, Set.of("USER")));
        KbDocument v1 = new KbDocument();
        v1.setId(11L); v1.setTenantId(1L); v1.setTitle("制度V1");
        v1.setDocVersion(1); v1.setSupersededBy(12L); v1.setLifecycleStatus("ARCHIVED");
        KbDocument v2 = new KbDocument();
        v2.setId(12L); v2.setTenantId(1L); v2.setTitle("制度V2");
        v2.setDocVersion(2); v2.setSupersededBy(13L); v2.setLifecycleStatus("ACTIVE");
        KbDocument v3 = new KbDocument();
        v3.setId(13L); v3.setTenantId(1L); v3.setTitle("制度V3");
        v3.setDocVersion(3); v3.setLifecycleStatus("ACTIVE");

        when(documentMapper.selectById(1L, 12L)).thenReturn(v2);
        when(documentMapper.selectById(1L, 13L)).thenReturn(v3);
        when(documentMapper.selectPredecessorBySuperseded(1L, 12L)).thenReturn(v1);
        when(documentMapper.selectPredecessorBySuperseded(1L, 11L)).thenReturn(null);

        KbDocumentService service = new KbDocumentService(
                documentMapper, chunkMapper, baseService, categoryService, idGenerator);

        List<KbDocument> versions = service.listVersions(12L);
        assertEquals(3, versions.size());
        assertEquals(11L, versions.get(0).getId());
        assertEquals(12L, versions.get(1).getId());
        assertEquals(13L, versions.get(2).getId());
    }

    @Test
    void newVersionIncrementsVersionArchivesOldAndCleansIndexes() {
        TenantContext.set(new TenantContext.Ctx(1L, 10L, Set.of("USER")));
        KbDocument oldDoc = new KbDocument();
        oldDoc.setId(100L);
        oldDoc.setTenantId(1L);
        oldDoc.setKbId(20L);
        oldDoc.setCategoryId(10L);
        oldDoc.setTitle("制度V1");
        oldDoc.setApprovalStatus("DRAFT");
        oldDoc.setDocVersion(1);
        oldDoc.setLifecycleStatus("ACTIVE");

        com.aidemo.api.kb.base.entity.KbBase base = new com.aidemo.api.kb.base.entity.KbBase();
        base.setId(20L);
        when(baseService.get(20L)).thenReturn(base);
        com.aidemo.api.kb.base.entity.KbCategory cat = new com.aidemo.api.kb.base.entity.KbCategory();
        cat.setId(10L);
        cat.setKbId(20L);
        when(categoryService.get(10L)).thenReturn(cat);
        when(documentMapper.selectById(1L, 100L)).thenReturn(oldDoc);
        when(idGenerator.nextId()).thenReturn(200L);

        KbDocumentService service = new KbDocumentService(
                documentMapper, chunkMapper, baseService, categoryService, idGenerator);
        service.setWikiPageMapper(wikiPageMapper);
        service.setVectorStoreWriter(vectorStoreWriter);
        service.setEsStoreWriter(esStoreWriter);
        service.setGraphStoreWriter(graphStoreWriter);

        KbDocument newDoc = service.newVersion(
                100L, null, null, "制度V2", "policy.txt",
                "新版制度内容".getBytes(StandardCharsets.UTF_8), null);

        assertEquals(2, newDoc.getDocVersion());
        assertEquals("ACTIVE", newDoc.getLifecycleStatus());
        assertEquals(200L, newDoc.getId());

        verify(documentMapper).updateLifecycle(1L, 100L, "ARCHIVED", 200L, 10L);
        verify(chunkMapper).softDeleteByDoc(1L, 100L, 10L);
        verify(vectorStoreWriter).deleteByDoc(1L, 100L);
        verify(esStoreWriter).deleteByDoc(1L, 100L);
        verify(graphStoreWriter).deleteByDoc(1L, 100L);
    }

    @Test
    void compensationJobExpiresOverdueDocuments() {
        KbDocument expiredDoc = new KbDocument();
        expiredDoc.setId(300L);
        expiredDoc.setTenantId(1L);
        expiredDoc.setLifecycleStatus("ACTIVE");

        when(documentMapper.selectExpiredActiveDocs(anyInt())).thenReturn(List.of(expiredDoc));
        when(documentMapper.selectPendingCompensation(anyInt(), anyInt(), anyInt())).thenReturn(List.of());

        KbDocumentService service = new KbDocumentService(
                documentMapper, chunkMapper, baseService, categoryService, idGenerator);
        service.setVectorStoreWriter(vectorStoreWriter);
        service.setEsStoreWriter(esStoreWriter);

        KbSyncCompensationJob job = new KbSyncCompensationJob(documentMapper, orchestrator);
        job.setDocumentService(service);
        job.compensate();

        verify(documentMapper).updateLifecycle(1L, 300L, "EXPIRED", null, 0L);
        verify(chunkMapper).softDeleteByDoc(1L, 300L, 0L);
        verify(vectorStoreWriter).deleteByDoc(1L, 300L);
        verify(esStoreWriter).deleteByDoc(1L, 300L);
    }

    @Test
    void retrievalServiceFiltersOutArchivedAndExpiredDocuments() {
        IngestionProperties props = new IngestionProperties();
        props.getMilvus().setEnabled(false);
        IntentResult intent = new IntentResult();
        intent.setL1Intent(IntentResult.L1Intent.COMPLEX_QA);
        when(intentFunnelService.analyze(eq(1L), any())).thenReturn(intent);
        when(retrievalStoreClient.searchWiki(eq(1L), any(), eq(20L), any(), any(), anyInt())).thenReturn(List.of());

        RetrievalDtos.ChunkCandidate activeCand = new RetrievalDtos.ChunkCandidate(
                1L, 101L, "现行制度正文", "现行制度正文", 0, 10, 0.9);
        RetrievalDtos.ChunkCandidate archivedCand = new RetrievalDtos.ChunkCandidate(
                2L, 100L, "已归档旧版内容", "已归档旧版内容", 0, 10, 0.95);

        when(retrievalStoreClient.searchBm25(eq(1L), any(), eq(20L), any(), any(), anyInt()))
                .thenReturn(List.of(activeCand, archivedCand));
        AiGatewayClient.EmbeddingResult emb = new AiGatewayClient.EmbeddingResult();
        emb.setVectors(List.of(new float[]{0.1f}));
        when(aiGatewayClient.embed(eq(1L), any(), any())).thenReturn(emb);
        when(retrievalStoreClient.searchVector(eq(1L), any(), eq(20L), any(), any(), anyInt()))
                .thenReturn(List.of());
        when(documentMapper.selectActiveDocIds(eq(1L), any())).thenReturn(List.of(101L));

        KbRetrievalService retrievalService = new KbRetrievalService(
                intentFunnelService, retrievalStoreClient, aiGatewayClient, new WindowIntervalMerger(), props);
        retrievalService.setDocumentMapper(documentMapper);

        RetrievalDtos.RetrievalContext ctx = retrievalService.retrieve(1L, Set.of("USER"), 20L, null, "制度");
        assertEquals(1, ctx.getMergedPassages().size());
        assertEquals(101L, ctx.getMergedPassages().get(0).docId());
        assertTrue(ctx.getMergedPassages().stream().noneMatch(p -> 100L == p.docId()));
    }
}
