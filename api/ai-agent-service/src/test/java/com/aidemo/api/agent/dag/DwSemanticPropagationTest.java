package com.aidemo.api.agent.dag;

import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.config.TenantContext;
import com.aidemo.api.agent.service.ToolResultTrimmer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DwSemanticPropagationTest {

    @Mock
    private InternalServiceClient serviceClient;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void dwNodeExecutorShouldPropagateSemanticFieldsAndOntologyBindings() throws Exception {
        DwNodeExecutor executor = new DwNodeExecutor(serviceClient, new AiAgentProperties(), objectMapper);
        TenantContext.Ctx ctx = new TenantContext.Ctx(1L, 88L, "bean", Set.of("ROLE_ADMIN"));

        String dwJson = """
                {
                  "querySource": "SEMANTIC",
                  "appliedMql": {"version": "1.0", "metrics": [{"code": "high_risk_audit_cnt"}]},
                  "metricDefinitions": [{"code": "high_risk_audit_cnt", "name": "高风险审计次数", "unit": "次"}],
                  "drilldownContext": {"supported": true, "datasetId": 1001, "metricCode": "high_risk_audit_cnt"},
                  "ontologyBindings": [{"dimCode": "dept_id", "ontologyObjectCode": "SysDepartment"}],
                  "data": [{"dept_id": 200, "high_risk_audit_cnt": 5}]
                }
                """;
        when(serviceClient.postJson(eq(InternalServiceClient.SVC_DW), eq("/internal/warehouse/semantic/mql"),
                any(), eq(ctx), eq("trace-sem")))
                .thenReturn(objectMapper.readTree(dwJson));

        DagPlan.DagNode node = new DagPlan.DagNode(
                "s1", DagPlan.AgentKind.DW, DagPlan.ExecutionMode.PARALLEL,
                List.of(), Map.of(), Map.of("mql", Map.of("version", "1.0")));

        AgentEvidence evidence = executor.execute(node, Map.of(), new AgentExecutionContext(), ctx, "trace-sem");
        assertEquals("SEMANTIC", evidence.rawPayload().path("querySource").asText());
        assertEquals("high_risk_audit_cnt", evidence.rawPayload().path("drilldownContext").path("metricCode").asText());
        assertNotNull(evidence.extractedEntities());
        assertEquals("SysDepartment", evidence.extractedEntities().entityType());
        assertEquals(List.of("200"), evidence.extractedEntities().entityIds());
        assertTrue(evidence.summary().contains("ontologyBindings"));
    }

    @Test
    void toolResultTrimmerShouldPreserveSemanticMetadataOnLargePayloads() throws Exception {
        ToolResultTrimmer trimmer = new ToolResultTrimmer(objectMapper);
        String bigData = "X".repeat(5000);
        String payload = """
                {
                  "querySource": "SEMANTIC",
                  "appliedMql": {"version": "1.0"},
                  "metricDefinitions": [{"code": "m1", "name": "指标1"}],
                  "drilldownContext": {"supported": true, "datasetId": 1001},
                  "ontologyBindings": [{"dimCode": "dept_id", "ontologyObjectCode": "SysDepartment"}],
                  "data": [{"big": "%s"}]
                }
                """.formatted(bigData);

        ToolResultTrimmer.TrimResult trimmed = trimmer.trim(payload);
        assertTrue(trimmed.trimmed());
        JsonNode out = objectMapper.readTree(trimmed.content());
        assertEquals("SEMANTIC", out.path("querySource").asText());
        assertEquals("SysDepartment", out.path("ontologyBindings").get(0).path("ontologyObjectCode").asText());

        // Legacy payload without semantic fields still works identically
        ToolResultTrimmer.TrimResult legacy = trimmer.trim("{\"total\":2,\"records\":[{\"id\":1}]}");
        assertEquals("2", objectMapper.readTree(legacy.content()).path("total").asText());
    }
}
