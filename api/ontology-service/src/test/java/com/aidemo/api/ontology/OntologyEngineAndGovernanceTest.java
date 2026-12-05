package com.aidemo.api.ontology;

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
import com.aidemo.api.ontology.service.OntGovernanceService;
import com.aidemo.api.ontology.service.OntBindingService;
import com.aidemo.api.ontology.service.OntSemanticEngineService;
import com.aidemo.api.ontology.service.OntologyCacheService;
import com.aidemo.api.ontology.service.OntologyEventPublisher;
import com.aidemo.api.ontology.service.ActionDriftRules;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OntologyEngineAndGovernanceTest {

    @Mock
    private OntClassMapper classMapper;
    @Mock
    private OntPropertyMapper propertyMapper;
    @Mock
    private OntRelationMapper relationMapper;
    @Mock
    private OntBindingMapper bindingMapper;
    @Mock
    private OntologyDownstreamClient downstreamClient;
    @Mock
    private RocketMQTemplate rocketMQTemplate;

    private OntologyProperties properties;
    private OntologyCacheService cacheService;
    private OntologyEventPublisher eventPublisher;
    private OntSemanticEngineService semanticEngineService;
    private OntGovernanceService governanceService;
    private OntBindingService bindingService;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        properties = new OntologyProperties();
        properties.getApproval().setInitialStatus("DRAFT");
        properties.getApproval().setStatuses(List.of("DRAFT", "PENDING", "APPROVED", "REJECTED"));
        properties.getApproval().setAllowedStatuses(List.of("APPROVED"));
        properties.getMessages().put(OntologyProperties.MSG_CLASS_NOT_APPROVED,
                "本体类 {class} 未通过审批（当前状态 {status}）");
        properties.getMessages().put(OntologyProperties.MSG_APPROVAL_STATUS_INVALID,
                "审批状态不受支持: {status}");
        properties.getMessages().put(OntologyProperties.MSG_APPROVAL_GATE_UNCONFIGURED,
                "本体审批门禁未配置允许状态");
        properties.getMessages().put(OntologyProperties.MSG_APPROVAL_INITIAL_STATUS_MISSING,
                "本体审批初始状态未配置: {status}");
        cacheService = new OntologyCacheService(properties, objectMapper);
        eventPublisher = new OntologyEventPublisher(cacheService, objectMapper);
        eventPublisher.setRocketMQTemplate(rocketMQTemplate);
        semanticEngineService = new OntSemanticEngineService(
                classMapper, propertyMapper, relationMapper, bindingMapper,
                cacheService, downstreamClient, properties, objectMapper);
        governanceService = new OntGovernanceService(
                classMapper, propertyMapper, relationMapper, bindingMapper,
                semanticEngineService, downstreamClient, eventPublisher,
                properties, new SnowflakeIdGenerator(1, 1), objectMapper,
                new ActionDriftRules(objectMapper));
        bindingService = new OntBindingService(bindingMapper, classMapper, new SnowflakeIdGenerator(1, 1), properties);
        TenantContext.set(new TenantContext.Ctx(1L, 1001L, Set.of("ops:restart")));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void semanticContextShouldMergePlatformBaselineAndTenantExtension() {
        OntClass baseline = new OntClass();
        baseline.setId(10L);
        baseline.setTenantId(0L);
        baseline.setCode("order");
        baseline.setName("订单");
        baseline.setApprovalStatus("APPROVED");
        baseline.setIsPlatformBase(true);
        baseline.setAliasesJson("[\"Order\",\"销售订单\"]");

        OntClass tenantExt = new OntClass();
        tenantExt.setId(11L);
        tenantExt.setTenantId(1L);
        tenantExt.setCode("order");
        tenantExt.setName("企业订单");
        tenantExt.setApprovalStatus("APPROVED");
        tenantExt.setIsPlatformBase(false);
        tenantExt.setAliasesJson("[\"客户订单\"]");

        OntProperty attr = new OntProperty();
        attr.setId(101L);
        attr.setTenantId(1L);
        attr.setClassId(11L);
        attr.setCode("order_no");
        attr.setName("订单号");
        attr.setDataType("STRING");
        attr.setPropertyKind("ATTRIBUTE");
        attr.setAliasesJson("[\"单号\"]");

        OntProperty metric = new OntProperty();
        metric.setId(102L);
        metric.setTenantId(0L);
        metric.setClassId(10L);
        metric.setCode("gmv");
        metric.setName("成交额");
        metric.setDataType("DECIMAL");
        metric.setPropertyKind("METRIC");
        metric.setMetricFormula("SUM(amount)");

        OntRelation rel = new OntRelation();
        rel.setId(201L);
        rel.setTenantId(1L);
        rel.setSourceClassId(11L);
        rel.setTargetClassId(12L);
        rel.setCode("belongs_to");
        rel.setName("归属客户");

        OntAction act = new OntAction();
        act.setId(402L);
        act.setTenantId(1L);
        act.setClassId(11L);
        act.setActionCode("admin_user_toggle_status");
        act.setActionName("停用账号");
        act.setAliasesJson("[\"禁用账号\"]");
        act.setDescription("停用用户账号");
        act.setTargetType("TOOL");
        act.setTargetCode("admin_user_toggle_status");
        act.setRiskLevel("HIGH");
        act.setRequiresConfirmation(true);
        act.setConfusableWith("[\"user_offboarding\"]");
        act.setRequiredSlots("[\"userId\",\"status\"]");
        act.setEnabled(true);

        when(classMapper.selectByCodeWithBaseline(1L, "order")).thenReturn(List.of(tenantExt, baseline));
        when(classMapper.selectAllWithBaseline(1L)).thenReturn(List.of(tenantExt, baseline));
        when(propertyMapper.selectByClassIds(any())).thenReturn(List.of(attr, metric));
        when(relationMapper.selectAllWithBaseline(1L)).thenReturn(List.of(rel));
        when(bindingMapper.listDataBindings(1L, null)).thenReturn(List.of());
        when(bindingMapper.listKnowledgeBindings(1L, null)).thenReturn(List.of());
        when(bindingMapper.listActions(1L, null)).thenReturn(List.of(act));

        OntologyHubDtos.SemanticContextVO ctx = semanticEngineService.getSemanticContext("order");
        assertEquals("企业订单", ctx.className());
        assertTrue(ctx.aliases().containsAll(List.of("Order", "销售订单", "客户订单")));
        assertEquals(1, ctx.attributes().size());
        assertEquals(1, ctx.metrics().size());
        assertEquals("SUM(amount)", ctx.metrics().getFirst().metricFormula());
        assertEquals(1, ctx.relations().size());
        assertEquals(1, ctx.actions().size());
        assertEquals("HIGH", ctx.actions().getFirst().riskLevel());
        assertTrue(ctx.actions().getFirst().requiresConfirmation());
        assertEquals(List.of("user_offboarding"), ctx.actions().getFirst().confusableWith());
        assertEquals(List.of("userId", "status"), ctx.actions().getFirst().requiredSlots());
    }

    @Test
    @SuppressWarnings("unchecked")
    void previewObjectsShouldPushRowScopeAndMaskColumnsAndExpandBatch() {
        OntClass order = new OntClass();
        order.setId(11L);
        order.setTenantId(1L);
        order.setCode("order");
        order.setName("订单");
        order.setApprovalStatus("APPROVED");

        OntDataBinding db = new OntDataBinding();
        db.setId(301L);
        db.setTenantId(1L);
        db.setClassId(11L);
        db.setSourceService("data-warehouse");
        db.setDatasetOrTable("dw_order");
        db.setPrimaryKeyField("order_id");
        db.setDisplayField("order_no");
        db.setRowScopeField("dept_id");
        db.setMaskRuleCodesJson("[\"PHONE\",\"SECRET\"]");
        db.setEnabled(true);

        when(classMapper.selectByCodeWithBaseline(1L, "order")).thenReturn(List.of(order));
        when(classMapper.selectAllWithBaseline(1L)).thenReturn(List.of(order));
        when(propertyMapper.selectByClassIds(any())).thenReturn(List.of());
        when(relationMapper.selectAllWithBaseline(1L)).thenReturn(List.of());
        when(bindingMapper.listDataBindings(1L, null)).thenReturn(List.of(db));
        when(bindingMapper.listKnowledgeBindings(1L, null)).thenReturn(List.of());
        when(bindingMapper.listActions(1L, null)).thenReturn(List.of());

        when(downstreamClient.resolveUserOrgScope(any()))
                .thenReturn(new OntologyDownstreamClient.UserScope(1L, 1001L, List.of(10L, 20L), Set.of("ops:restart")));
        when(downstreamClient.previewControlledObjects(eq("data-warehouse"), any(), any()))
                .thenReturn(new OntologyDownstreamClient.ControlledPreviewResult(
                        List.of(Map.of("order_id", "O-1", "contact_phone", "13812345678", "api_secret", "sk-secret123")),
                        1L, false, null));
        when(downstreamClient.maskRow(any(), any())).thenCallRealMethod();

        OntologyHubDtos.PreviewObjectsVO preview = semanticEngineService.previewObjects(
                "order", new OntologyHubDtos.PreviewObjectsReq(null, "O-1", null, false, 1, 1, 20));

        assertFalse(preview.degraded());
        assertEquals(1, preview.records().size());
        assertEquals("138****5678", preview.records().getFirst().get("contact_phone"));
        assertEquals("[MASKED_SECRET]", preview.records().getFirst().get("api_secret"));

        ArgumentCaptor<Map<String, Object>> queryCaptor = ArgumentCaptor.forClass(Map.class);
        verify(downstreamClient).previewControlledObjects(eq("data-warehouse"), queryCaptor.capture(), any());
        Map<String, Object> pushedFilter = (Map<String, Object>) queryCaptor.getValue().get("rowScopeFilter");
        assertEquals("dept_id", pushedFilter.get("field"));
        assertEquals(List.of(10L, 20L), pushedFilter.get("deptIds"));
    }

    @Test
    void dryRunAndDispatchShouldEnforcePermissionAndApprovalGate() {
        OntAction action = new OntAction();
        action.setId(401L);
        action.setTenantId(1L);
        action.setClassId(11L);
        action.setActionCode("restart_node");
        action.setActionName("重启节点");
        action.setTargetType("TOOL");
        action.setTargetCode("node_restart_tool");
        action.setParamMappingJson("{\"node\":\"nodeId\"}");
        action.setRequiredPermCode("ops:restart");
        action.setRequireApproval(true);
        action.setEnabled(true);

        when(bindingMapper.findActionByCode(1L, "restart_node")).thenReturn(action);

        OntologyHubDtos.ActionDryRunVO dryRun = semanticEngineService.dryRunAction(
                "restart_node", new OntologyHubDtos.ActionDryRunReq(List.of("N-1"), Map.of("node", "node-01")));
        assertTrue(dryRun.permitted());
        assertTrue(dryRun.requireApproval());
        assertEquals("node-01", dryRun.mappedParams().get("nodeId"));

        // 未确认时必须返回 PENDING_APPROVAL
        OntologyHubDtos.ActionDispatchVO pending = semanticEngineService.dispatchAction(
                "restart_node", new OntologyHubDtos.ActionDispatchReq(List.of("N-1"), Map.of("node", "node-01"), false, null));
        assertEquals("PENDING_APPROVAL", pending.status());

        // 服务端审批确认后携带 approvalTicketId 转发 ai-agent-service
        semanticEngineService.approveActionTicket(pending.executionId());
        when(downstreamClient.dispatchAgentAction(eq("TOOL"), eq("node_restart_tool"), any(), anyString(), any()))
                .thenReturn(Map.of("runId", "run-999", "status", "RUNNING"));
        OntologyHubDtos.ActionDispatchVO dispatched = semanticEngineService.dispatchAction(
                "restart_node", new OntologyHubDtos.ActionDispatchReq(
                        List.of("N-1"), Map.of("node", "node-01"), true, "idem-1", pending.executionId()));
        assertEquals("DISPATCHED", dispatched.status());
        assertEquals("run-999", dispatched.executionId());

        // 无权限用户应被 403 拒绝
        TenantContext.set(new TenantContext.Ctx(1L, 2002L, Set.of("kb:view")));
        BusinessException ex = assertThrows(BusinessException.class, () ->
                semanticEngineService.dispatchAction("restart_node",
                        new OntologyHubDtos.ActionDispatchReq(List.of("N-1"), Map.of(), true, null)));
        assertEquals(403, ex.getCode());
    }

    @Test
    void driftCheckAndSnapshotRollbackShouldWorkAndPublishRocketMqEvent() throws Exception {
        OntDataBinding db = new OntDataBinding();
        db.setId(301L);
        db.setTenantId(1L);
        db.setClassId(11L);
        db.setSourceService("data-warehouse");
        db.setDatasetOrTable("missing_table");
        db.setPrimaryKeyField("id");
        db.setDisplayField("name");

        OntKnowledgeBinding kb = new OntKnowledgeBinding();
        kb.setId(302L);
        kb.setTenantId(1L);
        kb.setClassId(11L);
        kb.setTargetType("KB_DOCUMENT");
        kb.setTargetId(999L);
        kb.setBindingWeight(BigDecimal.valueOf(2.0));

        when(bindingMapper.listDataBindings(1L, null)).thenReturn(List.of(db));
        when(bindingMapper.listKnowledgeBindings(1L, null)).thenReturn(List.of(kb));
        when(bindingMapper.listActions(1L, null)).thenReturn(List.of());
        when(downstreamClient.fetchTableColumns(eq("data-warehouse"), eq("missing_table"), any()))
                .thenReturn(List.of());
        when(downstreamClient.checkKnowledgeAssetExists(eq("KB_DOCUMENT"), eq(999L), any()))
                .thenReturn(false);

        OntologyHubDtos.DriftCheckVO drift = governanceService.driftCheck(new OntologyHubDtos.DriftCheckReq(null));
        assertEquals(2, drift.totalChecked());
        assertEquals(2, drift.driftedCount());
        verify(bindingMapper).updateDataBindingDrift(1L, 301L, "DRIFTED");
        verify(bindingMapper).updateKnowledgeBindingDrift(1L, 302L, "DRIFTED");

        // 快照发布与回滚应广播 RocketMQ 事件
        OntVersionSnapshot snap = new OntVersionSnapshot();
        snap.setId(501L);
        snap.setTenantId(1L);
        snap.setVersionTag("v1.0.0");
        snap.setSnapshotJson("{\"classes\":[],\"properties\":[],\"relations\":[],\"dataBindings\":[],\"knowledgeBindings\":[],\"actions\":[]}");
        when(bindingMapper.findSnapshotById(1L, 501L)).thenReturn(snap);

        OntVersionSnapshot rolled = governanceService.rollbackSnapshot(501L);
        assertNotNull(rolled);
        verify(rocketMQTemplate, atLeastOnce()).convertAndSend(eq(OntologyEventPublisher.ONTOLOGY_CHANGED_TOPIC), anyString());
    }

    @Test
    void dispatchShouldRejectMissingRequiredSlotBeforeAnyDownstreamCall() {
        OntAction action = toolAction("create_snapshot", "{\"datasetId\":\"datasetId\"}", "[\"datasetId\"]");
        when(bindingMapper.findActionByCode(1L, "create_snapshot")).thenReturn(action);
        when(bindingMapper.listDataBindings(1L, 11L)).thenReturn(List.of(dataBinding("id")));
        properties.getMessages().put(OntologyProperties.MSG_ACTION_REQUIRED_SLOTS_MISSING,
                "action={action} slots={slots}");

        BusinessException ex = assertThrows(BusinessException.class, () ->
                semanticEngineService.dispatchAction("create_snapshot",
                        new OntologyHubDtos.ActionDispatchReq(List.of(), Map.of(), false, null)));

        assertEquals(400, ex.getCode());
        assertTrue(ex.getMessage().contains("create_snapshot"));
        assertTrue(ex.getMessage().contains("datasetId"));
        verifyNoInteractions(downstreamClient);
    }

    @Test
    void dispatchDirectActionShouldMaskIpUsingMatchedBindingRules() {
        OntAction action = toolAction("dw_dataset_query", "{\"datasetId\":\"datasetId\"}", "[\"datasetId\"]");
        action.setTargetService("data-warehouse");
        action.setHttpMethod("POST");
        action.setEndpointPath("/api/warehouse/ai/query");
        when(bindingMapper.findActionByCode(1L, "dw_dataset_query")).thenReturn(action);

        OntDataBinding binding = dataBinding("id");
        binding.setDatasetOrTable("386149559488741376");
        binding.setMaskRuleCodesJson("[\"IP\"]");
        when(bindingMapper.listDataBindings(anyLong(), eq(11L))).thenReturn(List.of(binding));
        when(bindingMapper.listDataBindings(anyLong(), isNull())).thenReturn(List.of(binding));

        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", 1);
        row.put("login_ip", "172.30.0.14");
        Map<String, Object> raw = Map.of(
                "code", 200,
                "data", Map.of("records", List.of(row), "total", 1));
        when(downstreamClient.dispatchDirectRestAction(
                eq("data-warehouse"), eq("POST"), eq("/api/warehouse/ai/query"), any(), anyString(), any()))
                .thenReturn(raw);
        OntologyDownstreamClient realClient = new OntologyDownstreamClient(properties);
        when(downstreamClient.maskRow(any(), any()))
                .thenAnswer(inv -> realClient.maskRow(inv.getArgument(0), inv.getArgument(1)));

        OntologyHubDtos.ActionDispatchVO vo = semanticEngineService.dispatchAction(
                "dw_dataset_query",
                new OntologyHubDtos.ActionDispatchReq(
                        List.of(), Map.of("datasetId", "386149559488741376"), false, null));

        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) ((Map<String, Object>) vo.result().get("result")).get("data");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> records = (List<Map<String, Object>>) data.get("records");
        assertEquals("172.30.*.*", records.getFirst().get("login_ip"));
        assertFalse(String.valueOf(vo.result()).contains("172.30.0.14"), "动作分派结果不得包含明文 IP");
    }

    @Test
    void dispatchDirectActionShouldMaskUsingBindingOfAnotherClassMatchedByDatasetIdentifier() {
        // 通用动作（如按 datasetId 查询）挂在不含数据绑定的通用本体类上，
        // 脱敏规则却配置在业务类的绑定里，必须按数据集标识跨类匹配，且兼容 ds: 前缀。
        OntAction action = toolAction("dw_dataset_query", "{\"datasetId\":\"datasetId\"}", "[\"datasetId\"]");
        action.setClassId(9001L);
        action.setTargetService("data-warehouse");
        action.setHttpMethod("POST");
        action.setEndpointPath("/api/warehouse/ai/query");
        when(bindingMapper.findActionByCode(1L, "dw_dataset_query")).thenReturn(action);

        OntDataBinding binding = dataBinding("id");
        binding.setId(404L);
        binding.setClassId(7001L);
        binding.setDatasetOrTable("ds:386149559488741376");
        binding.setMaskRuleCodesJson("[\"IP\"]");
        when(bindingMapper.listDataBindings(anyLong(), eq(9001L))).thenReturn(List.of());
        when(bindingMapper.listDataBindings(anyLong(), isNull())).thenReturn(List.of(binding));

        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", 1);
        row.put("login_ip", "172.30.0.14");
        Map<String, Object> raw = Map.of(
                "code", 200,
                "data", Map.of("records", List.of(row), "total", 1));
        when(downstreamClient.dispatchDirectRestAction(
                eq("data-warehouse"), eq("POST"), eq("/api/warehouse/ai/query"), any(), anyString(), any()))
                .thenReturn(raw);
        OntologyDownstreamClient realClient = new OntologyDownstreamClient(properties);
        when(downstreamClient.maskRow(any(), any()))
                .thenAnswer(inv -> realClient.maskRow(inv.getArgument(0), inv.getArgument(1)));

        OntologyHubDtos.ActionDispatchVO vo = semanticEngineService.dispatchAction(
                "dw_dataset_query",
                new OntologyHubDtos.ActionDispatchReq(
                        List.of(), Map.of("datasetId", "386149559488741376"), false, null));

        assertFalse(String.valueOf(vo.result()).contains("172.30.0.14"), "跨类绑定的脱敏规则必须生效");
        assertTrue(String.valueOf(vo.result()).contains("172.30.*.*"), "应输出掩码后的 IP");
    }

    @Test
    void dispatchDirectActionShouldKeepResponseWhenBindingHasNoMaskRule() {
        OntAction action = toolAction("dw_dataset_query", "{\"datasetId\":\"datasetId\"}", "[\"datasetId\"]");
        action.setTargetService("data-warehouse");
        action.setHttpMethod("POST");
        action.setEndpointPath("/api/warehouse/ai/query");
        when(bindingMapper.findActionByCode(1L, "dw_dataset_query")).thenReturn(action);

        OntDataBinding binding = dataBinding("id");
        binding.setDatasetOrTable("386149559488741376");
        binding.setMaskRuleCodesJson("[]");
        when(bindingMapper.listDataBindings(anyLong(), eq(11L))).thenReturn(List.of(binding));
        when(bindingMapper.listDataBindings(anyLong(), isNull())).thenReturn(List.of(binding));

        Map<String, Object> raw = Map.of("code", 200, "data", Map.of("total", 3));
        when(downstreamClient.dispatchDirectRestAction(
                eq("data-warehouse"), eq("POST"), eq("/api/warehouse/ai/query"), any(), anyString(), any()))
                .thenReturn(raw);

        OntologyHubDtos.ActionDispatchVO vo = semanticEngineService.dispatchAction(
                "dw_dataset_query",
                new OntologyHubDtos.ActionDispatchReq(
                        List.of(), Map.of("datasetId", "386149559488741376"), false, null));

        assertEquals(raw, vo.result().get("result"));
    }

    @Test
    void dispatchShouldAcceptObjectIdsForIdentitySlotAndDropRawObjectIdsParam() {
        OntAction action = toolAction("create_snapshot", "{\"id\":\"datasetId\"}", "[\"datasetId\"]");
        when(bindingMapper.findActionByCode(1L, "create_snapshot")).thenReturn(action);
        when(bindingMapper.listDataBindings(1L, 11L)).thenReturn(List.of(dataBinding("id")));
        when(downstreamClient.dispatchAgentAction(eq("TOOL"), eq("snapshot_tool"), any(), anyString(), any()))
                .thenReturn(Map.of("runId", "run-1"));

        semanticEngineService.dispatchAction("create_snapshot",
                new OntologyHubDtos.ActionDispatchReq(List.of("42"), Map.of(), false, null));

        ArgumentCaptor<Map<String, Object>> params = ArgumentCaptor.forClass(Map.class);
        verify(downstreamClient).dispatchAgentAction(eq("TOOL"), eq("snapshot_tool"), params.capture(), anyString(), any());
        assertEquals("42", params.getValue().get("datasetId"));
        assertFalse(params.getValue().containsKey("objectIds"), "objectIds 不得作为独立参数透传下游");
    }

    @Test
    void dispatchSkillShouldUseTheSameSlotValidation() {
        OntAction action = new OntAction();
        action.setId(403L);
        action.setTenantId(1L);
        action.setClassId(11L);
        action.setActionCode("kb_digest");
        action.setActionName("知识摘要");
        action.setTargetType("SKILL");
        action.setTargetCode("kb_digest_skill");
        action.setRequiredSlots("[\"datasetId\"]");
        action.setRequiredPermCode("ops:restart");
        action.setEnabled(true);
        when(bindingMapper.findActionByCode(1L, "kb_digest")).thenReturn(action);
        when(bindingMapper.listDataBindings(1L, 11L)).thenReturn(List.of(dataBinding("id")));

        BusinessException ex = assertThrows(BusinessException.class, () ->
                semanticEngineService.dispatchAction("kb_digest",
                        new OntologyHubDtos.ActionDispatchReq(List.of(), Map.of(), false, null)));

        assertEquals(400, ex.getCode());
        verifyNoInteractions(downstreamClient);
    }

    @Test
    void dispatchWithoutRequiredSlotsShouldNotInjectObjectIds() {
        OntAction action = toolAction("restart_node", "{\"node\":\"nodeId\"}", null);
        when(bindingMapper.findActionByCode(1L, "restart_node")).thenReturn(action);
        when(downstreamClient.dispatchAgentAction(eq("TOOL"), eq("snapshot_tool"), any(), anyString(), any()))
                .thenReturn(Map.of("runId", "run-2"));

        semanticEngineService.dispatchAction("restart_node",
                new OntologyHubDtos.ActionDispatchReq(List.of("N-1"), Map.of("node", "node-01"), false, null));

        ArgumentCaptor<Map<String, Object>> params = ArgumentCaptor.forClass(Map.class);
        verify(downstreamClient).dispatchAgentAction(eq("TOOL"), eq("snapshot_tool"), params.capture(), anyString(), any());
        assertEquals("node-01", params.getValue().get("nodeId"));
        assertFalse(params.getValue().containsKey("objectIds"));
    }

    @Test
    void dryRunShouldResolveParamsWithoutRejectingMissingSlots() {
        OntAction action = toolAction("create_snapshot", "{\"datasetId\":\"datasetId\"}", "[\"datasetId\"]");
        when(bindingMapper.findActionByCode(1L, "create_snapshot")).thenReturn(action);
        when(bindingMapper.listDataBindings(1L, 11L)).thenReturn(List.of(dataBinding("id")));

        OntologyHubDtos.ActionDryRunVO dryRun = semanticEngineService.dryRunAction(
                "create_snapshot", new OntologyHubDtos.ActionDryRunReq(List.of(), Map.of()));

        assertTrue(dryRun.permitted());
        assertFalse(dryRun.mappedParams().containsKey("datasetId"));
    }

    @Test
    void driftCheckShouldFlagToolWithBlankEndpointAndAcceptWellFormedTool() {
        OntAction broken = new OntAction();
        broken.setId(601L);
        broken.setTenantId(1L);
        broken.setClassId(11L);
        broken.setActionCode("broken_tool");
        broken.setTargetType("TOOL");
        broken.setTargetService("data-warehouse");
        broken.setHttpMethod("POST");
        broken.setEndpointPath("");

        OntAction healthy = new OntAction();
        healthy.setId(602L);
        healthy.setTenantId(1L);
        healthy.setClassId(11L);
        healthy.setActionCode("healthy_tool");
        healthy.setTargetType("TOOL");
        healthy.setTargetService("data-warehouse");
        healthy.setHttpMethod("POST");
        healthy.setEndpointPath("/internal/ontology/preview-objects");
        healthy.setParamMappingJson("{}");

        when(bindingMapper.listDataBindings(1L, null)).thenReturn(List.of());
        when(bindingMapper.listKnowledgeBindings(1L, null)).thenReturn(List.of());
        when(bindingMapper.listActions(1L, null)).thenReturn(List.of(broken, healthy));
        when(downstreamClient.isSupportedDirectService("data-warehouse")).thenReturn(true);
        registerDriftMessages();

        OntologyHubDtos.DriftCheckVO drift = governanceService.driftCheck(new OntologyHubDtos.DriftCheckReq(null));

        assertEquals(2, drift.totalChecked());
        assertEquals(1, drift.driftedCount());
        OntologyHubDtos.DriftItem brokenItem = drift.items().stream()
                .filter(i -> "broken_tool".equals(i.target())).findFirst().orElseThrow();
        assertEquals("DRIFTED", brokenItem.status());
        assertTrue(brokenItem.detail().contains("端点路径为空"));
        OntologyHubDtos.DriftItem healthyItem = drift.items().stream()
                .filter(i -> "healthy_tool".equals(i.target())).findFirst().orElseThrow();
        assertEquals("SYNCED", healthyItem.status());
        verify(bindingMapper).updateActionDrift(1L, 601L, "DRIFTED");
        verify(bindingMapper).updateActionDrift(1L, 602L, "SYNCED");
    }

    @Test
    void driftCheckShouldFlagSkillWithoutTargetCodeAndTreatUnreachableSkillAsUnknown() {
        OntAction blankTarget = new OntAction();
        blankTarget.setId(611L);
        blankTarget.setTenantId(1L);
        blankTarget.setClassId(11L);
        blankTarget.setActionCode("blank_skill");
        blankTarget.setTargetType("SKILL");
        blankTarget.setTargetCode("");

        OntAction unreachable = new OntAction();
        unreachable.setId(612L);
        unreachable.setTenantId(1L);
        unreachable.setClassId(11L);
        unreachable.setActionCode("unreachable_skill");
        unreachable.setTargetType("SKILL");
        unreachable.setTargetCode("kb_digest_skill");

        when(bindingMapper.listDataBindings(1L, null)).thenReturn(List.of());
        when(bindingMapper.listKnowledgeBindings(1L, null)).thenReturn(List.of());
        when(bindingMapper.listActions(1L, null)).thenReturn(List.of(blankTarget, unreachable));
        when(downstreamClient.checkAgentTargetEnabled(eq("SKILL"), eq("kb_digest_skill"), any())).thenReturn(null);
        registerDriftMessages();

        OntologyHubDtos.DriftCheckVO drift = governanceService.driftCheck(new OntologyHubDtos.DriftCheckReq(null));

        assertEquals(2, drift.totalChecked());
        assertEquals(1, drift.driftedCount());
        assertEquals(1, drift.degradedCount());
        verify(bindingMapper).updateActionDrift(1L, 611L, "DRIFTED");
        verify(bindingMapper, org.mockito.Mockito.never()).updateActionDrift(1L, 612L, "DRIFTED");
    }

    @Test
    void classCatalogShouldDeduplicateByCodeAndKeepClassesWithoutActions() {
        OntClass baseline = ontClass(10L, 0L, "order", "订单", true);
        OntClass tenantExt = ontClass(11L, 1L, "order", "企业订单", false);
        OntClass exceptionLog = ontClass(21L, 1L, "ExceptionLog", "异常日志", false);

        when(classMapper.selectAllWithBaseline(1L)).thenReturn(List.of(tenantExt, baseline, exceptionLog));
        when(bindingMapper.countDataBindingsByClass(1L))
                .thenReturn(List.of(classCount(10L, 1L, 1L), classCount(11L, 2L, 1L)));
        when(bindingMapper.countKnowledgeBindingsByClass(1L)).thenReturn(List.of(classCount(11L, 1L, 1L)));
        when(bindingMapper.countActionsByClass(1L)).thenReturn(List.of(classCount(10L, 2L, 1L)));

        OntologyHubDtos.ClassCatalogVO catalog = bindingService.classCatalog();

        assertEquals(2, catalog.total());
        OntologyHubDtos.ClassCatalogItem order = catalog.items().stream()
                .filter(i -> "order".equals(i.classCode())).findFirst().orElseThrow();
        assertEquals("企业订单", order.className());
        assertFalse(order.platformBase());
        assertEquals(2L, order.dataBindingCount());
        assertEquals(1L, order.knowledgeBindingCount());
        assertEquals(1L, order.actionCount());
        assertEquals(2L, order.actionTotal());
        assertTrue(order.previewable());

        OntologyHubDtos.ClassCatalogItem log = catalog.items().stream()
                .filter(i -> "ExceptionLog".equals(i.classCode())).findFirst().orElseThrow();
        assertEquals(0L, log.actionCount());
        assertEquals(0L, log.actionTotal());
        assertEquals(0L, log.dataBindingCount());
        assertFalse(log.previewable());
    }

    @Test
    void availableActionsShouldQueryEnabledOnlyAndEnrichClassCode() {
        OntAction enabled = new OntAction();
        enabled.setId(701L);
        enabled.setTenantId(1L);
        enabled.setClassId(21L);
        enabled.setActionCode("query_exception_log");
        enabled.setEnabled(true);
        when(bindingMapper.listAvailableActions(1L, null)).thenReturn(List.of(enabled));
        when(classMapper.selectById(1L, 21L)).thenReturn(ontClass(21L, 1L, "ExceptionLog", "异常日志", false));

        List<OntAction> actions = bindingService.listAvailableActions(null);

        assertEquals(1, actions.size());
        assertEquals("ExceptionLog", actions.getFirst().getClassCode());
        verify(bindingMapper, org.mockito.Mockito.never()).listActions(1L, null);
    }

    @Test
    void managementActionListShouldStillReturnDisabledActions() {
        OntAction disabled = new OntAction();
        disabled.setId(702L);
        disabled.setTenantId(1L);
        disabled.setClassId(21L);
        disabled.setActionCode("legacy_exception_query");
        disabled.setEnabled(false);
        when(bindingMapper.listActions(1L, null)).thenReturn(List.of(disabled));
        when(classMapper.selectById(1L, 21L)).thenReturn(ontClass(21L, 1L, "ExceptionLog", "异常日志", false));

        List<OntAction> actions = bindingService.listActions(null);

        assertEquals(1, actions.size());
        assertFalse(actions.getFirst().getEnabled());
        assertEquals("ExceptionLog", actions.getFirst().getClassCode());
        verify(bindingMapper, org.mockito.Mockito.never()).listAvailableActions(1L, null);
    }

    @Test
    void semanticContextShouldRejectClassOutsideConfiguredAllowedStatuses() {
        OntClass draft = new OntClass();
        draft.setId(21L);
        draft.setTenantId(1L);
        draft.setCode("ExceptionLog");
        draft.setName("异常日志");
        draft.setApprovalStatus("DRAFT");
        when(classMapper.selectByCodeWithBaseline(1L, "ExceptionLog")).thenReturn(List.of(draft));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> semanticEngineService.getSemanticContext("ExceptionLog"));

        assertEquals(403, ex.getCode());
        assertTrue(ex.getMessage().contains("ExceptionLog"), "文案应包含本体类编码");
        assertTrue(ex.getMessage().contains("DRAFT"), "文案应包含当前审批状态");
    }

    @Test
    void approvalAllowedStatusesShouldBeConfigDrivenAndCacheMustNotBypassGate() {
        OntClass order = new OntClass();
        order.setId(11L);
        order.setTenantId(1L);
        order.setCode("order");
        order.setName("订单");
        order.setApprovalStatus("DRAFT");
        stubSingleClass(order);

        // 配置允许 DRAFT 时同一份数据可查，说明判定完全跟随配置
        properties.getApproval().setAllowedStatuses(List.of("DRAFT"));
        assertDoesNotThrow(() -> semanticEngineService.getSemanticContext("order"));

        // 只改配置，不重启不改代码；已缓存的上下文仍必须被门禁拦住
        properties.getApproval().setAllowedStatuses(List.of("APPROVED"));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> semanticEngineService.getSemanticContext("order"));
        assertEquals(403, ex.getCode());
    }

    @Test
    void approvalGateShouldFailClosedWhenAllowedStatusesNotConfigured() {
        OntClass order = new OntClass();
        order.setId(11L);
        order.setTenantId(1L);
        order.setCode("order");
        order.setName("订单");
        order.setApprovalStatus("APPROVED");
        when(classMapper.selectByCodeWithBaseline(1L, "order")).thenReturn(List.of(order));
        properties.getApproval().setAllowedStatuses(List.of());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> semanticEngineService.getSemanticContext("order"));

        assertEquals(500, ex.getCode());
        assertTrue(ex.getMessage().contains("未配置"), "未配置时必须给出可诊断提示");
    }

    @Test
    void dispatchShouldRejectActionWhoseOwnerClassIsNotApproved() {
        OntAction action = toolAction("restart_node", "{\"node\":\"nodeId\"}", null);
        OntClass draft = new OntClass();
        draft.setId(11L);
        draft.setTenantId(1L);
        draft.setCode("ExceptionLog");
        draft.setName("异常日志");
        draft.setApprovalStatus("DRAFT");
        when(bindingMapper.findActionByCode(1L, "restart_node")).thenReturn(action);
        when(classMapper.selectById(1L, 11L)).thenReturn(draft);

        BusinessException ex = assertThrows(BusinessException.class, () ->
                semanticEngineService.dispatchAction("restart_node",
                        new OntologyHubDtos.ActionDispatchReq(List.of("N-1"), Map.of("node", "node-01"), false, null)));

        assertEquals(403, ex.getCode());
        assertTrue(ex.getMessage().contains("ExceptionLog"));
        verifyNoInteractions(downstreamClient);
    }

    @Test
    void classCatalogShouldHideClassesOutsideAllowedStatuses() {
        OntClass approved = ontClass(10L, 0L, "order", "订单", true);
        OntClass draft = ontClass(21L, 1L, "ExceptionLog", "异常日志", false);
        draft.setApprovalStatus("DRAFT");
        when(classMapper.selectAllWithBaseline(1L)).thenReturn(List.of(approved, draft));
        when(bindingMapper.countDataBindingsByClass(1L)).thenReturn(List.of());
        when(bindingMapper.countKnowledgeBindingsByClass(1L)).thenReturn(List.of());
        when(bindingMapper.countActionsByClass(1L)).thenReturn(List.of());

        OntologyHubDtos.ClassCatalogVO catalog = bindingService.classCatalog();

        assertEquals(1, catalog.total());
        assertEquals("order", catalog.items().getFirst().classCode());
    }

    private void stubSingleClass(OntClass item) {
        when(classMapper.selectByCodeWithBaseline(1L, item.getCode())).thenReturn(List.of(item));
        when(propertyMapper.selectByClassIds(any())).thenReturn(List.of());
        when(relationMapper.selectAllWithBaseline(1L)).thenReturn(List.of());
        when(bindingMapper.listDataBindings(1L, null)).thenReturn(List.of());
        when(bindingMapper.listKnowledgeBindings(1L, null)).thenReturn(List.of());
        when(bindingMapper.listActions(1L, null)).thenReturn(List.of());
    }

    private void registerDriftMessages() {
        properties.getMessages().put("action-drift-synced", "动作结构校验通过");
        properties.getMessages().put("action-drift-target-disabled", "关联 Tool/Skill 已停用或不存在");
        properties.getMessages().put("action-drift-downstream-unreachable", "校验所需下游服务不可达");
        properties.getMessages().put("action-drift-service-unsupported", "目标服务未配置可用基址: {service}");
        properties.getMessages().put("action-drift-endpoint-path-blank", "端点路径为空");
        properties.getMessages().put("action-drift-endpoint-path-invalid", "端点路径必须以 / 开头: {path}");
        properties.getMessages().put("action-drift-endpoint-placeholder-unmapped", "端点占位符缺少参数来源: {slots}");
        properties.getMessages().put("action-drift-param-mapping-invalid", "param_mapping_json 不是合法的 JSON 对象");
        properties.getMessages().put("action-drift-required-slots-invalid", "required_slots 不是合法的 JSON 数组");
        properties.getMessages().put("action-drift-http-method-blank", "HTTP 方法为空");
        properties.getMessages().put("action-drift-http-method-invalid", "HTTP 方法不受支持: {method}");
        properties.getMessages().put("action-drift-target-code-blank", "SKILL 目标编码为空");
        properties.getMessages().put("action-drift-target-type-unsupported", "动作目标类型不受支持: {type}");
    }

    private static OntAction toolAction(String code, String paramMappingJson, String requiredSlots) {
        OntAction action = new OntAction();
        action.setId(402L);
        action.setTenantId(1L);
        action.setClassId(11L);
        action.setActionCode(code);
        action.setActionName(code);
        action.setTargetType("TOOL");
        action.setTargetCode("snapshot_tool");
        action.setParamMappingJson(paramMappingJson);
        action.setRequiredSlots(requiredSlots);
        action.setRequiredPermCode("ops:restart");
        action.setEnabled(true);
        return action;
    }

    private static OntDataBinding dataBinding(String primaryKeyField) {
        OntDataBinding binding = new OntDataBinding();
        binding.setId(303L);
        binding.setTenantId(1L);
        binding.setClassId(11L);
        binding.setSourceService("data-warehouse");
        binding.setDatasetOrTable("dw_demo");
        binding.setPrimaryKeyField(primaryKeyField);
        binding.setDisplayField("name");
        binding.setEnabled(true);
        return binding;
    }

    private static OntClass ontClass(long id, long tenantId, String code, String name, boolean platformBase) {
        OntClass item = new OntClass();
        item.setId(id);
        item.setTenantId(tenantId);
        item.setCode(code);
        item.setName(name);
        item.setApprovalStatus("APPROVED");
        item.setIsPlatformBase(platformBase);
        return item;
    }

    private static OntBindingMapper.ClassCount classCount(long classId, long total, long enabled) {
        OntBindingMapper.ClassCount row = new OntBindingMapper.ClassCount();
        row.setClassId(classId);
        row.setTotal(total);
        row.setEnabled(enabled);
        return row;
    }
}
