package com.aidemo.api.ontology;

import com.aidemo.api.ontology.service.ActionSlotResolver;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 动作槽位解析的机械规则：映射改名、空白判定、对象身份参数识别。
 * 断言只描述规则本身，不绑定任何业务列名或数据集。
 */
class ActionSlotResolverTest {

    private final ActionSlotResolver resolver = new ActionSlotResolver(new ObjectMapper());

    @Test
    void shouldRenameParamsByMappingAndKeepNoSlotsComplete() {
        ActionSlotResolver.Resolution resolution = resolver.resolve(
                null, "{\"node\":\"nodeId\"}", Map.of("node", "n-1"), List.of("N-1"), "node_id");

        assertTrue(resolution.complete());
        assertEquals("n-1", resolution.params().get("nodeId"));
        assertFalse(resolution.params().containsKey("objectIds"), "未声明身份参数时不得下发 objectIds");
        assertFalse(resolution.params().containsKey("node_id"), "未被引用的主键不得凭空写入");
    }

    @Test
    void shouldTreatBlankStringEmptyCollectionEmptyMapAndEmptyArrayAsMissing() {
        Map<String, Object> input = new HashMap<>();
        input.put("text", "   ");
        input.put("list", List.of());
        input.put("map", Map.of());
        input.put("array", new String[0]);

        ActionSlotResolver.Resolution resolution = resolver.resolve(
                "[\"text\",\"list\",\"map\",\"array\",\"absent\"]", null, input, List.of(), "id");

        assertEquals(List.of("text", "list", "map", "array", "absent"), resolution.missingSlots());
    }

    @Test
    void shouldSatisfySlotWhenObjectIdMapsThroughPrimaryKeySource() {
        // 对象身份以主键字段名作为入参（id），再改名为下游参数（datasetId）
        ActionSlotResolver.Resolution resolution = resolver.resolve(
                "[\"datasetId\"]",
                "{\"id\":\"datasetId\",\"datasetId\":\"datasetId\"}",
                Map.of(),
                List.of("42"),
                "id");

        assertTrue(resolution.complete());
        assertEquals("42", resolution.params().get("datasetId"));
    }

    @Test
    void shouldSatisfySlotNamedAsPrimaryKey() {
        ActionSlotResolver.Resolution resolution = resolver.resolve(
                "[\"id\"]", null, Map.of(), List.of("7"), "id");

        assertTrue(resolution.complete());
        assertEquals("7", resolution.params().get("id"));
    }

    @Test
    void shouldSatisfySlotWhenMappingTargetIsPrimaryKey() {
        ActionSlotResolver.Resolution resolution = resolver.resolve(
                "[\"orderId\"]", "{\"orderId\":\"id\"}", Map.of(), List.of("88"), "id");

        assertTrue(resolution.complete());
        assertEquals("88", resolution.params().get("id"));
    }

    @Test
    void shouldNotFillNonIdentitySlotFromObjectIds() {
        ActionSlotResolver.Resolution resolution = resolver.resolve(
                "[\"name\"]", "{\"name\":\"name\"}", Map.of(), List.of("7"), "id");

        assertFalse(resolution.complete());
        assertEquals(List.of("name"), resolution.missingSlots());
        assertFalse(resolution.params().containsKey("id"));
    }

    @Test
    void shouldIgnoreObjectIdsWhenPrimaryKeyUnknown() {
        ActionSlotResolver.Resolution resolution = resolver.resolve(
                "[\"datasetId\"]", "{\"id\":\"datasetId\"}", Map.of(), List.of("1"), null);

        assertFalse(resolution.complete());
        assertEquals(List.of("datasetId"), resolution.missingSlots());
    }

    @Test
    void shouldLetObjectIdsOverrideBlankInput() {
        ActionSlotResolver.Resolution resolution = resolver.resolve(
                "[\"datasetId\"]", "{\"id\":\"datasetId\"}", Map.of("id", " "), List.of("9"), "id");

        assertTrue(resolution.complete());
        assertEquals("9", resolution.params().get("datasetId"));
    }

    @Test
    void shouldPassMultipleObjectIdsAsList() {
        ActionSlotResolver.Resolution resolution = resolver.resolve(
                "[\"id\"]", null, Map.of(), List.of("1", "2"), "id");

        assertTrue(resolution.complete());
        assertEquals(List.of("1", "2"), resolution.params().get("id"));
    }

    @Test
    void shouldFallBackToDirectParamsWhenMappingJsonIsInvalid() {
        ActionSlotResolver.Resolution resolution = resolver.resolve(
                null, "{not-json", Map.of("x", 1), List.of(), "id");

        assertTrue(resolution.complete());
        assertEquals(1, resolution.params().get("x"));
    }

    @Test
    void shouldPreferDeclaredPrimaryKeyReferencedByMapping() {
        String picked = ActionSlotResolver.pickPrimaryKeyField(
                List.of("created_at", "id"), Map.of("id", "datasetId"));

        assertEquals("id", picked);
    }
}
