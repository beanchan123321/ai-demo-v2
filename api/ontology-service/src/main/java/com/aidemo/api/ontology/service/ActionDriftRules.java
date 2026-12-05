package com.aidemo.api.ontology.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 本体动作漂移的机械规则。
 *
 * <p>只判断「结构是否自洽」，不判断业务含义：端点路径格式、路径占位符是否有参数来源、
 * 参数映射与必填槽位是否是合法 JSON、HTTP 方法是否在协议集合内、SKILL 目标编码是否声明。
 * 规则不写业务列名、业务术语或 Agent 编码，新增动作类型时只扩展分支。
 *
 * <p>之所以需要这些规则：V19 之后业务动作由 ontology-service 直连下游 REST 执行，
 * 只校验「目标服务有基址」无法发现端点写错或参数对不上的动作，{@code driftedCount=0}
 * 也就不能证明动作可跑通。
 */
@Slf4j
@Component
public class ActionDriftRules {

    /** HTTP 协议方法集合（协议常量，不是业务枚举）。 */
    public static final Set<String> ALLOWED_HTTP_METHODS = Set.of("GET", "POST", "PUT", "PATCH", "DELETE");

    public static final String REASON_SERVICE_UNSUPPORTED = "service-unsupported";
    public static final String REASON_ENDPOINT_PATH_BLANK = "endpoint-path-blank";
    public static final String REASON_ENDPOINT_PATH_INVALID = "endpoint-path-invalid";
    public static final String REASON_ENDPOINT_PLACEHOLDER_UNMAPPED = "endpoint-placeholder-unmapped";
    public static final String REASON_PARAM_MAPPING_INVALID = "param-mapping-invalid";
    public static final String REASON_REQUIRED_SLOTS_INVALID = "required-slots-invalid";
    public static final String REASON_HTTP_METHOD_BLANK = "http-method-blank";
    public static final String REASON_HTTP_METHOD_INVALID = "http-method-invalid";
    public static final String REASON_TARGET_CODE_BLANK = "target-code-blank";
    public static final String REASON_TARGET_TYPE_UNSUPPORTED = "target-type-unsupported";

    private static final Pattern PATH_PLACEHOLDER = Pattern.compile("\\{([^/{}]+)}");

    private final ObjectMapper objectMapper;

    public ActionDriftRules(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** 一条漂移原因：稳定的原因编码 + 渲染参数（参数只用于填模板，不参与判定）。 */
    public record Violation(String reason, Map<String, String> args) {
        static Violation of(String reason) {
            return new Violation(reason, Map.of());
        }

        static Violation of(String reason, String argKey, String argValue) {
            return new Violation(reason, Map.of(argKey, argValue == null ? "" : argValue));
        }
    }

    public record Verdict(List<Violation> violations) {
        public boolean ok() {
            return violations.isEmpty();
        }
    }

    /**
     * TOOL 动作校验。
     *
     * @param serviceResolvable 目标服务是否配置了可用基址（由调用方查询配置后传入）
     */
    public Verdict checkTool(String targetService,
                             String httpMethod,
                             String endpointPath,
                             String paramMappingJson,
                             String requiredSlotsJson,
                             boolean serviceResolvable) {
        List<Violation> violations = new ArrayList<>();
        if (!serviceResolvable) {
            violations.add(Violation.of(REASON_SERVICE_UNSUPPORTED, "service", targetService));
        }
        if (isBlank(endpointPath)) {
            violations.add(Violation.of(REASON_ENDPOINT_PATH_BLANK));
        } else {
            if (!endpointPath.startsWith("/")) {
                violations.add(Violation.of(REASON_ENDPOINT_PATH_INVALID, "path", endpointPath));
            }
            Map<String, String> mapping = parseMapping(paramMappingJson);
            List<String> slots = parseSlots(requiredSlotsJson);
            if (mapping == null) {
                violations.add(Violation.of(REASON_PARAM_MAPPING_INVALID));
            }
            if (slots == null) {
                violations.add(Violation.of(REASON_REQUIRED_SLOTS_INVALID));
            }
            List<String> uncovered = uncoveredPlaceholders(endpointPath, mapping, slots);
            if (!uncovered.isEmpty()) {
                violations.add(Violation.of(REASON_ENDPOINT_PLACEHOLDER_UNMAPPED, "slots", String.join(",", uncovered)));
            }
        }
        if (isBlank(httpMethod)) {
            violations.add(Violation.of(REASON_HTTP_METHOD_BLANK));
        } else if (!ALLOWED_HTTP_METHODS.contains(httpMethod.trim().toUpperCase(Locale.ROOT))) {
            violations.add(Violation.of(REASON_HTTP_METHOD_INVALID, "method", httpMethod.trim()));
        }
        return new Verdict(List.copyOf(violations));
    }

    /** SKILL 动作校验：目标编码必须声明；启用状态由调用方另行查询下游。 */
    public Verdict checkSkill(String targetCode) {
        if (isBlank(targetCode)) {
            return new Verdict(List.of(Violation.of(REASON_TARGET_CODE_BLANK)));
        }
        return new Verdict(List.of());
    }

    /** 目标类型不是 TOOL/SKILL 时无法判定执行路径。 */
    public Verdict checkTargetType(String targetType) {
        if (isBlank(targetType)) {
            return new Verdict(List.of(Violation.of(REASON_TARGET_TYPE_UNSUPPORTED, "type", "")));
        }
        String normalized = targetType.trim().toUpperCase(Locale.ROOT);
        if ("TOOL".equals(normalized) || "SKILL".equals(normalized)) {
            return new Verdict(List.of());
        }
        return new Verdict(List.of(Violation.of(REASON_TARGET_TYPE_UNSUPPORTED, "type", targetType.trim())));
    }

    /**
     * 路径占位符必须有参数来源：{@code param_mapping_json} 的键（动作入参名）、值（下游参数名）
     * 或 {@code required_slots} 任一命中即可，因为运行时分派只认这些名字。
     */
    static List<String> uncoveredPlaceholders(String endpointPath, Map<String, String> mapping, List<String> slots) {
        Set<String> covered = new LinkedHashSet<>();
        if (mapping != null) {
            covered.addAll(mapping.keySet());
            covered.addAll(mapping.values());
        }
        if (slots != null) {
            covered.addAll(slots);
        }
        List<String> missing = new ArrayList<>();
        Matcher matcher = PATH_PLACEHOLDER.matcher(endpointPath);
        while (matcher.find()) {
            String name = matcher.group(1).trim();
            if (!name.isEmpty() && !covered.contains(name) && !missing.contains(name)) {
                missing.add(name);
            }
        }
        return missing;
    }

    /** 解析参数映射；非法 JSON 返回 {@code null}（与「未配置」区分开）。 */
    Map<String, String> parseMapping(String paramMappingJson) {
        if (isBlank(paramMappingJson)) {
            return Map.of();
        }
        try {
            Map<String, String> parsed = objectMapper.readValue(paramMappingJson, new TypeReference<Map<String, String>>() {});
            if (parsed == null) {
                return Map.of();
            }
            for (Map.Entry<String, String> entry : parsed.entrySet()) {
                if (isBlank(entry.getKey()) || isBlank(entry.getValue())) {
                    return null;
                }
            }
            return parsed;
        } catch (Exception ex) {
            log.debug("param_mapping_json 非法: {}", ex.getMessage());
            return null;
        }
    }

    /** 解析必填槽位；非法 JSON 返回 {@code null}（与「未声明」区分开）。 */
    List<String> parseSlots(String requiredSlotsJson) {
        if (isBlank(requiredSlotsJson)) {
            return List.of();
        }
        try {
            List<String> parsed = objectMapper.readValue(requiredSlotsJson, new TypeReference<List<String>>() {});
            if (parsed == null) {
                return List.of();
            }
            for (String slot : parsed) {
                if (isBlank(slot)) {
                    return null;
                }
            }
            return parsed;
        } catch (Exception ex) {
            log.debug("required_slots 非法: {}", ex.getMessage());
            return null;
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
