package com.aidemo.api.kb.ingestion.pipeline;

import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.entity.KbChunk;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.entity.KbWikiPage;
import com.aidemo.api.kb.base.mapper.KbBaseMapper;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.base.mapper.KbWikiPageMapper;
import com.aidemo.api.kb.base.service.KbBaseService;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.eval.entity.KbEvalCase;
import com.aidemo.api.kb.eval.entity.KbEvalRun;
import com.aidemo.api.kb.eval.mapper.KbEvalMapper;
import com.aidemo.api.kb.eval.service.KbEvalService;
import com.aidemo.api.kb.ingestion.store.EsStoreWriter;
import com.aidemo.api.kb.ingestion.store.WikiEsWriter;
import com.aidemo.api.kb.retrieval.cache.KbSemanticCacheService;
import com.aidemo.api.kb.retrieval.dto.RetrievalDtos;
import com.aidemo.api.kb.retrieval.pipeline.KbRetrievalService;
import com.aidemo.common.id.SnowflakeIdGenerator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class Step5ClosureAndBackfillTest {

    @Mock private KbDocumentMapper documentMapper;
    @Mock private KbBaseMapper kbBaseMapper;
    @Mock private KbChunkMapper chunkMapper;
    @Mock private KbWikiPageMapper wikiPageMapper;
    @Mock private EsStoreWriter esStoreWriter;
    @Mock private WikiEsWriter wikiEsWriter;
    @Mock private KbDualLaneDispatcher dualLaneDispatcher;
    @Mock private KbSemanticCacheService semanticCacheService;
    @Mock private KbEvalMapper evalMapper;
    @Mock private KbBaseService baseService;
    @Mock private KbRetrievalService retrievalService;
    @Mock private SnowflakeIdGenerator idGenerator;

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void backfillMetadataSupportsDryRunAndCursorPagination() {
        KbBase base = new KbBase();
        base.setId(20L);
        base.setTenantId(1L);
        base.setAclRoles("EMP,ADMIN");
        when(kbBaseMapper.selectById(1L, 20L)).thenReturn(base);

        List<KbDocument> page1 = new ArrayList<>();
        for (long i = 1; i <= 10; i++) {
            KbDocument doc = new KbDocument();
            doc.setId(i);
            doc.setTenantId(1L);
            doc.setKbId(20L);
            doc.setDeptId(100L);
            doc.setTitle("一级网络安全预案");
            doc.setShareType("ALL");
            page1.add(doc);
        }
        KbDocument doc11 = new KbDocument();
        doc11.setId(11L);
        doc11.setTenantId(1L);
        doc11.setKbId(20L);
        doc11.setDeptId(101L);
        doc11.setShareType("SELECTED_DEPTS");
        doc11.setAclDeptIds("102");
        doc11.setTitle("二级网络安全预案");

        when(documentMapper.selectActiveDocsPageForBackfill(1L, 20L, 0L, 10)).thenReturn(page1);
        when(documentMapper.selectActiveDocsPageForBackfill(1L, 20L, 10L, 10)).thenReturn(List.of(doc11));

        KbGovernanceClosureService service = new KbGovernanceClosureService(
                documentMapper, kbBaseMapper, chunkMapper, wikiPageMapper, esStoreWriter, wikiEsWriter);
        service.setSemanticCacheService(semanticCacheService);

        // 1. dryRun=true 不落库、不清理缓存
        KbGovernanceClosureService.BackfillResult dryRes = service.backfillMetadata(1L, 20L, true, 10);
        assertTrue(dryRes.dryRun());
        assertEquals(11, dryRes.scanned());
        assertEquals(11, dryRes.updated());
        assertEquals(11L, dryRes.lastId());
        verify(documentMapper, never()).updateBackfillMetadata(anyLong(), anyLong(), any(), any(), any(), any(), any(), any());
        verify(semanticCacheService, never()).evictByTenant(anyLong());

        // 2. dryRun=false 正常按游标回填并失效语义缓存
        KbGovernanceClosureService.BackfillResult realRes = service.backfillMetadata(1L, 20L, false, 10);
        assertFalse(realRes.dryRun());
        assertEquals(11, realRes.updated());
        verify(documentMapper, times(11))
                .updateBackfillMetadata(eq(1L), anyLong(), eq("网络安全预案"), anyString(), anyString(), eq("EMP,ADMIN"), anyString(), anyString());
        verify(semanticCacheService).evictByTenant(1L);
        verify(semanticCacheService).evictByKb(1L, 20L);
    }

    @Test
    void reindexFastLaneSkipsSlowLaneUsesRefreshFalseAndRefreshesAtEnd() {
        KbBase base = new KbBase();
        base.setId(20L);
        base.setTenantId(1L);
        base.setAclRoles("USER");
        when(kbBaseMapper.selectById(1L, 20L)).thenReturn(base);

        KbDocument doc = new KbDocument();
        doc.setId(100L);
        doc.setTenantId(1L);
        doc.setKbId(20L);
        doc.setTitle("S5700-28P 手册");
        doc.setDocVersion(2);
        doc.setTopicKey("交换机手册");
        doc.setScopeKey("S5700-28P");
        when(documentMapper.selectApprovedActiveDocsPage(1L, 20L, 0L, 50)).thenReturn(List.of(doc));

        KbChunk chunk = new KbChunk();
        chunk.setId(1001L);
        chunk.setTenantId(1L);
        chunk.setDocId(100L);
        chunk.setContent("ERR_409 排查步骤");
        chunk.setWindowContent("ERR_409 排查步骤");
        chunk.setSectionPath("1.2 故障码");
        when(chunkMapper.selectByDoc(1L, 100L)).thenReturn(List.of(chunk));

        KbWikiPage wiki = new KbWikiPage();
        wiki.setId(501L);
        wiki.setTenantId(1L);
        wiki.setKbId(20L);
        wiki.setTitle("S5700-28P");
        when(wikiPageMapper.selectActiveWikisPage(1L, 20L, 0L, 50)).thenReturn(List.of(wiki));

        KbGovernanceClosureService service = new KbGovernanceClosureService(
                documentMapper, kbBaseMapper, chunkMapper, wikiPageMapper, esStoreWriter, wikiEsWriter);
        service.setDualLaneDispatcher(dualLaneDispatcher);
        service.setSemanticCacheService(semanticCacheService);

        KbGovernanceClosureService.FastLaneReindexResult res = service.reindexFastLane(
                1L, 20L, false, true, "kb_chunk_idx_v2", "kb_wiki_idx_v2", 50, false, 9L);

        assertTrue(res.slowLaneSkipped());
        assertTrue(res.cacheInvalidated());
        assertEquals(1, res.reindexedDocs());
        assertEquals(1, res.reindexedChunks());
        assertEquals(1, res.reindexedWikis());

        // 严禁触发慢通道或全量审批分发
        verify(dualLaneDispatcher, never()).dispatchApprovedDoc(anyLong(), anyLong(), anyInt(), anyLong());
        verify(esStoreWriter).ensureChunkIndex("kb_chunk_idx_v2");
        verify(esStoreWriter).indexChunksToIndex(eq("kb_chunk_idx_v2"), any(), eq(EsStoreWriter.RefreshPolicy.FALSE));
        verify(esStoreWriter).refreshIndex("kb_chunk_idx_v2");
        verify(wikiEsWriter).ensureWikiIndex("kb_wiki_idx_v2");
        verify(wikiEsWriter).indexWikiPageToIndex("kb_wiki_idx_v2", wiki);
        verify(wikiEsWriter).refreshIndex("kb_wiki_idx_v2");
        verify(semanticCacheService).evictByTenant(1L);
        verify(semanticCacheService).evictByKb(1L, 20L);
    }

    @Test
    void reindexFastLaneQueueModeDispatchesFastLaneOnly() {
        KbDocument doc = new KbDocument();
        doc.setId(105L);
        doc.setTenantId(1L);
        doc.setKbId(20L);
        doc.setDocVersion(3);
        when(documentMapper.selectApprovedActiveDocsPage(1L, 20L, 0L, 50)).thenReturn(List.of(doc));

        KbGovernanceClosureService service = new KbGovernanceClosureService(
                documentMapper, kbBaseMapper, chunkMapper, wikiPageMapper, esStoreWriter, wikiEsWriter);
        service.setDualLaneDispatcher(dualLaneDispatcher);
        service.setSemanticCacheService(semanticCacheService);

        KbGovernanceClosureService.FastLaneReindexResult res = service.reindexFastLane(
                1L, 20L, false, false, null, null, 50, true, 99L);

        assertEquals(1, res.enqueuedFastTasks());
        verify(dualLaneDispatcher).dispatchFastLaneOnly(1L, 105L, 3, 99L);
        verify(dualLaneDispatcher, never()).dispatchApprovedDoc(anyLong(), anyLong(), anyInt(), anyLong());

        service.switchEsAlias("kb_chunk_idx", "kb_chunk_idx_v2", false);
        verify(esStoreWriter).switchAlias("kb_chunk_idx", "kb_chunk_idx_v2");
    }

    @Test
    void evalServiceSeedsAndRunsV19GoldenScenarios() {
        TenantContext.set(new TenantContext.Ctx(1L, 10L, Set.of("USER")));
        KbBase kbBase = new KbBase();
        kbBase.setId(20L);
        kbBase.setRagTopK(5);
        when(baseService.get(20L)).thenReturn(kbBase);
        when(evalMapper.selectCasesByKb(1L, 20L)).thenReturn(List.of());
        when(idGenerator.nextId()).thenReturn(1L, 2L, 3L, 4L, 5L, 6L, 7L, 100L);

        KbEvalService evalService = new KbEvalService(evalMapper, baseService, retrievalService, idGenerator);
        List<KbEvalCase> seeded = evalService.seedV19GoldenScenarios(20L);
        assertEquals(7, seeded.size());

        when(evalMapper.selectEnabledCasesByKb(1L, 20L)).thenReturn(seeded);
        when(retrievalService.retrieve(eq(1L), anySet(), eq(20L), isNull(), anyString()))
                .thenAnswer(inv -> {
                    RetrievalDtos.RetrievalContext rc = new RetrievalDtos.RetrievalContext();
                    rc.setMergedPassages(List.of(new RetrievalDtos.MergedPassage(
                            1L, List.of(1L), 0, 100,
                            "一级 二级 应急 请明确 范围 S5700-28P ERR_409 研发总监 额度 不得 未收录 权限 稳定")));
                    return rc;
                });

        KbEvalRun run = evalService.runEval(20L);
        assertEquals(7, run.getTotalCases());
        assertEquals(1.0, run.getHitRateAt5().doubleValue());
        assertEquals(1.0, run.getKeywordHitRate().doubleValue());
    }
}
