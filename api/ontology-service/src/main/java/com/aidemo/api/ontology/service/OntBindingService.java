package com.aidemo.api.ontology.service;

import com.aidemo.api.ontology.config.OntologyProperties;
import com.aidemo.api.ontology.config.TenantContext;
import com.aidemo.api.ontology.dto.OntologyDtos;
import com.aidemo.api.ontology.dto.OntologyHubDtos;
import com.aidemo.api.ontology.entity.OntAction;
import com.aidemo.api.ontology.entity.OntClass;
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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 本体三绑定（数据绑定 / 知识绑定 / 行动绑定）CRUD 与租户隔离服务。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OntBindingService {

    private static final String STATUS_SYNCED = "SYNCED";
    private static final String TARGET_SKILL = "SKILL";

    private final OntBindingMapper bindingMapper;
    private final OntClassMapper classMapper;
    private final SnowflakeIdGenerator idGenerator;
    private final OntologyProperties properties;

    private static boolean isExplicitReadOnlyAction(String actionCode) {
        if (actionCode == null) {
            return false;
        }
        String lower = actionCode.trim().toLowerCase();
        return lower.startsWith("read_") || lower.startsWith("get_")
                || lower.startsWith("list_") || lower.startsWith("query_");
    }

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
        item.setDriftStatus(STATUS_SYNCED);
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
        item.setDriftStatus(STATUS_SYNCED);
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
        long tenantId = TenantContext.tenantId();
        return enrichClassCodes(tenantId, bindingMapper.listActions(tenantId, classId));
    }

    /**
     * 启用动作清单：Agent 发现层使用，只返回 enabled 动作。
     *
     * <p>管理端 {@link #listActions(Long)} 保持全量语义（含停用动作）不变。
     */
    public List<OntAction> listAvailableActions(Long classId) {
        long tenantId = TenantContext.tenantId();
        return enrichClassCodes(tenantId, bindingMapper.listAvailableActions(tenantId, classId));
    }

    /**
     * 本体类目录：让调用方先发现「有哪些本体类」，再决定查语义上下文或预览对象。
     *
     * <p>同一编码的租户扩展与平台基线按编码去重，租户优先；计数为合并后的启用/总量，
     * 与语义上下文实际可见的绑定保持一致，且全部走批量聚合查询，不做按类 N+1。
     */
    public OntologyHubDtos.ClassCatalogVO classCatalog() {
        long tenantId = TenantContext.tenantId();
        List<OntClass> classes = classMapper.selectAllWithBaseline(tenantId);
        if (classes == null || classes.isEmpty()) {
            return new OntologyHubDtos.ClassCatalogVO(0L, List.of());
        }
        Map<Long, OntBindingMapper.ClassCount> dataCounts = indexByClass(bindingMapper.countDataBindingsByClass(tenantId));
        Map<Long, OntBindingMapper.ClassCount> knowledgeCounts = indexByClass(bindingMapper.countKnowledgeBindingsByClass(tenantId));
        Map<Long, OntBindingMapper.ClassCount> actionCounts = indexByClass(bindingMapper.countActionsByClass(tenantId));

        Map<String, List<OntClass>> grouped = new LinkedHashMap<>();
        for (OntClass item : classes) {
            if (item == null || item.getCode() == null || item.getCode().isBlank()) {
                continue;
            }
            grouped.computeIfAbsent(item.getCode().trim(), key -> new ArrayList<>()).add(item);
        }

        List<OntologyHubDtos.ClassCatalogItem> items = new ArrayList<>(grouped.size());
        for (Map.Entry<String, List<OntClass>> entry : grouped.entrySet()) {
            List<OntClass> group = entry.getValue();
            OntClass primary = group.stream()
                    .filter(c -> c.getTenantId() != null && c.getTenantId() == tenantId)
                    .findFirst()
                    .orElse(group.getFirst());
            long dataEnabled = 0L;
            long knowledgeEnabled = 0L;
            long actionEnabled = 0L;
            long actionTotal = 0L;
            for (OntClass member : group) {
                dataEnabled += enabledOf(dataCounts.get(member.getId()));
                knowledgeEnabled += enabledOf(knowledgeCounts.get(member.getId()));
                OntBindingMapper.ClassCount actionStat = actionCounts.get(member.getId());
                actionEnabled += enabledOf(actionStat);
                actionTotal += totalOf(actionStat);
            }
            // 发现目录只暴露通过审批门禁的类，避免 Agent 选中后调用必失败
            if (!approvalAllowed(primary.getApprovalStatus())) {
                continue;
            }
            items.add(new OntologyHubDtos.ClassCatalogItem(
                    primary.getId(),
                    entry.getKey(),
                    primary.getName(),
                    primary.getApprovalStatus(),
                    Boolean.TRUE.equals(primary.getIsPlatformBase()),
                    dataEnabled,
                    actionEnabled,
                    actionTotal,
                    knowledgeEnabled,
                    dataEnabled > 0));
        }
        return new OntologyHubDtos.ClassCatalogVO(items.size(), items);
    }

    /**
     * 审批门禁判定：允许集合来自配置；门禁开启但未下发配置时按未配置拒绝，避免目录静默清空。
     */
    private boolean approvalAllowed(String approvalStatus) {
        OntologyProperties.Approval gate = properties.getApproval();
        if (!gate.isEnforce()) {
            return true;
        }
        if (!gate.isConfigured()) {
            throw new BusinessException(500,
                    properties.renderMessage(OntologyProperties.MSG_APPROVAL_GATE_UNCONFIGURED));
        }
        return gate.allows(approvalStatus);
    }

    private Map<Long, OntBindingMapper.ClassCount> indexByClass(List<OntBindingMapper.ClassCount> rows) {
        Map<Long, OntBindingMapper.ClassCount> index = new HashMap<>();
        if (rows == null) {
            return index;
        }
        for (OntBindingMapper.ClassCount row : rows) {
            if (row != null && row.getClassId() != null) {
                index.put(row.getClassId(), row);
            }
        }
        return index;
    }

    private static long enabledOf(OntBindingMapper.ClassCount row) {
        return row == null || row.getEnabled() == null ? 0L : row.getEnabled();
    }

    private static long totalOf(OntBindingMapper.ClassCount row) {
        return row == null || row.getTotal() == null ? 0L : row.getTotal();
    }

    private List<OntAction> enrichClassCodes(long tenantId, List<OntAction> actions) {
        if (actions == null || actions.isEmpty()) {
            return actions;
        }
        // 动作清单只带数字 classId，调用方（尤其是模型）会误把它当成 classCode 回传。
        // 这里补上所属本体类编码，让清单本身就是可直接使用的契约。
        Map<Long, String> codeCache = new HashMap<>();
        for (OntAction action : actions) {
            Long ownerId = action.getClassId();
            if (ownerId == null) {
                continue;
            }
            if (!codeCache.containsKey(ownerId)) {
                OntClass owner = classMapper.selectById(tenantId, ownerId);
                if (owner == null) {
                    owner = classMapper.selectById(0L, ownerId);
                }
                codeCache.put(ownerId, owner == null ? null : owner.getCode());
            }
            action.setClassCode(codeCache.get(ownerId));
        }
        return actions;
    }

    @Transactional(rollbackFor = Exception.class)
    public OntAction saveAction(OntologyDtos.ActionReq req) {
        long tenantId = TenantContext.tenantId();
        requireClass(tenantId, req.classId());
        String permCode = req.requiredPermCode() == null ? null : req.requiredPermCode().trim();
        if ((permCode == null || permCode.isEmpty())
                && (Boolean.TRUE.equals(req.requireApproval()) || !isExplicitReadOnlyAction(req.actionCode()))) {
            throw new BusinessException(400, "高危或非只读本体动作必须配置 requiredPermCode");
        }
        if (req.id() != null) {
            return updateExistingAction(tenantId, req);
        }
        OntAction item = new OntAction();
        item.setId(idGenerator.nextId());
        item.setTenantId(tenantId);
        item.setClassId(req.classId());
        item.setActionCode(req.actionCode().trim());
        item.setActionName(req.actionName().trim());
        item.setAliasesJson(req.aliasesJson() != null ? req.aliasesJson() : "[]");
        item.setDescription(req.description().trim());
        item.setTargetType(TARGET_SKILL.equalsIgnoreCase(req.targetType()) ? TARGET_SKILL : "TOOL");
        item.setTargetCode(req.targetCode().trim());
        item.setTargetService(req.targetService() != null ? req.targetService().trim() : null);
        item.setHttpMethod(req.httpMethod() != null && !req.httpMethod().isBlank() ? req.httpMethod().trim().toUpperCase() : "POST");
        item.setEndpointPath(req.endpointPath() != null ? req.endpointPath().trim() : null);
        item.setParamMappingJson(req.paramMappingJson());
        item.setRequiredPermCode(req.requiredPermCode());
        item.setRequireApproval(Boolean.TRUE.equals(req.requireApproval()));
        item.setRiskLevel(normalizeRiskLevel(req.riskLevel()));
        item.setRequiresConfirmation(Boolean.TRUE.equals(req.requiresConfirmation()));
        item.setConfusableWith(req.confusableWith());
        item.setRequiredSlots(req.requiredSlots());
        item.setDriftStatus(STATUS_SYNCED);
        item.setEnabled(req.enabled() == null || req.enabled());
        bindingMapper.insertAction(item);
        log.info("新增本体行动绑定: tenantId={}, classId={}, actionCode={}",
                tenantId, req.classId(), item.getActionCode());
        return bindingMapper.findAction(tenantId, item.getId());
    }

    private OntAction updateExistingAction(long tenantId, OntologyDtos.ActionReq req) {
        OntAction existing = bindingMapper.findAction(tenantId, req.id());
        if (existing == null) {
            throw new BusinessException(404, "行动绑定不存在");
        }
        existing.setActionName(req.actionName().trim());
        existing.setAliasesJson(req.aliasesJson() != null ? req.aliasesJson() : "[]");
        existing.setDescription(req.description().trim());
        existing.setTargetType(TARGET_SKILL.equalsIgnoreCase(req.targetType()) ? TARGET_SKILL : "TOOL");
        existing.setTargetCode(req.targetCode().trim());
        if (req.targetService() != null) {
            existing.setTargetService(req.targetService().trim());
        }
        if (req.httpMethod() != null && !req.httpMethod().isBlank()) {
            existing.setHttpMethod(req.httpMethod().trim().toUpperCase());
        }
        if (req.endpointPath() != null) {
            existing.setEndpointPath(req.endpointPath().trim());
        }
        existing.setParamMappingJson(req.paramMappingJson());
        existing.setRequiredPermCode(req.requiredPermCode());
        existing.setRequireApproval(Boolean.TRUE.equals(req.requireApproval()));
        existing.setRiskLevel(normalizeRiskLevel(req.riskLevel()));
        existing.setRequiresConfirmation(Boolean.TRUE.equals(req.requiresConfirmation()));
        existing.setConfusableWith(req.confusableWith());
        existing.setRequiredSlots(req.requiredSlots());
        existing.setEnabled(req.enabled() == null || req.enabled());
        bindingMapper.updateAction(existing);
        return bindingMapper.findAction(tenantId, existing.getId());
    }

    private String normalizeRiskLevel(String riskLevel) {
        if (riskLevel == null || riskLevel.isBlank()) {
            return "LOW";
        }
        String upper = riskLevel.trim().toUpperCase();
        return ("HIGH".equals(upper) || "MEDIUM".equals(upper)) ? upper : "LOW";
    }

    public void deleteAction(long id) {
        if (bindingMapper.deleteAction(TenantContext.tenantId(), id) == 0) {
            throw new BusinessException(404, "行动绑定不存在");
        }
    }
}
