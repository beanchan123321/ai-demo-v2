package com.aidemo.api.agent.service;

import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.common.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.function.Supplier;

/**
 * 接口层错误文案解析器：把「稳定语义键 + 运行时事实」渲染成 {@link BusinessException}。
 *
 * <p>错误码（HTTP 语义码 / 业务码）是接口契约，仍由调用点显式给出，本类不改变它；
 * 措辞来自 {@code ai-agent.error-messages.*}。同一语义只有一个键，改配置即改所有同义分支。
 *
 * <p>键缺失时不抛异常：记录告警并回落到键名本身。这样配置遗漏会立刻在日志和响应里暴露，
 * 但不会把一次业务拒绝升级成 500。
 */
@Slf4j
@Component
public class AgentErrorMessages {

    private final Map<String, String> templates;
    /**
     * 延迟解析，避免与 {@link MessageTemplateProvider} 形成构造期循环依赖
     * （MessageTemplateProvider -> ContentVersionService -> AgentErrorMessages）。
     */
    private final Supplier<MessageTemplateProvider> messageProvider;

    public AgentErrorMessages(AiAgentProperties properties) {
        this(properties, (Supplier<MessageTemplateProvider>) null);
    }

    /**
     * 直接持有实例的构造器，供单测与手工装配使用。
     */
    public AgentErrorMessages(AiAgentProperties properties, MessageTemplateProvider messageProvider) {
        this(properties, messageProvider == null ? null : () -> messageProvider);
    }

    /**
     * Spring 注入入口：容器启动时只拿 provider 的延迟引用，不在构造期解析依赖图。
     */
    @Autowired
    public AgentErrorMessages(AiAgentProperties properties,
                              ObjectProvider<MessageTemplateProvider> messageProvider) {
        this(properties, messageProvider == null ? null : messageProvider::getIfAvailable);
    }

    private AgentErrorMessages(AiAgentProperties properties, Supplier<MessageTemplateProvider> messageProvider) {
        AiAgentProperties.ErrorMessages configured = properties == null ? null : properties.getErrorMessages();
        this.templates = configured == null ? Map.of() : configured.asMap();
        this.messageProvider = messageProvider;
    }

    /** 渲染消息文本；键未配置时回落到键名并告警。 */
    public String message(String key, String... keyValues) {
        Map<String, String> effective = effectiveTemplates();
        String template = effective.get(key);
        if (template == null || template.isBlank()) {
            log.warn("错误文案键未配置: key={}", key);
            return key;
        }
        return TemplateRenderer.render(template, keyValues);
    }

    /**
     * DB 生效版本优先；读取失败时回退到启动期绑定的配置。
     *
     * <p>错误文案渲染本身不能成为新的故障源：数据库不可用时仍要能把原始错误返回给调用方。
     */
    private Map<String, String> effectiveTemplates() {
        MessageTemplateProvider provider = messageProvider == null ? null : messageProvider.get();
        if (provider == null) {
            return templates;
        }
        try {
            Map<String, String> db = provider.errorMessages();
            return db == null || db.isEmpty() ? templates : db;
        } catch (RuntimeException e) {
            log.warn("错误文案读取失败，回退配置: {}", e.getMessage());
            return templates;
        }
    }

    /** 构造业务异常：错误码由调用点给定，消息来自配置。 */
    public BusinessException error(int code, String key, String... keyValues) {
        return new BusinessException(code, message(key, keyValues));
    }
}
