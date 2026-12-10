package com.aidemo.api.kb.wiki.service;

import com.aidemo.api.kb.base.entity.KbApprovalRecord;
import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.entity.KbWikiPage;
import com.aidemo.api.kb.base.mapper.KbAclDeptMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.base.mapper.KbWikiPageMapper;
import com.aidemo.api.kb.base.service.ApprovalService;
import com.aidemo.api.kb.base.service.KbBaseService;
import com.aidemo.api.kb.common.Checks;
import com.aidemo.api.kb.common.approval.ApprovalStatus;
import com.aidemo.api.kb.common.approval.BizType;
import com.aidemo.api.kb.common.org.OrgScopeService;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.ingestion.store.WikiEsWriter;
import com.aidemo.api.kb.wiki.dto.WikiPageUpdateReq;
import com.aidemo.api.kb.wiki.vo.KbWikiDetailVO;
import com.aidemo.api.kb.wiki.vo.KbWikiPageVO;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.PageResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * LLM Wiki 管理服务：强制租户与可见空间校验、乐观锁修订、来源溯源、异步重新合成与审批联动。
 */
@Slf4j
@Service
public class KbWikiService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final String WIKI_ENTITY_NAME = "Wiki 词条";

    private final KbWikiPageMapper wikiPageMapper;
    private final KbDocumentMapper documentMapper;
    private final KbBaseService kbBaseService;
    private final ApprovalService approvalService;
    private final WikiEsWriter wikiEsWriter;
    private final KbWikiAsyncTrigger asyncTrigger;
    private final ObjectMapper objectMapper;
    private OrgScopeService orgScopeService;
    private KbAclDeptMapper aclDeptMapper;

    @Autowired(required = false)
    public void setOrgScopeService(OrgScopeService orgScopeService) {
        this.orgScopeService = orgScopeService;
    }

    @Autowired(required = false)
    public void setAclDeptMapper(KbAclDeptMapper aclDeptMapper) {
        this.aclDeptMapper = aclDeptMapper;
    }

    public KbWikiService(KbWikiPageMapper wikiPageMapper,
                         KbDocumentMapper documentMapper,
                         KbBaseService kbBaseService,
                         ApprovalService approvalService,
                         WikiEsWriter wikiEsWriter,
                         KbWikiAsyncTrigger asyncTrigger,
                         ObjectMapper objectMapper) {
        this.wikiPageMapper = wikiPageMapper;
        this.documentMapper = documentMapper;
        this.kbBaseService = kbBaseService;
        this.approvalService = approvalService;
        this.wikiEsWriter = wikiEsWriter;
        this.asyncTrigger = asyncTrigger;
        this.objectMapper = objectMapper;
    }

    public PageResult<KbWikiPageVO> page(Long kbId, String approvalStatus, String keyword, int pageNum, int pageSize) {
        return page(kbId, approvalStatus, null, keyword, pageNum, pageSize);
    }

    public PageResult<KbWikiPageVO> page(Long kbId, String approvalStatus, String tab,
                                         String keyword, int pageNum, int pageSize) {
        long tenantId = TenantContext.tenantId();
        int safePage = Math.max(1, pageNum);
        int safeSize = Math.max(1, Math.min(pageSize, MAX_PAGE_SIZE));

        List<KbBase> bases = kbId != null
                ? List.of(kbBaseService.get(kbId))
                : kbBaseService.visibleBases(tenantId);
        if (bases.isEmpty()) {
            return PageResult.of(List.of(), 0L, safePage, safeSize);
        }

        Map<Long, String> kbNameMap = bases.stream().collect(Collectors.toMap(KbBase::getId, KbBase::getName, (a, b) -> a));
        List<Long> kbIds = bases.stream().map(KbBase::getId).toList();
        int offset = Checks.offset(safePage, safeSize);
        String trimmedKeyword = StringUtils.hasText(keyword) ? keyword.trim() : null;
        String normalizedTab = StringUtils.hasText(tab) ? tab.trim() : null;
        String normalizedStatus = StringUtils.hasText(approvalStatus) ? approvalStatus.trim() : null;

        List<KbWikiPage> rows = normalizedTab != null
                ? wikiPageMapper.selectScopedGovernancePage(tenantId, kbIds, normalizedTab, trimmedKeyword, offset, safeSize)
                : wikiPageMapper.selectScopedPage(tenantId, kbIds, normalizedStatus, trimmedKeyword, offset, safeSize);
        long total = normalizedTab != null
                ? wikiPageMapper.countScopedGovernance(tenantId, kbIds, normalizedTab, trimmedKeyword)
                : wikiPageMapper.countScoped(tenantId, kbIds, normalizedStatus, trimmedKeyword);
        List<KbWikiPage> visibleRows = filterReadableWikis(tenantId, rows);

        List<KbWikiPageVO> vos = visibleRows.stream()
                .map(w -> new KbWikiPageVO(
                        w.getId(),
                        w.getKbId(),
                        kbNameMap.getOrDefault(w.getKbId(), "-"),
                        w.getCategoryId(),
                        w.getTitle(),
                        parseStringList(w.getAliases()),
                        w.getApprovalStatus(),
                        w.getGovernanceStatus() != null ? w.getGovernanceStatus() : "ACTIVE",
                        w.getSourceMode() != null ? w.getSourceMode() : "AI_AUTO",
                        StringUtils.hasText(w.getDraftSummary()),
                        w.getVersion(),
                        Boolean.TRUE.equals(w.getNeedReview()),
                        parseLongList(w.getSourceDocIds()).size(),
                        w.getLastChangeLog(),
                        w.getUpdatedAt()
                ))
                .toList();
        return PageResult.of(vos, visibleRows.size() < rows.size() ? visibleRows.size() : total, safePage, safeSize);
    }

    public KbWikiDetailVO detail(long id) {
        long tenantId = TenantContext.tenantId();
        KbWikiPage page = Checks.found(wikiPageMapper.selectById(tenantId, id), WIKI_ENTITY_NAME);
        KbBase base = kbBaseService.get(page.getKbId());

        List<Long> sourceDocIds = parseLongList(page.getSourceDocIds());
        List<KbDocument> rawDocs = sourceDocIds.isEmpty()
                ? List.of()
                : documentMapper.selectByIds(tenantId, sourceDocIds);
        assertWikiDocsReadable(tenantId, rawDocs);
        List<KbWikiDetailVO.SourceDocItem> sourceDocs = rawDocs.stream()
                        .map(d -> new KbWikiDetailVO.SourceDocItem(
                                d.getId(), d.getKbId(), d.getTitle(), d.getFileType(),
                                d.getApprovalStatus(), d.getSyncStatus()))
                        .toList();

        return toDetailVO(page, base.getName(), sourceDocs);
    }

    @Transactional(rollbackFor = Exception.class)
    public KbWikiDetailVO update(long id, WikiPageUpdateReq req) {
        long tenantId = TenantContext.tenantId();
        long userId = TenantContext.userId();
        KbWikiPage existing = Checks.found(wikiPageMapper.selectById(tenantId, id), WIKI_ENTITY_NAME);
        kbBaseService.get(existing.getKbId());

        existing.setTitle(req.getTitle().trim());
        existing.setAliases(toJson(req.getAliases() != null ? req.getAliases() : List.of()));
        existing.setSummary(req.getSummary());
        existing.setLastChangeLog(StringUtils.hasText(req.getLastChangeLog()) ? req.getLastChangeLog().trim() : "人工修订词条");
        existing.setVersion(req.getVersion());
        existing.setNeedReview(false);
        existing.setUpdatedBy(userId);

        int updatedRows = wikiPageMapper.updateWithVersion(existing);
        if (updatedRows == 0) {
            throw new BusinessException(409, "词条已被他人修改，请刷新后重试");
        }

        KbWikiPage latest = wikiPageMapper.selectById(tenantId, id);
        if (latest != null && ApprovalStatus.APPROVED.name().equalsIgnoreCase(latest.getApprovalStatus())) {
            try {
                wikiEsWriter.indexWikiPage(latest);
            } catch (Exception ex) {
                log.warn("Wiki 修订后同步 ES 索引失败（已降级忽略）: wikiId={}, err={}", id, ex.getMessage());
            }
        }
        return detail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> resynthesize(long id) {
        long tenantId = TenantContext.tenantId();
        long userId = TenantContext.userId();
        KbWikiPage existing = Checks.found(wikiPageMapper.selectById(tenantId, id), WIKI_ENTITY_NAME);
        kbBaseService.get(existing.getKbId());

        List<Long> sourceDocIds = parseLongList(existing.getSourceDocIds());
        if (sourceDocIds.isEmpty()) {
            throw new BusinessException(400, "当前词条无关联来源文档，无法重新合成");
        }
        List<KbDocument> docs = documentMapper.selectByIds(tenantId, sourceDocIds);
        if (docs.isEmpty()) {
            throw new BusinessException(404, "关联来源文档均已删除或不可用，无法重新合成");
        }

        wikiPageMapper.updateNeedReview(tenantId, id, true, userId);
        asyncTrigger.triggerResynthesize(tenantId, id, userId, docs);
        return Map.of("accepted", true, "docCount", docs.size(), "message", "已提交异步重新合成任务");
    }

    @Transactional(rollbackFor = Exception.class)
    public KbApprovalRecord submitApproval(long id, String comment) {
        long tenantId = TenantContext.tenantId();
        KbWikiPage existing = Checks.found(wikiPageMapper.selectById(tenantId, id), WIKI_ENTITY_NAME);
        kbBaseService.get(existing.getKbId());
        return approvalService.submit(BizType.WIKI, id, comment);
    }

    private KbWikiDetailVO toDetailVO(KbWikiPage page, String kbName, List<KbWikiDetailVO.SourceDocItem> sourceDocs) {
        return new KbWikiDetailVO(
                page.getId(),
                page.getKbId(),
                kbName,
                page.getCategoryId(),
                page.getTitle(),
                parseStringList(page.getAliases()),
                page.getSummary(),
                page.getApprovalStatus(),
                page.getGovernanceStatus() != null ? page.getGovernanceStatus() : "ACTIVE",
                page.getSourceMode() != null ? page.getSourceMode() : "AI_AUTO",
                page.getDraftTitle(),
                page.getDraftSummary(),
                page.getConflictDetail(),
                page.getVersion(),
                Boolean.TRUE.equals(page.getNeedReview()),
                page.getLastChangeLog(),
                sourceDocs,
                page.getCreatedAt(),
                page.getUpdatedAt()
        );
    }

    @Transactional(rollbackFor = Exception.class)
    public KbWikiDetailVO acceptDraft(long id) {
        long tenantId = TenantContext.tenantId();
        long userId = TenantContext.userId();
        KbWikiPage page = Checks.found(wikiPageMapper.selectById(tenantId, id), WIKI_ENTITY_NAME);
        kbBaseService.get(page.getKbId());
        if (StringUtils.hasText(page.getDraftTitle())) {
            page.setTitle(page.getDraftTitle().trim());
        }
        if (StringUtils.hasText(page.getDraftSummary())) {
            page.setSummary(page.getDraftSummary());
        }
        page.setDraftTitle(null);
        page.setDraftSummary(null);
        page.setConflictDetail(null);
        page.setGovernanceStatus("ACTIVE");
        page.setApprovalStatus(ApprovalStatus.APPROVED.name());
        page.setNeedReview(false);
        page.setLastChangeLog("人工采纳待复核草稿生效");
        page.setUpdatedBy(userId);
        wikiPageMapper.updateWithVersion(page);
        KbWikiPage latest = wikiPageMapper.selectById(tenantId, id);
        if (latest != null) {
            wikiEsWriter.indexWikiPage(latest);
        }
        return detail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public KbWikiDetailVO keepCurrent(long id) {
        long tenantId = TenantContext.tenantId();
        long userId = TenantContext.userId();
        KbWikiPage page = Checks.found(wikiPageMapper.selectById(tenantId, id), WIKI_ENTITY_NAME);
        kbBaseService.get(page.getKbId());
        page.setDraftTitle(null);
        page.setDraftSummary(null);
        page.setConflictDetail(null);
        if (StringUtils.hasText(page.getSummary())) {
            page.setGovernanceStatus("ACTIVE");
            page.setApprovalStatus(ApprovalStatus.APPROVED.name());
        }
        page.setNeedReview(false);
        page.setLastChangeLog("人工保留现行版本，放弃冲突草稿");
        page.setUpdatedBy(userId);
        wikiPageMapper.updateWithVersion(page);
        return detail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public KbWikiDetailVO toggleLock(long id, boolean locked) {
        long tenantId = TenantContext.tenantId();
        long userId = TenantContext.userId();
        KbWikiPage page = Checks.found(wikiPageMapper.selectById(tenantId, id), WIKI_ENTITY_NAME);
        kbBaseService.get(page.getKbId());
        wikiPageMapper.updateSourceMode(tenantId, id, locked ? "HUMAN_LOCKED" : "AI_AUTO", userId);
        return detail(id);
    }

    private List<KbWikiPage> filterReadableWikis(long tenantId, List<KbWikiPage> rows) {
        if (orgScopeService == null || TenantContext.get() == null || rows.isEmpty()) {
            return rows;
        }
        List<Long> allDocIds = rows.stream()
                .flatMap(w -> parseLongList(w.getSourceDocIds()).stream())
                .distinct()
                .toList();
        if (allDocIds.isEmpty()) {
            return rows;
        }
        List<KbDocument> docs = documentMapper.selectByIds(tenantId, allDocIds);
        hydrateDocAclDepts(tenantId, docs);
        Map<Long, KbDocument> docMap = docs.stream()
                .collect(Collectors.toMap(KbDocument::getId, d -> d, (a, b) -> a));
        OrgScopeService.UserOrgScope scope = orgScopeService.resolveScope(
                TenantContext.userId(), TenantContext.aclRoles());
        return rows.stream()
                .filter(w -> {
                    List<Long> sids = parseLongList(w.getSourceDocIds());
                    for (Long docId : sids) {
                        KbDocument doc = docMap.get(docId);
                        if (doc != null && !orgScopeService.isDocReadable(doc, scope)) {
                            return false;
                        }
                    }
                    return true;
                })
                .toList();
    }

    private void assertWikiDocsReadable(long tenantId, List<KbDocument> docs) {
        if (orgScopeService == null || TenantContext.get() == null || docs.isEmpty()) {
            return;
        }
        hydrateDocAclDepts(tenantId, docs);
        OrgScopeService.UserOrgScope scope = orgScopeService.resolveScope(
                TenantContext.userId(), TenantContext.aclRoles());
        for (KbDocument doc : docs) {
            if (!orgScopeService.isDocReadable(doc, scope)) {
                throw new BusinessException(403, "无权访问该 Wiki 词条关联的受限文档");
            }
        }
    }

    private void hydrateDocAclDepts(long tenantId, List<KbDocument> docs) {
        if (aclDeptMapper == null || docs.isEmpty()) {
            return;
        }
        List<Long> docIds = docs.stream().map(KbDocument::getId).toList();
        List<KbAclDeptMapper.TargetDeptPair> pairs = aclDeptMapper.selectDocAclPairs(tenantId, docIds);
        if (pairs == null || pairs.isEmpty()) {
            return;
        }
        Map<Long, List<Long>> map = pairs.stream().collect(Collectors.groupingBy(
                KbAclDeptMapper.TargetDeptPair::targetId,
                Collectors.mapping(KbAclDeptMapper.TargetDeptPair::deptId, Collectors.toList())));
        for (KbDocument doc : docs) {
            doc.setAclDeptIdList(map.getOrDefault(doc.getId(), List.of()));
        }
    }

    private List<String> parseStringList(String json) {
        if (!StringUtils.hasText(json)) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception ex) {
            return List.of();
        }
    }

    private List<Long> parseLongList(String json) {
        if (!StringUtils.hasText(json)) {
            return List.of();
        }
        try {
            List<Object> raw = objectMapper.readValue(json, new TypeReference<>() {});
            List<Long> res = new ArrayList<>();
            for (Object item : raw) {
                if (item != null) {
                    res.add(Long.parseLong(String.valueOf(item)));
                }
            }
            return res;
        } catch (Exception ex) {
            return Collections.emptyList();
        }
    }

    private String toJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception ex) {
            return "[]";
        }
    }
}
