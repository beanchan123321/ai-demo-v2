package com.aidemo.api.kb.ingestion.pipeline;

import com.aidemo.api.kb.base.entity.KbApprovalRecord;
import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.entity.KbChunk;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.entity.KbWikiPage;
import com.aidemo.api.kb.base.mapper.KbApprovalRecordMapper;
import com.aidemo.api.kb.base.mapper.KbBaseMapper;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.base.mapper.KbWikiPageMapper;
import com.aidemo.api.kb.base.service.KbBaseService;
import com.aidemo.api.kb.base.service.KbCategoryService;
import com.aidemo.api.kb.base.service.KbDocumentService;
import com.aidemo.api.kb.common.approval.ApprovalStatus;
import com.aidemo.api.kb.common.approval.BizType;
import com.aidemo.api.kb.common.event.KbIngestionCompletedEvent;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.ingestion.client.AiGatewayClient;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.api.kb.ingestion.store.WikiEsWriter;
import com.aidemo.common.id.SnowflakeIdGenerator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class WikiAutoSyncTest {

    @Mock
    private KbBaseMapper kbBaseMapper;
    @Mock
    private KbChunkMapper chunkMapper;
    @Mock
    private KbWikiPageMapper wikiPageMapper;
    @Mock
    private KbApprovalRecordMapper approvalRecordMapper;
    @Mock
    private WikiEsWriter wikiEsWriter;
    @Mock
    private AiGatewayClient aiGatewayClient;
    @Mock
    private KbDocumentMapper documentMapper;
    @Mock
    private KbBaseService kbBaseService;
    @Mock
    private KbCategoryService kbCategoryService;

    private WikiSynthesizerService wikiSynthesizerService;

    @BeforeEach
    void setUp() {
        IngestionProperties props = new IngestionProperties();
        wikiSynthesizerService = new WikiSynthesizerService(
                kbBaseMapper, chunkMapper, wikiPageMapper, approvalRecordMapper,
                wikiEsWriter, aiGatewayClient, props, new SnowflakeIdGenerator(1, 1), new ObjectMapper());
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void firstTimeSynthesizeShouldCreateWikiAndRequireApprovalWhenAutoPublishFalse() {
        long tenantId = 1L;
        long kbId = 10L;
        long docId = 100L;

        KbChunk chunk = new KbChunk();
        chunk.setDocId(docId);
        chunk.setContent("企业智能中枢包含知识库、数仓与智能监控能力。");
        when(chunkMapper.selectByDoc(tenantId, docId)).thenReturn(List.of(chunk));

        KbBase kb = new KbBase();
        kb.setId(kbId);
        kb.setAutoPublishWiki(false);
        when(kbBaseMapper.selectById(tenantId, kbId)).thenReturn(kb);
        when(wikiEsWriter.findDuplicateWikiId(eq(tenantId), eq(kbId), anyString(), anyList()))
                .thenReturn(Optional.empty());
        when(wikiPageMapper.selectByTitle(tenantId, kbId, "企业智能中枢概览")).thenReturn(null);

        AiGatewayClient.ChatResult chatRes = new AiGatewayClient.ChatResult();
        chatRes.setContent("""
                {
                  "title": "企业智能中枢",
                  "aliases": ["Enterprise Intelligence Hub"],
                  "summary": "# 企业智能中枢\\n\\n详细结构化百科正文...",
                  "changeLog": "首次创建词条"
                }
                """);
        when(aiGatewayClient.chatCompletion(
                eq(tenantId), eq("kb-wiki-synthesize"), eq("wiki-synthesizer"),
                anyString(), anyString(), eq(0.2), anyString())).thenReturn(chatRes);

        KbWikiPage saved = wikiSynthesizerService.synthesizeAndSync(new KbIngestionCompletedEvent(
                tenantId, kbId, docId, "企业智能中枢概览", List.of("企业智能中枢"), 99L, Instant.now()));

        assertNotNull(saved);
        assertEquals("PENDING", saved.getApprovalStatus());
        assertEquals(1, saved.getVersion());
        assertTrue(saved.getSourceDocIds().contains("100"));
        verify(wikiPageMapper).insert(any(KbWikiPage.class));
        verify(wikiEsWriter, never()).indexWikiPage(any());

        ArgumentCaptor<KbApprovalRecord> recCaptor = ArgumentCaptor.forClass(KbApprovalRecord.class);
        verify(approvalRecordMapper).insert(recCaptor.capture());
        assertEquals(BizType.WIKI.name(), recCaptor.getValue().getBizType());
        assertEquals(ApprovalStatus.PENDING.name(), recCaptor.getValue().getToStatus());
    }

    @Test
    void existingWikiHitShouldMergeAndRetryOnOptimisticLockConflictAndAutoPublish() {
        long tenantId = 1L;
        long kbId = 10L;
        long wikiId = 500L;
        long newDocId = 202L;

        KbChunk chunk = new KbChunk();
        chunk.setDocId(newDocId);
        chunk.setContent("最新版本将向量维度调整为1024维。");
        when(chunkMapper.selectByDoc(tenantId, newDocId)).thenReturn(List.of(chunk));

        KbBase kb = new KbBase();
        kb.setId(kbId);
        kb.setAutoPublishWiki(true);
        when(kbBaseMapper.selectById(tenantId, kbId)).thenReturn(kb);
        when(wikiEsWriter.findDuplicateWikiId(eq(tenantId), eq(kbId), anyString(), anyList()))
                .thenReturn(Optional.of(wikiId));

        KbWikiPage v1 = new KbWikiPage();
        v1.setId(wikiId);
        v1.setTenantId(tenantId);
        v1.setKbId(kbId);
        v1.setTitle("向量检索规范");
        v1.setAliases("[\"Vector Search\"]");
        v1.setSummary("旧版本默认2048维。");
        v1.setSourceDocIds("[100]");
        v1.setEntityIds("[\"Milvus\"]");
        v1.setVersion(1);

        KbWikiPage v2 = new KbWikiPage();
        v2.setId(wikiId);
        v2.setTenantId(tenantId);
        v2.setKbId(kbId);
        v2.setTitle("向量检索规范");
        v2.setAliases("[\"Vector Search\"]");
        v2.setSummary("旧版本默认2048维，已补充并发说明。");
        v2.setSourceDocIds("[100,101]");
        v2.setEntityIds("[\"Milvus\"]");
        v2.setVersion(2);

        when(wikiPageMapper.selectById(tenantId, wikiId)).thenReturn(v1, v2);
        when(wikiPageMapper.updateWithVersion(any(KbWikiPage.class))).thenReturn(0, 1);

        AiGatewayClient.ChatResult chatRes = new AiGatewayClient.ChatResult();
        chatRes.setContent("""
                {
                  "title": "向量检索规范",
                  "aliases": ["Milvus检索"],
                  "summary": "# 向量检索规范\\n\\n融合后更新为1024维...",
                  "changeLog": "将维度由2048更新为1024，保留并发说明"
                }
                """);
        when(aiGatewayClient.chatCompletion(
                eq(tenantId), eq("kb-wiki-synthesize"), eq("wiki-synthesizer"),
                anyString(), anyString(), eq(0.2), anyString())).thenReturn(chatRes);

        KbWikiPage saved = wikiSynthesizerService.synthesizeAndSync(new KbIngestionCompletedEvent(
                tenantId, kbId, newDocId, "向量维度升级说明", List.of("embedding-3"), 99L, Instant.now()));

        assertNotNull(saved);
        assertEquals(3, saved.getVersion());
        assertEquals("APPROVED", saved.getApprovalStatus());
        assertTrue(saved.getSourceDocIds().contains("101"));
        assertTrue(saved.getSourceDocIds().contains("202"));
        assertEquals("将维度由2048更新为1024，保留并发说明", saved.getLastChangeLog());

        verify(wikiPageMapper, times(2)).updateWithVersion(any(KbWikiPage.class));
        verify(wikiEsWriter).indexWikiPage(saved);
        verify(approvalRecordMapper, never()).insert(any());
    }

    @Test
    void deletingSourceDocumentShouldMarkRelatedWikisNeedReview() {
        TenantContext.set(new TenantContext.Ctx(1L, 88L, java.util.Set.of("ROLE_ADMIN")));
        KbDocumentService docService = new KbDocumentService(
                documentMapper, chunkMapper, kbBaseService, kbCategoryService, new SnowflakeIdGenerator(1, 1));
        docService.setWikiPageMapper(wikiPageMapper);

        KbDocument doc = new KbDocument();
        doc.setId(300L);
        doc.setTenantId(1L);
        doc.setApprovalStatus("APPROVED");
        when(documentMapper.selectById(1L, 300L)).thenReturn(doc);

        docService.delete(300L);

        verify(documentMapper).softDelete(1L, 300L, 88L);
        verify(wikiPageMapper).markNeedReviewByDocId(1L, "300", 88L);
    }
}
