package com.aidemo.api.agent.service;

import java.util.ArrayList;
import java.util.List;

/**
 * 一条数据集能力线索（配置的运行时形态）。
 *
 * <p>问句命中 {@code terms} 中任意一个词时，候选数据集必须满足：
 * {@code allOf} 全部具备，且 {@code anyOf} 至少具备其一。
 * {@code prefer} 只参与「多个候选都满足硬性要求时」的排序，不排除候选。
 * 词表与角色名都来自配置，代码只解释规则。
 *
 * @param terms  线索词
 * @param allOf  必须具备的语义角色
 * @param anyOf  至少具备其一的语义角色
 * @param prefer 同等满足时优先具备的语义角色（只影响排序，不做硬过滤）
 */
public record DatasetCapabilityRule(List<String> terms, List<String> allOf, List<String> anyOf,
                                    List<String> prefer) {

    public DatasetCapabilityRule {
        terms = terms == null ? List.of() : List.copyOf(terms);
        allOf = allOf == null ? List.of() : List.copyOf(allOf);
        anyOf = anyOf == null ? List.of() : List.copyOf(anyOf);
        prefer = prefer == null ? List.of() : List.copyOf(prefer);
    }

    public DatasetCapabilityRule(List<String> terms, List<String> allOf, List<String> anyOf) {
        this(terms, allOf, anyOf, List.of());
    }

    /** 空规则不产生任何约束，避免配置留空导致全部数据集被排除。 */
    public boolean isEmpty() {
        return terms.isEmpty() || (allOf.isEmpty() && anyOf.isEmpty() && prefer.isEmpty());
    }

    /** 去重并忽略空白的角色列表 */
    public static List<String> normalizeRoles(List<String> roles) {
        List<String> normalized = new ArrayList<>();
        if (roles == null) {
            return normalized;
        }
        for (String role : roles) {
            if (role == null || role.isBlank()) {
                continue;
            }
            String value = role.trim().toUpperCase(java.util.Locale.ROOT);
            if (!normalized.contains(value)) {
                normalized.add(value);
            }
        }
        return normalized;
    }
}
