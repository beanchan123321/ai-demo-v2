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
}
