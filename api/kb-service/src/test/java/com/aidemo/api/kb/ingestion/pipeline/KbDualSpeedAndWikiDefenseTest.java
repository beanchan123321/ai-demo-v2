package com.aidemo.api.kb.ingestion.pipeline;

import com.aidemo.api.kb.base.entity.KbAsyncTask;
import com.aidemo.api.kb.base.entity.KbChunk;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.entity.KbWikiPage;
import com.aidemo.api.kb.base.mapper.KbApprovalRecordMapper;
import com.aidemo.api.kb.base.mapper.KbAsyncTaskMapper;
import com.aidemo.api.kb.base.mapper.KbBaseMapper;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.base.mapper.KbDocWikiRelMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.base.mapper.KbWikiPageMapper;
import com.aidemo.api.kb.common.event.KbIngestionCompletedEvent;
import com.aidemo.api.kb.common.org.PermissionBucketUtil;
import com.aidemo.api.kb.ingestion.client.AiGatewayClient;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.api.kb.ingestion.store.WikiEsWriter;
import com.aidemo.common.id.SnowflakeIdGenerator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KbDualSpeedAndWikiDefenseTest {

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
    private KbDocWikiRelMapper docWikiRelMapper;
    @Mock
    private KbAsyncTaskMapper asyncTaskMapper;
    @Mock
    private KbIngestionOrchestrator orchestrator;

    private WikiSynthesizerService wikiService;
    private KbDualLaneDispatcher dispatcher;
    private SnowflakeIdGenerator idGen;

    @BeforeEach
    void setUp() {
        IngestionProperties props = new IngestionProperties();
        idGen = new SnowflakeIdGenerator(1, 1);
        ObjectMapper om = new ObjectMapper();
        wikiService = new WikiSynthesizerService(
                kbBaseMapper, chunkMapper, wikiPageMapper, approvalRecordMapper,
                wikiEsWriter, aiGatewayClient, props, idGen, om);
        ReflectionTestUtils.setField(wikiService, "documentMapper", documentMapper);
        ReflectionTestUtils.setField(wikiService, "docWikiRelMapper", docWikiRelMapper);

        dispatcher = new KbDualLaneDispatcher(asyncTaskMapper, orchestrator, idGen, om);
    }

    @Test
    void permissionBucketHash_shouldIsolateDifferentScopesAndRoles() {
        String h1 = PermissionBucketUtil.computeBucketHash(1L, "10,20", "USER,AUDITOR");
        String h2 = PermissionBucketUtil.computeBucketHash(1L, "20,10", "auditor,user");
        String h3 = PermissionBucketUtil.computeBucketHash(1L, "10,30", "USER,AUDITOR");
        assertEquals(h1, h2, "同集合不同顺序应归一化为同一权限桶");
        assertNotEquals(h1, h3, "不同组织范围必须隔离为不同权限桶");
    }

    @Test
    void newWiki_shouldAutoActivateAndIndexWithoutApprovalGate() {
        KbDocument doc = new KbDocument();
        doc.setId(100L);
        doc.setDocVersion(1);
        doc.setOrgScope("1");
        doc.setVisibleRoles("SYS_ADMIN");
        when(documentMapper.selectById(1L, 100L)).thenReturn(doc);

        KbChunk c = new KbChunk();
        c.setId(101L);
        c.setContent("系统管理员每周至少登录4天");
        when(chunkMapper.selectByDoc(1L, 100L)).thenReturn(List.of(c));
        when(wikiEsWriter.findDuplicateWikiId(anyLong(), anyLong(), anyString(), any())).thenReturn(Optional.empty());
        when(aiGatewayClient.chatCompletion(anyLong(), anyString(), anyString(), anyString(), anyString(), anyDouble(), anyString()))
                .thenReturn(chatResult("{\"title\":\"系统管理规范\",\"aliases\":[\"运维规范\"],\"summary\":\"每周4天\",\"changeLog\":\"首次创建\",\"hasConflict\":false,\"conflicts\":[]}"));

        KbWikiPage saved = wikiService.synthesizeAndSync(new KbIngestionCompletedEvent(
                1L, 10L, 100L, "系统管理规范", List.of(), 1L, Instant.now(), false));

        assertEquals("ACTIVE", saved.getGovernanceStatus());
        assertEquals("AI_AUTO", saved.getSourceMode());
        assertFalse(Boolean.TRUE.equals(saved.getNeedReview()));
        verify(wikiEsWriter).indexWikiPage(saved);
        verify(docWikiRelMapper).upsertActive(anyLong(), eq(1L), eq(100L), eq(1), eq(saved.getId()));
    }

    @Test
    void mergeConflictOrHumanLocked_shouldWriteDraftWithoutOverwritingLiveSummary() {
        String bucket = PermissionBucketUtil.computeBucketHash(1L, "1", "SYS_ADMIN");
        KbDocument doc = new KbDocument();
        doc.setId(200L);
        doc.setDocVersion(2);
        doc.setOrgScope("1");
        doc.setVisibleRoles("SYS_ADMIN");
        doc.setPermBucketHash(bucket);
        when(documentMapper.selectById(1L, 200L)).thenReturn(doc);

        KbChunk c = new KbChunk();
        c.setId(201L);
        c.setContent("系统管理员每周至少登录5天");
        when(chunkMapper.selectByDoc(1L, 200L)).thenReturn(List.of(c));

        KbWikiPage existing = new KbWikiPage();
        existing.setId(500L);
        existing.setTenantId(1L);
        existing.setKbId(10L);
        existing.setPermBucketHash(bucket);
        existing.setTitle("系统管理规范");
        existing.setSummary("原生效正文：每周4天");
        existing.setGovernanceStatus("ACTIVE");
        existing.setSourceMode("HUMAN_LOCKED");
        existing.setVersion(1);
        when(wikiEsWriter.findDuplicateWikiId(anyLong(), anyLong(), anyString(), any())).thenReturn(Optional.of(500L));
        when(wikiPageMapper.selectById(1L, 500L)).thenReturn(existing);
        when(wikiPageMapper.updateWithVersion(any())).thenReturn(1);
        when(aiGatewayClient.chatCompletion(anyLong(), anyString(), anyString(), anyString(), anyString(), anyDouble(), anyString()))
                .thenReturn(chatResult("{\"title\":\"系统管理规范\",\"aliases\":[],\"summary\":\"新草稿：每周5天\",\"changeLog\":\"冲突待审\",\"hasConflict\":true,\"conflicts\":[{\"field\":\"登录天数\",\"oldValue\":\"4\",\"newValue\":\"5\",\"reason\":\"数值变更\"}]}"));

        KbWikiPage updated = wikiService.synthesizeAndSync(new KbIngestionCompletedEvent(
                1L, 10L, 200L, "系统管理规范", List.of(), 1L, Instant.now(), false));

        assertEquals("原生效正文：每周4天", updated.getSummary());
        assertEquals("新草稿：每周5天", updated.getDraftSummary());
        assertTrue(Boolean.TRUE.equals(updated.getNeedReview()));
        assertEquals("ACTIVE", updated.getGovernanceStatus());
        verify(wikiEsWriter, never()).indexWikiPage(any());
    }

    private AiGatewayClient.ChatResult chatResult(String content) {
        AiGatewayClient.ChatResult r = new AiGatewayClient.ChatResult();
        r.setModel("wiki");
        r.setContent(content);
        r.setInputTokens(10);
        r.setOutputTokens(20);
        return r;
    }

    @Test
    void rebuildWhenNoActiveSourceDocs_shouldArchiveAndDeleteFromEs() {
        KbWikiPage stale = new KbWikiPage();
        stale.setId(600L);
        stale.setTenantId(1L);
        stale.setKbId(10L);
        stale.setTitle("已下线规范");
        stale.setGovernanceStatus("STALE");
        stale.setVersion(2);
        when(wikiPageMapper.selectById(1L, 600L)).thenReturn(stale);
        when(docWikiRelMapper.selectActiveDocIdsByWiki(1L, 600L)).thenReturn(List.of());
        when(wikiPageMapper.updateWithVersion(any())).thenReturn(1);

        KbWikiPage res = wikiService.rebuildWikiFromActiveDocs(1L, 600L, 1L);

        assertEquals("ARCHIVED", res.getGovernanceStatus());
        verify(wikiEsWriter).deleteWikiPage(1L, 600L);
    }

    @Test
    void dualLaneDispatcher_shouldBeIdempotentAndBackoffOnFailure() {
        KbDualLaneMessage msg = new KbDualLaneMessage(900L, 1L, 100L, 1, 0L,
                KbDualLaneMessage.LANE_SLOW, KbDualLaneMessage.TYPE_DOC_INGEST, 1L);

        // 1. 已被认领时跳过执行
        when(asyncTaskMapper.casClaimRunning(eq(900L), anyString(), any())).thenReturn(0);
        dispatcher.executeTask(msg);
        verify(orchestrator, never()).ingestSlowSemantic(anyLong(), anyLong(), anyLong(), any());

        // 2. 认领成功但执行失败时，记录 FAILED + 退避时间
        when(asyncTaskMapper.casClaimRunning(eq(900L), anyString(), any())).thenReturn(1);
        KbAsyncTask stored = new KbAsyncTask();
        stored.setId(900L);
        stored.setRetryCount(0);
        when(asyncTaskMapper.selectByIdemKey(1L, KbDualLaneMessage.LANE_SLOW,
                KbDualLaneMessage.TYPE_DOC_INGEST, 100L, 1, 0L)).thenReturn(stored);
        org.mockito.Mockito.doThrow(new RuntimeException("GPU timeout"))
                .when(orchestrator).ingestSlowSemantic(1L, 100L, 1L, 1);

        dispatcher.executeTask(msg);
        verify(asyncTaskMapper).markFailed(eq(900L), eq("FAILED"), eq(1), any(), eq("GPU timeout"));
        assertNull(null);
    }
}
