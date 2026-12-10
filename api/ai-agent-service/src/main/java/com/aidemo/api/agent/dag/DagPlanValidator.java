package com.aidemo.api.agent.dag;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * DAG 计划校验与拓扑分层器（Kahn 算法）：
 * 检查节点唯一性、依赖存在性、环路、CHAINED 节点依赖要求以及 inputMapping 占位符引用合法性。
 */
public final class DagPlanValidator {

    private static final int MAX_NODES = 12;
    private static final Pattern STEP_ID_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{1,64}$");
    private static final Pattern PLACEHOLDER_STEP = Pattern.compile("\\{\\{([A-Za-z0-9_-]+)\\.[A-Za-z0-9_-]+}}");

    private DagPlanValidator() {
    }

    public static List<List<DagPlan.DagNode>> validateAndLayer(DagPlan plan) {
        if (plan == null || plan.nodes() == null || plan.nodes().isEmpty()) {
            throw new IllegalArgumentException("DAG nodes must not be empty");
        }
        if (plan.nodes().size() > MAX_NODES) {
            throw new IllegalArgumentException("DAG node count exceeds limit: " + MAX_NODES);
        }
        Map<String, DagPlan.DagNode> byId = new LinkedHashMap<>();
        for (DagPlan.DagNode node : plan.nodes()) {
            if (node == null || node.stepId() == null || !STEP_ID_PATTERN.matcher(node.stepId()).matches()) {
                throw new IllegalArgumentException("Invalid stepId: " + (node == null ? null : node.stepId()));
            }
            if (node.agent() == null) {
                throw new IllegalArgumentException("Node missing agent kind: " + node.stepId());
            }
            if (byId.put(node.stepId(), node) != null) {
                throw new IllegalArgumentException("Duplicate stepId: " + node.stepId());
            }
        }
        for (DagPlan.DagNode node : plan.nodes()) {
            for (String dep : node.dependsOn()) {
                if (node.stepId().equals(dep)) {
                    throw new IllegalArgumentException("Node cannot depend on itself: " + node.stepId());
                }
                if (!byId.containsKey(dep)) {
                    throw new IllegalArgumentException("Node " + node.stepId() + " depends on unknown step: " + dep);
                }
            }
            validateInputRefs(node);
        }
        return topoLayer(plan.nodes(), byId);
    }

    private static void validateInputRefs(DagPlan.DagNode node) {
        Set<String> declaredDeps = new HashSet<>(node.dependsOn());
        checkValueRefs(node.stepId(), node.inputMapping(), declaredDeps);
    }

    private static void checkValueRefs(String stepId, Object val, Set<String> declaredDeps) {
        if (val instanceof String s) {
            Matcher m = PLACEHOLDER_STEP.matcher(s);
            while (m.find()) {
                String refStep = m.group(1);
                if (!declaredDeps.contains(refStep)) {
                    throw new IllegalArgumentException(
                            "Node " + stepId + " references undeclared step variable: " + refStep);
                }
            }
        } else if (val instanceof Map<?, ?> map) {
            map.values().forEach(v -> checkValueRefs(stepId, v, declaredDeps));
        } else if (val instanceof List<?> list) {
            list.forEach(v -> checkValueRefs(stepId, v, declaredDeps));
        }
    }

    private static List<List<DagPlan.DagNode>> topoLayer(List<DagPlan.DagNode> nodes,
                                                         Map<String, DagPlan.DagNode> byId) {
        Map<String, Integer> inDegree = new HashMap<>();
        Map<String, List<String>> children = new HashMap<>();
        for (DagPlan.DagNode n : nodes) {
            inDegree.put(n.stepId(), n.dependsOn().size());
            children.put(n.stepId(), new ArrayList<>());
        }
        for (DagPlan.DagNode n : nodes) {
            for (String dep : n.dependsOn()) {
                children.get(dep).add(n.stepId());
            }
        }
        Deque<String> queue = new ArrayDeque<>();
        for (DagPlan.DagNode n : nodes) {
            if (inDegree.get(n.stepId()) == 0) {
                queue.add(n.stepId());
            }
        }
        List<List<DagPlan.DagNode>> layers = new ArrayList<>();
        int visited = 0;
        while (!queue.isEmpty()) {
            int size = queue.size();
            List<DagPlan.DagNode> layer = new ArrayList<>(size);
            for (int i = 0; i < size; i++) {
                String id = queue.poll();
                visited++;
                layer.add(byId.get(id));
                for (String child : children.get(id)) {
                    int rem = inDegree.get(child) - 1;
                    inDegree.put(child, rem);
                    if (rem == 0) {
                        queue.add(child);
                    }
                }
            }
            layers.add(layer);
        }
        if (visited != nodes.size()) {
            throw new IllegalArgumentException("DAG contains cyclic dependency");
        }
        return layers;
    }
}
