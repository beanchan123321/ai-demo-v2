package com.aidemo.api.agent.dag;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DagPlanValidatorTest {

    @Test
    void parallelNodesShouldBeInSameLayer() {
        DagPlan plan = new DagPlan("并查文档与指标", DagPlan.ExecutionMode.PARALLEL, List.of(
                new DagPlan.DagNode("kb1", DagPlan.AgentKind.KB, DagPlan.ExecutionMode.PARALLEL, List.of(), Map.of(), Map.of("query", "q")),
                new DagPlan.DagNode("dw1", DagPlan.AgentKind.DW, DagPlan.ExecutionMode.PARALLEL, List.of(), Map.of(), Map.of("datasetOrTable", "ds:1"))
        ));
        List<List<DagPlan.DagNode>> layers = DagPlanValidator.validateAndLayer(plan);
        assertEquals(1, layers.size());
        assertEquals(2, layers.get(0).size());
    }

    @Test
    void chainedNodesShouldBeLayeredTopologically() {
        DagPlan plan = new DagPlan("主键桥接", DagPlan.ExecutionMode.CHAINED, List.of(
                new DagPlan.DagNode("step1", DagPlan.AgentKind.KB, DagPlan.ExecutionMode.PARALLEL, List.of(), Map.of(), Map.of("query", "wifi")),
                new DagPlan.DagNode("step2", DagPlan.AgentKind.DW, DagPlan.ExecutionMode.CHAINED, List.of("step1"),
                        Map.of("entity_ids", "{{step1.entity_ids}}"), Map.of())
        ));
        List<List<DagPlan.DagNode>> layers = DagPlanValidator.validateAndLayer(plan);
        assertEquals(2, layers.size());
        assertEquals("step1", layers.get(0).get(0).stepId());
        assertEquals("step2", layers.get(1).get(0).stepId());
    }

    @Test
    void cyclicDependencyShouldBeRejected() {
        DagPlan plan = new DagPlan("cycle", DagPlan.ExecutionMode.CHAINED, List.of(
                new DagPlan.DagNode("a", DagPlan.AgentKind.KB, DagPlan.ExecutionMode.CHAINED, List.of("b"), Map.of(), Map.of()),
                new DagPlan.DagNode("b", DagPlan.AgentKind.DW, DagPlan.ExecutionMode.CHAINED, List.of("a"), Map.of(), Map.of())
        ));
        assertThrows(IllegalArgumentException.class, () -> DagPlanValidator.validateAndLayer(plan));
    }

    @Test
    void undeclaredVariableReferenceShouldBeRejected() {
        DagPlan plan = new DagPlan("bad-ref", DagPlan.ExecutionMode.CHAINED, List.of(
                new DagPlan.DagNode("step1", DagPlan.AgentKind.KB, DagPlan.ExecutionMode.PARALLEL, List.of(), Map.of(), Map.of()),
                new DagPlan.DagNode("step2", DagPlan.AgentKind.DW, DagPlan.ExecutionMode.CHAINED, List.of("step1"),
                        Map.of("entity_ids", "{{other.entity_ids}}"), Map.of())
        ));
        assertThrows(IllegalArgumentException.class, () -> DagPlanValidator.validateAndLayer(plan));
    }
}
