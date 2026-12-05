package com.aidemo.api.ontology.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 动作漂移机械规则单测：每条规则独立覆盖，正常/边界/异常与多原因组合都验证。
 */
class ActionDriftRulesTest {

    private ActionDriftRules rules;

    @BeforeEach
    void setUp() {
        rules = new ActionDriftRules(new ObjectMapper());
    }

    @Test
    void wellFormedToolShouldPass() {
        ActionDriftRules.Verdict verdict = rules.checkTool(
                "data-warehouse", "POST", "/internal/ontology/preview-objects", "{}", null, true);
        assertTrue(verdict.ok());
    }

    @Test
    void toolWithUnresolvableServiceShouldFail() {
        ActionDriftRules.Verdict verdict = rules.checkTool(
                "unknown-service", "GET", "/api/x", null, null, false);
        assertEquals(List.of(ActionDriftRules.REASON_SERVICE_UNSUPPORTED), reasons(verdict));
        assertEquals("unknown-service", verdict.violations().getFirst().args().get("service"));
    }

    @Test
    void blankEndpointShouldFail() {
        ActionDriftRules.Verdict verdict = rules.checkTool(
                "data-warehouse", "POST", "  ", null, null, true);
        assertEquals(List.of(ActionDriftRules.REASON_ENDPOINT_PATH_BLANK), reasons(verdict));
    }

    @Test
    void endpointWithoutLeadingSlashShouldFail() {
        ActionDriftRules.Verdict verdict = rules.checkTool(
                "data-warehouse", "GET", "api/no-slash", null, null, true);
        assertEquals(List.of(ActionDriftRules.REASON_ENDPOINT_PATH_INVALID), reasons(verdict));
        assertEquals("api/no-slash", verdict.violations().getFirst().args().get("path"));
    }

    @Test
    void unmappedPlaceholderShouldFail() {
        ActionDriftRules.Verdict verdict = rules.checkTool(
                "kb-service", "POST", "/api/kb/spaces/{spaceId}/reindex", "{}", null, true);
        assertEquals(List.of(ActionDriftRules.REASON_ENDPOINT_PLACEHOLDER_UNMAPPED), reasons(verdict));
        assertEquals("spaceId", verdict.violations().getFirst().args().get("slots"));
    }

    @Test
    void placeholderCoveredByMappingKeyValueOrSlotShouldPass() {
        // 动作入参名作键
        assertTrue(rules.checkTool("kb-service", "POST", "/api/kb/spaces/{spaceId}",
                "{\"spaceId\":\"spaceId\"}", null, true).ok());
        // 下游参数名作值
        assertTrue(rules.checkTool("kb-service", "POST", "/api/kb/spaces/{spaceId}",
                "{\"space\":\"spaceId\"}", null, true).ok());
        // 必填槽位直接声明
        assertTrue(rules.checkTool("kb-service", "POST", "/api/kb/spaces/{spaceId}",
                null, "[\"spaceId\"]", true).ok());
    }

    @Test
    void invalidParamMappingJsonShouldFail() {
        ActionDriftRules.Verdict verdict = rules.checkTool(
                "data-warehouse", "POST", "/api/x", "not-json", null, true);
        assertTrue(reasons(verdict).contains(ActionDriftRules.REASON_PARAM_MAPPING_INVALID));
    }

    @Test
    void mappingWithBlankKeyOrValueShouldFail() {
        assertTrue(reasons(rules.checkTool("data-warehouse", "POST", "/api/x",
                "{\" \":\"v\"}", null, true)).contains(ActionDriftRules.REASON_PARAM_MAPPING_INVALID));
        assertTrue(reasons(rules.checkTool("data-warehouse", "POST", "/api/x",
                "{\"k\":\" \"}", null, true)).contains(ActionDriftRules.REASON_PARAM_MAPPING_INVALID));
    }

    @Test
    void invalidRequiredSlotsJsonShouldFail() {
        ActionDriftRules.Verdict verdict = rules.checkTool(
                "data-warehouse", "POST", "/api/x", null, "{\"not\":\"array\"}", true);
        assertTrue(reasons(verdict).contains(ActionDriftRules.REASON_REQUIRED_SLOTS_INVALID));
    }

    @Test
    void requiredSlotsWithBlankEntryShouldFail() {
        ActionDriftRules.Verdict verdict = rules.checkTool(
                "data-warehouse", "POST", "/api/x", null, "[\"id\",\" \"]", true);
        assertTrue(reasons(verdict).contains(ActionDriftRules.REASON_REQUIRED_SLOTS_INVALID));
    }

    @Test
    void blankHttpMethodShouldFail() {
        ActionDriftRules.Verdict verdict = rules.checkTool(
                "data-warehouse", null, "/api/x", null, null, true);
        assertEquals(List.of(ActionDriftRules.REASON_HTTP_METHOD_BLANK), reasons(verdict));
    }

    @Test
    void unsupportedHttpMethodShouldFail() {
        ActionDriftRules.Verdict verdict = rules.checkTool(
                "data-warehouse", "TRACE", "/api/x", null, null, true);
        assertEquals(List.of(ActionDriftRules.REASON_HTTP_METHOD_INVALID), reasons(verdict));
        assertEquals("TRACE", verdict.violations().getFirst().args().get("method"));
    }

    @Test
    void lowercaseHttpMethodShouldPass() {
        assertTrue(rules.checkTool("data-warehouse", "post", "/api/x", null, null, true).ok());
    }

    @Test
    void multipleViolationsShouldAllBeReported() {
        ActionDriftRules.Verdict verdict = rules.checkTool(
                "unknown-service", "TRACE", "no-slash/{id}", "bad-json", "bad-slots", false);
        List<String> reasons = reasons(verdict);
        assertTrue(reasons.contains(ActionDriftRules.REASON_SERVICE_UNSUPPORTED));
        assertTrue(reasons.contains(ActionDriftRules.REASON_ENDPOINT_PATH_INVALID));
        assertTrue(reasons.contains(ActionDriftRules.REASON_PARAM_MAPPING_INVALID));
        assertTrue(reasons.contains(ActionDriftRules.REASON_REQUIRED_SLOTS_INVALID));
        assertTrue(reasons.contains(ActionDriftRules.REASON_ENDPOINT_PLACEHOLDER_UNMAPPED));
        assertTrue(reasons.contains(ActionDriftRules.REASON_HTTP_METHOD_INVALID));
    }

    @Test
    void skillWithoutTargetCodeShouldFail() {
        assertFalse(rules.checkSkill(null).ok());
        assertEquals(List.of(ActionDriftRules.REASON_TARGET_CODE_BLANK), reasons(rules.checkSkill(" ")));
        assertTrue(rules.checkSkill("kb_digest_skill").ok());
    }

    @Test
    void targetTypeMustBeToolOrSkill() {
        assertTrue(rules.checkTargetType("TOOL").ok());
        assertTrue(rules.checkTargetType(" skill ").ok());
        assertEquals(List.of(ActionDriftRules.REASON_TARGET_TYPE_UNSUPPORTED), reasons(rules.checkTargetType(null)));
        assertEquals(List.of(ActionDriftRules.REASON_TARGET_TYPE_UNSUPPORTED), reasons(rules.checkTargetType("HTTP")));
        assertEquals("HTTP", rules.checkTargetType("HTTP").violations().getFirst().args().get("type"));
    }

    @Test
    void realStoredPlaceholderStyleShouldPass() {
        // 与 ont_action 存量写法一致：kb_reindex_space / kb_reindex_document
        assertTrue(rules.checkTool("kb-service", "POST", "/api/kb/spaces/{spaceId}/reindex",
                "{\"spaceId\":\"spaceId\"}", null, true).ok());
        assertTrue(rules.checkTool("kb-service", "POST", "/api/kb/documents/{docId}/reindex",
                "{\"docId\":\"docId\"}", null, true).ok());
    }

    @Test
    void parseHelpersShouldDistinguishBlankFromInvalid() {
        assertEquals(Map.of(), rules.parseMapping(null));
        assertEquals(Map.of(), rules.parseMapping("  "));
        assertNull(rules.parseMapping("{"));
        assertEquals(List.of(), rules.parseSlots(null));
        assertEquals(List.of(), rules.parseSlots(" "));
        assertNull(rules.parseSlots("["));
    }

    private static List<String> reasons(ActionDriftRules.Verdict verdict) {
        return verdict.violations().stream().map(ActionDriftRules.Violation::reason).toList();
    }
}
