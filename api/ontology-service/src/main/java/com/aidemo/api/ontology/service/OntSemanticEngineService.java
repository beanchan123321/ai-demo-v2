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
import com.aidemo.api.ontology.mapper.OntBindingMapper;
import com.aidemo.api.ontology.mapper.OntClassMapper;
import com.aidemo.api.ontology.mapper.OntPropertyMapper;
import com.aidemo.api.ontology.mapper.OntRelationMapper;
import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * 本体统一语义上下文、受控对象浏览（行级权限下推 + 列级脱敏 + 防 N+1）与动作预演/分派引擎。
 */
@Slf4j
@Service
public class OntSemanticEngineService {

    private static final Pattern SAFE_IDENTIFIER = Pattern.compile("^[a-zA-Z0-9_.-]{1,128}$");
    private static final Pattern SAFE_DATASET_OR_TABLE = Pattern.compile("^(?:ds:\\d{1,32}|[a-zA-Z0-9_.-]{1,128})$");
    private static final Set<String> ALLOWED_SOURCE_SERVICES = Set.of("data-warehouse", "monitor-service", "admin-api");
    private static final int MAX_RELATION_DEPTH = 2;

    private final OntClassMapper classMapper;
    private final OntPropertyMapper propertyMapper;
    private final OntRelationMapper relationMapper;
    private final OntBindingMapper bindingMapper;
    private final OntologyCacheService cacheService;
    private final OntologyDownstreamClient downstreamClient;
    private final OntologyProperties properties;
    private final ObjectMapper objectMapper;
    private final ApprovalTicketService approvalTicketService;
    /** 动作入参解析与必填槽位校验（与业务无关的机械规则） */
    private final ActionSlotResolver slotResolver;

    @SuppressWarnings("java:S107")
    public OntSemanticEngineService(OntClassMapper classMapper,
                                    OntPropertyMapper propertyMapper,
                                    OntRelationMapper relationMapper,
                                    OntBindingMapper bindingMapper,
                                    OntologyCacheService cacheService,
                                    OntologyDownstreamClient downstreamClient,
                                    OntologyProperties properties,
                                    ObjectMapper objectMapper) {
        this(classMapper, propertyMapper, relationMapper, bindingMapper, cacheService,
                downstreamClient, properties, objectMapper, new ApprovalTicketService(null, objectMapper));
    }

    @org.springframework.beans.factory.annotation.Autowired
    @SuppressWarnings("java:S107")
    public OntSemanticEngineService(OntClassMapper classMapper,
                                    OntPropertyMapper propertyMapper,
                                    OntRelationMapper relationMapper,
                                    OntBindingMapper bindingMapper,
                                    OntologyCacheService cacheService,
                                    OntologyDownstreamClient downstreamClient,
                                    OntologyProperties properties,
                                    ObjectMapper objectMapper,
                                    ApprovalTicketService approvalTicketService) {
        this.classMapper = classMapper;
        this.propertyMapper = propertyMapper;
        this.relationMapper = relationMapper;
        this.bindingMapper = bindingMapper;
        this.cacheService = cacheService;
        this.downstreamClient = downstreamClient;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.approvalTicketService = approvalTicketService;
        this.slotResolver = new ActionSlotResolver(objectMapper);
    }

    /**
     * 统一 classCode 口径：既接受本体类编码（如 {@code DwDataset}），也接受数字 {@code classId}。
     *
     * <p>动作清单接口返回的是数字 {@code classId}，调用方很容易把它直接当成 {@code classCode}
     * 传给语义上下文/对象预览，得到「本体类不存在」后反复重试。这里按 ID 解析回编码，
     * 让两种入参都能工作，而不是要求每个调用方记住两套标识。
     */
    private String resolveClassCode(long tenantId, String rawCode) {
        String raw = rawCode == null ? "" : rawCode.trim();
        if (raw.isEmpty()) {
            throw new BusinessException(400,
                    "classCode 不能为空。classCode 是本体类编码（例如 DwDataset），不是数据集 ID。");
        }
        if (!raw.matches("\\d{1,20}")) {
            return raw;
        }
        long id = Long.parseLong(raw);
        OntClass byId = classMapper.selectById(tenantId, id);
        if (byId == null) {
            byId = classMapper.selectById(0L, id);
        }
        if (byId != null && byId.getCode() != null && !byId.getCode().isBlank()) {
            log.info("[Ontology] classCode 收到数字 classId，已解析为本体类编码: id={}, code={}", id, byId.getCode());
            return byId.getCode();
        }
        return raw;
    }

    /** 404 时给出可用编码清单，避免调用方在「数字 ID / 编码」之间盲猜重试 */
    private String availableClassHint(long tenantId) {
        try {
            List<OntClass> all = classMapper.selectAllWithBaseline(tenantId);
            if (all == null || all.isEmpty()) {
                return "当前租户尚未登记任何本体类。";
            }
            StringBuilder sb = new StringBuilder("可用本体类编码（classCode）: ");
            int shown = 0;
            for (OntClass candidate : all) {
                if (candidate == null || candidate.getCode() == null || candidate.getCode().isBlank()) {
                    continue;
                }
                if (shown >= 20) {
                    sb.append(" …");
                    break;
                }
                if (shown > 0) {
                    sb.append('、');
                }
                sb.append(candidate.getCode());
                if (candidate.getName() != null && !candidate.getName().isBlank()) {
                    sb.append('(').append(candidate.getName()).append(')');
                }
                shown++;
            }
            return sb.append("。请使用编码而不是数字 classId。").toString();
        } catch (Exception ex) {
            log.debug("读取本体类编码清单失败: {}", ex.getMessage());
            return "请使用本体类编码（classCode）而不是数字 classId。";
        }
    }

    public OntologyHubDtos.SemanticContextVO getSemanticContext(String classCode) {
        return getSemanticContext(classCode, TenantContext.require());
    }

    public OntologyHubDtos.SemanticContextVO getSemanticContext(String classCode, TenantContext.Ctx ctx) {
        long tenantId = ctx.tenantId();
        String normalizedCode = resolveClassCode(tenantId, classCode);
        OntologyHubDtos.SemanticContextVO cached = cacheService.get(tenantId, normalizedCode);
        if (cached != null) {
            if (cached.approvalStatus() == null) {
                // 旧版本缓存没有审批状态字段，无法判定门禁：丢弃后回源，避免缓存绕过治理
                cacheService.evict(tenantId, normalizedCode);
            } else {
                assertApprovalAllowed(normalizedCode, cached.approvalStatus());
                return cached;
            }
        }

        List<OntClass> candidates = classMapper.selectByCodeWithBaseline(tenantId, normalizedCode);
        if (candidates == null || candidates.isEmpty()) {
            throw new BusinessException(404, "本体类不存在: " + normalizedCode + "。" + availableClassHint(tenantId));
        }
        // 租户扩展优先，平台基线（tenant_id=0）合并
        OntClass primary = candidates.stream()
                .filter(c -> c.getTenantId() != null && c.getTenantId() == tenantId)
                .findFirst()
                .orElse(candidates.getFirst());
        assertApprovalAllowed(normalizedCode, primary.getApprovalStatus());
        List<Long> mergedClassIds = candidates.stream().map(OntClass::getId).distinct().toList();
        Set<String> mergedAliases = new LinkedHashSet<>();
        for (OntClass c : candidates) {
            mergedAliases.addAll(parseStringList(c.getAliasesJson()));
        }

        long timeoutMs = Math.max(300L, properties.getDownstreamTimeoutMs());
        List<OntProperty> props;
        List<OntologyHubDtos.RelationHop> relations;
        List<OntDataBinding> dataBindings;
        List<OntKnowledgeBinding> kbBindings;
        List<OntAction> actions;

        try (ExecutorService vte = Executors.newVirtualThreadPerTaskExecutor()) {
            CompletableFuture<List<OntProperty>> propFuture = CompletableFuture
                    .supplyAsync(() -> propertyMapper.selectByClassIds(mergedClassIds), vte)
                    .orTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                    .exceptionally(ex -> Collections.emptyList());

            CompletableFuture<List<OntologyHubDtos.RelationHop>> relFuture = CompletableFuture
                    .supplyAsync(() -> resolveTwoHopRelations(tenantId, mergedClassIds), vte)
                    .orTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                    .exceptionally(ex -> Collections.emptyList());

            CompletableFuture<List<OntDataBinding>> dataFuture = CompletableFuture
                    .supplyAsync(() -> filterByClassIds(bindingMapper.listDataBindings(tenantId, null), mergedClassIds), vte)
                    .orTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                    .exceptionally(ex -> Collections.emptyList());

            CompletableFuture<List<OntKnowledgeBinding>> kbFuture = CompletableFuture
                    .supplyAsync(() -> filterByClassIds(bindingMapper.listKnowledgeBindings(tenantId, null), mergedClassIds), vte)
                    .orTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                    .exceptionally(ex -> Collections.emptyList());

            CompletableFuture<List<OntAction>> actFuture = CompletableFuture
                    .supplyAsync(() -> filterByClassIds(bindingMapper.listActions(tenantId, null), mergedClassIds), vte)
                    .orTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                    .exceptionally(ex -> Collections.emptyList());

            props = propFuture.join();
            relations = relFuture.join();
            dataBindings = dataFuture.join();
            kbBindings = kbFuture.join();
            actions = actFuture.join();
        }

        Map<String, OntProperty> dedupProps = mergeProperties(props, tenantId);

        List<OntologyHubDtos.PropertyItem> attributes = new ArrayList<>();
        List<OntologyHubDtos.PropertyItem> metrics = new ArrayList<>();
        for (OntProperty p : dedupProps.values()) {
            OntologyHubDtos.PropertyItem item = new OntologyHubDtos.PropertyItem(
                    p.getId(), p.getCode(), p.getName(), p.getDataType(),
                    p.getPropertyKind(), p.getMetricFormula(),
                    parseStringList(p.getAliasesJson()), Boolean.TRUE.equals(p.getIsRequired()));
            if ("METRIC".equalsIgnoreCase(p.getPropertyKind())) {
                metrics.add(item);
            } else {
                attributes.add(item);
            }
        }

        List<OntologyHubDtos.DataBindingSummary> dataSummaries = dataBindings.stream()
                .filter(b -> Boolean.TRUE.equals(b.getEnabled()))
                .map(b -> new OntologyHubDtos.DataBindingSummary(
                        b.getId(), b.getSourceService(), b.getDatasetOrTable(),
                        b.getPrimaryKeyField(), b.getDisplayField(), b.getRowScopeField(),
                        parseStringList(b.getMaskRuleCodesJson()), b.getDriftStatus()))
                .toList();

        List<OntologyHubDtos.KnowledgeBindingSummary> kbSummaries = kbBindings.stream()
                .filter(b -> Boolean.TRUE.equals(b.getEnabled()))
                .map(b -> new OntologyHubDtos.KnowledgeBindingSummary(
                        b.getId(), b.getTargetType(), b.getTargetId(),
                        b.getBindingWeight(), b.getDriftStatus()))
                .toList();

        List<OntologyHubDtos.ActionSummary> actionSummaries = actions.stream()
                .filter(a -> Boolean.TRUE.equals(a.getEnabled()))
                .map(a -> new OntologyHubDtos.ActionSummary(
                        a.getId(), a.getActionCode(), a.getActionName(),
                        parseStringList(a.getAliasesJson()), a.getDescription(),
                        a.getTargetType(), a.getTargetCode(), a.getRequiredPermCode(),
                        Boolean.TRUE.equals(a.getRequireApproval()),
                        a.getRiskLevel() != null ? a.getRiskLevel() : "LOW",
                        Boolean.TRUE.equals(a.getRequiresConfirmation()),
                        parseStringList(a.getConfusableWith()),
                        parseStringList(a.getRequiredSlots()),
                        a.getDriftStatus()))
                .toList();

        OntologyHubDtos.DatasetIntelligenceVO datasetIntelligence = resolveDatasetIntelligence(dataSummaries, ctx);

        OntologyHubDtos.SemanticContextVO vo = new OntologyHubDtos.SemanticContextVO(
                primary.getId(), primary.getCode(), primary.getName(),
                Boolean.TRUE.equals(primary.getIsPlatformBase()),
                List.copyOf(mergedAliases),
                attributes, metrics, relations,
                dataSummaries, kbSummaries, actionSummaries,
                System.currentTimeMillis(),
                datasetIntelligence,
                primary.getApprovalStatus());
        cacheService.put(tenantId, normalizedCode, vo);
        return vo;
    }

    private OntologyHubDtos.DatasetIntelligenceVO resolveDatasetIntelligence(
            List<OntologyHubDtos.DataBindingSummary> dataSummaries, TenantContext.Ctx ctx) {
        if (dataSummaries == null || dataSummaries.isEmpty()) {
            return null;
        }
        for (OntologyHubDtos.DataBindingSummary binding : dataSummaries) {
            if (!"data-warehouse".equalsIgnoreCase(binding.sourceService())) {
                continue;
            }
            Map<String, Object> raw = downstreamClient.fetchDatasetIntelligence(
                    binding.sourceService(), binding.datasetOrTable(), ctx);
            if (raw == null || raw.isEmpty()) {
                continue;
            }
            Long datasetId = raw.get("datasetId") instanceof Number n ? n.longValue() : null;
            @SuppressWarnings("unchecked")
            Map<String, Object> digest = raw.get("digest") instanceof Map<?, ?> d ? (Map<String, Object>) d : Map.of();
            @SuppressWarnings("unchecked")
            Map<String, Object> recommend = raw.get("recommend") instanceof Map<?, ?> r ? (Map<String, Object>) r : Map.of();
            List<OntologyHubDtos.FieldMetaSummary> fieldMetas = extractFieldMetas(raw.get("fieldMetas"));
            return new OntologyHubDtos.DatasetIntelligenceVO(
                    datasetId,
                    asText(digest.get("summary")),
                    asText(digest.get("timeRange")),
                    asText(digest.get("updateFrequency")),
                    asText(digest.get("dataDomain")),
                    parseStringList(asText(recommend.get("recommendedFilters"))),
                    parseStringList(asText(recommend.get("recommendedDimensions"))),
                    parseStringList(asText(recommend.get("recommendedMetrics"))),
                    asText(recommend.get("recommendedTimeField")),
                    fieldMetas);
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private List<OntologyHubDtos.FieldMetaSummary> extractFieldMetas(Object raw) {
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        List<OntologyHubDtos.FieldMetaSummary> out = new ArrayList<>();
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> m)) {
                continue;
            }
            out.add(new OntologyHubDtos.FieldMetaSummary(
                    asText(m.get("fieldName")),
                    asText(m.get("displayName")),
                    asText(m.get("enumValues")),
                    Integer.valueOf(1).equals(m.get("isSensitive")) || Boolean.TRUE.equals(m.get("isSensitive")),
                    Integer.valueOf(1).equals(m.get("isIndexed")) || Boolean.TRUE.equals(m.get("isIndexed")),
                    asText(m.get("description")),
                    asText(m.get("sensitiveLevel")),
                    Integer.valueOf(1).equals(m.get("isMasked")) || Boolean.TRUE.equals(m.get("masked")),
                    asText(m.get("maskRule"))));
        }
        return out;
    }

    private static String asText(Object val) {
        return val == null ? null : String.valueOf(val);
    }

    public OntologyHubDtos.PreviewObjectsVO previewObjects(String classCode, OntologyHubDtos.PreviewObjectsReq req) {
        TenantContext.Ctx ctx = TenantContext.require();
        OntologyHubDtos.SemanticContextVO semantic = getSemanticContext(classCode);
        if (semantic.dataBindings().isEmpty()) {
            throw new BusinessException(400, "本体类尚未配置有效的数据绑定: " + classCode);
        }

        OntologyHubDtos.DataBindingSummary binding = selectDataBinding(semantic.dataBindings(), req);
        if (!ALLOWED_SOURCE_SERVICES.contains(binding.sourceService().toLowerCase())) {
            throw new BusinessException(400, "非白名单数据源服务: " + binding.sourceService());
        }
        if (!SAFE_DATASET_OR_TABLE.matcher(binding.datasetOrTable()).matches()) {
            throw new BusinessException(400, "非法的受控表/数据集标识");
        }

        // 1. 解析组织行级权限范围并下推为结构化过滤条件（严禁拼接裸 SQL）
        OntologyDownstreamClient.UserScope scope = downstreamClient.resolveUserOrgScope(ctx);
        Map<String, Object> rowScopeFilter = buildRowScopeFilter(scope, binding.rowScopeField());
        String scopeApplied = resolveScopeApplied(scope, binding.rowScopeField());

        int pageNum = req != null && req.pageNum() != null ? req.pageNum() : 1;
        int pageSize = req != null && req.pageSize() != null ? req.pageSize() : 20;

        Map<String, Object> structuredQuery = new LinkedHashMap<>();
        structuredQuery.put("datasetOrTable", binding.datasetOrTable());
        structuredQuery.put("primaryKeyField", binding.primaryKeyField());
        structuredQuery.put("displayField", binding.displayField());
        structuredQuery.put("keyword", req != null ? req.keyword() : null);
        structuredQuery.put("filters", req != null && req.filters() != null ? req.filters() : Collections.emptyMap());
        if (req != null && req.filterSpecs() != null && !req.filterSpecs().isEmpty()) {
            structuredQuery.put("filterSpecs", req.filterSpecs());
        }
        if (req != null && req.groups() != null && !req.groups().isEmpty()) {
            structuredQuery.put("groups", req.groups());
        }
        if (req != null && req.metrics() != null && !req.metrics().isEmpty()) {
            structuredQuery.put("metrics", req.metrics());
        }
        if (req != null && req.orders() != null && !req.orders().isEmpty()) {
            structuredQuery.put("orders", req.orders());
        }
        structuredQuery.put("rowScopeFilter", rowScopeFilter);
        structuredQuery.put("pageNum", pageNum);
        structuredQuery.put("pageSize", pageSize);

        OntologyDownstreamClient.ControlledPreviewResult rawResult =
                downstreamClient.previewControlledObjects(binding.sourceService(), structuredQuery, ctx);

        // 2. 列级脱敏（联动 ai-gateway-service 脱敏规则与数据绑定 maskRuleCodes）
        List<Map<String, Object>> maskedRecords = rawResult.records().stream()
                .map(row -> downstreamClient.maskRow(row, binding.maskRuleCodes()))
                .toList();

        // 3. 关联对象批量展开（防 N+1，限制 max_depth <= 2；分组聚合模式不展开关联）
        Map<String, List<Map<String, Object>>> relatedObjects = new LinkedHashMap<>();
        boolean isAggregated = req != null && ((req.groups() != null && !req.groups().isEmpty())
                || (req.metrics() != null && !req.metrics().isEmpty()));
        boolean expand = !isAggregated && req != null && Boolean.TRUE.equals(req.expandRelations());
        int depth = req != null && req.depth() != null ? Math.min(MAX_RELATION_DEPTH, Math.max(1, req.depth())) : 1;
        if (expand && !maskedRecords.isEmpty() && !semantic.relations().isEmpty()) {
            relatedObjects = expandRelatedObjectsBatch(
                    semantic, maskedRecords, binding.primaryKeyField(), depth, scope, ctx);
        }

        return new OntologyHubDtos.PreviewObjectsVO(
                semantic.classCode(),
                binding.sourceService(),
                binding.datasetOrTable(),
                scopeApplied,
                binding.maskRuleCodes(),
                maskedRecords,
                relatedObjects,
                rawResult.total(),
                rawResult.degraded(),
                rawResult.reason());
    }

    public OntologyHubDtos.ActionDryRunVO dryRunAction(String actionCode, OntologyHubDtos.ActionDryRunReq req) {
        TenantContext.Ctx ctx = TenantContext.require();
        OntAction action = requireEnabledAction(ctx.tenantId(), actionCode);
        boolean permitted = hasActionPermission(ctx, action);
        List<String> objectIds = req != null && req.objectIds() != null ? req.objectIds() : List.of();
        // 预演只做参数解析，不拦缺参：先让调用方看清「会下发什么、还缺什么」，拦截发生在分派阶段。
        Map<String, Object> mappedParams = resolveActionParams(
                ctx.tenantId(), action, objectIds, req != null ? req.params() : null).params();

        return new OntologyHubDtos.ActionDryRunVO(
                action.getActionCode(),
                action.getActionName(),
                action.getTargetType(),
                action.getTargetCode(),
                permitted,
                action.getRequiredPermCode(),
                Boolean.TRUE.equals(action.getRequireApproval()),
                objectIds,
                mappedParams);
    }

    public ApprovalTicketService.TicketRecord approveActionTicket(String ticketId) {
        TenantContext.Ctx ctx = TenantContext.require();
        return approvalTicketService.approveTicket(ctx.tenantId(), ticketId, ctx.userId());
    }

    public OntologyHubDtos.ActionDispatchVO dispatchAction(String actionCode, OntologyHubDtos.ActionDispatchReq req) {
        TenantContext.Ctx ctx = TenantContext.require();
        OntAction action = requireEnabledAction(ctx.tenantId(), actionCode);
        assertOwnerClassAllowed(ctx.tenantId(), action);
        if (!hasActionPermission(ctx, action)) {
            throw new BusinessException(403, "缺少执行该本体动作所需权限: " + action.getRequiredPermCode());
        }
        List<String> objectIds = req != null && req.objectIds() != null ? req.objectIds() : List.of();
        ActionSlotResolver.Resolution resolution = resolveActionParams(
                ctx.tenantId(), action, objectIds, req != null ? req.params() : null);
        if (!resolution.complete()) {
            throw new BusinessException(400, message(OntologyProperties.MSG_ACTION_REQUIRED_SLOTS_MISSING,
                    "action", action.getActionCode(), "slots", String.join(",", resolution.missingSlots())));
        }
        Map<String, Object> mappedParams = resolution.params();
        if (Boolean.TRUE.equals(action.getRequireApproval())) {
            String ticketId = req != null ? req.approvalTicketId() : null;
            if (ticketId == null || ticketId.isBlank()) {
                ApprovalTicketService.TicketRecord pending = approvalTicketService.createPendingTicket(
                        ctx.tenantId(), action.getActionCode(), ctx.userId(), mappedParams);
                return new OntologyHubDtos.ActionDispatchVO(
                        action.getActionCode(),
                        "PENDING_APPROVAL",
                        true,
                        pending.ticketId(),
                        Map.of(
                                "approvalTicketId", pending.ticketId(),
                                "paramsHash", pending.paramsHash(),
                                "status", pending.status()),
                        "该动作需服务端审批票据，请经审批接口批准后携带 approvalTicketId 提交");
            }
            approvalTicketService.verifyAndConsume(
                    ctx.tenantId(), ticketId, action.getActionCode(), ctx.userId(), mappedParams);
        }
        String idempotencyKey = req != null && req.idempotencyKey() != null && !req.idempotencyKey().isBlank()
                ? req.idempotencyKey()
                : action.getActionCode() + ":" + UUID.randomUUID();

        boolean hasDirectEndpoint = "TOOL".equalsIgnoreCase(action.getTargetType())
                && action.getTargetService() != null && !action.getTargetService().isBlank()
                && action.getEndpointPath() != null && !action.getEndpointPath().isBlank();
        if (hasDirectEndpoint) {
            Map<String, Object> directResp = downstreamClient.dispatchDirectRestAction(
                    action.getTargetService(),
                    action.getHttpMethod(),
                    action.getEndpointPath(),
                    mappedParams,
                    idempotencyKey,
                    ctx);
            Map<String, Object> maskedResp = maskActionResult(ctx.tenantId(), action, mappedParams, directResp);
            return new OntologyHubDtos.ActionDispatchVO(
                    action.getActionCode(),
                    "DISPATCHED",
                    Boolean.TRUE.equals(action.getRequireApproval()),
                    idempotencyKey,
                    Map.of("status", "COMPLETED", "result", maskedResp),
                    "已直连下游服务执行: " + action.getTargetService());
        }

        Map<String, Object> agentResp = downstreamClient.dispatchAgentAction(
                action.getTargetType(), action.getTargetCode(), mappedParams, idempotencyKey, ctx);
        String executionId = agentResp.get("runId") != null ? String.valueOf(agentResp.get("runId")) : idempotencyKey;
        return new OntologyHubDtos.ActionDispatchVO(
                action.getActionCode(),
                "DISPATCHED",
                Boolean.TRUE.equals(action.getRequireApproval()),
                executionId,
                agentResp,
                "已派发至 ai-agent-service 执行");
    }

    /**
     * 动作结果统一脱敏出口。
     *
     * <p>动作分派是 Agent 获取真实数据的另一条主链路，必须与对象预览共用同一套绑定级脱敏规则，
     * 否则「预览已脱敏、动作未脱敏」会形成绕过通道。规则来源仍是 {@code ont_data_binding}
     * 的 {@code mask_rule_codes_json}，Java 侧不感知任何业务类编码、数据集 ID 或类名：
     * <ul>
     *   <li>先用动作入参里的数据集/表标识在租户全部启用绑定中做归一化匹配（兼容 {@code ds:} 前缀、
     *       schema 限定名与大小写差异），命中多个绑定则合并规则；</li>
     *   <li>通用动作（如按 datasetId 查询）通常挂在通用本体类下，其类上没有任何绑定，
     *       因此不能再以动作所属类作为唯一查找范围；</li>
     *   <li>标识匹配不到时，回退到动作所属本体类的启用绑定规则并集，保持原有保守口径；</li>
     *   <li>两者都没有规则时原样返回。</li>
     * </ul>
     */
    private Map<String, Object> maskActionResult(long tenantId,
                                                 OntAction action,
                                                 Map<String, Object> params,
                                                 Map<String, Object> resp) {
        if (resp == null || resp.isEmpty()) {
            return resp;
        }
        Set<Long> seenIds = new HashSet<>();
        List<OntDataBinding> bindings = new ArrayList<>();
        for (long scope : tenantId == 0L ? new long[]{0L} : new long[]{tenantId, 0L}) {
            List<OntDataBinding> scoped = bindingMapper.listDataBindings(scope, null);
            if (scoped == null) {
                continue;
            }
            scoped.stream()
                    .filter(b -> Boolean.TRUE.equals(b.getEnabled()))
                    .filter(b -> b.getId() == null || seenIds.add(b.getId()))
                    .forEach(bindings::add);
        }
        if (bindings.isEmpty()) {
            return resp;
        }
        Set<String> paramKeys = collectIdentifierKeys(params);
        List<String> rules = bindings.stream()
                .filter(b -> !Collections.disjoint(identifierKeys(b.getDatasetOrTable()), paramKeys))
                .flatMap(b -> parseMaskRuleCodes(b.getMaskRuleCodesJson()).stream())
                .distinct()
                .toList();
        if (rules.isEmpty() && action != null && action.getClassId() != null) {
            rules = bindings.stream()
                    .filter(b -> action.getClassId().equals(b.getClassId()))
                    .flatMap(b -> parseMaskRuleCodes(b.getMaskRuleCodesJson()).stream())
                    .distinct()
                    .toList();
        }
        if (rules.isEmpty()) {
            return resp;
        }
        return downstreamClient.maskRow(resp, rules);
    }

    /**
     * 收集动作入参中所有可参与标识匹配的归一化键。
     */
    private Set<String> collectIdentifierKeys(Map<String, Object> params) {
        Set<String> keys = new LinkedHashSet<>();
        collectIdentifierKeys(params, keys);
        return keys;
    }

    private void collectIdentifierKeys(Object node, Set<String> keys) {
        if (node instanceof Map<?, ?> map) {
            map.values().forEach(v -> collectIdentifierKeys(v, keys));
            return;
        }
        if (node instanceof Iterable<?> iterable) {
            iterable.forEach(v -> collectIdentifierKeys(v, keys));
            return;
        }
        if (node != null && !(node instanceof Boolean)) {
            keys.addAll(identifierKeys(String.valueOf(node)));
        }
    }

    /**
     * 数据集/表标识归一化：同一实体在动作入参与绑定配置里可能写法不同
     * （{@code ds:123} 与 {@code 123}、{@code schema.table} 与 {@code table}、大小写差异），
     * 这里统一产出可比对的候选键，避免把某一种写法硬编码进匹配逻辑。
     */
    private Set<String> identifierKeys(String raw) {
        Set<String> keys = new LinkedHashSet<>();
        if (raw == null) {
            return keys;
        }
        String value = raw.trim();
        if (value.isEmpty()) {
            return keys;
        }
        addIdentifierKey(keys, value);
        int colon = value.indexOf(':');
        if (colon > 0 && colon < value.length() - 1 && isIdentifierScheme(value.substring(0, colon))) {
            addIdentifierKey(keys, value.substring(colon + 1));
        }
        int dot = value.lastIndexOf('.');
        if (dot > 0 && dot < value.length() - 1) {
            addIdentifierKey(keys, value.substring(dot + 1));
        }
        return keys;
    }

    private boolean isIdentifierScheme(String prefix) {
        if (prefix.isEmpty() || prefix.length() > 16) {
            return false;
        }
        for (int i = 0; i < prefix.length(); i++) {
            char ch = prefix.charAt(i);
            if (!Character.isLetterOrDigit(ch) && ch != '_' && ch != '-') {
                return false;
            }
        }
        return true;
    }

    private void addIdentifierKey(Set<String> keys, String candidate) {
        String trimmed = candidate.trim();
        if (trimmed.isEmpty()) {
            return;
        }
        keys.add(trimmed);
        keys.add(trimmed.toLowerCase(java.util.Locale.ROOT));
    }

    private List<String> parseMaskRuleCodes(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            List<String> codes = objectMapper.readValue(json, new TypeReference<List<String>>() { });
            return codes == null ? List.of() : codes.stream()
                    .filter(code -> code != null && !code.isBlank())
                    .map(String::trim)
                    .toList();
        } catch (Exception ex) {
            log.warn("解析数据绑定脱敏规则失败，按无规则处理: {}", ex.getMessage());
            return List.of();
        }
    }

    private Map<String, List<Map<String, Object>>> expandRelatedObjectsBatch(OntologyHubDtos.SemanticContextVO semantic,
                                                                              List<Map<String, Object>> baseRecords,
                                                                              String pkField,
                                                                              int depth,
                                                                              OntologyDownstreamClient.UserScope scope,
                                                                              TenantContext.Ctx ctx) {
        List<Object> ids = baseRecords.stream()
                .map(r -> r.get(pkField))
                .filter(v -> v != null && !String.valueOf(v).isBlank())
                .distinct()
                .toList();
        if (ids.isEmpty()) {
            return Collections.emptyMap();
        }
        List<OntologyHubDtos.RelationHop> targetHops = semantic.relations().stream()
                .filter(h -> h.hop() <= depth && h.targetClassCode() != null && !h.targetClassCode().equals(semantic.classCode()))
                .limit(5)
                .toList();
        if (targetHops.isEmpty()) {
            return Collections.emptyMap();
        }

        Map<String, List<Map<String, Object>>> result = new LinkedHashMap<>();
        long timeoutMs = Math.max(300L, properties.getDownstreamTimeoutMs());
        try (ExecutorService vte = Executors.newVirtualThreadPerTaskExecutor()) {
            List<CompletableFuture<Map.Entry<String, List<Map<String, Object>>>>> futures = targetHops.stream()
                    .map(hop -> CompletableFuture.supplyAsync(() -> fetchRelatedHopEntries(hop, ids, scope, ctx), vte)
                            .orTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                            .exceptionally(ex -> Map.entry(hop.targetClassCode(), List.of())))
                    .toList();
            for (CompletableFuture<Map.Entry<String, List<Map<String, Object>>>> f : futures) {
                Map.Entry<String, List<Map<String, Object>>> entry = f.join();
                result.put(entry.getKey(), entry.getValue());
            }
        }
        return result;
    }

    private Map.Entry<String, List<Map<String, Object>>> fetchRelatedHopEntries(OntologyHubDtos.RelationHop hop,
                                                                                List<Object> ids,
                                                                                OntologyDownstreamClient.UserScope scope,
                                                                                TenantContext.Ctx ctx) {
        try {
            OntologyHubDtos.SemanticContextVO targetCtx = getSemanticContext(hop.targetClassCode(), ctx);
            if (targetCtx.dataBindings().isEmpty()) {
                return Map.entry(hop.targetClassCode(), List.of());
            }
            OntologyHubDtos.DataBindingSummary tb = targetCtx.dataBindings().getFirst();
            if (!ALLOWED_SOURCE_SERVICES.contains(tb.sourceService().toLowerCase())
                    || !SAFE_DATASET_OR_TABLE.matcher(tb.datasetOrTable()).matches()) {
                return Map.entry(hop.targetClassCode(), List.of());
            }
            Map<String, Object> batchQuery = new LinkedHashMap<>();
            batchQuery.put("datasetOrTable", tb.datasetOrTable());
            batchQuery.put("primaryKeyField", tb.primaryKeyField());
            batchQuery.put("batchIds", ids);
            batchQuery.put("pageNum", 1);
            batchQuery.put("pageSize", 50);
            if (tb.rowScopeField() != null && !tb.rowScopeField().isBlank()
                    && SAFE_IDENTIFIER.matcher(tb.rowScopeField()).matches()) {
                batchQuery.put("rowScopeFilter", buildRowScopeFilter(scope, tb.rowScopeField()));
            }
            OntologyDownstreamClient.ControlledPreviewResult r =
                    downstreamClient.previewControlledObjects(tb.sourceService(), batchQuery, ctx);
            List<Map<String, Object>> masked = r.records().stream()
                    .map(row -> downstreamClient.maskRow(row, tb.maskRuleCodes()))
                    .toList();
            return Map.entry(hop.targetClassCode(), masked);
        } catch (Exception ex) {
            return Map.entry(hop.targetClassCode(), List.of());
        }
    }

    private Map<String, Object> buildRowScopeFilter(OntologyDownstreamClient.UserScope scope, String rowScopeField) {
        Map<String, Object> rowScopeFilter = new LinkedHashMap<>();
        rowScopeFilter.put("tenantId", scope.tenantId());
        rowScopeFilter.put("userId", scope.userId());
        rowScopeFilter.put("deptIds", scope.deptIds());
        rowScopeFilter.put("aclRoles", scope.aclRoles());
        if (rowScopeField != null && !rowScopeField.isBlank()) {
            if (!SAFE_IDENTIFIER.matcher(rowScopeField).matches()) {
                throw new BusinessException(400, "非法的行级权限字段名");
            }
            rowScopeFilter.put("field", rowScopeField);
        }
        return rowScopeFilter;
    }

    private static String resolveScopeApplied(OntologyDownstreamClient.UserScope scope, String rowScopeField) {
        if (rowScopeField != null && !rowScopeField.isBlank()) {
            return rowScopeField + " in userScope(" + scope.userId() + ")";
        }
        return "tenant_id=" + scope.tenantId();
    }

    private static Map<String, OntProperty> mergeProperties(List<OntProperty> props, long tenantId) {
        Map<String, OntProperty> dedupProps = new LinkedHashMap<>();
        if (props == null) {
            return dedupProps;
        }
        for (OntProperty p : props) {
            dedupProps.putIfAbsent(p.getCode(), p);
            if (p.getTenantId() != null && p.getTenantId() == tenantId) {
                dedupProps.put(p.getCode(), p);
            }
        }
        return dedupProps;
    }

    private List<OntologyHubDtos.RelationHop> resolveTwoHopRelations(long tenantId, List<Long> rootClassIds) {
        List<OntClass> allClasses = classMapper.selectAllWithBaseline(tenantId);
        Map<Long, String> idToCode = new HashMap<>();
        if (allClasses != null) {
            for (OntClass c : allClasses) {
                idToCode.put(c.getId(), c.getCode());
            }
        }
        List<OntRelation> allRelations = relationMapper.selectAllWithBaseline(tenantId);
        if (allRelations == null || allRelations.isEmpty()) {
            return List.of();
        }

        Set<Long> visited = new HashSet<>(rootClassIds);
        Deque<long[]> queue = new ArrayDeque<>();
        for (Long rootId : rootClassIds) {
            queue.add(new long[]{rootId, 1L});
        }
        RelationWalkCtx walkCtx = new RelationWalkCtx(
                allRelations, idToCode, new HashSet<>(), visited, queue, new ArrayList<>());
        while (!queue.isEmpty()) {
            long[] cur = queue.poll();
            int hop = (int) cur[1];
            if (hop <= MAX_RELATION_DEPTH) {
                collectNeighborHops(cur[0], hop, walkCtx);
            }
        }
        return walkCtx.hops();
    }

    private record RelationWalkCtx(
            List<OntRelation> allRelations,
            Map<Long, String> idToCode,
            Set<Long> seenEdge,
            Set<Long> visited,
            Deque<long[]> queue,
            List<OntologyHubDtos.RelationHop> hops) {}

    private void collectNeighborHops(long currentId, int hop, RelationWalkCtx walkCtx) {
        for (OntRelation r : walkCtx.allRelations()) {
            boolean isOut = r.getSourceClassId() != null && r.getSourceClassId() == currentId;
            boolean isIn = r.getTargetClassId() != null && r.getTargetClassId() == currentId;
            if ((!isOut && !isIn) || !walkCtx.seenEdge().add(r.getId())) {
                continue;
            }
            long neighborId = isOut ? r.getTargetClassId() : r.getSourceClassId();
            walkCtx.hops().add(new OntologyHubDtos.RelationHop(
                    hop, r.getCode(), r.getName(),
                    isOut ? "OUT" : "IN",
                    r.getSourceClassId(), walkCtx.idToCode().getOrDefault(r.getSourceClassId(), ""),
                    r.getTargetClassId(), walkCtx.idToCode().getOrDefault(r.getTargetClassId(), ""),
                    parseStringList(r.getAliasesJson())));
            if (hop < MAX_RELATION_DEPTH && walkCtx.visited().add(neighborId)) {
                walkCtx.queue().add(new long[]{neighborId, hop + 1L});
            }
        }
    }

    private OntAction requireEnabledAction(long tenantId, String actionCode) {
        OntAction action = bindingMapper.findActionByCode(tenantId, actionCode);
        if (action == null || !Boolean.TRUE.equals(action.getEnabled())) {
            throw new BusinessException(404, "本体动作不存在或已停用: " + actionCode);
        }
        return action;
    }

    /**
     * 类级审批门禁：审批状态不在 {@code ontology.approval.allowed-statuses} 内时拒绝。
     *
     * <p>允许集合来自配置，Java 侧不感知业务类编码；关闭门禁需显式配置 {@code ontology.approval.enforce=false}。
     * 门禁开启但未下发允许集合时按未配置处理并拒绝，避免"配置缺失"被误读成"全部通过"或"全部拒绝"。
     */
    private void assertApprovalAllowed(String classCode, String approvalStatus) {
        OntologyProperties.Approval gate = properties.getApproval();
        if (!gate.isEnforce()) {
            return;
        }
        if (!gate.isConfigured()) {
            throw new BusinessException(500, message(OntologyProperties.MSG_APPROVAL_GATE_UNCONFIGURED));
        }
        if (!gate.allows(approvalStatus)) {
            throw new BusinessException(403, message(OntologyProperties.MSG_CLASS_NOT_APPROVED,
                    "class", classCode,
                    "status", approvalStatus == null || approvalStatus.isBlank() ? "-" : approvalStatus));
        }
    }

    /** 动作所属本体类同样要通过审批门禁；类记录缺失按不可用处理。 */
    private void assertOwnerClassAllowed(long tenantId, OntAction action) {
        Long classId = action.getClassId();
        if (classId == null) {
            return;
        }
        OntClass owner = classMapper.selectById(tenantId, classId);
        if (owner == null) {
            owner = classMapper.selectById(0L, classId);
        }
        if (owner == null) {
            // 类记录缺失属数据完整性问题，由 drift-check 覆盖；门禁只在状态明确时拒绝
            return;
        }
        assertApprovalAllowed(owner.getCode(), owner.getApprovalStatus());
    }

    private boolean hasActionPermission(TenantContext.Ctx ctx, OntAction action) {
        String requiredPermCode = action.getRequiredPermCode();
        if (requiredPermCode == null || requiredPermCode.isBlank()) {
            // fail-closed：空权限码仅允许明确只读（read_/get_/list_/query_ 且无需审批）的动作放行
            String code = action.getActionCode() == null ? "" : action.getActionCode().trim().toLowerCase();
            boolean explicitReadOnly = code.startsWith("read_") || code.startsWith("get_")
                    || code.startsWith("list_") || code.startsWith("query_");
            return !Boolean.TRUE.equals(action.getRequireApproval()) && explicitReadOnly;
        }
        Set<String> roles = ctx.aclRoles();
        if (roles == null || roles.isEmpty()) {
            return false;
        }
        return roles.contains(requiredPermCode)
                || roles.contains("ADMIN")
                || roles.contains("SUPER_ADMIN");
    }

    /**
     * 解析动作入参：按 {@code param_mapping_json} 改名、按 {@code required_slots} 校验，
     * 只有映射到数据绑定主键的槽位才允许由 {@code objectIds} 满足。
     */
    private ActionSlotResolver.Resolution resolveActionParams(long tenantId,
                                                              OntAction action,
                                                              List<String> objectIds,
                                                              Map<String, Object> inputParams) {
        String primaryKeyField = resolvePrimaryKeyField(tenantId, action);
        return slotResolver.resolve(action.getRequiredSlots(), action.getParamMappingJson(),
                inputParams, objectIds, primaryKeyField);
    }

    /** 取动作所属本体类的主键字段：优先租户绑定，其次平台基线；多个主键时取本动作真正用到的那个。 */
    private String resolvePrimaryKeyField(long tenantId, OntAction action) {
        Map<String, String> mapping = slotResolver.parseMapping(action.getParamMappingJson());
        List<String> keys = new ArrayList<>();
        for (long scope : new long[]{tenantId, 0L}) {
            List<OntDataBinding> bindings = bindingMapper.listDataBindings(scope, action.getClassId());
            if (bindings == null) {
                continue;
            }
            bindings.stream()
                    .map(OntDataBinding::getPrimaryKeyField)
                    .filter(key -> key != null && !key.isBlank())
                    .forEach(keys::add);
        }
        return ActionSlotResolver.pickPrimaryKeyField(keys, mapping);
    }

    /** 按配置的消息键渲染文案；渲染与缺失告警统一由 {@link OntologyProperties} 承担。 */
    private String message(String key, String... kv) {
        return properties.renderMessage(key, kv);
    }

    private OntologyHubDtos.DataBindingSummary selectDataBinding(List<OntologyHubDtos.DataBindingSummary> bindings,
                                                                 OntologyHubDtos.PreviewObjectsReq req) {
        if (req != null && req.dataBindingId() != null) {
            return bindings.stream()
                    .filter(b -> b.id().equals(req.dataBindingId()))
                    .findFirst()
                    .orElseThrow(() -> new BusinessException(404, "指定数据绑定不存在"));
        }
        return bindings.getFirst();
    }

    private <T> List<T> filterByClassIds(List<T> items, List<Long> classIds) {
        if (items == null || items.isEmpty()) {
            return Collections.emptyList();
        }
        Set<Long> set = new HashSet<>(classIds);
        return items.stream().filter(item -> {
            if (item instanceof OntDataBinding d) {
                return set.contains(d.getClassId());
            }
            if (item instanceof OntKnowledgeBinding k) {
                return set.contains(k.getClassId());
            }
            if (item instanceof OntAction a) {
                return set.contains(a.getClassId());
            }
            return false;
        }).toList();
    }

    private List<String> parseStringList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception ex) {
            return List.of();
        }
    }
}
