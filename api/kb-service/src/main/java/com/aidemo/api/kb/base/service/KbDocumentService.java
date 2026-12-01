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
import com.aidemo.api.kb.ingestion.store.EsStoreWriter;
import com.aidemo.api.kb.ingestion.store.GraphStoreWriter;
import com.aidemo.api.kb.ingestion.store.VectorStoreWriter;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.aidemo.common.result.PageResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

@Slf4j
@Service
public class KbDocumentService {

    private final KbDocumentMapper documentMapper;
    private final KbChunkMapper chunkMapper;
    private final KbBaseService baseService;
    private final KbCategoryService categoryService;
    private final SnowflakeIdGenerator idGenerator;
    private KbWikiPageMapper wikiPageMapper;
    private VectorStoreWriter vectorStoreWriter;
    private EsStoreWriter esStoreWriter;
    private GraphStoreWriter graphStoreWriter;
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
    public void setVectorStoreWriter(VectorStoreWriter vectorStoreWriter) {
        this.vectorStoreWriter = vectorStoreWriter;
    }

    @Autowired(required = false)
    public void setEsStoreWriter(EsStoreWriter esStoreWriter) {
        this.esStoreWriter = esStoreWriter;
    }

    @Autowired(required = false)
    public void setGraphStoreWriter(GraphStoreWriter graphStoreWriter) {
        this.graphStoreWriter = graphStoreWriter;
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
            assertDocumentContentEditable(existing);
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
        assertDocumentContentEditable(e);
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
        assertDocumentContentEditable(e);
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

    /**
     * 上传新版文档替换旧版：新版 docVersion+1 且为 ACTIVE，旧版置为 ARCHIVED 并写入 supersededBy，
     * 同时清理旧版在 Milvus/ES/Neo4j 的切片索引并标记关联 Wiki 刷新。
     */
    @Transactional(rollbackFor = Exception.class)
    public KbDocument newVersion(long oldDocId, Long categoryId, Long deptId, String title,
                                 String filename, byte[] bytes, java.time.LocalDateTime effectiveUntil) {
        long tenantId = TenantContext.tenantId();
        long userId = TenantContext.userId();
        KbDocument oldDoc = getForWrite(oldDocId);
        ApprovalStatus.of(oldDoc.getApprovalStatus()).assertDocMutable();
        assertDocumentContentEditable(oldDoc);
        String hash = fileSecurityValidator.validateAndHash(filename, bytes);

        KbDocument newDoc = new KbDocument();
        newDoc.setId(idGenerator.nextId());
        newDoc.setTenantId(tenantId);
        newDoc.setKbId(oldDoc.getKbId());
        newDoc.setCategoryId(categoryId != null ? categoryId : oldDoc.getCategoryId());
        newDoc.setDeptId(deptId != null ? resolveWritableDeptId(deptId) : oldDoc.getDeptId());
        newDoc.setTitle(title != null && !title.isBlank() ? title.trim() : oldDoc.getTitle());
        newDoc.setFileUrl("/upload/" + hash + "/" + filename);
        newDoc.setFileType(extractExtension(filename));
        newDoc.setFileHash(hash);
        newDoc.setApprovalStatus(ApprovalStatus.DRAFT.name());
        newDoc.setSyncStatus("NONE");
        newDoc.setRetryCount(0);
        int nextVer = (oldDoc.getDocVersion() != null ? oldDoc.getDocVersion() : 1) + 1;
        newDoc.setDocVersion(nextVer);
        newDoc.setEffectiveUntil(effectiveUntil);
        newDoc.setLifecycleStatus("ACTIVE");
        newDoc.setCreatedBy(userId);
        newDoc.setUpdatedBy(userId);
        documentMapper.insert(newDoc);

        documentMapper.updateLifecycle(tenantId, oldDocId, "ARCHIVED", newDoc.getId(), userId);
        chunkMapper.softDeleteByDoc(tenantId, oldDocId, userId);
        markRelatedWikiNeedReview(tenantId, oldDocId, userId);
        log.info("文档版本替换完成: tenantId={}, oldDocId={}, newDocId={}, version=v{}",
                tenantId, oldDocId, newDoc.getId(), nextVer);
        return newDoc;
    }

    /**
     * 手动归档下线文档：置为 ARCHIVED，删除切片并清理 Milvus/ES/Neo4j 索引与关联 Wiki。
     */
    @Transactional(rollbackFor = Exception.class)
    public KbDocument archive(long id) {
        long tenantId = TenantContext.tenantId();
        long userId = TenantContext.userId();
        KbDocument doc = getForWrite(id);
        if ("ARCHIVED".equals(doc.getLifecycleStatus())) {
            log.info("文档已处于归档状态，跳过重复归档: tenantId={}, docId={}, userId={}", tenantId, id, userId);
            return doc;
        }
        documentMapper.updateLifecycle(tenantId, id, "ARCHIVED", null, userId);
        chunkMapper.softDeleteByDoc(tenantId, id, userId);
        markRelatedWikiNeedReview(tenantId, id, userId);
        doc.setLifecycleStatus("ARCHIVED");
        log.info("文档已归档下线并清理索引: tenantId={}, docId={}, userId={}", tenantId, id, userId);
        return doc;
    }

    /**
     * 定时任务兜底过期文档下线：置为 EXPIRED 并清理外部索引与切片。
     */
    @Transactional(rollbackFor = Exception.class)
    public void expireDocument(long tenantId, long docId, long userId) {
        documentMapper.updateLifecycle(tenantId, docId, "EXPIRED", null, userId);
        chunkMapper.softDeleteByDoc(tenantId, docId, userId);
        markRelatedWikiNeedReview(tenantId, docId, userId);
    }

    private static String extractExtension(String filename) {
        if (filename == null) {
            return "txt";
        }
        int idx = filename.lastIndexOf('.');
        return idx >= 0 && idx + 1 < filename.length()
                ? filename.substring(idx + 1).toLowerCase()
                : "txt";
    }

    private void markRelatedWikiNeedReview(long tenantId, long docId, long userId) {
        if (wikiPageMapper != null) {
            wikiPageMapper.softDeleteByDocId(tenantId, String.valueOf(docId), userId);
        }
        documentMapper.updateSyncStatus(tenantId, docId, "NONE");
        cleanupExternalStores(tenantId, docId);
    }

    private void cleanupExternalStores(long tenantId, long docId) {
        try {
            if (vectorStoreWriter != null) vectorStoreWriter.deleteByDoc(tenantId, docId);
            if (esStoreWriter != null) esStoreWriter.deleteByDoc(tenantId, docId);
            if (graphStoreWriter != null) graphStoreWriter.deleteByDoc(tenantId, docId);
        } catch (Exception ex) {
            log.warn("清理文档外部索引产物失败（已降级忽略）: docId={}, err={}", docId, ex.getMessage());
        }
    }

    public KbDocument getForWrite(long id) {
        KbDocument doc = get(id);
        assertWritable(doc);
        return doc;
    }

    /** 归档/过期文档锁定内容编辑；删除、覆盖上传与上传新版属于内容编辑，同样受此守卫约束。 */
    private static void assertDocumentContentEditable(KbDocument doc) {
        String lifecycle = doc.getLifecycleStatus();
        if (lifecycle == null || lifecycle.isBlank() || "ACTIVE".equals(lifecycle)) {
            return;
        }
        String stateLabel = "ARCHIVED".equals(lifecycle) ? "归档" : "过期";
        throw new BusinessException(409, "文档已" + stateLabel + "，不允许编辑、删除或上传新版");
    }

    /**
     * 查询文档版本链：从当前文档向后追溯被替代的新版、向前追溯旧版，
     * 按版本号升序返回完整版本列表（含当前行）。
     */
    public List<KbDocument> listVersions(long id) {
        long tenantId = TenantContext.tenantId();
        KbDocument current = get(id);

        List<KbDocument> forward = new ArrayList<>();
        KbDocument cursor = current;
        while (cursor != null) {
            forward.add(cursor);
            Long supersededBy = cursor.getSupersededBy();
            cursor = supersededBy == null ? null : documentMapper.selectById(tenantId, supersededBy);
            if (forward.size() > 100) {
                throw new BusinessException(500, "文档版本链异常，请联系管理员检查版本数据");
            }
        }

        List<KbDocument> backward = new ArrayList<>();
        cursor = current;
        while (cursor != null) {
            cursor = documentMapper.selectPredecessorBySuperseded(tenantId, cursor.getId());
            if (cursor == null) {
                break;
            }
            backward.add(cursor);
            if (backward.size() > 100) {
                throw new BusinessException(500, "文档版本链异常，请联系管理员检查版本数据");
            }
        }
        Collections.reverse(backward);

        List<KbDocument> versions = new ArrayList<>(backward);
        versions.addAll(forward);
        versions.sort(Comparator
                .comparing(KbDocument::getDocVersion, Comparator.nullsFirst(Comparator.naturalOrder()))
                .thenComparing(KbDocument::getId));
        return versions;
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
            if (q.getLifecycleStatus() != null && !q.getLifecycleStatus().isBlank()) {
                return PageResult.of(
                        documentMapper.selectPageWithLifecycle(tenantId, q.getKbId(), q.getCategoryId(),
                                q.getApprovalStatus(), q.getLifecycleStatus().trim().toUpperCase(),
                                q.getKeyword(), offset, q.getPageSize()),
                        documentMapper.countWithLifecycle(tenantId, q.getKbId(), q.getCategoryId(),
                                q.getApprovalStatus(), q.getLifecycleStatus().trim().toUpperCase(), q.getKeyword()),
                        q.getPageNum(), q.getPageSize());
            }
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
