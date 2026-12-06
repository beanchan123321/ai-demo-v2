package com.aidemo.api.agent.service;

import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.config.TenantContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.BeanWrapper;
import org.springframework.beans.BeanWrapperImpl;
import org.springframework.stereotype.Component;

import java.beans.PropertyDescriptor;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 话术模板解析器：以 {@code ai-agent.answer-templates.*} 为兜底，用数据库已发布版本覆盖。
 *
 * <p>覆盖是「按属性名逐项覆盖」而不是整块替换：只发布了一个模板键时，其余键仍取配置值，
 * 不会出现「发布一条话术、其它话术全变空」的中间态。
 *
 * <p>这里刻意用属性名做内容编码，而不是再维护一张「模板键 -> 中文名」的映射表：
 * 新增模板字段时不需要改本类，也不会有第二份键清单漂移。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AnswerTemplateProvider {

    private final AiAgentProperties properties;
    private final ContentVersionService contentVersionService;

    /**
     * 取当前租户的生效模板集。
     *
     * <p>数据库没有已发布内容时直接返回配置对象本身（零拷贝），保持与改造前完全一致的行为。
     */
    public AiAgentProperties.AnswerTemplates get() {
        return get(TenantContext.require().tenantId());
    }

    public AiAgentProperties.AnswerTemplates get(long tenantId) {
        AiAgentProperties.AnswerTemplates base = properties.getAnswerTemplates();
        if (base == null) {
            return new AiAgentProperties.AnswerTemplates();
        }
        Map<String, String> overlay = contentVersionService.publishedMap(
                tenantId, ContentVersionService.TYPE_ANSWER_TEMPLATE);
        if (overlay.isEmpty()) {
            return base;
        }
        AiAgentProperties.AnswerTemplates effective = new AiAgentProperties.AnswerTemplates();
        BeanUtils.copyProperties(base, effective);
        BeanWrapper wrapper = new BeanWrapperImpl(effective);
        int applied = 0;
        for (Map.Entry<String, String> entry : overlay.entrySet()) {
            String property = toPropertyName(entry.getKey());
            if (!wrapper.isWritableProperty(property)) {
                log.warn("[内容版本] 模板键在 AnswerTemplates 中不存在，忽略: key={}", entry.getKey());
                continue;
            }
            try {
                wrapper.setPropertyValue(property, entry.getValue());
                applied++;
            } catch (RuntimeException e) {
                log.warn("[内容版本] 模板键类型不兼容，保留配置值: key={} reason={}",
                        entry.getKey(), e.getMessage());
            }
        }
        log.debug("[内容版本] 话术覆盖完成 tenant={} applied={}/{}", tenantId, applied, overlay.size());
        return effective;
    }

    /**
     * 把当前绑定的配置快照导入为草稿，供人工确认后发布。
     *
     * <p>只读取 {@link AiAgentProperties.AnswerTemplates} 的字符串属性，空值跳过；
     * 已存在同名草稿或已发布版本时仍然追加新版本，由发布环节决定是否生效。
     *
     * @return 新建草稿的 属性名 -> 版本号
     */
    public Map<String, Integer> importFromConfig(String operator) {
        long tenantId = TenantContext.require().tenantId();
        AiAgentProperties.AnswerTemplates base = properties.getAnswerTemplates();
        Map<String, Integer> created = new LinkedHashMap<>();
        if (base == null) {
            return created;
        }
        String importNote = contentVersionService.configuredImportNote();
        BeanWrapper wrapper = new BeanWrapperImpl(base);
        for (PropertyDescriptor descriptor : wrapper.getPropertyDescriptors()) {
            String name = descriptor.getName();
            if ("class".equals(name) || descriptor.getReadMethod() == null) {
                continue;
            }
            if (!String.class.equals(descriptor.getPropertyType())) {
                continue;
            }
            Object value = wrapper.getPropertyValue(name);
            if (value == null || value.toString().isBlank()) {
                continue;
            }
            int version = contentVersionService.saveDraft(tenantId,
                    ContentVersionService.TYPE_ANSWER_TEMPLATE, name,
                    value.toString(), importNote, operator);
            created.put(name, version);
        }
        log.info("[内容版本] 配置导入完成 tenant={} count={} operator={}", tenantId, created.size(), operator);
        return created;
    }

    /**
     * 兼容 kebab-case 与 camelCase 两种写法，统一成 Java 属性名。
     */
    static String toPropertyName(String code) {
        if (code == null || code.isEmpty() || !code.contains("-")) {
            return code;
        }
        StringBuilder sb = new StringBuilder(code.length());
        boolean upper = false;
        for (char c : code.toCharArray()) {
            if (c == '-') {
                upper = true;
                continue;
            }
            sb.append(upper ? Character.toUpperCase(c) : Character.toLowerCase(c));
            upper = false;
        }
        return sb.toString();
    }
}
