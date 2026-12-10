package com.aidemo.api.agent.dag;

import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.config.TenantContext;
import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NodeExecutorTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Mock
    private InternalServiceClient serviceClient;

    private TenantContext.Ctx ctx() {
        return new TenantContext.Ctx(1L, 10L, "u", Set.of("USER"));
    }

    @Test
    void kbNodeShouldRejectUnboundEntityClassInsteadOfGuessing() {
        KbNodeExecutor executor = new KbNodeExecutor(serviceClient, new AiAgentProperties(), JSON);
        when(serviceClient.fetchEntityBinding(eq("UnknownClass"), any(), any())).thenReturn(null);

        DagPlan.DagNode node = new DagPlan.DagNode("s1", DagPlan.AgentKind.KB, DagPlan.ExecutionMode.PARALLEL,
                List.of(), Map.of(), Map.of("retrievalMode", "ENTITY_RECALL_MODE", "entityType", "UnknownClass", "query", "q"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> executor.execute(node, Map.of(), new AgentExecutionContext(), ctx(), "t"));
        assertEquals(404, ex.getCode());
    }

    @Test
    void kbNodeShouldNotLeakEntityIdsIntoSummary() {
        KbNodeExecutor executor = new KbNodeExecutor(serviceClient, new AiAgentProperties(), JSON);
        when(serviceClient.fetchEntityBinding(eq("Product"), any(), any())).thenReturn(
                new InternalServiceClient.EntityBindingInfo("Product", 1L, "METADATA", "sku_id", "LOW",
                        "ds:10", "sku_id", "sku_name", null, List.of()));
        ObjectNode resp = JSON.createObjectNode();
        resp.putArray("entityIds").add("SKU-1001").add("SKU-1002");
        resp.put("idKind", "PRIMARY_KEY");
        resp.put("truncated", true);
        resp.put("totalBeforeTruncate", 2);
        resp.put("topK", 2);
        resp.putArray("citations");
        when(serviceClient.postJson(eq(InternalServiceClient.SVC_KB), eq("/internal/kb/entity-recall"), any(), any(), any()))
                .thenReturn(resp);

        DagPlan.DagNode node = new DagPlan.DagNode("s1", DagPlan.AgentKind.KB, DagPlan.ExecutionMode.PARALLEL,
                List.of(), Map.of(), Map.of("retrievalMode", "ENTITY_RECALL_MODE", "entityType", "Product", "query", "wifi"));
        AgentEvidence ev = executor.execute(node, Map.of(), new AgentExecutionContext(), ctx(), "t");

        assertFalse(ev.summary().contains("SKU-1001"));
        assertTrue(ev.summary().contains("truncated=true"));
        assertEquals(List.of("SKU-1001", "SKU-1002"), ev.extractedEntities().entityIds());
    }

    @Test
    void dwNodeShouldThrowAmbiguousEntityWhenDuplicateEmployeeNamesFound() {
        DwNodeExecutor executor = new DwNodeExecutor(serviceClient, new AiAgentProperties(), JSON);
        when(serviceClient.fetchEntityBinding(eq("Employee"), any(), any())).thenReturn(
                new InternalServiceClient.EntityBindingInfo("Employee", 2L, "ALIAS_RESOLVE", null, "HIGH",
                        "ds:20", "emp_no", "emp_name", "dept_id", List.of("PHONE_MASK")));
        ObjectNode previewResp = JSON.createObjectNode();
        var arr = previewResp.putArray("records");
        arr.addObject().put("emp_no", "E001").put("emp_name", "张伟");
        arr.addObject().put("emp_no", "E002").put("emp_name", "张伟");
        when(serviceClient.postJson(eq(InternalServiceClient.SVC_DW), eq("/internal/ontology/preview-objects"), any(), any(), any()))
                .thenReturn(previewResp);

        DagPlan.DagNode node = new DagPlan.DagNode("s2", DagPlan.AgentKind.DW, DagPlan.ExecutionMode.CHAINED,
                List.of("s1"), Map.of(), Map.of());
        Map<String, Object> resolved = Map.of(
                "entity_type", "Employee",
                "entity_ids", List.of("张伟"),
                "id_kind", "CANDIDATE_NAME");

        DwNodeExecutor.AmbiguousEntityException ex = assertThrows(DwNodeExecutor.AmbiguousEntityException.class,
                () -> executor.execute(node, resolved, new AgentExecutionContext(), ctx(), "t"));
        assertEquals(List.of("E001", "E002"), ex.matchedPrimaryKeys());
    }
}
