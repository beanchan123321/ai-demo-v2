package com.aidemo.api.agent.dag;

import java.util.List;
import java.util.Map;

/**
 * 轻量级 DAG 计划结构：支持 PARALLEL（并行融合）与 CHAINED（串行主键桥接）。
 */
public record DagPlan(
        String goal,
        ExecutionMode mode,
        List<DagNode> nodes
) {

    public enum ExecutionMode {
        PARALLEL,
        CHAINED
    }

    public enum AgentKind {
        KB,
        DW
    }

    public record DagNode(
            String stepId,
            AgentKind agent,
            ExecutionMode mode,
            List<String> dependsOn,
            Map<String, Object> inputMapping,
            Map<String, Object> params
    ) {
        public DagNode {
            dependsOn = dependsOn == null ? List.of() : List.copyOf(dependsOn);
            inputMapping = inputMapping == null ? Map.of() : Map.copyOf(inputMapping);
            params = params == null ? Map.of() : Map.copyOf(params);
        }
    }
}
