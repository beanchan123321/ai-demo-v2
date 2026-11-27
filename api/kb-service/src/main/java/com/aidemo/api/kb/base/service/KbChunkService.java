package com.aidemo.api.kb.base.service;

import com.aidemo.api.kb.base.dto.AutoChunkReq;
import com.aidemo.api.kb.base.dto.ChunkReq;
import com.aidemo.api.kb.base.entity.KbChunk;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.common.Checks;
import com.aidemo.api.kb.common.approval.ApprovalStatus;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.ingestion.chunk.WindowTextChunker;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** 切片管理：支持自动窗口切片与手工维护。切片可改动性跟随所属文档的审批状态。 */
@Service
public class KbChunkService {

    private final KbChunkMapper chunkMapper;
    private final KbDocumentService documentService;
    private final SnowflakeIdGenerator idGenerator;
    private final WindowTextChunker windowTextChunker;

    public KbChunkService(KbChunkMapper chunkMapper, KbDocumentService documentService,
                          SnowflakeIdGenerator idGenerator) {
        this(chunkMapper, documentService, idGenerator, new WindowTextChunker());
    }

    @Autowired
    public KbChunkService(KbChunkMapper chunkMapper, KbDocumentService documentService,
                          SnowflakeIdGenerator idGenerator, WindowTextChunker windowTextChunker) {
        this.chunkMapper = chunkMapper;
        this.documentService = documentService;
        this.idGenerator = idGenerator;
        this.windowTextChunker = windowTextChunker;
    }

    @Transactional(rollbackFor = Exception.class)
    public List<KbChunk> autoChunk(long docId, AutoChunkReq req) {
        KbDocument doc = requireDocMutable(docId);
        long tenantId = TenantContext.tenantId();
        long userId = TenantContext.userId();

        String rawText = req != null ? req.rawText() : null;
        if (!StringUtils.hasText(rawText)) {
            rawText = chunkMapper.selectByDoc(tenantId, docId).stream()
                    .map(KbChunk::getContent)
                    .filter(StringUtils::hasText)
                    .collect(Collectors.joining("\n"));
        }
        if (!StringUtils.hasText(rawText)) {
            throw new BusinessException(400, "请先输入或上传需要切片的文档正文");
        }

        int chunkSize = req != null && req.chunkSize() != null ? req.chunkSize() : 500;
        double contextRatio = req != null && req.contextRatio() != null ? req.contextRatio() : 0.2;
        List<WindowTextChunker.ChunkSlice> slices = windowTextChunker.split(rawText, chunkSize, contextRatio);

        chunkMapper.softDeleteByDoc(tenantId, docId, userId);
        List<KbChunk> saved = new ArrayList<>(slices.size());
        for (int i = 0; i < slices.size(); i++) {
            WindowTextChunker.ChunkSlice slice = slices.get(i);
            KbChunk chunk = new KbChunk();
            chunk.setId(idGenerator.nextId());
            chunk.setTenantId(tenantId);
            chunk.setDocId(docId);
            chunk.setContent(slice.content());
            chunk.setWindowContent(slice.windowContent());
            chunk.setPageNo(i + 1);
            chunk.setSyncStatus("NONE");
            chunk.setCreatedBy(userId);
            chunk.setUpdatedBy(userId);
            chunkMapper.insert(chunk);
            saved.add(chunk);
        }
        documentService.markDraftIfApproved(doc);
        return saved;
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
