package com.aidemo.api.ontology.service;

import com.aidemo.api.ontology.config.TenantContext;
import com.aidemo.api.ontology.dto.OntologyDtos;
import com.aidemo.api.ontology.entity.OntAction;
import com.aidemo.api.ontology.entity.OntDataBinding;
import com.aidemo.api.ontology.entity.OntKnowledgeBinding;
import com.aidemo.api.ontology.mapper.OntBindingMapper;
import com.aidemo.api.ontology.mapper.OntClassMapper;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

/**
 * 本体三绑定（数据绑定 / 知识绑定 / 行动绑定）CRUD 与租户隔离服务。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OntBindingService {

    private final OntBindingMapper bindingMapper;
    private final OntClassMapper classMapper;
    private final SnowflakeIdGenerator idGenerator;

    private void requireClass(long tenantId, long classId) {
        if (classMapper.selectById(tenantId, classId) == null) {
            throw new BusinessException(404, "关联本体类不存在或无权访问");
        }
    }

    // ---- Data Binding ----
    public List<OntDataBinding> listDataBindings(Long classId) {
        return bindingMapper.listDataBindings(TenantContext.tenantId(), classId);
    }

    @Transactional(rollbackFor = Exception.class)
    public OntDataBinding saveDataBinding(OntologyDtos.DataBindingReq req) {
        long tenantId = TenantContext.tenantId();
        requireClass(tenantId, req.classId());
        if (req.id() != null) {
            OntDataBinding existing = bindingMapper.findDataBinding(tenantId, req.id());
            if (existing == null) {
                throw new BusinessException(404, "数据绑定不存在");
            }
            existing.setSourceService(req.sourceService().trim());
            existing.setDatasetOrTable(req.datasetOrTable().trim());
            existing.setPrimaryKeyField(req.primaryKeyField().trim());
            existing.setDisplayField(req.displayField().trim());
            existing.setFieldMappingJson(req.fieldMappingJson());
            existing.setRowScopeField(req.rowScopeField());
            existing.setMaskRuleCodesJson(req.maskRuleCodesJson() != null ? req.maskRuleCodesJson() : "[]");
            existing.setEnabled(req.enabled() == null || req.enabled());
            bindingMapper.updateDataBinding(existing);
            return bindingMapper.findDataBinding(tenantId, existing.getId());
        }
        OntDataBinding item = new OntDataBinding();
        item.setId(idGenerator.nextId());
        item.setTenantId(tenantId);
        item.setClassId(req.classId());
        item.setSourceService(req.sourceService().trim());
        item.setDatasetOrTable(req.datasetOrTable().trim());
        item.setPrimaryKeyField(req.primaryKeyField().trim());
        item.setDisplayField(req.displayField().trim());
        item.setFieldMappingJson(req.fieldMappingJson());
        item.setRowScopeField(req.rowScopeField());
        item.setMaskRuleCodesJson(req.maskRuleCodesJson() != null ? req.maskRuleCodesJson() : "[]");
        item.setDriftStatus("SYNCED");
        item.setEnabled(req.enabled() == null || req.enabled());
        bindingMapper.insertDataBinding(item);
        log.info("新增本体数据绑定: tenantId={}, classId={}, table={}", tenantId, req.classId(), item.getDatasetOrTable());
        return bindingMapper.findDataBinding(tenantId, item.getId());
    }

    public void deleteDataBinding(long id) {
        if (bindingMapper.deleteDataBinding(TenantContext.tenantId(), id) == 0) {
            throw new BusinessException(404, "数据绑定不存在");
        }
    }

    // ---- Knowledge Binding ----
    public List<OntKnowledgeBinding> listKnowledgeBindings(Long classId) {
        return bindingMapper.listKnowledgeBindings(TenantContext.tenantId(), classId);
    }

    @Transactional(rollbackFor = Exception.class)
    public OntKnowledgeBinding saveKnowledgeBinding(OntologyDtos.KnowledgeBindingReq req) {
        long tenantId = TenantContext.tenantId();
        requireClass(tenantId, req.classId());
        if (req.id() != null) {
            OntKnowledgeBinding existing = bindingMapper.findKnowledgeBinding(tenantId, req.id());
            if (existing == null) {
                throw new BusinessException(404, "知识绑定不存在");
            }
            existing.setTargetType(req.targetType().trim());
            existing.setTargetId(req.targetId());
            existing.setBindingWeight(req.bindingWeight() != null ? req.bindingWeight() : BigDecimal.ONE);
            existing.setEnabled(req.enabled() == null || req.enabled());
            bindingMapper.updateKnowledgeBinding(existing);
            return bindingMapper.findKnowledgeBinding(tenantId, existing.getId());
        }
        OntKnowledgeBinding item = new OntKnowledgeBinding();
        item.setId(idGenerator.nextId());
        item.setTenantId(tenantId);
        item.setClassId(req.classId());
        item.setTargetType(req.targetType().trim());
        item.setTargetId(req.targetId());
        item.setBindingWeight(req.bindingWeight() != null ? req.bindingWeight() : BigDecimal.ONE);
        item.setDriftStatus("SYNCED");
        item.setEnabled(req.enabled() == null || req.enabled());
        bindingMapper.insertKnowledgeBinding(item);
        log.info("新增本体知识绑定: tenantId={}, classId={}, targetType={}, targetId={}",
                tenantId, req.classId(), item.getTargetType(), item.getTargetId());
        return bindingMapper.findKnowledgeBinding(tenantId, item.getId());
    }

    public void deleteKnowledgeBinding(long id) {
        if (bindingMapper.deleteKnowledgeBinding(TenantContext.tenantId(), id) == 0) {
            throw new BusinessException(404, "知识绑定不存在");
        }
    }

    // ---- Action Binding ----
    public List<OntAction> listActions(Long classId) {
        return bindingMapper.listActions(TenantContext.tenantId(), classId);
    }

    @Transactional(rollbackFor = Exception.class)
    public OntAction saveAction(OntologyDtos.ActionReq req) {
        long tenantId = TenantContext.tenantId();
        requireClass(tenantId, req.classId());
        if (req.id() != null) {
            OntAction existing = bindingMapper.findAction(tenantId, req.id());
            if (existing == null) {
                throw new BusinessException(404, "行动绑定不存在");
            }
            existing.setActionName(req.actionName().trim());
            existing.setAliasesJson(req.aliasesJson() != null ? req.aliasesJson() : "[]");
            existing.setDescription(req.description().trim());
            existing.setTargetType("SKILL".equalsIgnoreCase(req.targetType()) ? "SKILL" : "TOOL");
            existing.setTargetCode(req.targetCode().trim());
            existing.setParamMappingJson(req.paramMappingJson());
            existing.setRequiredPermCode(req.requiredPermCode());
            existing.setRequireApproval(Boolean.TRUE.equals(req.requireApproval()));
            existing.setEnabled(req.enabled() == null || req.enabled());
            bindingMapper.updateAction(existing);
            return bindingMapper.findAction(tenantId, existing.getId());
        }
        OntAction item = new OntAction();
        item.setId(idGenerator.nextId());
        item.setTenantId(tenantId);
        item.setClassId(req.classId());
        item.setActionCode(req.actionCode().trim());
        item.setActionName(req.actionName().trim());
        item.setAliasesJson(req.aliasesJson() != null ? req.aliasesJson() : "[]");
        item.setDescription(req.description().trim());
        item.setTargetType("SKILL".equalsIgnoreCase(req.targetType()) ? "SKILL" : "TOOL");
        item.setTargetCode(req.targetCode().trim());
        item.setParamMappingJson(req.paramMappingJson());
        item.setRequiredPermCode(req.requiredPermCode());
        item.setRequireApproval(Boolean.TRUE.equals(req.requireApproval()));
        item.setDriftStatus("SYNCED");
        item.setEnabled(req.enabled() == null || req.enabled());
        bindingMapper.insertAction(item);
        log.info("新增本体行动绑定: tenantId={}, classId={}, actionCode={}",
                tenantId, req.classId(), item.getActionCode());
        return bindingMapper.findAction(tenantId, item.getId());
    }

    public void deleteAction(long id) {
        if (bindingMapper.deleteAction(TenantContext.tenantId(), id) == 0) {
            throw new BusinessException(404, "行动绑定不存在");
        }
    }
}
