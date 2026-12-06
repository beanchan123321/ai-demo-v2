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
 * 消息类配置解析器：用户话术、模型反馈、错误文案优先读取 DB 生效版本。
 *
 * <p>内容编码使用带前缀的稳定键：
 * <ul>
 *   <li>{@code messages.<属性名>} → {@code ai-agent.messages.*}</li>
 *   <li>{@code feedback.<属性名>} → {@code ai-agent.feedback.*}</li>
 *   <li>{@code error.<键名>} → {@code ai-agent.error-messages.*}</li>
 * </ul>
 *
 * <p>逐键覆盖：只发布一条消息时其余消息仍使用配置值。编码里不带任何业务正文。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MessageTemplateProvider {

    public static final String PREFIX_MESSAGES = "messages.";
    public static final String PREFIX_FEEDBACK = "feedback.";
    public static final String PREFIX_ERROR = "error.";

    private final AiAgentProperties properties;
    private final ContentVersionService contentVersionService;

    public AiAgentProperties.Messages messages() {
        return messages(TenantContext.require().tenantId());
    }

    public AiAgentProperties.Messages messages(long tenantId) {
        AiAgentProperties.Messages base = properties.getMessages();
        return overlay(base, AiAgentProperties.Messages.class, tenantId, PREFIX_MESSAGES);
    }

    public AiAgentProperties.ModelFeedback feedback() {
        return feedback(TenantContext.require().tenantId());
    }

    public AiAgentProperties.ModelFeedback feedback(long tenantId) {
        AiAgentProperties.ModelFeedback base = properties.getFeedback();
        return overlay(base, AiAgentProperties.ModelFeedback.class, tenantId, PREFIX_FEEDBACK);
    }

    public Map<String, String> errorMessages() {
        return errorMessages(TenantContext.require().tenantId());
    }

    public Map<String, String> errorMessages(long tenantId) {
        AiAgentProperties.ErrorMessages configured = properties.getErrorMessages();
        Map<String, String> base = configured == null ? Map.of() : configured.asMap();
        Map<String, String> overlay = contentVersionService.publishedMap(
                tenantId, ContentVersionService.TYPE_MESSAGE);
        if (overlay.isEmpty()) {
            return base;
        }
        Map<String, String> effective = new LinkedHashMap<>(base);
        overlay.forEach((code, body) -> {
            if (code != null && code.startsWith(PREFIX_ERROR) && body != null && !body.isBlank()) {
                effective.put(code.substring(PREFIX_ERROR.length()), body);
            }
        });
        return Map.copyOf(effective);
    }

    /**
     * 把当前配置中的消息、反馈、错误文案导入为草稿。
     */
    public Map<String, Integer> importFromConfig(String operator) {
        long tenantId = TenantContext.require().tenantId();
        String importNote = contentVersionService.configuredImportNote();
        Map<String, Integer> created = new LinkedHashMap<>();
        importBean(tenantId, properties.getMessages(), PREFIX_MESSAGES, operator, importNote, created);
        importBean(tenantId, properties.getFeedback(), PREFIX_FEEDBACK, operator, importNote, created);
        AiAgentProperties.ErrorMessages errors = properties.getErrorMessages();
        if (errors != null) {
            errors.asMap().forEach((key, value) -> {
                if (key != null && value != null && !value.isBlank()) {
                    created.put(PREFIX_ERROR + key, contentVersionService.saveDraft(
                            tenantId, ContentVersionService.TYPE_MESSAGE, PREFIX_ERROR + key,
                            value, importNote, operator));
                }
            });
        }
        log.info("[内容版本] 消息配置导入完成 tenant={} count={} operator={}",
                tenantId, created.size(), operator);
        return created;
    }

    private <T> T overlay(T base, Class<T> type, long tenantId, String prefix) {
        if (base == null) {
            return newInstance(type);
        }
        Map<String, String> published = contentVersionService.publishedMap(
                tenantId, ContentVersionService.TYPE_MESSAGE);
        if (published.isEmpty()) {
            return base;
        }
        T effective = newInstance(type);
        BeanUtils.copyProperties(base, effective);
        BeanWrapper wrapper = new BeanWrapperImpl(effective);
        int applied = 0;
        for (Map.Entry<String, String> entry : published.entrySet()) {
            String code = entry.getKey();
            if (code == null || !code.startsWith(prefix) || entry.getValue() == null
                    || entry.getValue().isBlank()) {
                continue;
            }
            String property = code.substring(prefix.length());
            if (!wrapper.isWritableProperty(property)) {
                log.warn("[内容版本] 消息键不存在，忽略: key={}", code);
                continue;
            }
            try {
                wrapper.setPropertyValue(property, entry.getValue());
                applied++;
            } catch (RuntimeException e) {
                log.warn("[内容版本] 消息键类型不兼容，保留配置值: key={} reason={}",
                        code, e.getMessage());
            }
        }
        log.debug("[内容版本] 消息覆盖完成 tenant={} prefix={} applied={}", tenantId, prefix, applied);
        return effective;
    }

    private void importBean(long tenantId, Object bean, String prefix, String operator,
                            String importNote, Map<String, Integer> created) {
        if (bean == null) {
            return;
        }
        BeanWrapper wrapper = new BeanWrapperImpl(bean);
        for (PropertyDescriptor descriptor : wrapper.getPropertyDescriptors()) {
            String name = descriptor.getName();
            if ("class".equals(name) || descriptor.getReadMethod() == null
                    || !String.class.equals(descriptor.getPropertyType())) {
                continue;
            }
            Object value = wrapper.getPropertyValue(name);
            if (value == null || value.toString().isBlank()) {
                continue;
            }
            String code = prefix + name;
            created.put(code, contentVersionService.saveDraft(tenantId,
                    ContentVersionService.TYPE_MESSAGE, code,
                    value.toString(), importNote, operator));
        }
    }

    private <T> T newInstance(Class<T> type) {
        try {
            return type.getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot instantiate config object: " + type.getName(), e);
        }
    }
}
