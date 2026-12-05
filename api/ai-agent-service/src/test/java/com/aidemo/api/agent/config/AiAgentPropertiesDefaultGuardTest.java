package com.aidemo.api.agent.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * B7-2 回归闸门：{@link AiAgentProperties} 只做配置绑定，不再携带业务默认值。
 *
 * <p>背景：这个类曾经同时保存「Java 默认文案/编码/数值」和「application.yaml 同名键」，
 * 形成两份事实源——改配置不会改代码里的旧文案，看代码又会以为旧值是线上口径。
 * 收敛后唯一事实源是 {@code application.yaml} / Nacos，缺失由
 * {@link AiAgentConfigValidator} 在启动期拦截。
 *
 * <p>这个测试用反射遍历所有字段（含嵌套配置段），只要 Java 侧重新出现非空字符串、
 * 非零数值或非空集合就失败。它不维护字段名单，新增字段自动纳入，避免闸门本身变成
 * 第二份清单。
 */
class AiAgentPropertiesDefaultGuardTest {

    @Test
    @DisplayName("AiAgentProperties 的 Java 默认值必须为空：文案、编码、数值一律由配置提供")
    void javaSideHoldsNoBusinessDefaults() throws Exception {
        List<String> offenders = new ArrayList<>();
        walk("", new AiAgentProperties(), offenders, new IdentityHashMap<>());

        assertTrue(offenders.isEmpty(),
                "发现 Java 侧默认值；请删除默认值并在 application.yaml / Nacos 补键："
                        + String.join(", ", offenders));
    }

    private void walk(String path, Object node, List<String> offenders,
                      IdentityHashMap<Object, Boolean> seen) throws Exception {
        if (node == null) {
            return;
        }
        if (node instanceof Collection<?> collection) {
            if (!collection.isEmpty()) {
                offenders.add(path + "=" + collection);
            }
            return;
        }
        if (node instanceof Map<?, ?> map) {
            if (!map.isEmpty()) {
                offenders.add(path + "=" + map);
            }
            return;
        }
        if (seen.put(node, Boolean.TRUE) != null) {
            return;
        }
        for (Field field : node.getClass().getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) {
                continue;
            }
            field.setAccessible(true);
            Object value = field.get(node);
            String child = path.isEmpty() ? field.getName() : path + "." + field.getName();
            if (value instanceof String text) {
                if (!text.isBlank()) {
                    offenders.add(child + "=" + text);
                }
            } else if (value instanceof Number number) {
                if (number.doubleValue() != 0.0d) {
                    offenders.add(child + "=" + number);
                }
            } else if (value instanceof Boolean flag) {
                if (flag) {
                    offenders.add(child + "=" + flag);
                }
            } else {
                walk(child, value, offenders, seen);
            }
        }
    }
}
