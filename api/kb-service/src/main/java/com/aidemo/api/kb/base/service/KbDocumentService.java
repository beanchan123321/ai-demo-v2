package com.aidemo.api.kb.base.service;

import com.aidemo.api.kb.base.dto.DocumentQuery;
import com.aidemo.api.kb.base.dto.DocumentReq;
import com.aidemo.api.kb.base.entity.KbCategory;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbCategoryMapper;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.base.mapper.KbWikiPageMapper;
import com.aidemo.api.kb.common.Checks;
import com.aidemo.api.kb.common.approval.ApprovalStatus;
import com.aidemo.api.kb.common.org.OrgScopeService;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.ingestion.clean.FileSecurityValidator;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.aidemo.common.result.PageResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Service
public class KbDocumentService {

    private final KbDocumentMapper documentMapper;
    private final KbChunkMapper chunkMapper;
    private final KbBaseService baseService;
    private final KbCategoryService categoryService;
    private final SnowflakeIdGenerator idGenerator;
    private KbWikiPageMapper wikiPageMapper;
    private FileSecurityValidator fileSecurityValidator = new FileSecurityValidator();
    private OrgScopeService orgScopeService;
    private KbCategoryMapper categoryMapper;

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

    @Autowired(required = false)
    public void setFileSecurityValidator(FileSecurityValidator fileSecurityValidator) {
        if (fileSecurityValidator != null) {
            this.fileSecurityValidator = fileSecurityValidator;
        }
    }

    @Autowired(required = false)
    public void setOrgScopeService(OrgScopeService orgScopeService) {
        this.orgScopeService = orgScopeService;
    }

    @Autowired(required = false)
    public void setCategoryMapper(KbCategoryMapper categoryMapper) {
        this.categoryMapper = categoryMapper;
    }

    /**
     * 安全上传入口：校验魔数与大小限制，计算 SHA-256 并在同知识库内做文件级防重（overwrite=false 时返回 409）。
     */
    @Transactional(rollbackFor = Exception.class)
    public KbDocument upload(long kbId, Long categoryId, String title, String filename,
                             byte[] bytes, boolean overwrite) {
        return upload(kbId, categoryId, null, title, filename, bytes, overwrite);
    }

    @Transactional(rollbackFor = Exception.class)
    public KbDocument upload(long kbId, Long categoryId, Long deptId, String title, String filename,
                             byte[] bytes, boolean overwrite) {
        long tenantId = TenantContext.tenantId();
        long userId = TenantContext.userId();
        baseService.get(kbId);
        assertCategory(categoryId, kbId);
        Long resolvedDeptId = resolveWritableDeptId(deptId);

        String hash = fileSecurityValidator.validateAndHash(filename, bytes);
        KbDocument existing = documentMapper.selectByFileHash(tenantId, kbId, hash);
        if (existing != null) {
            if (!overwrite) {
                throw new BusinessException(409, "同知识库已存在相同文件（docId=" + existing.getId() + "），如需覆盖请传 overwrite=true");
            }
            assertWritable(existing);
            ApprovalStatus.of(existing.getApprovalStatus()).assertDocMutable();
            existing.setCategoryId(categoryId);
            existing.setDeptId(resolvedDeptId != null ? resolvedDeptId : existing.getDeptId());
            if (title != null && !title.isBlank()) {
                existing.setTitle(title.trim());
            }
            existing.setFileType(extractExt(filename));
            existing.setFileHash(hash);
            existing.setUpdatedBy(userId);
            if (ApprovalStatus.APPROVED.name().equals(existing.getApprovalStatus())) {
                existing.setApprovalStatus(ApprovalStatus.DRAFT.name());
                markRelatedWikiNeedReview(tenantId, existing.getId(), userId);
            }
            documentMapper.update(existing);
            return existing;
        }

        KbDocument e = new KbDocument();
        e.setId(idGenerator.nextId());
        e.setTenantId(tenantId);
        e.setKbId(kbId);
        e.setCategoryId(categoryId);
        e.setDeptId(resolvedDeptId);
        e.setTitle(title != null && !title.isBlank() ? title.trim() : filename);
        e.setFileUrl("upload://" + hash);
        e.setFileType(extractExt(filename));
        e.setFileHash(hash);
        e.setApprovalStatus(ApprovalStatus.DRAFT.name());
        e.setSyncStatus("NONE");
        e.setRetryCount(0);
        e.setCreatedBy(userId);
        e.setUpdatedBy(userId);
        documentMapper.insert(e);
        return e;
    }

    private static String extractExt(String filename) {
        if (filename == null) {
            return "txt";
        }
        int dot = filename.lastIndexOf('.');
        return (dot >= 0 && dot < filename.length() - 1) ? filename.substring(dot + 1).toLowerCase() : "txt";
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
        e.setDeptId(resolveWritableDeptId(req.deptId()));
        e.setApprovalStatus(ApprovalStatus.DRAFT.name());
        e.setSyncStatus("NONE");
        e.setCreatedBy(userId);
        e.setUpdatedBy(userId);
        documentMapper.insert(e);
        return e;
    }

    @Transactional(rollbackFor = Exception.class)
    public KbDocument update(long id, DocumentReq req) {
        KbDocument e = getForWrite(id);
        ApprovalStatus status = ApprovalStatus.of(e.getApprovalStatus());
        status.assertDocMutable();
        assertCategory(req.categoryId(), e.getKbId());
        fill(e, req);
        if (req.deptId() != null) {
            e.setDeptId(resolveWritableDeptId(req.deptId()));
        }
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
        KbDocument e = getForWrite(id);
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

    public KbDocument getForWrite(long id) {
        KbDocument doc = get(id);
        assertWritable(doc);
        return doc;
    }

    private void assertWritable(KbDocument doc) {
        if (orgScopeService != null) {
            OrgScopeService.UserOrgScope scope = orgScopeService.resolveScope(
                    TenantContext.userId(), TenantContext.aclRoles());
            if (!orgScopeService.isDocWritable(doc, scope)) {
                throw new BusinessException(403, "无权修改或删除该文档（仅限本人或同单位文档）");
            }
        }
    }

    public KbDocument get(long id) {
        KbDocument doc = Checks.found(documentMapper.selectById(TenantContext.tenantId(), id), "文档");
        if (orgScopeService != null) {
            baseService.get(doc.getKbId());
            OrgScopeService.UserOrgScope scope = orgScopeService.resolveScope(
                    TenantContext.userId(), TenantContext.aclRoles());
            if (!orgScopeService.isDocReadable(doc, scope)) {
                throw new BusinessException(403, "无权访问该文档（仅限本人或本组织及下级组织文档）");
            }
            enrichOrgMeta(doc, scope);
        }
        return doc;
    }

    public PageResult<KbDocument> page(DocumentQuery q) {
        long tenantId = TenantContext.tenantId();
        int offset = Checks.offset(q.getPageNum(), q.getPageSize());
        if (orgScopeService == null) {
            return PageResult.of(
                    documentMapper.selectPage(tenantId, q.getKbId(), q.getCategoryId(), q.getApprovalStatus(),
                            q.getKeyword(), offset, q.getPageSize()),
                    documentMapper.count(tenantId, q.getKbId(), q.getCategoryId(), q.getApprovalStatus(), q.getKeyword()),
                    q.getPageNum(), q.getPageSize());
        }

        List<Long> kbIds;
        if (q.getKbId() != null) {
            baseService.get(q.getKbId());
            kbIds = List.of(q.getKbId());
        } else {
            kbIds = baseService.visibleBaseIds(tenantId);
            if (kbIds.isEmpty()) {
                return PageResult.of(List.of(), 0L, q.getPageNum(), q.getPageSize());
            }
        }

        List<Long> categoryIds = resolveCategorySubtree(tenantId, q.getKbId(), q.getCategoryId());
        OrgScopeService.UserOrgScope scope = orgScopeService.resolveScope(
                TenantContext.userId(), TenantContext.aclRoles());
        List<Long> deptIds = new ArrayList<>(scope.subtreeDeptIds());

        List<KbDocument> records = documentMapper.selectScopedPage(
                tenantId, kbIds, categoryIds, q.getApprovalStatus(), q.getKeyword(),
                scope.userId(), deptIds, offset, q.getPageSize());
        records.forEach(d -> enrichOrgMeta(d, scope));
        long total = documentMapper.countScoped(
                tenantId, kbIds, categoryIds, q.getApprovalStatus(), q.getKeyword(),
                scope.userId(), deptIds);
        return PageResult.of(records, total, q.getPageNum(), q.getPageSize());
    }

    private Long resolveWritableDeptId(Long requestedDeptId) {
        if (orgScopeService == null) {
            return requestedDeptId;
        }
        OrgScopeService.UserOrgScope scope = orgScopeService.resolveScope(
                TenantContext.userId(), TenantContext.aclRoles());
        if (requestedDeptId == null) {
            return scope.deptId();
        }
        if (!scope.subtreeDeptIds().contains(requestedDeptId)) {
            throw new BusinessException(403, "只能将文档归属到本组织或下级组织");
        }
        return requestedDeptId;
    }

    private List<Long> resolveCategorySubtree(long tenantId, Long kbId, Long categoryId) {
        if (categoryId == null) {
            return List.of();
        }
        if (categoryMapper == null || kbId == null) {
            return List.of(categoryId);
        }
        List<KbCategory> all = categoryMapper.selectByKb(tenantId, kbId);
        if (all == null || all.isEmpty()) {
            return List.of(categoryId);
        }
        String prefix = "," + categoryId + ",";
        List<Long> ids = new ArrayList<>();
        ids.add(categoryId);
        for (KbCategory c : all) {
            if (c.getId().equals(categoryId)) {
                continue;
            }
            String anc = c.getAncestors();
            if (anc != null && (("," + anc + ",").contains(prefix))) {
                ids.add(c.getId());
            }
        }
        return ids;
    }

    private void enrichOrgMeta(KbDocument doc, OrgScopeService.UserOrgScope scope) {
        if (doc == null) {
            return;
        }
        if (doc.getDeptId() != null && scope.deptNameMap() != null) {
            doc.setDeptName(scope.deptNameMap().get(doc.getDeptId()));
        }
        doc.setWritable(orgScopeService.isDocWritable(doc, scope));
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
