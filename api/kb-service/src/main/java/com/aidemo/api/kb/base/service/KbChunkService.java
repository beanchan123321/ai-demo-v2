package com.aidemo.api.kb.base.service;

import com.aidemo.api.kb.base.dto.ChunkReq;
import com.aidemo.api.kb.base.entity.KbChunk;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.common.Checks;
import com.aidemo.api.kb.common.approval.ApprovalStatus;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.common.id.SnowflakeIdGenerator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Phase 0 仅手工维护切片；解析入库由后续 ingestion 包承担。切片可改动性跟随所属文档的审批状态。 */
@Service
public class KbChunkService {

    private final KbChunkMapper chunkMapper;
    private final KbDocumentService documentService;
    private final SnowflakeIdGenerator idGenerator;

    public KbChunkService(KbChunkMapper chunkMapper, KbDocumentService documentService,
                          SnowflakeIdGenerator idGenerator) {
        this.chunkMapper = chunkMapper;
        this.documentService = documentService;
        this.idGenerator = idGenerator;
    }

    @Transactional(rollbackFor = Exception.class)
    public KbChunk add(long docId, ChunkReq req) {
        KbDocument doc = requireDocMutable(docId);
        long userId = TenantContext.userId();
        KbChunk e = new KbChunk();
        e.setId(idGenerator.nextId());
        e.setTenantId(TenantContext.tenantId());
        e.setDocId(docId);
        e.setContent(req.content());
        e.setPageNo(req.pageNo());
        e.setSyncStatus("NONE");
        e.setCreatedBy(userId);
        e.setUpdatedBy(userId);
        chunkMapper.insert(e);
        documentService.markDraftIfApproved(doc);
        return e;
    }

    public List<KbChunk> list(long docId) {
        documentService.get(docId);
        return chunkMapper.selectByDoc(TenantContext.tenantId(), docId);
    }

    @Transactional(rollbackFor = Exception.class)
    public KbChunk update(long id, ChunkReq req) {
        KbChunk e = get(id);
        KbDocument doc = requireDocMutable(e.getDocId());
        e.setContent(req.content());
        e.setPageNo(req.pageNo());
        e.setUpdatedBy(TenantContext.userId());
        chunkMapper.update(e);
        documentService.markDraftIfApproved(doc);
        return e;
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(long id) {
        KbChunk e = get(id);
        KbDocument doc = requireDocMutable(e.getDocId());
        chunkMapper.softDelete(TenantContext.tenantId(), id, TenantContext.userId());
        documentService.markDraftIfApproved(doc);
    }

    private KbChunk get(long id) {
        return Checks.found(chunkMapper.selectById(TenantContext.tenantId(), id), "切片");
    }

    private KbDocument requireDocMutable(long docId) {
        KbDocument doc = documentService.get(docId);
        ApprovalStatus.of(doc.getApprovalStatus()).assertDocMutable();
        return doc;
    }
}
