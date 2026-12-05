package com.aidemo.api.ontology;

import com.aidemo.api.ontology.client.OntologyDownstreamClient;
import com.aidemo.api.ontology.config.OntologyPermissionChecker;
import com.aidemo.api.ontology.config.OntologyProperties;
import com.aidemo.api.ontology.config.TenantContext;
import com.aidemo.api.ontology.controller.OntologyHubController;
import com.aidemo.api.ontology.dto.OntologyDtos;
import com.aidemo.api.ontology.dto.OntologyHubDtos;
import com.aidemo.api.ontology.entity.OntAction;
import com.aidemo.api.ontology.entity.OntClass;
import com.aidemo.api.ontology.entity.OntDataBinding;
import com.aidemo.api.ontology.entity.OntRelation;
import com.aidemo.api.ontology.mapper.OntBindingMapper;
import com.aidemo.api.ontology.mapper.OntClassMapper;
import com.aidemo.api.ontology.mapper.OntPropertyMapper;
import com.aidemo.api.ontology.mapper.OntRelationMapper;
import com.aidemo.api.ontology.service.ApprovalTicketService;
import com.aidemo.api.ontology.service.OntBindingService;
import com.aidemo.api.ontology.service.OntGovernanceService;
import com.aidemo.api.ontology.service.OntModelService;
import com.aidemo.api.ontology.service.OntSemanticEngineService;
import com.aidemo.api.ontology.service.OntologyCacheService;
import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OntologySecurityHardeningTest {

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("TenantContext.require() 上下文为空时 fail-closed 抛 401")
    void tenantContextRequireFailsClosedWhenEmpty() {
        TenantContext.clear();
        BusinessException ex = assertThrows(BusinessException.class, TenantContext::require);
        assertEquals(401, ex.getCode());
    }

    @Test
    @DisplayName("管理面写接口无对应按钮权限时返回 403")
    void managementWriteEndpointRejectsUnauthorizedUser() {
        TenantContext.set(new TenantContext.Ctx(1L, 100L, Set.of("ontology:classes:page")));
        OntologyHubController controller = new OntologyHubController(
                mock(OntModelService.class),
                mock(OntBindingService.class),
                mock(OntSemanticEngineService.class),
                mock(OntGovernanceService.class),
                new OntologyPermissionChecker());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.saveDataBinding(new OntologyDtos.DataBindingReq(
                        null, 1L, "data-warehouse", "ds:1", "id", "name", null, null, null, true)));
        assertEquals(403, ex.getCode());

        BusinessException exModel = assertThrows(BusinessException.class,
                () -> controller.createClass(new OntologyDtos.ClassReq(null, 0L, "X", "X", null, false, null)));
        assertEquals(403, exModel.getCode());
    }

    @Test
    @DisplayName("关联对象展开 expandRelatedObjectsBatch 下推目标绑定的 rowScopeFilter")
    @SuppressWarnings("unchecked")
    void expandRelatedObjectsPushesRowScopeFilter() {
        TenantContext.set(new TenantContext.Ctx(1L, 10L, Set.of("ontology:objects:page")));

        OntClassMapper classMapper = mock(OntClassMapper.class);
        OntPropertyMapper propertyMapper = mock(OntPropertyMapper.class);
        OntRelationMapper relationMapper = mock(OntRelationMapper.class);
        OntBindingMapper bindingMapper = mock(OntBindingMapper.class);
        OntologyCacheService cacheService = mock(OntologyCacheService.class);
        OntologyDownstreamClient downstreamClient = mock(OntologyDownstreamClient.class);

        OntClass userClass = new OntClass();
        userClass.setId(1L);
        userClass.setTenantId(1L);
        userClass.setCode("User");
        userClass.setName("用户");
        userClass.setApprovalStatus("APPROVED");

        OntClass deptClass = new OntClass();
        deptClass.setId(2L);
        deptClass.setTenantId(1L);
        deptClass.setCode("Department");
        deptClass.setName("部门");
        deptClass.setApprovalStatus("APPROVED");

        when(classMapper.selectByCodeWithBaseline(1L, "User")).thenReturn(List.of(userClass));
        when(classMapper.selectByCodeWithBaseline(1L, "Department")).thenReturn(List.of(deptClass));
        when(classMapper.selectAllWithBaseline(1L)).thenReturn(List.of(userClass, deptClass));

        OntRelation rel = new OntRelation();
        rel.setId(10L);
        rel.setSourceClassId(1L);
        rel.setTargetClassId(2L);
        rel.setCode("BELONGS_TO_DEPT");
        rel.setName("所属部门");
        when(relationMapper.selectAllWithBaseline(1L)).thenReturn(List.of(rel));

        OntDataBinding userBinding = new OntDataBinding();
        userBinding.setId(101L);
        userBinding.setClassId(1L);
        userBinding.setSourceService("data-warehouse");
        userBinding.setDatasetOrTable("ds:1");
        userBinding.setPrimaryKeyField("id");
        userBinding.setDisplayField("real_name");
        userBinding.setRowScopeField("dept_id");
        userBinding.setEnabled(true);

        OntDataBinding deptBinding = new OntDataBinding();
        deptBinding.setId(102L);
        deptBinding.setClassId(2L);
        deptBinding.setSourceService("data-warehouse");
        deptBinding.setDatasetOrTable("ds:2");
        deptBinding.setPrimaryKeyField("id");
        deptBinding.setDisplayField("dept_name");
        deptBinding.setRowScopeField("id");
        deptBinding.setEnabled(true);

        when(bindingMapper.listDataBindings(1L, null)).thenReturn(List.of(userBinding, deptBinding));

        when(downstreamClient.resolveUserOrgScope(any()))
                .thenReturn(new OntologyDownstreamClient.UserScope(1L, 10L, List.of(5L, 6L), Set.of()));
        when(downstreamClient.previewControlledObjects(eq("data-warehouse"), any(), any()))
                .thenReturn(new OntologyDownstreamClient.ControlledPreviewResult(
                        List.of(Map.of("id", "5", "real_name", "Bean")), 1L, false, null));
        when(downstreamClient.maskRow(any(), any())).thenAnswer(inv -> inv.getArgument(0));

        OntologyProperties props = new OntologyProperties();
        props.getApproval().setAllowedStatuses(List.of("APPROVED"));
        OntSemanticEngineService service = new OntSemanticEngineService(
                classMapper, propertyMapper, relationMapper, bindingMapper,
                cacheService, downstreamClient, props, new ObjectMapper());

        service.previewObjects("User", new OntologyHubDtos.PreviewObjectsReq(
                null, null, null, true, 1, 1, 10));

        ArgumentCaptor<Map<String, Object>> queryCaptor = ArgumentCaptor.forClass(Map.class);
        verify(downstreamClient, org.mockito.Mockito.times(2))
                .previewControlledObjects(eq("data-warehouse"), queryCaptor.capture(), any());
        Map<String, Object> relatedBatchQuery = queryCaptor.getAllValues().get(1);
        assertEquals("ds:2", relatedBatchQuery.get("datasetOrTable"));
        assertNotNull(relatedBatchQuery.get("rowScopeFilter"));
        Map<String, Object> scopeMap = (Map<String, Object>) relatedBatchQuery.get("rowScopeFilter");
        assertEquals("id", scopeMap.get("field"));
        assertEquals(List.of(5L, 6L), scopeMap.get("deptIds"));
    }

    @Test
    @DisplayName("高危 Action 拦截伪造 approved=true，并校验审批票据参数摘要与一次性核销")
    void highRiskActionEnforcesServerApprovalTicket() {
        TenantContext.set(new TenantContext.Ctx(1L, 77L, Set.of("ops:restart", OntologyPermissionChecker.PERM_ACTION_APPROVE)));

        OntBindingMapper bindingMapper = mock(OntBindingMapper.class);
        OntologyDownstreamClient downstreamClient = mock(OntologyDownstreamClient.class);
        OntAction action = new OntAction();
        action.setId(9L);
        action.setTenantId(1L);
        action.setActionCode("restart_job");
        action.setActionName("重启作业");
        action.setTargetType("TOOL");
        action.setTargetCode("restart_cdc");
        action.setRequiredPermCode("ops:restart");
        action.setRequireApproval(true);
        action.setEnabled(true);
        when(bindingMapper.findActionByCode(1L, "restart_job")).thenReturn(action);
        when(downstreamClient.dispatchAgentAction(any(), any(), any(), any(), any()))
                .thenReturn(Map.of("runId", "run-123"));

        ObjectMapper mapper = new ObjectMapper();
        ApprovalTicketService ticketService = new ApprovalTicketService(null, mapper);
        OntSemanticEngineService service = new OntSemanticEngineService(
                mock(OntClassMapper.class), mock(OntPropertyMapper.class), mock(OntRelationMapper.class),
                bindingMapper, mock(OntologyCacheService.class), downstreamClient,
                new OntologyProperties(), mapper, ticketService);

        // 1. 伪造 approved=true 且无票据：必须返回 PENDING_APPROVAL 并颁发票据
        OntologyHubDtos.ActionDispatchVO pending = service.dispatchAction("restart_job",
                new OntologyHubDtos.ActionDispatchReq(List.of("100"), Map.of("mode", "safe"), true, null, null));
        assertEquals("PENDING_APPROVAL", pending.status());
        String ticketId = pending.executionId();
        assertNotNull(ticketId);

        // 2. 批准票据
        ApprovalTicketService.TicketRecord approved = service.approveActionTicket(ticketId);
        assertEquals("APPROVED", approved.status());

        // 3. 篡改参数提交票据：被 403 拦截
        BusinessException tamperEx = assertThrows(BusinessException.class, () -> service.dispatchAction("restart_job",
                new OntologyHubDtos.ActionDispatchReq(List.of("100"), Map.of("mode", "force"), true, null, ticketId)));
        assertEquals(403, tamperEx.getCode());

        // 4. 原参数携带已批准票据：成功派发并核销
        OntologyHubDtos.ActionDispatchVO dispatched = service.dispatchAction("restart_job",
                new OntologyHubDtos.ActionDispatchReq(List.of("100"), Map.of("mode", "safe"), false, null, ticketId));
        assertEquals("DISPATCHED", dispatched.status());

        // 5. 二次重放同一票据：被 403 拦截
        BusinessException replayEx = assertThrows(BusinessException.class, () -> service.dispatchAction("restart_job",
                new OntologyHubDtos.ActionDispatchReq(List.of("100"), Map.of("mode", "safe"), false, null, ticketId)));
        assertEquals(403, replayEx.getCode());
    }

    @Test
    @DisplayName("保存高危或非只读 Action 时强制校验 requiredPermCode 非空")
    void saveActionRejectsEmptyPermCodeForNonReadOnly() {
        TenantContext.set(new TenantContext.Ctx(1L, 1L, Set.of("SUPER_ADMIN")));
        OntClassMapper classMapper = mock(OntClassMapper.class);
        OntClass cls = new OntClass();
        cls.setId(1L);
        cls.setTenantId(1L);
        when(classMapper.selectById(1L, 1L)).thenReturn(cls);

        OntBindingService service = new OntBindingService(
                mock(OntBindingMapper.class), classMapper,
                new com.aidemo.common.id.SnowflakeIdGenerator(1, 1),
                new com.aidemo.api.ontology.config.OntologyProperties());

        BusinessException ex = assertThrows(BusinessException.class, () -> service.saveAction(
                new OntologyDtos.ActionReq(null, 1L, "delete_user", "删除用户", null, "desc",
                        "TOOL", "del_user", null, "", false, true)));
        assertEquals(400, ex.getCode());
        assertTrue(ex.getMessage().contains("requiredPermCode"));
    }

    @Test
    @DisplayName("OntologyApplication 启用 OperationLogAspect 且下游调用透传 X-Operator-Name/Id/Request-Id")
    void operationLogEnabledAndOperatorHeadersPropagated() throws Exception {
        org.springframework.context.annotation.Import importAnno =
                OntologyApplication.class.getAnnotation(org.springframework.context.annotation.Import.class);
        assertNotNull(importAnno);
        assertTrue(java.util.Arrays.asList(importAnno.value())
                .contains(com.aidemo.common.aspect.OperationLogAspect.class));

        com.aidemo.common.auth.InternalAuthToken.configure("test-internal-token-32bytes-long!", false);
        try {
            org.springframework.mock.web.MockHttpServletRequest req = new org.springframework.mock.web.MockHttpServletRequest();
            String ts = String.valueOf(System.currentTimeMillis() / 1000L);
            String sig = hmac("test-internal-token-32bytes-long!", "378852044603129856:" + ts);
            req.addHeader("X-User-Id", "378852044603129856");
            req.addHeader("X-Operator-Id", "378852044603129856");
            req.addHeader("X-Operator-Name", "bean");
            req.addHeader("X-Request-Id", "req-ont-123");
            req.addHeader("X-User-Ts", ts);
            req.addHeader("X-User-Sig", sig);
            req.addHeader("X-Tenant-Id", "1");
            req.addHeader("X-Tenant-Sig", com.aidemo.common.util.ServletRequestUtil.signTenant(
                    "test-internal-token-32bytes-long!", "378852044603129856", "1", ts));

            com.aidemo.api.ontology.config.TenantInterceptor interceptor =
                    new com.aidemo.api.ontology.config.TenantInterceptor(1L);
            assertTrue(interceptor.preHandle(req, new org.springframework.mock.web.MockHttpServletResponse(), new Object()));
            TenantContext.Ctx ctx = TenantContext.require();
            assertEquals("bean", ctx.operatorName());
            assertEquals("req-ont-123", ctx.requestId());

            java.util.concurrent.atomic.AtomicReference<String> seenOperatorName = new java.util.concurrent.atomic.AtomicReference<>();
            java.util.concurrent.atomic.AtomicReference<String> seenOperatorId = new java.util.concurrent.atomic.AtomicReference<>();
            java.util.concurrent.atomic.AtomicReference<String> seenRequestId = new java.util.concurrent.atomic.AtomicReference<>();
            com.sun.net.httpserver.HttpServer server = com.sun.net.httpserver.HttpServer.create(
                    new java.net.InetSocketAddress(0), 0);
            server.createContext("/internal/ontology/preview-objects", exchange -> {
                seenOperatorName.set(exchange.getRequestHeaders().getFirst("X-Operator-Name"));
                seenOperatorId.set(exchange.getRequestHeaders().getFirst("X-Operator-Id"));
                seenRequestId.set(exchange.getRequestHeaders().getFirst("X-Request-Id"));
                byte[] resp = "{\"code\":200,\"data\":{\"records\":[],\"total\":0}}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, resp.length);
                try (java.io.OutputStream os = exchange.getResponseBody()) {
                    os.write(resp);
                }
            });
            server.start();
            try {
                OntologyProperties props = new OntologyProperties();
                props.setDataWarehouseUrl("http://127.0.0.1:" + server.getAddress().getPort());
                OntologyDownstreamClient client = new OntologyDownstreamClient(props);
                client.previewControlledObjects("data-warehouse", Map.of("datasetOrTable", "ds:1"), ctx);
                assertEquals("bean", seenOperatorName.get());
                assertEquals("378852044603129856", seenOperatorId.get());
                assertEquals("req-ont-123", seenRequestId.get());
            } finally {
                server.stop(0);
            }
        } finally {
            com.aidemo.common.auth.InternalAuthToken.configure("", false);
        }
    }

    private static String hmac(String token, String payload) throws Exception {
        javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
        mac.init(new javax.crypto.spec.SecretKeySpec(
                token.getBytes(java.nio.charset.StandardCharsets.UTF_8), "HmacSHA256"));
        return java.util.HexFormat.of().formatHex(
                mac.doFinal(payload.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }
}
