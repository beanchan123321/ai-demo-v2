package com.aidemo.api.kb.ontology.service;

import com.aidemo.api.kb.common.Checks;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.ontology.dto.PropertyReq;
import com.aidemo.api.kb.ontology.entity.OntDataType;
import com.aidemo.api.kb.ontology.entity.OntProperty;
import com.aidemo.api.kb.ontology.mapper.OntPropertyMapper;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** 属性随所属 Class 的审批状态：仅 DRAFT/REJECTED 的 Class 可增删改属性。 */
@Slf4j
@Service
public class OntPropertyService {

    private final OntPropertyMapper propertyMapper;
    private final OntClassService classService;
    private final SnowflakeIdGenerator idGenerator;

    public OntPropertyService(OntPropertyMapper propertyMapper, OntClassService classService,
                              SnowflakeIdGenerator idGenerator) {
        this.propertyMapper = propertyMapper;
        this.classService = classService;
        this.idGenerator = idGenerator;
    }

    @Transactional(rollbackFor = Exception.class)
    public OntProperty create(long classId, PropertyReq req) {
        if (req.code() == null || req.code().isBlank()) {
            throw new BusinessException(400, "code 不能为空");
        }
        classService.requireEditable(classId);
        long userId = TenantContext.userId();
        OntProperty e = new OntProperty();
        e.setId(idGenerator.nextId());
        e.setTenantId(TenantContext.tenantId());
        e.setClassId(classId);
        e.setCode(req.code());
        fill(e, req);
        e.setCreatedBy(userId);
        e.setUpdatedBy(userId);
        propertyMapper.insert(e);
        log.info("新增本体属性: tenantId={}, classId={}, propId={}, code={}", e.getTenantId(), classId, e.getId(), e.getCode());
        return e;
    }

    @Transactional(rollbackFor = Exception.class)
    public OntProperty update(long id, PropertyReq req) {
        OntProperty e = get(id);
        classService.requireEditable(e.getClassId());
        fill(e, req);
        e.setUpdatedBy(TenantContext.userId());
        propertyMapper.update(e);
        return e;
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(long id) {
        OntProperty e = get(id);
        classService.requireEditable(e.getClassId());
        propertyMapper.softDelete(TenantContext.tenantId(), id, TenantContext.userId());
    }

    public List<OntProperty> list(long classId) {
        classService.get(classId);
        return propertyMapper.selectByClass(TenantContext.tenantId(), classId);
    }

    private OntProperty get(long id) {
        return Checks.found(propertyMapper.selectById(TenantContext.tenantId(), id), "本体属性");
    }

    private static void fill(OntProperty e, PropertyReq req) {
        e.setName(req.name());
        e.setDataType(OntDataType.of(req.dataType()).name());
        e.setIsRequired(Boolean.TRUE.equals(req.isRequired()));
    }
}
