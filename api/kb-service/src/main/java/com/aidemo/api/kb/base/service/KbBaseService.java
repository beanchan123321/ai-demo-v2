package com.aidemo.api.kb.base.service;

import com.aidemo.api.kb.base.dto.KbBaseQuery;
import com.aidemo.api.kb.base.dto.KbBaseReq;
import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.entity.KbCategory;
import com.aidemo.api.kb.base.mapper.KbAclDeptMapper;
import com.aidemo.api.kb.base.mapper.KbBaseMapper;
import com.aidemo.api.kb.base.mapper.KbCategoryMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.base.vo.VisibleSpaceTreeNode;
import com.aidemo.api.kb.common.Checks;
import com.aidemo.api.kb.common.org.OrgScopeService;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.aidemo.common.result.PageResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Slf4j
@Service
public class KbBaseService {

    private final KbBaseMapper baseMapper;
    private final KbCategoryMapper categoryMapper;
    private final KbDocumentMapper documentMapper;
    private final SnowflakeIdGenerator idGenerator;
    private OrgScopeService orgScopeService;
    private KbAclDeptMapper aclDeptMapper;
    private com.aidemo.api.kb.retrieval.cache.KbSemanticCacheService semanticCacheService;

    @Autowired(required = false)
    public void setSemanticCacheService(com.aidemo.api.kb.retrieval.cache.KbSemanticCacheService semanticCacheService) {
        this.semanticCacheService = semanticCacheService;
    }

    public KbBaseService(KbBaseMapper baseMapper, KbCategoryMapper categoryMapper,
                         KbDocumentMapper documentMapper, SnowflakeIdGenerator idGenerator) {
        this.baseMapper = baseMapper;
        this.categoryMapper = categoryMapper;
        this.documentMapper = documentMapper;
        this.idGenerator = idGenerator;
    }

    @Autowired(required = false)
    public void setOrgScopeService(OrgScopeService orgScopeService) {
        this.orgScopeService = orgScopeService;
    }

    @Autowired(required = false)
    public void setAclDeptMapper(KbAclDeptMapper aclDeptMapper) {
        this.aclDeptMapper = aclDeptMapper;
    }

    @Transactional(rollbackFor = Exception.class)
    public KbBase create(KbBaseReq req) {
        long userId = TenantContext.userId();
        KbBase e = new KbBase();
        e.setId(idGenerator.nextId());
        e.setTenantId(TenantContext.tenantId());
        fill(e, req);
        if (aclDeptMapper != null) {
            e.setAclDeptIds(null);
        }
        e.setCreatedBy(userId);
        e.setUpdatedBy(userId);
        baseMapper.insert(e);
        saveBaseAclDepts(e.getTenantId(), e.getId(), req.aclDeptIds());
        log.info("新增知识库空间: tenantId={}, kbId={}, name={}, userId={}",
                e.getTenantId(), e.getId(), e.getName(), userId);
        return enrichAclLists(e);
    }

    @Transactional(rollbackFor = Exception.class)
    public KbBase update(long id, KbBaseReq req) {
        KbBase e = get(id);
        fill(e, req);
        if (aclDeptMapper != null) {
            e.setAclDeptIds(null);
        }
        e.setUpdatedBy(TenantContext.userId());
        baseMapper.update(e);
        saveBaseAclDepts(e.getTenantId(), e.getId(), req.aclDeptIds());
        cascadePruneDocumentShareAcl(e, req.aclDeptIds());
        if (semanticCacheService != null) {
            semanticCacheService.evictByKb(e.getTenantId(), e.getId());
            semanticCacheService.evictByTenant(e.getTenantId());
        }
        log.info("更新知识库空间: tenantId={}, kbId={}, ragTopK={}, rerank={}",
                e.getTenantId(), e.getId(), e.getRagTopK(), e.getRagRerankEnabled());
        return enrichAclLists(e);
    }

    /** 空间可见单位缩减时，同步移除所属文档中已不在空间权限范围内的分享单位。 */
    private void cascadePruneDocumentShareAcl(KbBase base, List<Long> newDeptIds) {
        java.util.List<Long> cleaned = normalizeDeptIds(newDeptIds);
        if (cleaned.isEmpty()) {
            return; // 空间改为租户内公开时无需裁减已有分享范围
        }
        long tenantId = base.getTenantId();
        long userId = TenantContext.userId();
        if (aclDeptMapper != null) {
            aclDeptMapper.pruneDocAclNotIn(tenantId, base.getId(), cleaned);
            aclDeptMapper.resetEmptyShareTypeToSelf(tenantId, base.getId(), userId);
            return;
        }
        java.util.Set<Long> allowedDepts = new java.util.LinkedHashSet<>(cleaned);
        List<com.aidemo.api.kb.base.entity.KbDocument> docs = documentMapper.selectByKb(tenantId, base.getId());
        if (docs == null || docs.isEmpty()) {
            return;
        }
        for (var doc : docs) {
            if (!"SELECTED_DEPTS".equalsIgnoreCase(doc.getShareType())) {
                continue;
            }
            List<Long> existing = OrgScopeService.parseIdList(doc.getAclDeptIds());
            List<Long> retained = existing.stream().filter(allowedDepts::contains).toList();
            if (retained.size() != existing.size()) {
                String nextShareType = retained.isEmpty() ? "SELF_DEPT" : "SELECTED_DEPTS";
                documentMapper.updateShareAcl(tenantId, doc.getId(), nextShareType,
                        OrgScopeService.joinIds(retained), userId);
            }
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(long id) {
        long tenantId = TenantContext.tenantId();
        get(id);
        if (categoryMapper.countByKb(tenantId, id) > 0) {
            throw new BusinessException(409, "知识库下存在分类，禁止删除");
        }
        if (documentMapper.countByKb(tenantId, id) > 0) {
            throw new BusinessException(409, "知识库下存在文档，禁止删除");
        }
        if (aclDeptMapper != null) {
            aclDeptMapper.deleteByBase(tenantId, id);
        }
        baseMapper.softDelete(tenantId, id, TenantContext.userId());
        log.info("删除知识库空间: tenantId={}, kbId={}, userId={}", tenantId, id, TenantContext.userId());
    }

    public KbBase get(long id) {
        KbBase base = Checks.found(baseMapper.selectById(TenantContext.tenantId(), id), "知识库");
        enrichAclLists(base);
        if (orgScopeService != null) {
            OrgScopeService.UserOrgScope scope = currentScope();
            if (!orgScopeService.isBaseVisible(base, scope)) {
                throw new BusinessException(403, "无权访问该知识库空间");
            }
        }
        return base;
    }

    public PageResult<KbBase> page(KbBaseQuery q) {
        long tenantId = TenantContext.tenantId();
        int offset = Checks.offset(q.getPageNum(), q.getPageSize());
        if (orgScopeService == null) {
            List<KbBase> records = baseMapper.selectPage(tenantId, q.getKeyword(), offset, q.getPageSize());
            enrichAclListsBatch(tenantId, records);
            return PageResult.of(records, baseMapper.count(tenantId, q.getKeyword()), q.getPageNum(), q.getPageSize());
        }
        List<KbBase> visible = listVisibleBases(tenantId, q.getKeyword());
        int from = Math.min(offset, visible.size());
        int to = Math.min(offset + q.getPageSize(), visible.size());
        return PageResult.of(visible.subList(from, to), (long) visible.size(), q.getPageNum(), q.getPageSize());
    }

    public List<Long> visibleBaseIds(long tenantId) {
        return listVisibleBases(tenantId, null).stream().map(KbBase::getId).toList();
    }

    public List<KbBase> visibleBases(long tenantId) {
        return listVisibleBases(tenantId, null);
    }

    public List<VisibleSpaceTreeNode> visibleTree() {
        long tenantId = TenantContext.tenantId();
        List<KbBase> bases = listVisibleBases(tenantId, null);
        return bases.stream().map(b -> {
            List<KbCategory> cats = categoryMapper.selectByKb(tenantId, b.getId());
            List<Long> deptIds = b.getAclDeptIdList() != null
                    ? b.getAclDeptIdList() : OrgScopeService.parseIdList(b.getAclDeptIds());
            return new VisibleSpaceTreeNode(b.getId(), b.getName(), b.getDescription(),
                    KbCategoryService.buildTree(cats), deptIds);
        }).toList();
    }

    private List<KbBase> listVisibleBases(long tenantId, String keyword) {
        List<KbBase> all = baseMapper.selectAllByTenant(tenantId, keyword);
        if (all == null) {
            all = baseMapper.selectPage(tenantId, keyword, 0, 1000);
        }
        enrichAclListsBatch(tenantId, all);
        if (orgScopeService == null) {
            return all;
        }
        OrgScopeService.UserOrgScope scope = currentScope();
        return all.stream()
                .filter(b -> orgScopeService.isBaseVisible(b, scope))
                .toList();
    }

    private OrgScopeService.UserOrgScope currentScope() {
        return orgScopeService.resolveScope(TenantContext.userId(), TenantContext.aclRoles());
    }

    private KbBase enrichAclLists(KbBase b) {
        if (b != null) {
            if (aclDeptMapper != null) {
                List<Long> depts = aclDeptMapper.selectBaseDeptIds(b.getTenantId(), b.getId());
                b.setAclDeptIdList(depts != null && !depts.isEmpty()
                        ? depts : OrgScopeService.parseIdList(b.getAclDeptIds()));
            } else {
                b.setAclDeptIdList(OrgScopeService.parseIdList(b.getAclDeptIds()));
            }
            b.setAclUserIdList(OrgScopeService.parseIdList(b.getAclUserIds()));
        }
        return b;
    }

    private void enrichAclListsBatch(long tenantId, List<KbBase> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        java.util.Map<Long, List<Long>> deptMap = new java.util.HashMap<>();
        if (aclDeptMapper != null) {
            List<Long> ids = list.stream().map(KbBase::getId).toList();
            List<KbAclDeptMapper.TargetDeptPair> pairs = aclDeptMapper.selectBaseAclPairs(tenantId, ids);
            if (pairs != null) {
                for (var p : pairs) {
                    deptMap.computeIfAbsent(p.targetId(), k -> new java.util.ArrayList<>()).add(p.deptId());
                }
            }
        }
        for (KbBase b : list) {
            List<Long> depts = deptMap.get(b.getId());
            b.setAclDeptIdList(depts != null && !depts.isEmpty()
                    ? depts : OrgScopeService.parseIdList(b.getAclDeptIds()));
            b.setAclUserIdList(OrgScopeService.parseIdList(b.getAclUserIds()));
        }
    }

    private void saveBaseAclDepts(long tenantId, long kbId, List<Long> deptIds) {
        if (aclDeptMapper == null) {
            return;
        }
        aclDeptMapper.deleteByBase(tenantId, kbId);
        List<Long> cleaned = normalizeDeptIds(deptIds);
        if (cleaned.isEmpty()) {
            return;
        }
        for (int i = 0; i < cleaned.size(); i += 500) {
            List<Long> slice = cleaned.subList(i, Math.min(i + 500, cleaned.size()));
            List<KbAclDeptMapper.AclDeptRow> rows = slice.stream()
                    .map(did -> new KbAclDeptMapper.AclDeptRow(idGenerator.nextId(), tenantId, kbId, did))
                    .toList();
            aclDeptMapper.batchInsertBase(rows);
        }
    }

    private static List<Long> normalizeDeptIds(List<Long> deptIds) {
        if (deptIds == null || deptIds.isEmpty()) {
            return List.of();
        }
        java.util.Set<Long> unique = new java.util.LinkedHashSet<>();
        for (Long id : deptIds) {
            if (id != null && id > 0) {
                unique.add(id);
            }
        }
        return new java.util.ArrayList<>(unique);
    }

    private static void fill(KbBase e, KbBaseReq req) {
        e.setName(req.name());
        e.setDescription(req.description());
        e.setAclRoles(req.aclRoles());
        e.setAclDeptIds(OrgScopeService.joinIds(req.aclDeptIds()));
        e.setAclUserIds(OrgScopeService.joinIds(req.aclUserIds()));
        e.setRagChunkSize(clampInt(req.ragChunkSize(), 300, 100, 2000));
        e.setRagChunkOverlap(clampInt(req.ragChunkOverlap(), 40, 0, 500));
        e.setRagTopK(clampInt(req.ragTopK(), 5, 1, 20));
        e.setRagVectorWeight(clampDouble(req.ragVectorWeight(), 0.60, 0.0, 1.0));
        e.setRagBm25Weight(clampDouble(req.ragBm25Weight(), 0.40, 0.0, 1.0));
        e.setRagRerankEnabled(req.ragRerankEnabled() != null ? req.ragRerankEnabled() : Boolean.TRUE);
        e.setRagRerankThreshold(clampDouble(req.ragRerankThreshold(), 0.35, 0.0, 1.0));
        e.setRagModelLogicCode(req.ragModelLogicCode() != null && !req.ragModelLogicCode().isBlank()
                ? req.ragModelLogicCode().trim() : "chat-fast");
    }

    private static int clampInt(Integer val, int def, int min, int max) {
        return val == null ? def : Math.max(min, Math.min(val, max));
    }

    private static double clampDouble(Double val, double def, double min, double max) {
        return val == null ? def : Math.max(min, Math.min(val, max));
    }
}
