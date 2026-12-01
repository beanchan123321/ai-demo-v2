package com.aidemo.api.kb.base.service;

import com.aidemo.api.kb.base.dto.KbBaseQuery;
import com.aidemo.api.kb.base.dto.KbBaseReq;
import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.entity.KbCategory;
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

    @Transactional(rollbackFor = Exception.class)
    public KbBase create(KbBaseReq req) {
        long userId = TenantContext.userId();
        KbBase e = new KbBase();
        e.setId(idGenerator.nextId());
        e.setTenantId(TenantContext.tenantId());
        fill(e, req);
        e.setCreatedBy(userId);
        e.setUpdatedBy(userId);
        baseMapper.insert(e);
        log.info("新增知识库空间: tenantId={}, kbId={}, name={}, userId={}",
                e.getTenantId(), e.getId(), e.getName(), userId);
        return enrichAclLists(e);
    }

    @Transactional(rollbackFor = Exception.class)
    public KbBase update(long id, KbBaseReq req) {
        KbBase e = get(id);
        fill(e, req);
        e.setUpdatedBy(TenantContext.userId());
        baseMapper.update(e);
        log.info("更新知识库空间: tenantId={}, kbId={}, ragTopK={}, rerank={}",
                e.getTenantId(), e.getId(), e.getRagTopK(), e.getRagRerankEnabled());
        return enrichAclLists(e);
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
        baseMapper.softDelete(tenantId, id, TenantContext.userId());
        log.info("删除知识库空间: tenantId={}, kbId={}, userId={}", tenantId, id, TenantContext.userId());
    }

    public KbBase get(long id) {
        KbBase base = Checks.found(baseMapper.selectById(TenantContext.tenantId(), id), "知识库");
        if (orgScopeService != null) {
            OrgScopeService.UserOrgScope scope = currentScope();
            if (!orgScopeService.isBaseVisible(base, scope)) {
                throw new BusinessException(403, "无权访问该知识库空间");
            }
        }
        return enrichAclLists(base);
    }

    public PageResult<KbBase> page(KbBaseQuery q) {
        long tenantId = TenantContext.tenantId();
        int offset = Checks.offset(q.getPageNum(), q.getPageSize());
        if (orgScopeService == null) {
            List<KbBase> records = baseMapper.selectPage(tenantId, q.getKeyword(), offset, q.getPageSize());
            records.forEach(KbBaseService::enrichAclLists);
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
            return new VisibleSpaceTreeNode(b.getId(), b.getName(), b.getDescription(),
                    KbCategoryService.buildTree(cats));
        }).toList();
    }

    private List<KbBase> listVisibleBases(long tenantId, String keyword) {
        List<KbBase> all = baseMapper.selectAllByTenant(tenantId, keyword);
        if (all == null) {
            all = baseMapper.selectPage(tenantId, keyword, 0, 1000);
        }
        if (orgScopeService == null) {
            all.forEach(KbBaseService::enrichAclLists);
            return all;
        }
        OrgScopeService.UserOrgScope scope = currentScope();
        return all.stream()
                .filter(b -> orgScopeService.isBaseVisible(b, scope))
                .map(KbBaseService::enrichAclLists)
                .toList();
    }

    private OrgScopeService.UserOrgScope currentScope() {
        return orgScopeService.resolveScope(TenantContext.userId(), TenantContext.aclRoles());
    }

    private static KbBase enrichAclLists(KbBase b) {
        if (b != null) {
            b.setAclDeptIdList(OrgScopeService.parseIdList(b.getAclDeptIds()));
            b.setAclUserIdList(OrgScopeService.parseIdList(b.getAclUserIds()));
        }
        return b;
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
