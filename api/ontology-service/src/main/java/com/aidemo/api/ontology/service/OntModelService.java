package com.aidemo.api.ontology.service;

import com.aidemo.api.ontology.config.TenantContext;
import com.aidemo.api.ontology.config.OntologyProperties;
import com.aidemo.api.ontology.dto.OntologyDtos;
import com.aidemo.api.ontology.entity.OntClass;
import com.aidemo.api.ontology.entity.OntProperty;
import com.aidemo.api.ontology.entity.OntRelation;
import com.aidemo.api.ontology.mapper.OntClassMapper;
import com.aidemo.api.ontology.mapper.OntPropertyMapper;
import com.aidemo.api.ontology.mapper.OntRelationMapper;
import com.aidemo.api.ontology.vo.ClassNode;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class OntModelService {

    private static final String KIND_METRIC = "METRIC";

    private final OntClassMapper classMapper;
    private final OntPropertyMapper propertyMapper;
    private final OntRelationMapper relationMapper;
    private final SnowflakeIdGenerator idGenerator;
    private final OntologyProperties properties;
    private final OntologyCacheService cacheService;

    // ---- Class ----
    public List<ClassNode> classTree() {
        long tenantId = TenantContext.tenantId();
        List<OntClass> all = classMapper.selectAll(tenantId);
        Map<Long, ClassNode> map = new LinkedHashMap<>();
        all.forEach(c -> map.put(c.getId(), ClassNode.of(
                c.getId(), c.getParentId(), c.getCode(), c.getName(),
                c.getVersion(), c.getApprovalStatus(), c.getAliasesJson(), c.getIsPlatformBase())));
        List<ClassNode> roots = new ArrayList<>();
        for (ClassNode node : map.values()) {
            ClassNode parent = node.parentId() != null && node.parentId() > 0 ? map.get(node.parentId()) : null;
            if (parent != null) {
                parent.children().add(node);
            } else {
                roots.add(node);
            }
        }
        return roots;
    }

    public OntClass getClass(long id) {
        OntClass c = classMapper.selectById(TenantContext.tenantId(), id);
        if (c == null) {
            throw new BusinessException(404, "本体类不存在");
        }
        return c;
    }

    @Transactional(rollbackFor = Exception.class)
    public OntClass createClass(OntologyDtos.ClassReq req) {
        long tenantId = TenantContext.tenantId();
        long userId = TenantContext.userId();
        long parentId = req.parentId() == null ? 0L : req.parentId();
        if (parentId > 0) {
            getClass(parentId);
        }
        OntClass e = new OntClass();
        e.setId(idGenerator.nextId());
        e.setTenantId(tenantId);
        e.setParentId(parentId);
        e.setCode(req.code().trim());
        e.setName(req.name().trim());
        e.setVersion(1);
        e.setApprovalStatus(initialApprovalStatus());
        e.setAliasesJson(req.aliasesJson() != null ? req.aliasesJson() : "[]");
        e.setIsPlatformBase(Boolean.TRUE.equals(req.isPlatformBase()));
        e.setCreatedBy(userId);
        e.setUpdatedBy(userId);
        classMapper.insert(e);
        log.info("创建本体类: tenantId={}, id={}, code={}", tenantId, e.getId(), e.getCode());
        return classMapper.selectById(tenantId, e.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public OntClass updateClass(OntologyDtos.ClassReq req) {
        if (req.id() == null) {
            throw new BusinessException(400, "id 不能为空");
        }
        long tenantId = TenantContext.tenantId();
        OntClass existing = getClass(req.id());
        existing.setParentId(req.parentId() == null ? 0L : req.parentId());
        existing.setName(req.name().trim());
        existing.setAliasesJson(req.aliasesJson() != null ? req.aliasesJson() : "[]");
        existing.setIsPlatformBase(Boolean.TRUE.equals(req.isPlatformBase()));
        existing.setUpdatedBy(TenantContext.userId());
        boolean approvalChanged = false;
        if (req.approvalStatus() != null && !req.approvalStatus().isBlank()) {
            String target = req.approvalStatus().trim().toUpperCase(Locale.ROOT);
            if (!properties.getApproval().isKnownStatus(target)) {
                throw new BusinessException(400, message(OntologyProperties.MSG_APPROVAL_STATUS_INVALID,
                        "status", req.approvalStatus()));
            }
            approvalChanged = !target.equalsIgnoreCase(existing.getApprovalStatus());
            existing.setApprovalStatus(target);
        }
        classMapper.update(existing);
        if (approvalChanged) {
            // 审批状态参与运行时门禁，变更后必须失效语义上下文缓存
            cacheService.evict(tenantId, existing.getCode());
        }
        return classMapper.selectById(tenantId, existing.getId());
    }

    public void deleteClass(long id) {
        if (classMapper.softDelete(TenantContext.tenantId(), id, TenantContext.userId()) == 0) {
            throw new BusinessException(404, "本体类不存在");
        }
    }

    /** 按配置的消息键渲染文案；渲染与缺失告警统一由 {@link OntologyProperties} 承担。 */
    private String message(String key, String... kv) {
        return properties.renderMessage(key, kv);
    }

    /**
     * 新建类的初始审批状态来自配置（{@code ontology.approval.initial-status}），Java 侧不写死业务状态。
     *
     * <p>缺失或不在允许状态集合内时直接拒绝创建，避免产生一个无法判定门禁的本体类。
     */
    private String initialApprovalStatus() {
        String configured = properties.getApproval().getInitialStatus();
        if (!properties.getApproval().isKnownStatus(configured)) {
            throw new BusinessException(500, message(OntologyProperties.MSG_APPROVAL_INITIAL_STATUS_MISSING,
                    "status", configured == null || configured.isBlank() ? "-" : configured));
        }
        return configured.trim().toUpperCase(Locale.ROOT);
    }

    // ---- Property ----
    public List<OntProperty> listProperties(long classId) {
        getClass(classId);
        return propertyMapper.selectByClass(TenantContext.tenantId(), classId);
    }

    @Transactional(rollbackFor = Exception.class)
    public OntProperty createProperty(OntologyDtos.PropertyReq req) {
        long tenantId = TenantContext.tenantId();
        getClass(req.classId());
        OntProperty p = new OntProperty();
        p.setId(idGenerator.nextId());
        p.setTenantId(tenantId);
        p.setClassId(req.classId());
        p.setCode(req.code().trim());
        p.setName(req.name().trim());
        p.setDataType(req.dataType().trim());
        p.setIsRequired(Boolean.TRUE.equals(req.isRequired()));
        p.setAliasesJson(req.aliasesJson() != null ? req.aliasesJson() : "[]");
        p.setPropertyKind(KIND_METRIC.equalsIgnoreCase(req.propertyKind()) ? KIND_METRIC : "ATTRIBUTE");
        p.setMetricFormula(req.metricFormula());
        p.setCreatedBy(TenantContext.userId());
        p.setUpdatedBy(TenantContext.userId());
        propertyMapper.insert(p);
        log.info("创建本体属性: tenantId={}, classId={}, code={}", tenantId, req.classId(), p.getCode());
        return propertyMapper.selectById(tenantId, p.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public OntProperty updateProperty(OntologyDtos.PropertyReq req) {
        if (req.id() == null) {
            throw new BusinessException(400, "id 不能为空");
        }
        long tenantId = TenantContext.tenantId();
        OntProperty existing = propertyMapper.selectById(tenantId, req.id());
        if (existing == null) {
            throw new BusinessException(404, "本体属性不存在");
        }
        existing.setName(req.name().trim());
        existing.setDataType(req.dataType().trim());
        existing.setIsRequired(Boolean.TRUE.equals(req.isRequired()));
        existing.setAliasesJson(req.aliasesJson() != null ? req.aliasesJson() : "[]");
        existing.setPropertyKind(KIND_METRIC.equalsIgnoreCase(req.propertyKind()) ? KIND_METRIC : "ATTRIBUTE");
        existing.setMetricFormula(req.metricFormula());
        existing.setUpdatedBy(TenantContext.userId());
        propertyMapper.update(existing);
        return propertyMapper.selectById(tenantId, existing.getId());
    }

    public void deleteProperty(long id) {
        if (propertyMapper.softDelete(TenantContext.tenantId(), id, TenantContext.userId()) == 0) {
            throw new BusinessException(404, "本体属性不存在");
        }
    }

    // ---- Relation ----
    public List<OntRelation> listRelations(Long classId) {
        return relationMapper.selectAll(TenantContext.tenantId(), classId);
    }

    @Transactional(rollbackFor = Exception.class)
    public OntRelation createRelation(OntologyDtos.RelationReq req) {
        long tenantId = TenantContext.tenantId();
        getClass(req.sourceClassId());
        getClass(req.targetClassId());
        OntRelation r = new OntRelation();
        r.setId(idGenerator.nextId());
        r.setTenantId(tenantId);
        r.setSourceClassId(req.sourceClassId());
        r.setTargetClassId(req.targetClassId());
        r.setCode(req.code().trim());
        r.setName(req.name().trim());
        r.setAliasesJson(req.aliasesJson() != null ? req.aliasesJson() : "[]");
        r.setCreatedBy(TenantContext.userId());
        r.setUpdatedBy(TenantContext.userId());
        relationMapper.insert(r);
        return relationMapper.selectById(tenantId, r.getId());
    }

    public void deleteRelation(long id) {
        if (relationMapper.softDelete(TenantContext.tenantId(), id, TenantContext.userId()) == 0) {
            throw new BusinessException(404, "本体关系不存在");
        }
    }
}
