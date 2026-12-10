package com.aidemo.api.kb.retrieval.pipeline;

import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.entity.KbChunk;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.base.service.KbBaseService;
import com.aidemo.api.kb.common.org.OrgScopeService;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.ingestion.client.AiGatewayClient;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.api.kb.retrieval.cache.KbSemanticCacheService;
import com.aidemo.api.kb.retrieval.dto.IntentResult;
import com.aidemo.api.kb.retrieval.dto.RetrievalDtos;
import com.aidemo.api.kb.retrieval.intent.IntentFunnelService;
import com.aidemo.api.kb.retrieval.merge.WindowIntervalMerger;
import com.aidemo.api.kb.retrieval.store.RetrievalStoreClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KbEmptyRecallFixTest {

    @Mock
    private IntentFunnelService intentFunnelService;
    @Mock
    private RetrievalStoreClient storeClient;
    @Mock
    private AiGatewayClient aiGatewayClient;
    @Mock
    private KbDocumentMapper documentMapper;
    @Mock
    private KbChunkMapper chunkMapper;
    @Mock
    private OrgScopeService orgScopeService;
    @Mock
    private KbBaseService kbBaseService;

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void semanticCache_shouldNotCacheEmptyOrRejectedResult() {
        IngestionProperties props = new IngestionProperties();
        props.getCache().setEnabled(true);
        KbSemanticCacheService cache = new KbSemanticCacheService(props);
        KbBase kb = new KbBase();
        kb.setId(10L);
        kb.setSecurityLevel("NORMAL");
        String permHash = cache.computePermissionHash(Set.of(), Set.of("USER"));

        RetrievalDtos.RetrievalContext emptyCtx = new RetrievalDtos.RetrievalContext();
        cache.put(1L, 10L, permHash, "企业员工每周登录要求", kb, emptyCtx);
        assertEquals(Optional.empty(), cache.get(1L, 10L, permHash, "企业员工每周登录要求", kb));

        RetrievalDtos.RetrievalContext rejectedCtx = new RetrievalDtos.RetrievalContext();
        rejectedCtx.getTrace().setRejected(true);
        rejectedCtx.setWikiHits(List.of(new RetrievalDtos.WikiHit(1L, "t", "s", 0.9)));
        cache.put(1L, 10L, permHash, "火星移民政策", kb, rejectedCtx);
        assertEquals(Optional.empty(), cache.get(1L, 10L, permHash, "火星移民政策", kb));
    }

    @Test
    void oralWrapperAndGenericGroupExpansion_shouldStripWrapperAndExpandRoles() {
        String normalized = KbRetrievalService.stripOralWrapper("你了解企业员工每周登录要求吗");
        assertEquals("企业员工每周登录要求", normalized);
        assertEquals("每周登录要求", KbRetrievalService.extractCoreSubjectStrippedQuery(normalized));

        List<String> expanded = KbRetrievalService.expandGenericGroupQueries(normalized);
        assertTrue(expanded.contains("企业员工每周登录要求"));
        assertTrue(expanded.contains("各角色每周登录要求"));
        assertTrue(expanded.contains("各岗位每周登录要求"));
    }

    @Test
    void dbFallback_shouldRecallReadableChunksWhenStoresEmpty_andRejectUnrelated() {
        TenantContext.set(new TenantContext.Ctx(1L, 2L, Set.of("USER")));
        IngestionProperties props = new IngestionProperties();
        KbRetrievalService service = new KbRetrievalService(
                intentFunnelService, storeClient, aiGatewayClient, new WindowIntervalMerger(), props);
        service.setDocumentMapper(documentMapper);
        service.setChunkMapper(chunkMapper);
        service.setOrgScopeService(orgScopeService);
        service.setKbBaseService(kbBaseService);

        when(kbBaseService.visibleBaseIds(1L)).thenReturn(List.of(10L));
        when(orgScopeService.resolveScope(2L, Set.of("USER")))
                .thenReturn(new OrgScopeService.UserOrgScope(2L, null, null, Set.of(), Set.of(), Set.of("USER"), Map.of()));
        when(orgScopeService.isDocReadable(any(), any())).thenReturn(true);
        when(documentMapper.selectReadableApprovedDocIds(1L, List.of(10L), 2L, null))
                .thenReturn(List.of(100L));
        KbDocument activeDoc = new KbDocument();
        activeDoc.setId(100L);
        activeDoc.setKbId(10L);
        when(documentMapper.selectActiveDocsByIds(eq(1L), anyList())).thenReturn(List.of(activeDoc));

        KbChunk c = new KbChunk();
        c.setId(1001L);
        c.setDocId(100L);
        c.setContent("1. 系统管理员每周至少登录系统检查4天；2. 数据工程师每周至少登录3天。");
        c.setWindowContent("各角色每周登录要求：1. 系统管理员每周至少登录系统检查4天；2. 数据工程师每周至少登录3天。");
        c.setWindowStart(0);
        c.setWindowEnd(80);
        when(chunkMapper.selectByDoc(1L, 100L)).thenReturn(List.of(c));
        when(storeClient.searchWiki(anyLong(), any(), any(), any(), any(), anyString(), anyInt()))
                .thenReturn(List.of());
        when(storeClient.searchBm25(anyLong(), any(), any(), any(), any(), any(), any(), anyString(), anyInt()))
                .thenReturn(List.of());
        when(aiGatewayClient.embed(anyLong(), anyString(), anyList()))
                .thenReturn(new AiGatewayClient.EmbeddingResult());

        IntentResult intent = new IntentResult();
        intent.setL1Intent(IntentResult.L1Intent.COMPLEX_QA);
        intent.setRewrittenQuery("你了解企业员工每周登录要求吗");
        intent.setNeedDetail(true);
        when(intentFunnelService.analyze(1L, "你了解企业员工每周登录要求吗")).thenReturn(intent);

        RetrievalDtos.RetrievalContext hitCtx = service.retrieve(1L, Set.of("USER"), 10L, null, "你了解企业员工每周登录要求吗");
        assertFalse(hitCtx.getMergedPassages().isEmpty());
        assertTrue(hitCtx.getMergedPassages().getFirst().text().contains("每周至少登录"));

        IntentResult unrelatedIntent = new IntentResult();
        unrelatedIntent.setL1Intent(IntentResult.L1Intent.COMPLEX_QA);
        unrelatedIntent.setRewrittenQuery("火星移民政策是什么");
        unrelatedIntent.setNeedDetail(true);
        when(intentFunnelService.analyze(1L, "火星移民政策是什么")).thenReturn(unrelatedIntent);

        RetrievalDtos.RetrievalContext missCtx = service.retrieve(1L, Set.of("USER"), 10L, null, "火星移民政策是什么");
        assertTrue(missCtx.getMergedPassages().isEmpty());
    }
}
