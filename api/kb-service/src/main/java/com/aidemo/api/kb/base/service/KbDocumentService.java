package com.aidemo.api.kb.base.service;

import com.aidemo.api.kb.base.dto.DocumentQuery;
import com.aidemo.api.kb.base.dto.DocumentReq;
import com.aidemo.api.kb.base.entity.KbCategory;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbAclDeptMapper;
import com.aidemo.api.kb.base.mapper.KbCategoryMapper;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.base.mapper.KbWikiPageMapper;
import com.aidemo.api.kb.common.Checks;
import com.aidemo.api.kb.common.approval.ApprovalStatus;
import com.aidemo.api.kb.common.org.OrgScopeService;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.ingestion.clean.FileSecurityValidator;
import com.aidemo.api.kb.ingestion.clean.SimHashDeduplicator;
import com.aidemo.api.kb.ingestion.clean.VariantScopeExtractor;
import com.aidemo.api.kb.ingestion.parser.DocumentParserRouter;
import com.aidemo.api.kb.ingestion.parser.ParseContext;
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

    private static final String LIFECYCLE_ARCHIVED = "ARCHIVED";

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
    private SimHashDeduplicator simHashDeduplicator = new SimHashDeduplicator();
    private DocumentParserRouter parserRouter;
    private OrgScopeService orgScopeService;
    private KbCategoryMapper categoryMapper;
    private KbAclDeptMapper aclDeptMapper;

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
    public void setAclDeptMapper(KbAclDeptMapper aclDeptMapper) {
        this.aclDeptMapper = aclDeptMapper;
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
    public void setSimHashDeduplicator(SimHashDeduplicator simHashDeduplicator) {
        if (simHashDeduplicator != null) {
            this.simHashDeduplicator = simHashDeduplicator;
        }
    }

    @Autowired(required = false)
    public void setParserRouter(DocumentParserRouter parserRouter) {
        this.parserRouter = parserRouter;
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
        return upload(kbId, categoryId, deptId, "SELF_DEPT", null, title, filename, bytes, overwrite);
    }

    @Transactional(rollbackFor = Exception.class)
    public KbDocument upload(long kbId, Long categoryId, Long deptId, String shareType, List<Long> aclDeptIds,
                             String title, String filename, byte[] bytes, boolean overwrite) {
        return upload(kbId, categoryId, deptId, shareType, aclDeptIds, title, filename, bytes, overwrite, null);
    }

    /** 流式落盘上传：先在磁盘完成 20MB 限制、魔数校验与 SHA-256，防大文件全量堆内存 OOM。 */
    @Transactional(rollbackFor = Exception.class)
    public KbDocument upload(long kbId, Long categoryId, Long deptId, String shareType, List<Long> aclDeptIds,
                             String title, String filename, java.nio.file.Path tempFile, boolean overwrite) {
        try {
            String preHash = fileSecurityValidator.validateAndHash(filename, tempFile);
            byte[] bytes = java.nio.file.Files.readAllBytes(tempFile);
            return upload(kbId, categoryId, deptId, shareType, aclDeptIds, title, filename, bytes, overwrite, preHash);
        } catch (java.io.IOException ex) {
            throw new BusinessException(400, "读取上传临时文件失败: " + ex.getMessage());
        }
    }

    private KbDocument upload(long kbId, Long categoryId, Long deptId, String shareType, List<Long> aclDeptIds,
                              String title, String filename, byte[] bytes, boolean overwrite, String preComputedHash) {
        long tenantId = TenantContext.tenantId();
        long userId = TenantContext.userId();
        com.aidemo.api.kb.base.entity.KbBase base = baseService.get(kbId);
        assertCategoryRequired(categoryId, kbId);
        Long resolvedDeptId = resolveWritableDeptId(deptId);
        ShareConfig shareCfg = resolveShareConfig(base, shareType, aclDeptIds);

        String hash = preComputedHash != null ? preComputedHash : fileSecurityValidator.validateAndHash(filename, bytes);
        KbDocument existing = documentMapper.selectByFileHash(tenantId, kbId, hash);
        Long computedSimHash = computeSimHashSafely(tenantId, filename, title, bytes);
        KbDocument candidateMeta = new KbDocument();
        candidateMeta.setTitle(title != null && !title.isBlank() ? title.trim() : filename);
        VariantScopeExtractor.TopicScope extracted = VariantScopeExtractor.extract(candidateMeta, null);
        candidateMeta.setTopicKey(extracted.topicKey());
        candidateMeta.setScopeKey(extracted.scopeKey());
        if (existing == null && !overwrite) {
            assertNoNearDuplicate(tenantId, kbId, null, computedSimHash, candidateMeta);
        }
        if (existing != null) {
            if (!overwrite) {
                throw new BusinessException(409, "同知识库已存在相同文件（docId=" + existing.getId() + "），如需覆盖请传 overwrite=true");
            }
            assertWritable(existing);
            ApprovalStatus.of(existing.getApprovalStatus()).assertDocMutable();
            assertDocumentContentEditable(existing);
            existing.setCategoryId(categoryId);
            existing.setDeptId(resolvedDeptId != null ? resolvedDeptId : existing.getDeptId());
            applyShareFields(existing, shareCfg);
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
            saveDocAclDepts(tenantId, existing.getId(), shareCfg.deptIds());
            return existing;
        }

        KbDocument e = new KbDocument();
        e.setId(idGenerator.nextId());
        e.setTenantId(tenantId);
        e.setKbId(kbId);
        e.setCategoryId(categoryId);
        e.setDeptId(resolvedDeptId);
        applyShareFields(e, shareCfg);
        e.setTitle(title != null && !title.isBlank() ? title.trim() : filename);
        e.setFileUrl("upload://" + hash);
        e.setFileType(extractExt(filename));
        e.setFileHash(hash);
        e.setSimhash(computedSimHash);
        if (org.springframework.util.StringUtils.hasText(candidateMeta.getTopicKey())) {
            e.setTopicKey(candidateMeta.getTopicKey());
        }
        if (org.springframework.util.StringUtils.hasText(candidateMeta.getScopeKey())) {
            e.setScopeKey(candidateMeta.getScopeKey());
        }
        e.setApprovalStatus(ApprovalStatus.DRAFT.name());
        e.setSyncStatus("NONE");
        e.setRetryCount(0);
        e.setCreatedBy(userId);
        e.setUpdatedBy(userId);
        documentMapper.insert(e);
        saveDocAclDepts(tenantId, e.getId(), shareCfg.deptIds());
        return e;
    }

    private Long computeSimHashSafely(long tenantId, String filename, String title, byte[] bytes) {
        if (bytes == null || bytes.length == 0 || simHashDeduplicator == null) {
            return null;
        }
        try {
            String text;
            if (parserRouter != null) {
                text = parserRouter.parse(bytes, ParseContext.of(tenantId, filename, null, title, false))
                        .markdownContent();
            } else {
                String ext = extractExt(filename);
                if (!"txt".equals(ext) && !"md".equals(ext) && !"markdown".equals(ext)
                        && !"csv".equals(ext) && !"json".equals(ext)) {
                    return null;
                }
                text = new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
            }
            long hash = simHashDeduplicator.computeSimHash(text);
            return hash != 0L ? hash : null;
        } catch (Exception ex) {
            log.debug("上传阶段计算 SimHash 跳过: filename={}, err={}", filename, ex.getMessage());
            return null;
        }
    }

    private void assertNoNearDuplicate(long tenantId, long kbId, Long excludeDocId, Long candidateSimHash) {
        assertNoNearDuplicate(tenantId, kbId, excludeDocId, candidateSimHash, null);
    }

    private void assertNoNearDuplicate(long tenantId, long kbId, Long excludeDocId,
                                       Long candidateSimHash, KbDocument candidate) {
        if (candidateSimHash == null || candidateSimHash == 0L || simHashDeduplicator == null) {
            return;
        }
        String candidateTitle = candidate != null ? candidate.getTitle() : null;
        String candidateScope = candidate != null ? candidate.getScopeKey() : null;

        long afterId = 0L;
        int pageSize = 500;
        boolean usedLegacyFallback = false;
        while (true) {
            List<KbDocument> batch = documentMapper.selectSimHashesByKbPage(tenantId, kbId, excludeDocId, afterId, pageSize);
            if ((batch == null || batch.isEmpty()) && afterId == 0L && !usedLegacyFallback) {
                batch = documentMapper.selectSimHashesByKb(tenantId, kbId, excludeDocId);
                usedLegacyFallback = true;
            }
            if (batch == null || batch.isEmpty()) {
                return;
            }
            List<SimHashDeduplicator.DocFingerprint> fps = batch.stream()
                    .map(d -> new SimHashDeduplicator.DocFingerprint(
                            d.getId(), d.getTitle(), d.getSimhash(), d.getTopicKey(), d.getScopeKey()))
                    .toList();
            List<SimHashDeduplicator.DocFingerprint> dups = simHashDeduplicator.findNearDuplicates(
                    candidateSimHash, fps, SimHashDeduplicator.DEFAULT_MAX_HAMMING_DISTANCE);
            for (SimHashDeduplicator.DocFingerprint dup : dups) {
                if (isMultiVariantMatch(tenantId, candidate, candidateTitle, candidateScope, dup)) {
                    continue;
                }
                throw new BusinessException(409,
                        "检测到近似重复文档（docId=" + dup.docId() + ", title=" + dup.title()
                                + "），请勿改名或转格式重复上传，如需替换请传 overwrite=true");
            }
            if (usedLegacyFallback || batch.size() < pageSize) {
                return;
            }
            Long lastId = batch.getLast().getId();
            if (lastId == null || lastId <= afterId) {
                return;
            }
            afterId = lastId;
        }
    }

    private boolean isMultiVariantMatch(long tenantId, KbDocument candidate, String candidateTitle,
                                        String candidateScope, SimHashDeduplicator.DocFingerprint dup) {
        String dupScope = dup.scopeKey();
        if (org.springframework.util.StringUtils.hasText(candidateScope)
                && org.springframework.util.StringUtils.hasText(dupScope)
                && !candidateScope.trim().equalsIgnoreCase(dupScope.trim())) {
            return true;
        }
        var titleSplit = VariantScopeExtractor.splitTitlePair(candidateTitle, dup.title());
        if (titleSplit.isPresent()) {
            VariantScopeExtractor.TitleSplit split = titleSplit.get();
            if (candidate != null) {
                if (!org.springframework.util.StringUtils.hasText(candidate.getTopicKey())) {
                    candidate.setTopicKey(split.topicKey());
                }
                if (!org.springframework.util.StringUtils.hasText(candidate.getScopeKey())) {
                    candidate.setScopeKey(split.scopeA());
                }
            }
            if (!org.springframework.util.StringUtils.hasText(dup.topicKey())
                    || !org.springframework.util.StringUtils.hasText(dup.scopeKey())) {
                documentMapper.updateTopicAndScope(tenantId, dup.docId(), split.topicKey(), split.scopeB());
            }
            return true;
        }
        return false;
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
        com.aidemo.api.kb.base.entity.KbBase base = baseService.get(req.kbId());
        assertCategoryRequired(req.categoryId(), req.kbId());
        ShareConfig shareCfg = resolveShareConfig(base, req.shareType(), req.aclDeptIds());

        KbDocument e = new KbDocument();
        e.setId(idGenerator.nextId());
        e.setTenantId(TenantContext.tenantId());
        e.setKbId(req.kbId());
        fill(e, req);
        VariantScopeExtractor.TopicScope extracted = VariantScopeExtractor.extract(e, e.getContentText());
        if (!org.springframework.util.StringUtils.hasText(e.getTopicKey())
                && org.springframework.util.StringUtils.hasText(extracted.topicKey())) {
            e.setTopicKey(extracted.topicKey());
        }
        if (!org.springframework.util.StringUtils.hasText(e.getScopeKey())
                && org.springframework.util.StringUtils.hasText(extracted.scopeKey())) {
            e.setScopeKey(extracted.scopeKey());
        }
        if (e.getContentText() != null && !e.getContentText().isBlank()) {
            long sim = simHashDeduplicator.computeSimHash(e.getContentText());
            e.setSimhash(sim != 0L ? sim : null);
            assertNoNearDuplicate(e.getTenantId(), req.kbId(), null, e.getSimhash(), e);
        }
        applyShareFields(e, shareCfg);
        e.setDeptId(resolveWritableDeptId(req.deptId()));
        e.setApprovalStatus(ApprovalStatus.DRAFT.name());
        e.setSyncStatus("NONE");
        e.setCreatedBy(userId);
        e.setUpdatedBy(userId);
        documentMapper.insert(e);
        saveDocAclDepts(e.getTenantId(), e.getId(), shareCfg.deptIds());
        return e;
    }

    @Transactional(rollbackFor = Exception.class)
    public KbDocument update(long id, DocumentReq req) {
        KbDocument e = getForWrite(id);
        ApprovalStatus status = ApprovalStatus.of(e.getApprovalStatus());
        status.assertDocMutable();
        assertDocumentContentEditable(e);
        com.aidemo.api.kb.base.entity.KbBase base = baseService.get(e.getKbId());
        assertCategoryRequired(req.categoryId(), e.getKbId());
        ShareConfig shareCfg = resolveShareConfig(base, req.shareType(), req.aclDeptIds());
        fill(e, req);
        applyShareFields(e, shareCfg);
        if (req.deptId() != null) {
            e.setDeptId(resolveWritableDeptId(req.deptId()));
        }
        if (status == ApprovalStatus.APPROVED) {
            e.setApprovalStatus(ApprovalStatus.DRAFT.name());
            markRelatedWikiNeedReview(TenantContext.tenantId(), id, TenantContext.userId());
        }
        e.setUpdatedBy(TenantContext.userId());
        documentMapper.update(e);
        saveDocAclDepts(TenantContext.tenantId(), id, shareCfg.deptIds());
        if (semanticCacheService != null) {
            semanticCacheService.evictByKb(e.getTenantId(), e.getKbId());
        }
        if (dualLaneDispatcher != null && "CUSTOM".equals(e.getAclMode())) {
            dualLaneDispatcher.dispatchDocAclSync(
                    e.getTenantId(), e.getId(), e.getDocVersion() != null ? e.getDocVersion() : 1, TenantContext.userId());
        }
        return e;
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(long id) {
        KbDocument e = getForWrite(id);
        ApprovalStatus.of(e.getApprovalStatus()).assertDocMutable();
        assertDocumentContentEditable(e);
        long tenantId = TenantContext.tenantId();
        long userId = TenantContext.userId();
        // 先删 Milvus / ES / Neo4j 与关联 Wiki，再软删 MySQL 切片与文档，防止外部库残留幽灵数据
        markRelatedWikiNeedReview(tenantId, id, userId);
        if (aclDeptMapper != null) {
            aclDeptMapper.deleteByDoc(tenantId, id);
        }
        chunkMapper.softDeleteByDoc(tenantId, id, userId);
        documentMapper.softDelete(tenantId, id, userId);
        dispatchExternalCleanup(tenantId, id, e.getDocVersion(), userId);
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
        return newVersion(oldDocId, categoryId, deptId, null, null, title, filename, bytes, effectiveUntil);
    }

    @Transactional(rollbackFor = Exception.class)
    public KbDocument newVersion(long oldDocId, Long categoryId, Long deptId, String shareType, List<Long> aclDeptIds,
                                 String title, String filename, java.nio.file.Path tempFile,
                                 java.time.LocalDateTime effectiveUntil) {
        try {
            String preHash = fileSecurityValidator.validateAndHash(filename, tempFile);
            byte[] bytes = java.nio.file.Files.readAllBytes(tempFile);
            return newVersion(oldDocId, categoryId, deptId, shareType, aclDeptIds, title, filename, bytes, effectiveUntil, preHash);
        } catch (java.io.IOException ex) {
            throw new BusinessException(400, "读取上传临时文件失败: " + ex.getMessage());
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public KbDocument newVersion(long oldDocId, Long categoryId, Long deptId, String shareType, List<Long> aclDeptIds,
                                 String title, String filename, byte[] bytes, java.time.LocalDateTime effectiveUntil) {
        return newVersion(oldDocId, categoryId, deptId, shareType, aclDeptIds, title, filename, bytes, effectiveUntil, null);
    }

    private KbDocument newVersion(long oldDocId, Long categoryId, Long deptId, String shareType, List<Long> aclDeptIds,
                                  String title, String filename, byte[] bytes, java.time.LocalDateTime effectiveUntil,
                                  String preComputedHash) {
        long tenantId = TenantContext.tenantId();
        long userId = TenantContext.userId();
        KbDocument oldDoc = getForWrite(oldDocId);
        ApprovalStatus.of(oldDoc.getApprovalStatus()).assertDocMutable();
        assertDocumentContentEditable(oldDoc);
        Long targetCategoryId = categoryId != null ? categoryId : oldDoc.getCategoryId();
        com.aidemo.api.kb.base.entity.KbBase base = baseService.get(oldDoc.getKbId());
        assertCategoryRequired(targetCategoryId, oldDoc.getKbId());
        String effectiveShareType = shareType != null && !shareType.isBlank() ? shareType : oldDoc.getShareType();
        List<Long> effectiveAclDepts = aclDeptIds != null ? aclDeptIds : resolveDocDeptIds(tenantId, oldDoc);
        ShareConfig shareCfg = resolveShareConfig(base, effectiveShareType, effectiveAclDepts);
        String hash = preComputedHash != null ? preComputedHash : fileSecurityValidator.validateAndHash(filename, bytes);

        KbDocument newDoc = new KbDocument();
        newDoc.setId(idGenerator.nextId());
        newDoc.setTenantId(tenantId);
        newDoc.setKbId(oldDoc.getKbId());
        newDoc.setCategoryId(targetCategoryId);
        newDoc.setDeptId(deptId != null ? resolveWritableDeptId(deptId) : oldDoc.getDeptId());
        applyShareFields(newDoc, shareCfg);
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
        saveDocAclDepts(tenantId, newDoc.getId(), shareCfg.deptIds());

        // 先清理 Milvus/ES/Neo4j，再更新 MySQL 状态与软删切片
        markRelatedWikiNeedReview(tenantId, oldDocId, userId);
        documentMapper.updateLifecycle(tenantId, oldDocId, LIFECYCLE_ARCHIVED, newDoc.getId(), userId);
        chunkMapper.softDeleteByDoc(tenantId, oldDocId, userId);
        dispatchExternalCleanup(tenantId, oldDocId, oldDoc.getDocVersion(), userId);
        log.info("文档版本替换完成: tenantId={}, oldDocId={}, newDocId={}, version=v{}",
                tenantId, oldDocId, newDoc.getId(), nextVer);
        return newDoc;
    }

    /**
     * 手动归档下线文档：置为 ARCHIVED，先清理 Milvus/ES/Neo4j 索引与关联 Wiki，再软删 MySQL 切片。
     */
    @Transactional(rollbackFor = Exception.class)
    public KbDocument archive(long id) {
        long tenantId = TenantContext.tenantId();
        long userId = TenantContext.userId();
        KbDocument doc = getForWrite(id);
        if (LIFECYCLE_ARCHIVED.equals(doc.getLifecycleStatus())) {
            log.info("文档已处于归档状态，跳过重复归档: tenantId={}, docId={}, userId={}", tenantId, id, userId);
            return doc;
        }
        markRelatedWikiNeedReview(tenantId, id, userId);
        documentMapper.updateLifecycle(tenantId, id, LIFECYCLE_ARCHIVED, null, userId);
        chunkMapper.softDeleteByDoc(tenantId, id, userId);
        dispatchExternalCleanup(tenantId, id, doc.getDocVersion(), userId);
        doc.setLifecycleStatus(LIFECYCLE_ARCHIVED);
        doc.setDocStatus("DEPRECATED");
        log.info("文档已归档下线并清理索引: tenantId={}, docId={}, userId={}", tenantId, id, userId);
        return doc;
    }

    /**
     * 定时任务兜底过期文档下线：置为 EXPIRED 并先清理外部索引再软删切片。
     */
    @Transactional(rollbackFor = Exception.class)
    public void expireDocument(long tenantId, long docId, long userId) {
        markRelatedWikiNeedReview(tenantId, docId, userId);
        documentMapper.updateLifecycle(tenantId, docId, "EXPIRED", null, userId);
        chunkMapper.softDeleteByDoc(tenantId, docId, userId);
        dispatchExternalCleanup(tenantId, docId, 0, userId);
    }

    private void dispatchExternalCleanup(long tenantId, long docId, Integer docVersion, long userId) {
        if (dualLaneDispatcher != null) {
            dualLaneDispatcher.dispatchDocCleanup(tenantId, docId, docVersion != null ? docVersion : 1, userId);
        }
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

    @Autowired(required = false)
    private com.aidemo.api.kb.base.mapper.KbDocWikiRelMapper docWikiRelMapper;
    @Autowired(required = false)
    private com.aidemo.api.kb.ingestion.store.WikiEsWriter wikiEsWriter;
    @Autowired(required = false)
    private com.aidemo.api.kb.ingestion.pipeline.KbDualLaneDispatcher dualLaneDispatcher;

    public void setDualLaneDispatcher(com.aidemo.api.kb.ingestion.pipeline.KbDualLaneDispatcher dualLaneDispatcher) {
        this.dualLaneDispatcher = dualLaneDispatcher;
    }
    @Autowired(required = false)
    private com.aidemo.api.kb.retrieval.cache.KbSemanticCacheService semanticCacheService;

    /** 定向重试慢通道（Neo4j 图谱 + LLM Wiki），绝不影响快通道索引状态。 */
    public void retrySemantic(long docId) {
        long tenantId = TenantContext.tenantId();
        long userId = TenantContext.userId();
        KbDocument doc = get(docId);
        int ver = doc.getDocVersion() != null ? doc.getDocVersion() : 1;
        if (dualLaneDispatcher != null) {
            dualLaneDispatcher.retrySlowSemanticDoc(tenantId, docId, ver, userId);
        }
    }

    private void markRelatedWikiNeedReview(long tenantId, long docId, long userId) {
        List<Long> affectedWikiIds = docWikiRelMapper != null
                ? docWikiRelMapper.selectWikiIdsByDoc(tenantId, docId)
                : List.of();
        if (docWikiRelMapper != null) {
            docWikiRelMapper.invalidateByDoc(tenantId, docId);
        }
        if (wikiPageMapper != null && affectedWikiIds != null && !affectedWikiIds.isEmpty()) {
            for (Long wikiId : affectedWikiIds) {
                wikiPageMapper.updateGovernanceStatus(tenantId, wikiId, "STALE", true, userId);
                if (dualLaneDispatcher != null) {
                    dualLaneDispatcher.dispatchWikiRebuild(tenantId, wikiId, userId);
                }
            }
            if (wikiEsWriter != null) {
                List<Long> idsSnapshot = List.copyOf(affectedWikiIds);
                Runnable deleteAction = () -> {
                    for (Long wikiId : idsSnapshot) {
                        wikiEsWriter.deleteWikiPage(tenantId, wikiId);
                    }
                };
                if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
                    org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                            new org.springframework.transaction.support.TransactionSynchronization() {
                                @Override
                                public void afterCommit() {
                                    deleteAction.run();
                                }
                            });
                } else {
                    deleteAction.run();
                }
            }
        } else if (wikiPageMapper != null) {
            wikiPageMapper.markNeedReviewByDocId(tenantId, String.valueOf(docId), userId);
        }
        if (semanticCacheService != null) {
            semanticCacheService.evictByTenant(tenantId);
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
        String stateLabel = LIFECYCLE_ARCHIVED.equals(lifecycle) ? "归档" : "过期";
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
        doc.setAclDeptIdList(resolveDocDeptIds(TenantContext.tenantId(), doc));
        if (orgScopeService != null) {
            baseService.get(doc.getKbId());
            OrgScopeService.UserOrgScope scope = orgScopeService.resolveScope(
                    TenantContext.userId(), TenantContext.aclRoles());
            if (!orgScopeService.isDocReadable(doc, scope)) {
                throw new BusinessException(403, "无权访问该文档（仅限本人或本组织及分享单位文档）");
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

        List<KbDocument> records = documentMapper.selectScopedPage(
                tenantId, kbIds, categoryIds, q.getApprovalStatus(), q.getKeyword(),
                scope.userId(), scope.deptId(), offset, q.getPageSize());
        enrichOrgMetaBatch(tenantId, records, scope);
        long total = documentMapper.countScoped(
                tenantId, kbIds, categoryIds, q.getApprovalStatus(), q.getKeyword(),
                scope.userId(), scope.deptId());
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
        if (doc.getAclDeptIdList() == null) {
            doc.setAclDeptIdList(resolveDocDeptIds(doc.getTenantId() != null ? doc.getTenantId() : TenantContext.tenantId(), doc));
        }
        doc.setWritable(orgScopeService.isDocWritable(doc, scope));
    }

    private void enrichOrgMetaBatch(long tenantId, List<KbDocument> docs, OrgScopeService.UserOrgScope scope) {
        if (docs == null || docs.isEmpty()) {
            return;
        }
        java.util.Map<Long, List<Long>> deptMap = new java.util.HashMap<>();
        if (aclDeptMapper != null) {
            List<Long> ids = docs.stream().map(KbDocument::getId).toList();
            List<KbAclDeptMapper.TargetDeptPair> pairs = aclDeptMapper.selectDocAclPairs(tenantId, ids);
            if (pairs != null) {
                for (var p : pairs) {
                    deptMap.computeIfAbsent(p.targetId(), k -> new ArrayList<>()).add(p.deptId());
                }
            }
        }
        for (KbDocument doc : docs) {
            List<Long> depts = deptMap.get(doc.getId());
            doc.setAclDeptIdList(depts != null && !depts.isEmpty()
                    ? depts : OrgScopeService.parseIdList(doc.getAclDeptIds()));
            enrichOrgMeta(doc, scope);
        }
    }

    private List<Long> resolveDocDeptIds(long tenantId, KbDocument doc) {
        if (aclDeptMapper != null && doc.getId() != null) {
            List<Long> depts = aclDeptMapper.selectDocDeptIds(tenantId, doc.getId());
            if (depts != null && !depts.isEmpty()) {
                return depts;
            }
        }
        return OrgScopeService.parseIdList(doc.getAclDeptIds());
    }

    private void saveDocAclDepts(long tenantId, long docId, List<Long> deptIds) {
        if (aclDeptMapper == null) {
            return;
        }
        aclDeptMapper.deleteByDoc(tenantId, docId);
        if (deptIds == null || deptIds.isEmpty()) {
            return;
        }
        for (int i = 0; i < deptIds.size(); i += 500) {
            List<Long> slice = deptIds.subList(i, Math.min(i + 500, deptIds.size()));
            List<KbAclDeptMapper.AclDeptRow> rows = slice.stream()
                    .map(did -> new KbAclDeptMapper.AclDeptRow(idGenerator.nextId(), tenantId, docId, did))
                    .toList();
            aclDeptMapper.batchInsertDoc(rows);
        }
    }

    private void applyShareFields(KbDocument doc, ShareConfig shareCfg) {
        doc.setShareType(shareCfg.shareType());
        doc.setAclMode("SELECTED_DEPTS".equals(shareCfg.shareType()) ? "CUSTOM" : "SPACE_INHERIT");
        doc.setAclDeptIds(aclDeptMapper != null ? null : OrgScopeService.joinIds(shareCfg.deptIds()));
        doc.setAclDeptIdList(shareCfg.deptIds());
    }

    private void assertCategoryRequired(Long categoryId, long kbId) {
        if (categoryId == null || categoryId <= 0) {
            throw new BusinessException(400, "文档必须绑定所属分类");
        }
        KbCategory c = categoryService.get(categoryId);
        if (!c.getKbId().equals(kbId)) {
            throw new BusinessException(400, "分类不属于该文档所在知识库");
        }
    }

    private record ShareConfig(String shareType, List<Long> deptIds) {}

    private static ShareConfig resolveShareConfig(com.aidemo.api.kb.base.entity.KbBase base,
                                                  String rawShareType,
                                                  List<Long> rawAclDeptIds) {
        String shareType = (rawShareType != null && "SELECTED_DEPTS".equalsIgnoreCase(rawShareType.trim()))
                ? "SELECTED_DEPTS" : "SELF_DEPT";
        if (!"SELECTED_DEPTS".equals(shareType)) {
            return new ShareConfig("SELF_DEPT", List.of());
        }
        java.util.Set<Long> spaceAllowed = (base.getAclDeptIdList() != null && !base.getAclDeptIdList().isEmpty())
                ? new java.util.LinkedHashSet<>(base.getAclDeptIdList())
                : OrgScopeService.parseIdSet(base.getAclDeptIds());
        List<Long> cleaned = new ArrayList<>();
        if (rawAclDeptIds != null) {
            for (Long id : rawAclDeptIds) {
                if (id != null && id > 0) {
                    if (!spaceAllowed.isEmpty() && !spaceAllowed.contains(id)) {
                        throw new BusinessException(400, "分享单位必须在所属知识空间可见单位范围内");
                    }
                    if (!cleaned.contains(id)) {
                        cleaned.add(id);
                    }
                }
            }
        }
        if (cleaned.isEmpty()) {
            return new ShareConfig("SELF_DEPT", List.of());
        }
        return new ShareConfig("SELECTED_DEPTS", cleaned);
    }

    private static void fill(KbDocument e, DocumentReq req) {
        e.setCategoryId(req.categoryId());
        e.setTitle(req.title());
        if (req.contentText() != null && !req.contentText().isBlank()) {
            String trimmed = req.contentText().trim();
            e.setContentText(trimmed);
            String hash = FileSecurityValidator.sha256Hex(trimmed);
            e.setFileHash(hash);
            e.setFileUrl(req.fileUrl() != null && !req.fileUrl().isBlank() ? req.fileUrl() : "inline://" + hash);
            e.setFileType(req.fileType() != null && !req.fileType().isBlank() ? req.fileType().trim().toLowerCase() : "md");
        } else {
            e.setFileUrl(req.fileUrl());
            e.setFileType(req.fileType());
        }
    }
}
