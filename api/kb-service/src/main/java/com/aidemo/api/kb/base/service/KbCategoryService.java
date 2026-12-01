package com.aidemo.api.kb.base.service;

import com.aidemo.api.kb.base.dto.CategoryReq;
import com.aidemo.api.kb.base.entity.KbCategory;
import com.aidemo.api.kb.base.mapper.KbCategoryMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.base.vo.CategoryNode;
import com.aidemo.api.kb.common.Checks;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
public class KbCategoryService {

    private static final long ROOT = 0L;

    private final KbCategoryMapper categoryMapper;
    private final KbDocumentMapper documentMapper;
    private final KbBaseService baseService;
    private final SnowflakeIdGenerator idGenerator;

    public KbCategoryService(KbCategoryMapper categoryMapper, KbDocumentMapper documentMapper,
                             KbBaseService baseService, SnowflakeIdGenerator idGenerator) {
        this.categoryMapper = categoryMapper;
        this.documentMapper = documentMapper;
        this.baseService = baseService;
        this.idGenerator = idGenerator;
    }

    /** 一次查出知识库下全部分类，内存组树（sort_order, id 排序）。 */
    public List<CategoryNode> tree(long kbId) {
        baseService.get(kbId);
        List<CategoryNode> tree = buildTree(categoryMapper.selectByKb(TenantContext.tenantId(), kbId));
        log.debug("查询分类树: tenantId={}, kbId={}, roots={}", TenantContext.tenantId(), kbId, tree.size());
        return tree;
    }

    static List<CategoryNode> buildTree(List<KbCategory> all) {
        Map<Long, CategoryNode> nodes = new LinkedHashMap<>();
        for (KbCategory c : all) {
            nodes.put(c.getId(), CategoryNode.of(c.getId(), c.getKbId(), c.getParentId(), c.getName(), c.getSortOrder()));
        }
        List<CategoryNode> roots = new ArrayList<>();
        for (CategoryNode n : nodes.values()) {
            CategoryNode parent = nodes.get(n.parentId());
            if (parent == null) {
                roots.add(n);
            } else {
                parent.children().add(n);
            }
        }
        return roots;
    }

    @Transactional(rollbackFor = Exception.class)
    public KbCategory create(CategoryReq req) {
        if (req.kbId() == null) {
            throw new BusinessException(400, "kbId 不能为空");
        }
        long tenantId = TenantContext.tenantId();
        long userId = TenantContext.userId();
        baseService.get(req.kbId());
        long parentId = req.parentId() == null ? ROOT : req.parentId();

        KbCategory e = new KbCategory();
        e.setId(idGenerator.nextId());
        e.setTenantId(tenantId);
        e.setKbId(req.kbId());
        e.setParentId(parentId);
        e.setAncestors(ancestorsOf(tenantId, req.kbId(), parentId));
        e.setName(req.name());
        e.setSortOrder(req.sortOrder() == null ? 0 : req.sortOrder());
        e.setCreatedBy(userId);
        e.setUpdatedBy(userId);
        categoryMapper.insert(e);
        return e;
    }

    @Transactional(rollbackFor = Exception.class)
    public KbCategory update(long id, CategoryReq req) {
        long tenantId = TenantContext.tenantId();
        long userId = TenantContext.userId();
        KbCategory node = get(id);
        long newParentId = req.parentId() == null ? node.getParentId() : req.parentId();
        String oldSelfPath = node.getAncestors() + "," + id;

        if (newParentId != node.getParentId()) {
            String newAncestors = ancestorsOf(tenantId, node.getKbId(), newParentId);
            if (newParentId == id || containsId(newAncestors, id)) {
                throw new BusinessException(400, "不能移动到自身或其后代节点下");
            }
            node.setParentId(newParentId);
            node.setAncestors(newAncestors);
        }
        node.setName(req.name());
        node.setSortOrder(req.sortOrder() == null ? node.getSortOrder() : req.sortOrder());
        node.setUpdatedBy(userId);
        categoryMapper.update(node);

        String newSelfPath = node.getAncestors() + "," + id;
        if (!newSelfPath.equals(oldSelfPath)) {
            for (KbCategory d : categoryMapper.selectByKb(tenantId, node.getKbId())) {
                String a = d.getAncestors();
                if (a.equals(oldSelfPath) || a.startsWith(oldSelfPath + ",")) {
                    categoryMapper.updateAncestors(tenantId, d.getId(),
                            newSelfPath + a.substring(oldSelfPath.length()), userId);
                }
            }
        }
        return node;
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(long id) {
        long tenantId = TenantContext.tenantId();
        get(id);
        if (categoryMapper.countChildren(tenantId, id) > 0) {
            throw new BusinessException(409, "存在子分类，禁止删除");
        }
        if (documentMapper.countByCategory(tenantId, id) > 0) {
            throw new BusinessException(409, "分类下存在关联文档，禁止删除");
        }
        categoryMapper.softDelete(tenantId, id, TenantContext.userId());
    }

    public KbCategory get(long id) {
        return Checks.found(categoryMapper.selectById(TenantContext.tenantId(), id), "分类");
    }

    /** 校验父节点存在且同库，返回新节点的祖级路径。 */
    private String ancestorsOf(long tenantId, long kbId, long parentId) {
        if (parentId == ROOT) {
            return "0";
        }
        KbCategory parent = Checks.found(categoryMapper.selectById(tenantId, parentId), "父分类");
        if (!parent.getKbId().equals(kbId)) {
            throw new BusinessException(400, "父分类不属于该知识库");
        }
        return parent.getAncestors() + "," + parent.getId();
    }

    private static boolean containsId(String path, long id) {
        return ("," + path + ",").contains("," + id + ",");
    }
}
