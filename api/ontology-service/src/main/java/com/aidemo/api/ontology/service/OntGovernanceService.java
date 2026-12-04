package com.aidemo.api.ontology.service;

import com.aidemo.api.ontology.client.OntologyDownstreamClient;
import com.aidemo.api.ontology.config.OntologyProperties;
import com.aidemo.api.ontology.config.TenantContext;
import com.aidemo.api.ontology.dto.OntologyHubDtos;
import com.aidemo.api.ontology.entity.OntAction;
import com.aidemo.api.ontology.entity.OntClass;
import com.aidemo.api.ontology.entity.OntDataBinding;
import com.aidemo.api.ontology.entity.OntKnowledgeBinding;
import com.aidemo.api.ontology.entity.OntProperty;
import com.aidemo.api.ontology.entity.OntRelation;
import com.aidemo.api.ontology.entity.OntVersionSnapshot;
import com.aidemo.api.ontology.mapper.OntBindingMapper;
import com.aidemo.api.ontology.mapper.OntClassMapper;
import com.aidemo.api.ontology.mapper.OntPropertyMapper;
import com.aidemo.api.ontology.mapper.OntRelationMapper;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 3.5 本体治理四件套：漂移检测、影响面分析、反向生成草稿、版本快照发布与回滚。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OntGovernanceService {

    private static final String STATUS_UNKNOWN = "UNKNOWN";
    private static final String STATUS_DRIFTED = "DRIFTED";
    private static final String STATUS_SYNCED = "SYNCED";
    private static final String KIND_KNOWLEDGE = "KNOWLEDGE";
    private static final String KIND_ACTION = "ACTION";

    private final OntClassMapper classMapper;
    private final OntPropertyMapper propertyMapper;
    private final OntRelationMapper relationMapper;
    private final OntBindingMapper bindingMapper;
    private final OntSemanticEngineService semanticEngineService;
    private final OntologyDownstreamClient downstreamClient;
    private final OntologyEventPublisher eventPublisher;
    private final OntologyProperties properties;
    private final SnowflakeIdGenerator idGenerator;
    private final ObjectMapper objectMapper;

    public OntologyHubDtos.DriftCheckVO driftCheck(OntologyHubDtos.DriftCheckReq req) {
        TenantContext.Ctx ctx = TenantContext.require();
        long tenantId = ctx.tenantId();
        Long classId = req != null ? req.classId() : null;
        List<OntDataBinding> dataBindings = bindingMapper.listDataBindings(tenantId, classId);
        List<OntKnowledgeBinding> kbBindings = bindingMapper.listKnowledgeBindings(tenantId, classId);
        List<OntAction> actions = bindingMapper.listActions(tenantId, classId);

        long timeoutMs = Math.max(300L, properties.getDownstreamTimeoutMs());
        List<OntologyHubDtos.DriftItem> items = new ArrayList<>();

        try (ExecutorService vte = Executors.newVirtualThreadPerTaskExecutor()) {
            List<CompletableFuture<OntologyHubDtos.DriftItem>> futures = new ArrayList<>();

            for (OntDataBinding db : dataBindings) {
                futures.add(CompletableFuture.supplyAsync(() -> checkDataBinding(tenantId, db, ctx), vte)
                        .orTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                        .exceptionally(ex -> new OntologyHubDtos.DriftItem(
                                "DATA", db.getId(), db.getClassId(), db.getDatasetOrTable(), STATUS_UNKNOWN, "检查超时")));
            }
            for (OntKnowledgeBinding kb : kbBindings) {
                futures.add(CompletableFuture.supplyAsync(() -> checkKnowledgeBinding(tenantId, kb, ctx), vte)
                        .orTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                        .exceptionally(ex -> new OntologyHubDtos.DriftItem(
                                KIND_KNOWLEDGE, kb.getId(), kb.getClassId(), kb.getTargetType() + ":" + kb.getTargetId(), STATUS_UNKNOWN, "检查超时")));
            }
            for (OntAction act : actions) {
                futures.add(CompletableFuture.supplyAsync(() -> checkActionBinding(tenantId, act, ctx), vte)
                        .orTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                        .exceptionally(ex -> new OntologyHubDtos.DriftItem(
                                KIND_ACTION, act.getId(), act.getClassId(), act.getActionCode(), STATUS_UNKNOWN, "检查超时")));
            }

            for (CompletableFuture<OntologyHubDtos.DriftItem> f : futures) {
                items.add(f.join());
            }
        }

        int drifted = (int) items.stream().filter(i -> STATUS_DRIFTED.equals(i.status())).count();
        int degraded = (int) items.stream().filter(i -> STATUS_UNKNOWN.equals(i.status())).count();
        if (drifted > 0) {
            eventPublisher.publishChanged(tenantId, null, "DRIFT_DETECTED", null);
        }
        return new OntologyHubDtos.DriftCheckVO(items.size(), drifted, degraded, items);
    }

    public OntologyHubDtos.ImpactVO impactAnalysis(String classCode) {
        OntologyHubDtos.SemanticContextVO ctx = semanticEngineService.getSemanticContext(classCode);
        int total = ctx.dataBindings().size()
                + ctx.knowledgeBindings().size()
                + ctx.actions().size()
                + ctx.relations().size();
        return new OntologyHubDtos.ImpactVO(
                ctx.classId(),
                ctx.classCode(),
                ctx.className(),
                total,
                ctx.dataBindings(),
                ctx.knowledgeBindings(),
                ctx.actions(),
                ctx.relations());
    }

    @Transactional(rollbackFor = Exception.class)
    public OntologyHubDtos.ReverseDraftVO reverseDraft(OntologyHubDtos.ReverseDraftReq req) {
        TenantContext.Ctx ctx = TenantContext.require();
        long tenantId = ctx.tenantId();
        long userId = ctx.userId();

        List<OntologyHubDtos.ColumnMeta> columns = req.columns();
        if (columns == null || columns.isEmpty()) {
            columns = downstreamClient.fetchTableColumns(req.sourceService(), req.datasetOrTable(), ctx);
        }
        if (columns == null) {
            columns = List.of();
        }

        String classCode = req.classCode() != null && !req.classCode().isBlank()
                ? req.classCode().trim()
                : toCamelOrCode(req.datasetOrTable());
        String className = req.className() != null && !req.className().isBlank()
                ? req.className().trim()
                : classCode;

        OntClass ontClass = new OntClass();
        ontClass.setId(idGenerator.nextId());
        ontClass.setTenantId(tenantId);
        ontClass.setParentId(0L);
        ontClass.setCode(classCode);
        ontClass.setName(className);
        ontClass.setVersion(1);
        ontClass.setApprovalStatus("DRAFT");
        ontClass.setAliasesJson("[]");
        ontClass.setIsPlatformBase(false);
        ontClass.setCreatedBy(userId);
        ontClass.setUpdatedBy(userId);
        classMapper.insert(ontClass);

        String pk = req.primaryKeyField();
        String display = req.displayField();
        Map<String, String> fieldMapping = new LinkedHashMap<>();
        for (OntologyHubDtos.ColumnMeta col : columns) {
            if (col.columnName() == null || col.columnName().isBlank()) {
                continue;
            }
            pk = resolvePrimaryKeyCandidate(pk, col);
            display = resolveDisplayCandidate(display, col);
            createDraftProperty(tenantId, userId, ontClass.getId(), col, fieldMapping);
        }

        pk = (pk == null || pk.isBlank()) ? "id" : pk;
        display = (display == null || display.isBlank()) ? pk : display;

        OntDataBinding binding = new OntDataBinding();
        binding.setId(idGenerator.nextId());
        binding.setTenantId(tenantId);
        binding.setClassId(ontClass.getId());
        binding.setSourceService(req.sourceService().trim());
        binding.setDatasetOrTable(req.datasetOrTable().trim());
        binding.setPrimaryKeyField(pk);
        binding.setDisplayField(display);
        binding.setFieldMappingJson(writeJson(fieldMapping));
        binding.setRowScopeField(req.rowScopeField());
        binding.setMaskRuleCodesJson("[]");
        binding.setDriftStatus(STATUS_SYNCED);
        binding.setEnabled(true);
        bindingMapper.insertDataBinding(binding);

        int propCount = fieldMapping.size();
        log.info("反向生成本体草稿: tenantId={}, classCode={}, props={}, table={}",
                tenantId, classCode, propCount, req.datasetOrTable());
        return new OntologyHubDtos.ReverseDraftVO(ontClass.getId(), classCode, className, propCount, binding.getId());
    }

    private static String resolvePrimaryKeyCandidate(String current, OntologyHubDtos.ColumnMeta col) {
        if ((current == null || current.isBlank()) && Boolean.TRUE.equals(col.primaryKey())) {
            return col.columnName();
        }
        return current;
    }

    private static String resolveDisplayCandidate(String current, OntologyHubDtos.ColumnMeta col) {
        if ((current == null || current.isBlank()) && col.columnName().toLowerCase(Locale.ROOT).contains("name")) {
            return col.columnName();
        }
        return current;
    }

    private void createDraftProperty(long tenantId, long userId, long classId,
                                     OntologyHubDtos.ColumnMeta col, Map<String, String> fieldMapping) {
        String colName = col.columnName().trim();
        OntProperty p = new OntProperty();
        p.setId(idGenerator.nextId());
        p.setTenantId(tenantId);
        p.setClassId(classId);
        p.setCode(colName);
        p.setName(col.comment() != null && !col.comment().isBlank() ? col.comment().trim() : colName);
        p.setDataType(mapSqlType(col.dataType()));
        p.setIsRequired(!Boolean.TRUE.equals(col.nullable()));
        p.setAliasesJson("[]");
        p.setPropertyKind("ATTRIBUTE");
        p.setCreatedBy(userId);
        p.setUpdatedBy(userId);
        propertyMapper.insert(p);
        fieldMapping.put(p.getCode(), colName);
    }

    @Transactional(rollbackFor = Exception.class)
    public OntVersionSnapshot publishSnapshot(OntologyHubDtos.PublishSnapshotReq req) {
        long tenantId = TenantContext.tenantId();
        long userId = TenantContext.userId();

        SnapshotPayload payload = new SnapshotPayload(
                classMapper.selectAll(tenantId),
                propertyMapper.selectAllByTenant(tenantId),
                relationMapper.selectAll(tenantId, null),
                bindingMapper.listDataBindings(tenantId, null),
                bindingMapper.listKnowledgeBindings(tenantId, null),
                bindingMapper.listActions(tenantId, null));

        OntVersionSnapshot snapshot = new OntVersionSnapshot();
        snapshot.setId(idGenerator.nextId());
        snapshot.setTenantId(tenantId);
        snapshot.setVersionTag(req.versionTag().trim());
        snapshot.setSnapshotJson(writeJson(payload));
        snapshot.setPublishedBy(userId);
        bindingMapper.insertSnapshot(snapshot);

        eventPublisher.publishChanged(tenantId, null, "PUBLISHED", snapshot.getVersionTag());
        return bindingMapper.findSnapshotById(tenantId, snapshot.getId());
    }

    public List<OntVersionSnapshot> listSnapshots() {
        return bindingMapper.listSnapshots(TenantContext.tenantId());
    }

    @Transactional(rollbackFor = Exception.class)
    public OntVersionSnapshot rollbackSnapshot(long snapshotId) {
        long tenantId = TenantContext.tenantId();
        long userId = TenantContext.userId();
        OntVersionSnapshot snapshot = bindingMapper.findSnapshotById(tenantId, snapshotId);
        if (snapshot == null) {
            throw new BusinessException(404, "本体版本快照不存在");
        }
        SnapshotPayload payload;
        try {
            payload = objectMapper.readValue(snapshot.getSnapshotJson(), SnapshotPayload.class);
        } catch (Exception ex) {
            throw new BusinessException(500, "解析快照数据失败");
        }

        // 清空当前租户数据并恢复快照
        clearTenantOntologyData(tenantId, userId);
        restoreSnapshotClassesAndProps(tenantId, userId, payload);
        restoreSnapshotBindings(tenantId, payload);

        eventPublisher.publishChanged(tenantId, null, "ROLLED_BACK", snapshot.getVersionTag());
        log.info("本体已回滚至快照: tenantId={}, snapshotId={}, tag={}", tenantId, snapshotId, snapshot.getVersionTag());
        return snapshot;
    }

    private void clearTenantOntologyData(long tenantId, long userId) {
        bindingMapper.deleteAllActionsByTenant(tenantId);
        bindingMapper.deleteAllKnowledgeBindingsByTenant(tenantId);
        bindingMapper.deleteAllDataBindingsByTenant(tenantId);
        relationMapper.softDeleteAllByTenant(tenantId, userId);
        propertyMapper.softDeleteAllByTenant(tenantId, userId);
        classMapper.softDeleteAllByTenant(tenantId, userId);
    }

    private void restoreSnapshotClassesAndProps(long tenantId, long userId, SnapshotPayload payload) {
        for (OntClass c : safeList(payload.classes())) {
            c.setId(idGenerator.nextId());
            c.setTenantId(tenantId);
            c.setUpdatedBy(userId);
            classMapper.insert(c);
        }
        for (OntProperty p : safeList(payload.properties())) {
            p.setId(idGenerator.nextId());
            p.setTenantId(tenantId);
            p.setUpdatedBy(userId);
            propertyMapper.insert(p);
        }
        for (OntRelation r : safeList(payload.relations())) {
            r.setId(idGenerator.nextId());
            r.setTenantId(tenantId);
            r.setUpdatedBy(userId);
            relationMapper.insert(r);
        }
    }

    private void restoreSnapshotBindings(long tenantId, SnapshotPayload payload) {
        for (OntDataBinding db : safeList(payload.dataBindings())) {
            db.setId(idGenerator.nextId());
            db.setTenantId(tenantId);
            bindingMapper.insertDataBinding(db);
        }
        for (OntKnowledgeBinding kb : safeList(payload.knowledgeBindings())) {
            kb.setId(idGenerator.nextId());
            kb.setTenantId(tenantId);
            bindingMapper.insertKnowledgeBinding(kb);
        }
        for (OntAction act : safeList(payload.actions())) {
            act.setId(idGenerator.nextId());
            act.setTenantId(tenantId);
            bindingMapper.insertAction(act);
        }
    }

    private static <T> List<T> safeList(List<T> list) {
        return list == null ? List.of() : list;
    }

    private OntologyHubDtos.DriftItem checkDataBinding(long tenantId, OntDataBinding db, TenantContext.Ctx ctx) {
        List<OntologyHubDtos.ColumnMeta> cols = downstreamClient.fetchTableColumns(
                db.getSourceService(), db.getDatasetOrTable(), ctx);
        if (cols == null) {
            return new OntologyHubDtos.DriftItem("DATA", db.getId(), db.getClassId(), db.getDatasetOrTable(), STATUS_UNKNOWN, "下游数据源不可达");
        }
        if (cols.isEmpty()) {
            bindingMapper.updateDataBindingDrift(tenantId, db.getId(), STATUS_DRIFTED);
            return new OntologyHubDtos.DriftItem("DATA", db.getId(), db.getClassId(), db.getDatasetOrTable(), STATUS_DRIFTED, "物理表或数据集不存在");
        }
        Set<String> colNames = cols.stream().map(OntologyHubDtos.ColumnMeta::columnName).collect(Collectors.toSet());
        if (!colNames.contains(db.getPrimaryKeyField()) || !colNames.contains(db.getDisplayField())) {
            bindingMapper.updateDataBindingDrift(tenantId, db.getId(), STATUS_DRIFTED);
            return new OntologyHubDtos.DriftItem("DATA", db.getId(), db.getClassId(), db.getDatasetOrTable(), STATUS_DRIFTED, "主键或展示字段在物理表中已缺失");
        }
        bindingMapper.updateDataBindingDrift(tenantId, db.getId(), STATUS_SYNCED);
        return new OntologyHubDtos.DriftItem("DATA", db.getId(), db.getClassId(), db.getDatasetOrTable(), STATUS_SYNCED, "字段校验通过");
    }

    private OntologyHubDtos.DriftItem checkKnowledgeBinding(long tenantId, OntKnowledgeBinding kb, TenantContext.Ctx ctx) {
        Boolean exists = downstreamClient.checkKnowledgeAssetExists(kb.getTargetType(), kb.getTargetId(), ctx);
        if (exists == null) {
            return new OntologyHubDtos.DriftItem(KIND_KNOWLEDGE, kb.getId(), kb.getClassId(), kb.getTargetType() + ":" + kb.getTargetId(), STATUS_UNKNOWN, "kb-service 不可达");
        }
        String status = exists ? STATUS_SYNCED : STATUS_DRIFTED;
        bindingMapper.updateKnowledgeBindingDrift(tenantId, kb.getId(), status);
        return new OntologyHubDtos.DriftItem(KIND_KNOWLEDGE, kb.getId(), kb.getClassId(),
                kb.getTargetType() + ":" + kb.getTargetId(), status, exists ? "知识资产有效" : "关联文档/Wiki已删除或归档");
    }

    private OntologyHubDtos.DriftItem checkActionBinding(long tenantId, OntAction act, TenantContext.Ctx ctx) {
        if ("TOOL".equalsIgnoreCase(act.getTargetType())
                && act.getTargetService() != null && !act.getTargetService().isBlank()
                && act.getEndpointPath() != null && !act.getEndpointPath().isBlank()) {
            boolean supported = downstreamClient.isSupportedDirectService(act.getTargetService());
            String status = supported ? STATUS_SYNCED : STATUS_DRIFTED;
            bindingMapper.updateActionDrift(tenantId, act.getId(), status);
            return new OntologyHubDtos.DriftItem(KIND_ACTION, act.getId(), act.getClassId(),
                    act.getActionCode(), status,
                    supported ? "直连微服务端点可用: " + act.getTargetService() : "不支持的目标服务: " + act.getTargetService());
        }
        Boolean enabled = downstreamClient.checkAgentTargetEnabled(act.getTargetType(), act.getTargetCode(), ctx);
        if (enabled == null) {
            return new OntologyHubDtos.DriftItem(KIND_ACTION, act.getId(), act.getClassId(), act.getActionCode(), STATUS_UNKNOWN, "ai-agent-service 不可达");
        }
        String status = enabled ? STATUS_SYNCED : STATUS_DRIFTED;
        bindingMapper.updateActionDrift(tenantId, act.getId(), status);
        return new OntologyHubDtos.DriftItem(KIND_ACTION, act.getId(), act.getClassId(),
                act.getActionCode(), status, enabled ? "Tool/Skill 可用" : "关联 Tool/Skill 已停用或不存在");
    }

    private String writeJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception ex) {
            return "{}";
        }
    }

    private static String toCamelOrCode(String table) {
        return table == null ? "draft_class" : table.trim().replaceAll("\\W", "_");
    }

    private static String mapSqlType(String sqlType) {
        if (sqlType == null) {
            return "STRING";
        }
        String upper = sqlType.toUpperCase(Locale.ROOT);
        if (upper.contains("INT")) {
            return "INT";
        }
        if (upper.contains("DECIMAL") || upper.contains("DOUBLE") || upper.contains("FLOAT") || upper.contains("NUMERIC")) {
            return "DECIMAL";
        }
        if (upper.contains("BOOL") || upper.contains("TINYINT(1)")) {
            return "BOOLEAN";
        }
        if (upper.contains("DATETIME") || upper.contains("TIMESTAMP")) {
            return "DATETIME";
        }
        if (upper.contains("DATE")) {
            return "DATE";
        }
        return "STRING";
    }

    private record SnapshotPayload(
            List<OntClass> classes,
            List<OntProperty> properties,
            List<OntRelation> relations,
            List<OntDataBinding> dataBindings,
            List<OntKnowledgeBinding> knowledgeBindings,
            List<OntAction> actions
    ) {}
}
