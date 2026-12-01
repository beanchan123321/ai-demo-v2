package com.aidemo.api.kb.ontology.service;

import com.aidemo.api.kb.common.Checks;
import com.aidemo.api.kb.common.approval.ApprovalStatus;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.ontology.dto.ClassReq;
import com.aidemo.api.kb.ontology.entity.OntClass;
import com.aidemo.api.kb.ontology.mapper.OntClassMapper;
import com.aidemo.api.kb.ontology.mapper.OntPropertyMapper;
import com.aidemo.api.kb.ontology.mapper.OntRelationMapper;
import com.aidemo.api.kb.ontology.vo.ClassNode;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
public class OntClassService {

    private static final long ROOT = 0L;
    private static final int MAX_DEPTH = 64;

    private final OntClassMapper classMapper;
    private final OntPropertyMapper propertyMapper;
    private final OntRelationMapper relationMapper;
    private final SnowflakeIdGenerator idGenerator;

    public OntClassService(OntClassMapper classMapper, OntPropertyMapper propertyMapper,
                           OntRelationMapper relationMapper, SnowflakeIdGenerator idGenerator) {
        this.classMapper = classMapper;
        this.propertyMapper = propertyMapper;
        this.relationMapper = relationMapper;
        this.idGenerator = idGenerator;
    }

    @Transactional(rollbackFor = Exception.class)
    public OntClass create(ClassReq req) {
        if (req.code() == null || req.code().isBlank()) {
            throw new BusinessException(400, "code 不能为空");
        }
        long tenantId = TenantContext.tenantId();
        long userId = TenantContext.userId();
        long parentId = req.parentId() == null ? ROOT : req.parentId();
        if (parentId != ROOT) {
            Checks.found(classMapper.selectById(tenantId, parentId), "父本体类");
        }
        OntClass e = new OntClass();
        e.setId(idGenerator.nextId());
        e.setTenantId(tenantId);
        e.setParentId(parentId);
        e.setCode(req.code());
        e.setName(req.name());
        e.setVersion(1);
        e.setApprovalStatus(ApprovalStatus.DRAFT.name());
        e.setCreatedBy(userId);
        e.setUpdatedBy(userId);
        classMapper.insert(e);
        log.info("新增本体类: tenantId={}, classId={}, code={}, parentId={}", tenantId, e.getId(), e.getCode(), parentId);
        return e;
    }

    /** 仅 DRAFT/REJECTED 可改；成功后 version + 1。 */
    @Transactional(rollbackFor = Exception.class)
    public OntClass update(long id, ClassReq req) {
        long tenantId = TenantContext.tenantId();
        OntClass e = requireEditable(id);
        long newParentId = req.parentId() == null ? e.getParentId() : req.parentId();
        if (newParentId != e.getParentId()) {
            assertNoCycle(tenantId, id, newParentId);
            e.setParentId(newParentId);
        }
        e.setName(req.name());
        e.setUpdatedBy(TenantContext.userId());
        classMapper.update(e);
        e.setVersion(e.getVersion() + 1);
        return e;
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(long id) {
        long tenantId = TenantContext.tenantId();
        long userId = TenantContext.userId();
        requireEditable(id);
        if (classMapper.countChildren(tenantId, id) > 0) {
            throw new BusinessException(409, "存在子本体类，禁止删除");
        }
        if (relationMapper.countByClass(tenantId, id) > 0) {
            throw new BusinessException(409, "存在引用该类的关系，禁止删除");
        }
        propertyMapper.softDeleteByClass(tenantId, id, userId);
        classMapper.softDelete(tenantId, id, userId);
    }

    public OntClass get(long id) {
        return Checks.found(classMapper.selectById(TenantContext.tenantId(), id), "本体类");
    }

    /** 取类并要求其处于可编辑状态（属性/关系变更共用）。 */
    public OntClass requireEditable(long id) {
        OntClass e = get(id);
        ApprovalStatus.of(e.getApprovalStatus()).assertEditable();
        return e;
    }

    public List<ClassNode> tree() {
        return buildTree(classMapper.selectAll(TenantContext.tenantId()));
    }

    static List<ClassNode> buildTree(List<OntClass> all) {
        Map<Long, ClassNode> nodes = new LinkedHashMap<>();
        for (OntClass c : all) {
            nodes.put(c.getId(), ClassNode.of(c.getId(), c.getParentId(), c.getCode(), c.getName(),
                    c.getVersion(), c.getApprovalStatus()));
        }
        List<ClassNode> roots = new ArrayList<>();
        for (ClassNode n : nodes.values()) {
            ClassNode parent = nodes.get(n.parentId());
            if (parent == null) {
                roots.add(n);
            } else {
                parent.children().add(n);
            }
        }
        return roots;
    }

    /** 沿新父节点向上走父链，遇到自身即成环。 */
    private void assertNoCycle(long tenantId, long id, long newParentId) {
        long cursor = newParentId;
        Map<Long, Boolean> seen = new HashMap<>();
        for (int depth = 0; cursor != ROOT && depth < MAX_DEPTH; depth++) {
            if (cursor == id) {
                throw new BusinessException(400, "不能将本体类移动到自身或其后代之下");
            }
            if (seen.put(cursor, Boolean.TRUE) != null) {
                break;
            }
            OntClass parent = Checks.found(classMapper.selectById(tenantId, cursor), "父本体类");
            cursor = parent.getParentId();
        }
    }
}
