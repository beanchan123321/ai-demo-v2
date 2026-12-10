package com.aidemo.api.agent.dag;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AgentExecutionContextTest {

    @Test
    void exactPlaceholderShouldReturnRawObject() {
        AgentExecutionContext ctx = new AgentExecutionContext();
        List<String> ids = List.of("sku-1", "sku-2");
        ctx.putVariable("step1", "entity_ids", ids);

        Object resolved = ctx.resolvePlaceholder("{{step1.entity_ids}}");
        assertEquals(ids, resolved);
    }

    @Test
    void embeddedPlaceholderShouldInterpolateString() {
        AgentExecutionContext ctx = new AgentExecutionContext();
        ctx.putVariable("step1", "total_count", 42);
        ctx.putVariable("step1", "entity_type", "Product");

        Object resolved = ctx.resolvePlaceholder("召回 {{step1.entity_type}} 共 {{step1.total_count}} 条");
        assertEquals("召回 Product 共 42 条", resolved);
    }

    @Test
    void resolveArgsShouldRecursivelyResolveNestedMapsAndLists() {
        AgentExecutionContext ctx = new AgentExecutionContext();
        ctx.putVariable("step1", "entity_ids", List.of("E1", "E2"));
        ctx.putVariable("step1", "entity_type", "Employee");

        Map<String, Object> raw = Map.of(
                "entity_ids", "{{step1.entity_ids}}",
                "meta", Map.of("type", "{{step1.entity_type}}", "batch", 500),
                "tags", List.of("prefix-{{step1.entity_type}}", "static")
        );
        Map<String, Object> out = ctx.resolveArgs(raw);

        assertEquals(List.of("E1", "E2"), out.get("entity_ids"));
        assertEquals(Map.of("type", "Employee", "batch", 500), out.get("meta"));
        assertEquals(List.of("prefix-Employee", "static"), out.get("tags"));
    }

    @Test
    void missingVariableShouldThrowUnresolvedPlaceholderException() {
        AgentExecutionContext ctx = new AgentExecutionContext();
        assertThrows(AgentExecutionContext.UnresolvedPlaceholderException.class,
                () -> ctx.resolvePlaceholder("{{step1.missing}}"));
        assertThrows(AgentExecutionContext.UnresolvedPlaceholderException.class,
                () -> ctx.resolvePlaceholder("count={{step1.missing}}"));
    }

    @Test
    void nullAndLiteralValuesShouldPassThrough() {
        AgentExecutionContext ctx = new AgentExecutionContext();
        assertNull(ctx.resolvePlaceholder(null));
        assertEquals("plain-text", ctx.resolvePlaceholder("plain-text"));
    }
}
