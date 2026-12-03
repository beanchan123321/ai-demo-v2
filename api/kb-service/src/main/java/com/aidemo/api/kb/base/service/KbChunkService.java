package com.aidemo.api.kb.base.service;

import com.aidemo.api.kb.base.dto.AutoChunkReq;
import com.aidemo.api.kb.base.entity.KbChunk;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.common.approval.ApprovalStatus;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.ingestion.chunk.WindowTextChunker;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 切片服务：全面采用后端配置驱动的 Small-to-Big 自动切片（取消手工切片与用户调参）。
 */
@Slf4j
@Service
public class KbChunkService {

    private final KbChunkMapper chunkMapper;
    private final KbDocumentService documentService;
    private final SnowflakeIdGenerator idGenerator;
    private final WindowTextChunker windowTextChunker;
    private final IngestionProperties ingestionProperties;

    public KbChunkService(KbChunkMapper chunkMapper, KbDocumentService documentService,
                          SnowflakeIdGenerator idGenerator) {
        this(chunkMapper, documentService, idGenerator, new WindowTextChunker(), new IngestionProperties());
    }

    @Autowired
    public KbChunkService(KbChunkMapper chunkMapper, KbDocumentService documentService,
                          SnowflakeIdGenerator idGenerator, WindowTextChunker windowTextChunker,
                          IngestionProperties ingestionProperties) {
        this.chunkMapper = chunkMapper;
        this.documentService = documentService;
        this.idGenerator = idGenerator;
        this.windowTextChunker = windowTextChunker;
        this.ingestionProperties = ingestionProperties;
    }

    public List<KbChunk> list(long docId) {
        documentService.get(docId);
        List<KbChunk> chunks = chunkMapper.selectByDoc(TenantContext.tenantId(), docId);
        log.debug("查询文档切片: tenantId={}, docId={}, count={}", TenantContext.tenantId(), docId, chunks.size());
        return chunks;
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
            rawText = doc.getContentText();
        }
        if (!StringUtils.hasText(rawText)) {
            throw new BusinessException(400, "请先输入或上传需要切片的文档正文");
        }

        IngestionProperties.Ingestion cfg = ingestionProperties.getIngestion();
        List<WindowTextChunker.ChunkSlice> slices = windowTextChunker.split(
                rawText, cfg.getChunkSize(), cfg.getChunkOverlap(), cfg.getWindowExpandSize());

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
            chunk.setWindowStart(slice.windowStart());
            chunk.setWindowEnd(slice.windowEnd());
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

    private KbDocument requireDocMutable(long docId) {
        KbDocument doc = documentService.getForWrite(docId);
        ApprovalStatus.of(doc.getApprovalStatus()).assertDocMutable();
        return doc;
    }
}
