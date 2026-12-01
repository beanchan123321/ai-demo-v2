package com.aidemo.api.kb.ontology.service;

import com.aidemo.api.kb.common.Checks;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.ontology.dto.RelationReq;
import com.aidemo.api.kb.ontology.entity.OntRelation;
import com.aidemo.api.kb.ontology.mapper.OntRelationMapper;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** 关系归属于源 Class：仅源 Class 处于 DRAFT/REJECTED 时可增删改；源/目标 Class 必须存在且同租户。 */
@Slf4j
@Service
public class OntRelationService {

    private final OntRelationMapper relationMapper;
    private final OntClassService classService;
    private final SnowflakeIdGenerator idGenerator;

    public OntRelationService(OntRelationMapper relationMapper, OntClassService classService,
                              SnowflakeIdGenerator idGenerator) {
        this.relationMapper = relationMapper;
        this.classService = classService;
        this.idGenerator = idGenerator;
    }

    @Transactional(rollbackFor = Exception.class)
    public OntRelation create(RelationReq req) {
        if (req.code() == null || req.code().isBlank()) {
            throw new BusinessException(400, "code 不能为空");
        }
        classService.requireEditable(req.sourceClassId());
        classService.get(req.targetClassId());
        long userId = TenantContext.userId();
        OntRelation e = new OntRelation();
        e.setId(idGenerator.nextId());
        e.setTenantId(TenantContext.tenantId());
        e.setSourceClassId(req.sourceClassId());
        e.setTargetClassId(req.targetClassId());
        e.setCode(req.code());
        e.setName(req.name());
        e.setCreatedBy(userId);
        e.setUpdatedBy(userId);
        relationMapper.insert(e);
        log.info("新增本体关系: tenantId={}, relationId={}, code={}, source={}, target={}",
                e.getTenantId(), e.getId(), e.getCode(), e.getSourceClassId(), e.getTargetClassId());
        return e;
    }

    @Transactional(rollbackFor = Exception.class)
    public OntRelation update(long id, RelationReq req) {
        OntRelation e = get(id);
        classService.requireEditable(e.getSourceClassId());
        classService.get(req.targetClassId());
        e.setTargetClassId(req.targetClassId());
        if (req.code() != null && !req.code().isBlank()) {
            e.setCode(req.code());
        }
        e.setName(req.name());
        e.setUpdatedBy(TenantContext.userId());
        relationMapper.update(e);
        return e;
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(long id) {
        OntRelation e = get(id);
        classService.requireEditable(e.getSourceClassId());
        relationMapper.softDelete(TenantContext.tenantId(), id, TenantContext.userId());
    }

    public List<OntRelation> list(Long classId) {
        return relationMapper.selectByClass(TenantContext.tenantId(), classId);
    }

    private OntRelation get(long id) {
        return Checks.found(relationMapper.selectById(TenantContext.tenantId(), id), "本体关系");
    }
}
