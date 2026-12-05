package com.aidemo.api.agent.service;

import com.aidemo.api.agent.entity.AiToolRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ToolInvocationGuardTest {

    private final ToolInvocationGuard guard = new ToolInvocationGuard(new ObjectMapper());

    @Test
    void sanitizeKeepsDeclaredParamsAndDropsControlField() {
        AiToolRegistry tool = tool("""
                {"type":"object","properties":{"classCode":{"type":"string"},"pageSize":{"type":"integer"}},
                 "required":["classCode"]}""");
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("toolCode", "dw_dataset_query");
        params.put("classCode", "DwDataset");
        params.put("pageSize", 10);
        params.put("noise", "drop-me");

        Map<String, Object> sanitized = guard.sanitizeArgs(tool, params);

        assertEquals(Map.of("classCode", "DwDataset", "pageSize", 10), sanitized);
        assertFalse(sanitized.containsKey(ToolInvocationGuard.CONTROL_TOOL_CODE));
    }

    @Test
    void sanitizePassesThroughWhenSchemaDeclaresNoProperties() {
        AiToolRegistry tool = tool("{\"type\":\"object\"}");
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("toolCode", "t1");
        params.put("id", 1);

        assertEquals(Map.of("id", 1), guard.sanitizeArgs(tool, params));
    }

    @Test
    void missingRequiredDetectsAbsentAndBlankValues() {
        AiToolRegistry tool = tool("""
                {"type":"object","properties":{"classCode":{"type":"string"},"keyword":{"type":"string"}},
                 "required":["classCode","keyword"]}""");

        List<String> missing = guard.missingRequiredArgs(tool, Map.of("classCode", "   "));

        assertEquals(List.of("classCode", "keyword"), missing);
    }

    @Test
    void missingRequiredAcceptsOptionalAndNestedValues() {
        AiToolRegistry tool = tool("""
                {"type":"object","properties":{"actionCode":{"type":"string"},"params":{"type":"object"}},
                 "required":["actionCode","params"]}""");

        List<String> missing = guard.missingRequiredArgs(tool, Map.of("actionCode", "a1", "params", Map.of("k", 1)));

        assertTrue(missing.isEmpty());
    }

    @Test
    void failureDetectsTopLevelErrorStatusAndFlags() {
        assertTrue(guard.isFailure("{\"error\":\"classCode required\"}", false));
        assertTrue(guard.isFailure("{\"status\":\"FAILED\"}", false));
        assertTrue(guard.isFailure("{\"status\":\"unavailable\"}", false));
        assertTrue(guard.isFailure("{\"success\":false}", false));
        assertTrue(guard.isFailure("{\"code\":500}", false));
        assertTrue(guard.isFailure("{\"degraded\":true}", false));
        assertTrue(guard.isFailure("{}", true));
    }

    @Test
    void successResultIsNotFailure() {
        assertFalse(guard.isFailure("{\"code\":200,\"data\":[1,2]}", false));
        assertFalse(guard.isFailure("{\"status\":\"PENDING_APPROVAL\"}", false));
        assertFalse(guard.isFailure("{\"success\":true}", false));
        assertFalse(guard.isFailure("{\"error\":null}", false));
        assertFalse(guard.isFailure("{\"error\":false}", false));
        assertFalse(guard.isFailure("{\"error\":0}", false));
        assertFalse(guard.isFailure("{\"error\":{}}", false));
        assertFalse(guard.isFailure("plain text answer", false));
    }

    @Test
    void failureDetectsStructuredErrorNode() {
        assertTrue(guard.isFailure("{\"error\":{\"message\":\"boom\"}}", false));
        assertTrue(guard.isFailure("{\"error\":[\"a\"]}", false));
        assertTrue(guard.isFailure("{\"error\":500}", false));
    }

    @Test
    void failureReasonPrefersDownstreamMessage() {
        assertEquals("classCode required", guard.failureReason("{\"error\":\"classCode required\"}", false));
        assertEquals("boom", guard.failureReason("{\"error\":{\"message\":\"boom\"}}", false));
        assertEquals("UNAVAILABLE", guard.failureReason("", true));
        assertEquals("code=500", guard.failureReason("{\"code\":500}", false));
    }

    @Test
    void containsFailureWalksNestedCollections() {
        String nested = "{\"data\":[{\"id\":1},{\"status\":\"FAILED\"}]}";
        assertTrue(guard.containsFailure(guard.parse(nested)));
        assertFalse(guard.containsFailure(guard.parse("{\"data\":[{\"success\":false}]}")));
    }

    private static AiToolRegistry tool(String schema) {
        AiToolRegistry tool = new AiToolRegistry();
        tool.setCode("t1");
        tool.setEnabled(true);
        tool.setRiskLevel("READ");
        tool.setInputSchemaJson(schema);
        return tool;
    }
}
