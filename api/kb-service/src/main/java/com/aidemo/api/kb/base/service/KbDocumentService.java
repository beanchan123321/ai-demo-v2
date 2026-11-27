package com.aidemo.api.kb.base.service;

import com.aidemo.api.kb.base.dto.DocumentQuery;
import com.aidemo.api.kb.base.dto.DocumentReq;
import com.aidemo.api.kb.base.entity.KbCategory;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.base.mapper.KbWikiPageMapper;
import com.aidemo.api.kb.common.Checks;
import com.aidemo.api.kb.common.approval.ApprovalStatus;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.aidemo.common.result.PageResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class KbDocumentService {

    private final KbDocumentMapper documentMapper;
    private final KbChunkMapper chunkMapper;
    private final KbBaseService baseService;
    private final KbCategoryService categoryService;
    private final SnowflakeIdGenerator idGenerator;
    private KbWikiPageMapper wikiPageMapper;

    public KbDocumentService(KbDocumentMapper documentMapper, KbChunkMapper chunkMapper,
                             KbBaseService baseService, KbCategoryService categoryService,
                             SnowflakeIdGenerator idGenerator) {
        this.documentMapper = documentMapper;
        this.chunkMapper = chunkMapper;
        this.baseService = baseService;
        this.categoryService = categoryService;
        this.idGenerator = idGenerator;
    }

    @Autowired(required = false)
    public void setWikiPageMapper(KbWikiPageMapper wikiPageMapper) {
        this.wikiPageMapper = wikiPageMapper;
    }

    @Transactional(rollbackFor = Exception.class)
    public KbDocument create(DocumentReq req) {
        if (req.kbId() == null) {
            throw new BusinessException(400, "kbId 不能为空");
        }
        long userId = TenantContext.userId();
        baseService.get(req.kbId());
        assertCategory(req.categoryId(), req.kbId());

        KbDocument e = new KbDocument();
        e.setId(idGenerator.nextId());
        e.setTenantId(TenantContext.tenantId());
        e.setKbId(req.kbId());
        fill(e, req);
        e.setApprovalStatus(ApprovalStatus.DRAFT.name());
        e.setSyncStatus("NONE");
        e.setCreatedBy(userId);
        e.setUpdatedBy(userId);
        documentMapper.insert(e);
        return e;
    }

    @Transactional(rollbackFor = Exception.class)
    public KbDocument update(long id, DocumentReq req) {
        KbDocument e = get(id);
        ApprovalStatus status = ApprovalStatus.of(e.getApprovalStatus());
        status.assertDocMutable();
        assertCategory(req.categoryId(), e.getKbId());
        fill(e, req);
        if (status == ApprovalStatus.APPROVED) {
            e.setApprovalStatus(ApprovalStatus.DRAFT.name());
            markRelatedWikiNeedReview(TenantContext.tenantId(), id, TenantContext.userId());
        }
        e.setUpdatedBy(TenantContext.userId());
        documentMapper.update(e);
        return e;
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(long id) {
        KbDocument e = get(id);
        ApprovalStatus.of(e.getApprovalStatus()).assertDocMutable();
        long tenantId = TenantContext.tenantId();
        long userId = TenantContext.userId();
        chunkMapper.softDeleteByDoc(tenantId, id, userId);
        documentMapper.softDelete(tenantId, id, userId);
        markRelatedWikiNeedReview(tenantId, id, userId);
    }

    /** 已通过文档在切片变更时同步退回草稿。 */
    public void markDraftIfApproved(KbDocument doc) {
        if (ApprovalStatus.APPROVED.name().equals(doc.getApprovalStatus())) {
            long tenantId = TenantContext.tenantId();
            long userId = TenantContext.userId();
            documentMapper.resetApprovedToDraft(tenantId, doc.getId(), userId);
            markRelatedWikiNeedReview(tenantId, doc.getId(), userId);
        }
    }

    private void markRelatedWikiNeedReview(long tenantId, long docId, long userId) {
        if (wikiPageMapper != null) {
            wikiPageMapper.markNeedReviewByDocId(tenantId, String.valueOf(docId), userId);
        }
    }

    public KbDocument get(long id) {
        return Checks.found(documentMapper.selectById(TenantContext.tenantId(), id), "文档");
    }

    public PageResult<KbDocument> page(DocumentQuery q) {
        long tenantId = TenantContext.tenantId();
        int offset = Checks.offset(q.getPageNum(), q.getPageSize());
        return PageResult.of(
                documentMapper.selectPage(tenantId, q.getKbId(), q.getCategoryId(), q.getApprovalStatus(),
                        q.getKeyword(), offset, q.getPageSize()),
                documentMapper.count(tenantId, q.getKbId(), q.getCategoryId(), q.getApprovalStatus(), q.getKeyword()),
                q.getPageNum(), q.getPageSize());
    }

    private void assertCategory(Long categoryId, long kbId) {
        if (categoryId == null) {
            return;
        }
        KbCategory c = categoryService.get(categoryId);
        if (!c.getKbId().equals(kbId)) {
            throw new BusinessException(400, "分类不属于该文档所在知识库");
        }
    }

    private static void fill(KbDocument e, DocumentReq req) {
        e.setCategoryId(req.categoryId());
        e.setTitle(req.title());
        e.setFileUrl(req.fileUrl());
        e.setFileType(req.fileType());
    }
}
