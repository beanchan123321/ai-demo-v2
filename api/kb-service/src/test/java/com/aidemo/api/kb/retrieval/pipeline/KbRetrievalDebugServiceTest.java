package com.aidemo.api.kb.retrieval.pipeline;

import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.entity.KbChunk;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.base.service.KbBaseService;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KbRetrievalDebugServiceTest {

    private static final long TENANT = 1L;
    private static final long USER = 10L;

    @Mock
    private KbBaseService kbBaseService;
    @Mock
    private KbRetrievalService retrievalService;
    @Mock
    private KbDocumentMapper documentMapper;
    @Mock
    private KbChunkMapper chunkMapper;

    private IngestionProperties properties;
    private KbRetrievalDebugService service;

    @BeforeEach
    void setUp() {
        properties = new IngestionProperties();
        properties.getEs().setEnabled(false);
        properties.getMilvus().setEnabled(false);
        service = new KbRetrievalDebugService(kbBaseService, retrievalService, documentMapper, chunkMapper, properties);
        TenantContext.set(new TenantContext.Ctx(TENANT, USER, Set.of()));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void debug_shouldFallbackToDbAndRespectTopKAndSpaceConfig() {
        KbBase base = new KbBase();
        base.setId(100L);
        base.setName("研发规范库");
        base.setRagTopK(3);
        base.setRagVectorWeight(0.6);
        base.setRagBm25Weight(0.4);
        base.setRagRerankEnabled(true);
        base.setRagRerankThreshold(0.2);
        when(kbBaseService.get(100L)).thenReturn(base);

        KbDocument doc = new KbDocument();
        doc.setId(200L);
        doc.setKbId(100L);
        doc.setTitle("Spring AI 网关路由规范");
        when(documentMapper.selectInsightDocs(eq(TENANT), eq(List.of(100L)), isNull())).thenReturn(List.of(doc));

        KbChunk c1 = new KbChunk();
        c1.setId(301L);
        c1.setDocId(200L);
        c1.setContent("Spring AI 通过逻辑别名路由模型，严禁下发明文 API Key。");
        when(chunkMapper.selectByDoc(TENANT, 200L)).thenReturn(List.of(c1));

        var resp = service.debug(new KbRetrievalDebugService.DebugReq(
                100L, "Spring AI 网关", 50, null, null, null, null));

        assertEquals("DB_FALLBACK", resp.mode());
        assertEquals(20, resp.effectiveTopK());
        assertFalse(resp.hits().isEmpty());
        assertEquals(301L, resp.hits().getFirst().chunkId());
    }

    @Test
    void debug_shouldRejectUnauthorizedSpace() {
        when(kbBaseService.get(999L)).thenThrow(new BusinessException(403, "无权访问该知识库空间"));
        assertThrows(BusinessException.class, () -> service.debug(
                new KbRetrievalDebugService.DebugReq(999L, "测试", 5, null, null, null, null)));
    }

    @Test
    void debugAllVisibleBases_shouldUseHybridWhenEnabled() {
        properties.getEs().setEnabled(true);
        com.aidemo.api.kb.retrieval.dto.RetrievalDtos.RetrievalContext ctx =
                new com.aidemo.api.kb.retrieval.dto.RetrievalDtos.RetrievalContext();
        ctx.setMergedPassages(List.of(new com.aidemo.api.kb.retrieval.dto.RetrievalDtos.MergedPassage(
                200L, List.of(301L), 0, 100, "系统管理员每周至少登录系统检查 4 天")));
        when(retrievalService.retrieve(eq(TENANT), org.mockito.ArgumentMatchers.any(), isNull(), isNull(), eq("企业员工每周登录要求")))
                .thenReturn(ctx);

        var resp = service.debug(new KbRetrievalDebugService.DebugReq(
                null, "企业员工每周登录要求", 5, null, null, false, null));

        assertEquals("HYBRID", resp.mode());
        assertFalse(resp.hits().isEmpty());
        assertEquals(301L, resp.hits().getFirst().chunkId());
    }

    @Test
    void debugAllVisibleBases_fallbackShouldMatchChineseBigrams() {
        properties.getEs().setEnabled(false);
        properties.getMilvus().setEnabled(false);
        when(kbBaseService.visibleBaseIds(TENANT)).thenReturn(List.of(100L));

        KbDocument doc = new KbDocument();
        doc.setId(201L);
        doc.setKbId(100L);
        doc.setTitle("系统管理规范");
        when(documentMapper.selectInsightDocs(eq(TENANT), eq(List.of(100L)), isNull())).thenReturn(List.of(doc));

        KbChunk c1 = new KbChunk();
        c1.setId(302L);
        c1.setDocId(201L);
        c1.setContent("1. 系统管理员（SYS_ADMIN）：每周至少登录系统检查 4 天。");
        when(chunkMapper.selectByDoc(TENANT, 201L)).thenReturn(List.of(c1));

        var resp = service.debug(new KbRetrievalDebugService.DebugReq(
                null, "你了解企业员工每周登录要求吗", 5, null, null, false, null));

        assertEquals("DB_FALLBACK", resp.mode());
        assertFalse(resp.hits().isEmpty(), "2-gram 滑窗兜底应命中包含每周/登录的切片");
        assertEquals(302L, resp.hits().getFirst().chunkId());
    }

    @Test
    void debugAllVisibleBases_shouldSurfaceTier1WikiShortCircuitHits() {
        properties.getEs().setEnabled(true);
        com.aidemo.api.kb.retrieval.dto.RetrievalDtos.RetrievalContext ctx =
                new com.aidemo.api.kb.retrieval.dto.RetrievalDtos.RetrievalContext();
        ctx.setWikiHits(List.of(new com.aidemo.api.kb.retrieval.dto.RetrievalDtos.WikiHit(
                501L, "系统管理规范", "各角色每周登录频次要求", 0.92)));
        ctx.setMergedPassages(List.of());
        when(retrievalService.retrieve(eq(TENANT), org.mockito.ArgumentMatchers.any(), isNull(), isNull(), eq("每周登录要求")))
                .thenReturn(ctx);

        var resp = service.debug(new KbRetrievalDebugService.DebugReq(
                null, "每周登录要求", 5, null, null, false, null));

        assertEquals("HYBRID", resp.mode());
        assertFalse(resp.hits().isEmpty());
        assertEquals("WIKI_TIER1", resp.hits().getFirst().source());
        assertEquals("系统管理规范", resp.hits().getFirst().docTitle());
    }
}
