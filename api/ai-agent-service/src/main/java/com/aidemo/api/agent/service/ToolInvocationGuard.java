package com.aidemo.api.agent.service;

import com.aidemo.api.agent.entity.AiToolRegistry;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 工具调用守卫：入参裁剪、必填校验、下游失败判定。
 *
 * <p>这三件事都是与业务无关的机械规则，但此前散落在编排主流程里，且只认「工具不可用」一种失败。
 * 抽出来后：
 * <ul>
 *   <li>入参按工具自身的 {@code input_schema_json} 裁剪，控制字段（{@code toolCode}）永不透传；</li>
 *   <li>必填项在调用前校验，缺参直接拒绝，不制造假成功的步骤；</li>
 *   <li>失败判定覆盖平台通用协议信号：顶层 {@code error}、失败状态、{@code success=false}、
 *       非成功业务码、{@code degraded=true}。</li>
 * </ul>
 *
 * <p>这里的取值都是协议级英文标记（HTTP 语义码 / 状态词），与具体业务无关；
 * 面向用户的措辞由 {@code ai-agent.error-messages.*} 提供，本类不产出业务话术。
 */
@Slf4j
public class ToolInvocationGuard {

    /** 只用于选择工具的调用控制字段，不属于任何工具的入参。 */
    public static final String CONTROL_TOOL_CODE = "toolCode";

    private static final Set<String> FAILURE_STATUSES = Set.of(
            "FAILED", "FAILURE", "ERROR", "UNAVAILABLE", "INVALID_ARGUMENT", "DEGRADED");
    private static final Set<Integer> SUCCESS_CODES = Set.of(200);

    private final ObjectMapper objectMapper;

    public ToolInvocationGuard(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * 按工具 schema 裁剪入参：只保留 {@code properties} 声明的字段，并剔除控制字段。
     *
     * <p>schema 未声明 {@code properties} 时无法判断字段合法性，原样透传（只剔除控制字段），
     * 避免把未声明 schema 的 MCP 工具参数全部丢掉。
     */
    public Map<String, Object> sanitizeArgs(AiToolRegistry tool, Map<String, Object> params) {
        Map<String, Object> source = params == null ? Map.of() : params;
        JsonNode properties = schemaProperties(tool);
        Map<String, Object> sanitized = new LinkedHashMap<>();
        if (properties == null || properties.isEmpty()) {
            source.forEach((key, value) -> {
                if (isDeclaredKey(key)) {
                    sanitized.put(key, value);
                }
            });
            return sanitized;
        }
        var names = properties.fieldNames();
        while (names.hasNext()) {
            String name = names.next();
            if (source.containsKey(name) && !CONTROL_TOOL_CODE.equals(name)) {
                sanitized.put(name, source.get(name));
            }
        }
        return sanitized;
    }

    /** 返回 schema {@code required} 中缺失或空白的参数名，顺序与 schema 声明一致。 */
    public List<String> missingRequiredArgs(AiToolRegistry tool, Map<String, Object> args) {
        JsonNode schema = schemaOf(tool);
        if (schema == null) {
            return List.of();
        }
        JsonNode required = schema.get("required");
        if (required == null || !required.isArray() || required.isEmpty()) {
            return List.of();
        }
        List<String> missing = new ArrayList<>();
        for (JsonNode item : required) {
            String name = item.asText("");
            if (name.isBlank() || CONTROL_TOOL_CODE.equals(name)) {
                continue;
            }
            Object value = args == null ? null : args.get(name);
            if (isBlankValue(value)) {
                missing.add(name);
            }
        }
        return missing;
    }

    /**
     * 顶层失败判定：只看本次调用的结果根节点，避免把列表里某一条失败记录误判成整体失败。
     */
    public boolean isFailure(String rawResult, boolean unavailable) {
        if (unavailable) {
            return true;
        }
        JsonNode root = parse(rawResult);
        if (root == null || !root.isObject()) {
            return false;
        }
        return rootFailure(root);
    }

    /**
     * 递归失败判定：保留子专家链路「局部降级也要算失败」的既有口径。
     */
    public boolean containsFailure(JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return false;
        }
        if (node.isObject()) {
            // 递归口径与既有子专家链路保持一致：不看 success 标志，只看状态词/错误体/业务码，
            // 避免列表里某条业务记录自带的 success=false 被误判成整体失败。
            if (objectFailure(node, false)) {
                return true;
            }
            var fields = node.fields();
            while (fields.hasNext()) {
                if (containsFailure(fields.next().getValue())) {
                    return true;
                }
            }
        } else if (node.isArray()) {
            for (JsonNode child : node) {
                if (containsFailure(child)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 提取失败原因：优先下游自带的 error/message/hint 文本，其次状态词与业务码。
     * 返回值是运行时事实，不是面向用户的固定话术。
     */
    public String failureReason(String rawResult, boolean unavailable) {
        if (unavailable) {
            return "UNAVAILABLE";
        }
        JsonNode root = parse(rawResult);
        if (root == null || !root.isObject()) {
            return "";
        }
        for (String field : List.of("error", "message", "hint", "degradeReason")) {
            String text = textOf(root.get(field));
            if (!text.isBlank()) {
                return text;
            }
        }
        String status = root.path("status").asText("").trim();
        if (!status.isEmpty()) {
            return status;
        }
        JsonNode code = root.get("code");
        if (code != null && code.isNumber()) {
            return "code=" + code.intValue();
        }
        return "";
    }

    public JsonNode parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(raw);
        } catch (Exception ex) {
            log.debug("工具结果不是合法 JSON，按非结构化结果处理: {}", ex.getMessage());
            return null;
        }
    }

    private boolean rootFailure(JsonNode node) {
        return objectFailure(node, true);
    }

    private boolean objectFailure(JsonNode node, boolean checkSuccessFlag) {
        String status = node.path("status").asText("").trim().toUpperCase(Locale.ROOT);
        if (!status.isEmpty() && FAILURE_STATUSES.contains(status)) {
            return true;
        }
        JsonNode error = node.get("error");
        if (error != null && !error.isNull()) {
            if (hasErrorContent(error)) {
                return true;
            }
        }
        if (checkSuccessFlag) {
            JsonNode success = node.get("success");
            if (success != null && success.isBoolean() && !success.asBoolean()) {
                return true;
            }
        }
        if (node.path("degraded").asBoolean(false)) {
            return true;
        }
        JsonNode code = node.get("code");
        return code != null && code.isNumber() && !SUCCESS_CODES.contains(code.intValue());
    }

    private JsonNode schemaOf(AiToolRegistry tool) {
        if (tool == null || tool.getInputSchemaJson() == null || tool.getInputSchemaJson().isBlank()) {
            return null;
        }
        JsonNode schema = parse(tool.getInputSchemaJson());
        return schema != null && schema.isObject() ? schema : null;
    }

    /**
     * 判断 {@code error} 字段是否表达了「出错」。与 {@link #failureReason} 的取值口径保持一致：
     * 布尔 {@code true}、非零数字、非空文本、非空对象/数组都算错误；{@code false}/{@code 0}/空容器不算。
     */
    private static boolean hasErrorContent(JsonNode error) {
        if (error.isBoolean()) {
            return error.asBoolean();
        }
        if (error.isNumber()) {
            return error.asInt() != 0;
        }
        if (error.isContainerNode()) {
            return !error.isEmpty();
        }
        return !error.asText("").isBlank();
    }

    private JsonNode schemaProperties(AiToolRegistry tool) {
        JsonNode schema = schemaOf(tool);
        if (schema == null) {
            return null;
        }
        JsonNode properties = schema.get("properties");
        return properties != null && properties.isObject() ? properties : null;
    }

    private static boolean isDeclaredKey(String key) {
        return key != null && !key.isBlank() && !CONTROL_TOOL_CODE.equals(key);
    }

    private static boolean isBlankValue(Object value) {
        if (value == null) {
            return true;
        }
        if (value instanceof CharSequence text) {
            return text.toString().isBlank();
        }
        if (value instanceof Collection<?> collection) {
            return collection.isEmpty();
        }
        if (value instanceof Map<?, ?> map) {
            return map.isEmpty();
        }
        if (value instanceof JsonNode node) {
            if (node.isNull() || node.isMissingNode()) {
                return true;
            }
            if (node.isTextual()) {
                return node.asText().isBlank();
            }
            return (node.isArray() || node.isObject()) && node.isEmpty();
        }
        if (value.getClass().isArray()) {
            return java.lang.reflect.Array.getLength(value) == 0;
        }
        return false;
    }

    private static String textOf(JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return "";
        }
        if (node.isTextual()) {
            return node.asText("").trim();
        }
        if (node.isNumber() || node.isBoolean()) {
            return node.asText("");
        }
        if (node.isObject()) {
            for (String field : List.of("message", "detail", "reason", "code")) {
                String nested = textOf(node.get(field));
                if (!nested.isBlank()) {
                    return nested;
                }
            }
        }
        return "";
    }
}
