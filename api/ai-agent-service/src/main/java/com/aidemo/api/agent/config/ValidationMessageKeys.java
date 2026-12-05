package com.aidemo.api.agent.config;

import com.aidemo.api.agent.dto.AgentDtos;
import com.aidemo.api.agent.dto.AgentSaveReq;
import com.aidemo.api.agent.dto.SkillSaveReq;

import java.lang.annotation.Annotation;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * 从 DTO 注解里收集 {@code {validation-xxx}} 消息键。
 *
 * <p>消息键只写在注解上，正文在 {@code ai-agent.validation-messages}。为了避免在配置校验器
 * 里再抄一份键清单，这里直接读注解：新增字段即自动纳入校验，改键名也不会出现「代码改了、
 * 校验器还认旧键」的漂移。
 *
 * <p>DTO 入口按「注解承载类」枚举：{@link AgentDtos} 的嵌套 record、{@link AgentSaveReq}、
 * {@link SkillSaveReq}。新增独立的 DTO 类时把它加入 {@link #DTO_HOLDERS}；
 * {@code AgentValidationMessageTest} 还会扫描 dto 包源码兜底，漏加也不会静默通过。
 */
final class ValidationMessageKeys {

    /** 注解承载类：只要消息键出现在这些类（含嵌套类）的字段注解上就会被收集。 */
    private static final List<Class<?>> DTO_HOLDERS = List.of(
            AgentDtos.class, AgentSaveReq.class, SkillSaveReq.class);

    private static final String KEY_PREFIX = "{validation-";
    private static final String CONSTRAINT_PACKAGE = "jakarta.validation.constraints.";

    private ValidationMessageKeys() {
    }

    /** 返回全部 DTO 注解引用的配置键（不含花括号），按字典序稳定排序。 */
    static Set<String> collect() {
        Set<String> keys = new TreeSet<>();
        DTO_HOLDERS.forEach(holder -> collectFrom(holder, keys));
        return keys;
    }

    private static void collectFrom(Class<?> type, Set<String> keys) {
        for (Field field : type.getDeclaredFields()) {
            collectFromAnnotations(field.getDeclaredAnnotations(), keys);
        }
        for (Class<?> nested : type.getDeclaredClasses()) {
            collectFrom(nested, keys);
        }
    }

    private static void collectFromAnnotations(Annotation[] annotations, Set<String> keys) {
        for (Annotation annotation : annotations) {
            if (!annotation.annotationType().getName().startsWith(CONSTRAINT_PACKAGE)) {
                continue;
            }
            String message = readMessage(annotation);
            String key = toKey(message);
            if (key != null) {
                keys.add(key);
            }
        }
    }

    /**
     * 读取约束注解的 {@code message()}。
     *
     * <p>Jakarta Validation 的约束注解都以 {@code message()} 作为契约属性，因此按属性名反射即可，
     * 不需要为每种约束写分支。
     */
    private static String readMessage(Annotation annotation) {
        try {
            Method message = annotation.annotationType().getMethod("message");
            Object value = message.invoke(annotation);
            return value instanceof String text ? text : null;
        } catch (ReflectiveOperationException ex) {
            return null;
        }
    }

    private static String toKey(String message) {
        if (message == null) {
            return null;
        }
        String trimmed = message.trim();
        if (!trimmed.startsWith(KEY_PREFIX) || !trimmed.endsWith("}")) {
            return null;
        }
        String key = trimmed.substring(1, trimmed.length() - 1);
        return key.indexOf('{') >= 0 || key.indexOf('}') >= 0 ? null : key;
    }
}
