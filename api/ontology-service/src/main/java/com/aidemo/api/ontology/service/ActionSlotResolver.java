package com.aidemo.api.ontology.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 本体动作入参解析与必填槽位校验。
 *
 * <p>三件事都是与业务无关的机械规则，此前散在编排主流程里，且 {@code objectIds} 会被无条件灌进下游入参：
 * <ul>
 *   <li>按 {@code param_mapping_json}（入参名 → 目标参数名）把调用方入参改名后下发；</li>
 *   <li>{@code required_slots} 在分派前校验，空白值视为缺失；</li>
 *   <li>{@code objectIds} 只允许填充「承载对象身份」的参数，其他槽位一律不认。</li>
 * </ul>
 *
 * <p>「承载对象身份」是机械判定，不看业务列名：参数映射的源名等于数据绑定主键字段、映射目标名等于主键字段，
 * 或槽位本身就叫主键字段。三种写法都能被 {@code objectIds} 满足，未声明身份参数的动作不会被凭空塞值。
 *
 * <p>本类不产出任何面向用户的话术，缺失原因由调用方按配置的消息键渲染。
 */
@Slf4j
public class ActionSlotResolver {

    private final ObjectMapper objectMapper;

    public ActionSlotResolver(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** 解析结果：最终下发给下游的参数 + 仍未满足的必填槽位（顺序与声明一致）。 */
    public record Resolution(Map<String, Object> params, List<String> missingSlots) {
        public boolean complete() {
            return missingSlots.isEmpty();
        }
    }

    /**
     * 解析入参并校验必填槽位。
     *
     * @param requiredSlotsJson 必填槽位 JSON 数组，元素是调用方入参名（不是映射后的目标名）
     * @param paramMappingJson  入参名 → 目标参数名
     * @param inputParams       调用方原始入参
     * @param objectIds         对象实例标识（值域等同数据绑定主键）
     * @param primaryKeyField   动作所属本体类的数据绑定主键字段，未知时传 {@code null}
     */
    public Resolution resolve(String requiredSlotsJson,
                              String paramMappingJson,
                              Map<String, Object> inputParams,
                              List<String> objectIds,
                              String primaryKeyField) {
        Map<String, String> mapping = parseMapping(paramMappingJson);
        List<String> slots = parseSlots(requiredSlotsJson);
        Map<String, Object> mapped = new LinkedHashMap<>();

        Map<String, Object> safeInput = inputParams == null ? Map.of() : inputParams;
        for (Map.Entry<String, Object> entry : safeInput.entrySet()) {
            String target = mapping.getOrDefault(entry.getKey(), entry.getKey());
            putIfAbsentOrBlank(mapped, target, entry.getValue());
        }

        List<String> ids = validIds(objectIds);
        if (!ids.isEmpty()) {
            Object idValue = ids.size() == 1 ? ids.getFirst() : List.copyOf(ids);
            for (String identityTarget : identityTargets(primaryKeyField, mapping, slots)) {
                putIfAbsentOrBlank(mapped, identityTarget, idValue);
            }
        }

        List<String> missing = new ArrayList<>();
        for (String slot : slots) {
            String target = mapping.getOrDefault(slot, slot);
            if (isBlankValue(mapped.get(target))) {
                missing.add(slot);
            }
        }
        return new Resolution(mapped, List.copyOf(missing));
    }

    /**
     * 找出 {@code objectIds} 可以落到的目标参数名：映射源名等于主键（对象身份作为入参传入）、
     * 映射目标名等于主键（下游按主键字段接收）、或槽位本身就叫主键。都未声明时返回空，不凭空写值。
     */
    static List<String> identityTargets(String primaryKeyField, Map<String, String> mapping, List<String> slots) {
        if (primaryKeyField == null || primaryKeyField.isBlank()) {
            return List.of();
        }
        Set<String> targets = new LinkedHashSet<>();
        for (Map.Entry<String, String> entry : mapping.entrySet()) {
            if (primaryKeyField.equals(entry.getKey()) && !isBlankText(entry.getValue())) {
                targets.add(entry.getValue());
            }
        }
        if (mapping.containsValue(primaryKeyField) || slots.contains(primaryKeyField)) {
            targets.add(primaryKeyField);
        }
        return List.copyOf(targets);
    }

    /** 解析 {@code param_mapping_json}；非法 JSON 视为无映射，保留原有容错口径。 */
    public Map<String, String> parseMapping(String paramMappingJson) {
        if (paramMappingJson == null || paramMappingJson.isBlank()) {
            return Map.of();
        }
        try {
            Map<String, String> parsed = objectMapper.readValue(paramMappingJson, new TypeReference<Map<String, String>>() {});
            return parsed == null ? Map.of() : parsed;
        } catch (Exception ex) {
            log.warn("param_mapping_json 解析失败，按无映射处理: {}", ex.getMessage());
            return Map.of();
        }
    }

    /** 解析 {@code required_slots}；非法 JSON 视为未声明必填槽位。 */
    public List<String> parseSlots(String requiredSlotsJson) {
        if (requiredSlotsJson == null || requiredSlotsJson.isBlank()) {
            return List.of();
        }
        try {
            List<String> parsed = objectMapper.readValue(requiredSlotsJson, new TypeReference<List<String>>() {});
            if (parsed == null) {
                return List.of();
            }
            return parsed.stream()
                    .filter(slot -> slot != null && !slot.isBlank())
                    .map(String::trim)
                    .toList();
        } catch (Exception ex) {
            log.warn("required_slots 解析失败，按未声明处理: {}", ex.getMessage());
            return List.of();
        }
    }

    /** 从数据绑定主键里挑一个本动作真正用到的字段（映射源名或目标名命中）；都未用到时取第一个非空主键。 */
    public static String pickPrimaryKeyField(List<String> declaredKeys, Map<String, String> mapping) {
        if (declaredKeys == null || declaredKeys.isEmpty()) {
            return null;
        }
        return declaredKeys.stream()
                .filter(key -> key != null && !key.isBlank())
                .filter(key -> mapping.containsValue(key) || mapping.containsKey(key))
                .findFirst()
                .orElseGet(() -> declaredKeys.stream()
                        .filter(key -> key != null && !key.isBlank())
                        .findFirst()
                        .orElse(null));
    }

    private static List<String> validIds(List<String> objectIds) {
        if (objectIds == null || objectIds.isEmpty()) {
            return List.of();
        }
        return objectIds.stream()
                .filter(id -> id != null && !id.isBlank())
                .map(String::trim)
                .toList();
    }

    private static void putIfAbsentOrBlank(Map<String, Object> target, String key, Object value) {
        if (isBlankText(key)) {
            return;
        }
        Object existing = target.get(key);
        if (existing == null || isBlankValue(existing)) {
            target.put(key, value);
        }
    }

    private static boolean isBlankText(String value) {
        return value == null || value.isBlank();
    }

    /** 空白判定：null、空白文本、空集合、空对象、空数组都算缺失。 */
    static boolean isBlankValue(Object value) {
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
        if (value.getClass().isArray()) {
            return Array.getLength(value) == 0;
        }
        return false;
    }
}
