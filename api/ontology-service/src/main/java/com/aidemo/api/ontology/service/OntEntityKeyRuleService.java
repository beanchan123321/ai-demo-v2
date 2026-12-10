package com.aidemo.api.ontology.service;

import com.aidemo.api.ontology.config.TenantContext;
import com.aidemo.api.ontology.dto.EntityBindingDtos;
import com.aidemo.api.ontology.entity.OntClass;
import com.aidemo.api.ontology.entity.OntDataBinding;
import com.aidemo.api.ontology.entity.OntEntityKeyRule;
import com.aidemo.api.ontology.mapper.OntBindingMapper;
import com.aidemo.api.ontology.mapper.OntClassMapper;
import com.aidemo.api.ontology.mapper.OntEntityKeyRuleMapper;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * KnowledgeEntityBinding：实体主键抽取规则维护与实体绑定视图装配。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OntEntityKeyRuleService {

    private static final String SENSITIVITY_LOW = "LOW";

    private final OntEntityKeyRuleMapper ruleMapper;
    private final OntBindingMapper bindingMapper;
    private final OntClassMapper classMapper;
    private final SnowflakeIdGenerator idGenerator;
    private final ObjectMapper objectMapper;

    @Transactional(rollbackFor = Exception.class)
    public OntEntityKeyRule save(EntityBindingDtos.SaveEntityKeyRuleReq req) {
        long tenantId = TenantContext.tenantId();
        if (classMapper.selectById(tenantId, req.classId()) == null) {
            throw new BusinessException(404, "关联本体类不存在或无权访问");
        }
        if (EntityBindingDtos.STRATEGY_METADATA.equals(req.idStrategy())
                && (req.metadataField() == null || req.metadataField().isBlank())) {
            throw new BusinessException(400, "METADATA 策略必须指定 metadataField");
        }
        String sensitivity = req.sensitivity() == null ? SENSITIVITY_LOW : req.sensitivity();
        boolean enabled = req.enabled() == null || req.enabled();
        OntEntityKeyRule existing = ruleMapper.findByClass(tenantId, req.classId());
        if (existing != null) {
            existing.setIdStrategy(req.idStrategy());
            existing.setMetadataField(trimToNull(req.metadataField()));
            existing.setSensitivity(sensitivity);
            existing.setEnabled(enabled);
            ruleMapper.update(existing);
            return ruleMapper.findByClass(tenantId, req.classId());
        }
        OntEntityKeyRule item = new OntEntityKeyRule();
        item.setId(idGenerator.nextId());
        item.setTenantId(tenantId);
        item.setClassId(req.classId());
        item.setIdStrategy(req.idStrategy());
        item.setMetadataField(trimToNull(req.metadataField()));
        item.setSensitivity(sensitivity);
        item.setEnabled(enabled);
        ruleMapper.insert(item);
        log.info("保存实体主键规则: tenantId={}, classId={}, strategy={}", tenantId, req.classId(), req.idStrategy());
        return ruleMapper.findByClass(tenantId, req.classId());
    }

    /**
     * 按本体类编码装配实体绑定视图；未配置规则或未启用数据绑定时返回 404，由调用方显式提示"未配置实体绑定"。
     */
    public EntityBindingDtos.EntityBindingVO getEntityBinding(String classCode) {
        long tenantId = TenantContext.tenantId();
        List<OntClass> classes = classMapper.selectByCodeWithBaseline(tenantId, classCode);
        if (classes == null || classes.isEmpty()) {
            throw new BusinessException(404, "本体类不存在: " + classCode);
        }
        OntClass clazz = classes.get(0);
        OntEntityKeyRule rule = ruleMapper.findByClass(tenantId, clazz.getId());
        if (rule == null || !Boolean.TRUE.equals(rule.getEnabled())) {
            throw new BusinessException(404, "未配置实体绑定: " + classCode);
        }
        OntDataBinding binding = bindingMapper.listDataBindings(tenantId, clazz.getId()).stream()
                .filter(b -> Boolean.TRUE.equals(b.getEnabled()))
                .findFirst()
                .orElseThrow(() -> new BusinessException(404, "未配置数据绑定: " + classCode));
        return new EntityBindingDtos.EntityBindingVO(clazz.getCode(), clazz.getId(), rule.getIdStrategy(),
                rule.getMetadataField(), rule.getSensitivity(), binding.getDatasetOrTable(),
                binding.getPrimaryKeyField(), binding.getDisplayField(), binding.getRowScopeField(),
                parseMaskCodes(binding.getMaskRuleCodesJson()));
    }

    private List<String> parseMaskCodes(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() { });
        } catch (Exception ex) {
            log.warn("脱敏规则JSON解析失败，按无规则处理: {}", ex.getMessage());
            return List.of();
        }
    }

    private static String trimToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
