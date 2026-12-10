package com.aidemo.api.agent.dag;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 请求级状态总线：在 DAG 节点之间透传大批量实体主键等结构化变量，避免拼接到 LLM Prompt 中。
 */
public class AgentExecutionContext {

    private static final Pattern PLACEHOLDER_PATTERN =
            Pattern.compile("\\{\\{([A-Za-z0-9_-]+)\\.([A-Za-z0-9_-]+)}}");

    private final Map<String, Object> variables = new ConcurrentHashMap<>();

    public void putVariable(String stepId, String key, Object value) {
        if (stepId == null || stepId.isBlank() || key == null || key.isBlank()) {
            throw new IllegalArgumentException("stepId and key must not be blank");
        }
        String compositeKey = stepId.trim() + "." + key.trim();
        if (value == null) {
            variables.remove(compositeKey);
        } else {
            variables.put(compositeKey, value);
        }
    }

    public Object getVariable(String stepId, String key) {
        if (stepId == null || key == null) {
            return null;
        }
        return variables.get(stepId.trim() + "." + key.trim());
    }

    public boolean hasVariable(String compositeKey) {
        return compositeKey != null && variables.containsKey(compositeKey);
    }

    public Map<String, Object> snapshotVariables() {
        return Map.copyOf(variables);
    }

    /**
     * 解析占位符表达式：
     * <ul>
     *   <li>若整串恰好为一个 {@code {{stepId.key}}}，返回原始对象（保留 List/Map 等类型）；</li>
     *   <li>若为内嵌占位符文本（如 {@code "共{{step1.total_count}}条"}），替换为字符串拼接结果；</li>
     *   <li>若占位符引用的变量不存在，抛出 {@link UnresolvedPlaceholderException}。</li>
     * </ul>
     */
    public Object resolvePlaceholder(String expr) {
        if (expr == null) {
            return null;
        }
        Matcher exactMatcher = PLACEHOLDER_PATTERN.matcher(expr);
        if (exactMatcher.matches()) {
            String key = exactMatcher.group(1) + "." + exactMatcher.group(2);
            if (!variables.containsKey(key)) {
                throw new UnresolvedPlaceholderException("Unresolved context variable: {{" + key + "}}");
            }
            return variables.get(key);
        }
        Matcher m = PLACEHOLDER_PATTERN.matcher(expr);
        if (!m.find()) {
            return expr;
        }
        m.reset();
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String key = m.group(1) + "." + m.group(2);
            if (!variables.containsKey(key)) {
                throw new UnresolvedPlaceholderException("Unresolved context variable: {{" + key + "}}");
            }
            Object val = variables.get(key);
            m.appendReplacement(sb, Matcher.quoteReplacement(String.valueOf(val)));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    /**
     * 递归解析参数 Map 中的所有占位符。
     */
    public Map<String, Object> resolveArgs(Map<String, Object> rawArgs) {
        if (rawArgs == null || rawArgs.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : rawArgs.entrySet()) {
            out.put(entry.getKey(), resolveValue(entry.getValue()));
        }
        return out;
    }

    private Object resolveValue(Object value) {
        if (value instanceof String s) {
            return resolvePlaceholder(s);
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> nested = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : map.entrySet()) {
                if (e.getKey() != null) {
                    nested.put(String.valueOf(e.getKey()), resolveValue(e.getValue()));
                }
            }
            return nested;
        }
        if (value instanceof List<?> list) {
            List<Object> out = new ArrayList<>(list.size());
            for (Object item : list) {
                out.add(resolveValue(item));
            }
            return out;
        }
        return value;
    }

    public static class UnresolvedPlaceholderException extends RuntimeException {
        public UnresolvedPlaceholderException(String message) {
            super(message);
        }
    }
}
