package com.aidemo.api.kb.ingestion.pipeline;

import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.base.service.KbBaseService;
import com.aidemo.api.kb.base.service.KbCategoryService;
import com.aidemo.api.kb.base.service.KbDocumentService;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.ingestion.clean.FileSecurityValidator;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class KbGovernanceTest {

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void uploadShouldRejectDuplicateHashUnlessOverwriteIsTrue() {
        TenantContext.set(new TenantContext.Ctx(1L, 10L, "bean", Set.of("admin")));
        KbDocumentMapper docMapper = mock(KbDocumentMapper.class);
        KbChunkMapper chunkMapper = mock(KbChunkMapper.class);
        KbBaseService baseService = mock(KbBaseService.class);
        KbCategoryService categoryService = mock(KbCategoryService.class);
        com.aidemo.api.kb.base.entity.KbCategory cat = new com.aidemo.api.kb.base.entity.KbCategory();
        cat.setId(10L);
        cat.setKbId(100L);
        when(categoryService.get(10L)).thenReturn(cat);
        when(baseService.get(100L)).thenReturn(new KbBase());

        byte[] content = "企业智能中枢知识库文档内容".getBytes(StandardCharsets.UTF_8);
        String hash = FileSecurityValidator.sha256Hex(content);
        KbDocument existing = new KbDocument();
        existing.setId(999L);
        existing.setTenantId(1L);
        existing.setKbId(100L);
        existing.setApprovalStatus("DRAFT");
        when(docMapper.selectByFileHash(1L, 100L, hash)).thenReturn(existing);

        KbDocumentService service = new KbDocumentService(
                docMapper, chunkMapper, baseService, categoryService, new SnowflakeIdGenerator(1, 1));

        BusinessException ex = assertThrows(BusinessException.class, () ->
                service.upload(100L, 10L, "doc.md", "doc.md", content, false));
        assertEquals(409, ex.getCode());

        KbDocument updated = service.upload(100L, 10L, "new-title.md", "doc.md", content, true);
        assertEquals(999L, updated.getId());
        assertEquals("new-title.md", updated.getTitle());
        verify(docMapper).update(existing);
    }

    @Test
    void compensationJobShouldRetryFailedDocsAndIncrementRetryCount() {
        KbDocumentMapper docMapper = mock(KbDocumentMapper.class);
        KbIngestionOrchestrator orchestrator = mock(KbIngestionOrchestrator.class);

        KbDocument failedDoc = new KbDocument();
        failedDoc.setId(500L);
        failedDoc.setTenantId(1L);
        failedDoc.setRetryCount(1);
        failedDoc.setUpdatedBy(10L);
        when(docMapper.selectPendingCompensation(KbSyncCompensationJob.MAX_RETRIES,
                KbSyncCompensationJob.STALE_SYNCING_MINUTES, 20))
                .thenReturn(List.of(failedDoc));
        doThrow(new RuntimeException("Milvus timeout"))
                .when(orchestrator).ingestApprovedDocument(1L, 500L, 10L);

        KbSyncCompensationJob job = new KbSyncCompensationJob(docMapper, orchestrator);
        job.compensate();

        verify(docMapper).updateSyncError(1L, 500L, "FAILED", 2, "Milvus timeout");
    }
}
