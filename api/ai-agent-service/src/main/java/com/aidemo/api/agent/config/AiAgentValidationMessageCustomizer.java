package com.aidemo.api.agent.config;

import jakarta.validation.Configuration;
import jakarta.validation.MessageInterpolator;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.validation.autoconfigure.ValidationConfigurationCustomizer;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * 把 {@code ai-agent.validation-messages.*} 注入 Bean Validation 的消息插值链。
 *
 * <p>DTO 注解只写消息键（如 {@code {validation-agent-code-required}}），文案正文由
 * {@code application.yaml} / Nacos 提供。Spring Boot 先给校验器设置自己的插值器，再执行
 * {@link ValidationConfigurationCustomizer}；这里在保留默认插值能力的前提下加一层
 * 「配置键优先」的解析：
 *
 * <ul>
 *   <li>模板整体形如 {@code {key}} 且配置里存在该键 → 用配置文案替换；</li>
 *   <li>其余情况（含 {@code {value}}、{@code {field}} 等标准参数）→ 原样交给默认插值器。</li>
 * </ul>
 *
 * <p>这样既不复制 Hibernate Validator 的插值逻辑，也不把文案写死在注解里。
 */
@Component
@RequiredArgsConstructor
public class AiAgentValidationMessageCustomizer implements ValidationConfigurationCustomizer {

    private final AiAgentProperties properties;

    @Override
    public void customize(Configuration<?> configuration) {
        MessageInterpolator delegate = configuration.getDefaultMessageInterpolator();
        configuration.messageInterpolator(new ConfiguredMessageInterpolator(properties, delegate));
    }

    /**
     * 配置键优先的插值器：只解析「整段就是一个键」的模板，其余全部委托默认实现。
     */
    static final class ConfiguredMessageInterpolator implements MessageInterpolator {

        private final AiAgentProperties properties;
        private final MessageInterpolator delegate;

        ConfiguredMessageInterpolator(AiAgentProperties properties, MessageInterpolator delegate) {
            this.properties = properties;
            this.delegate = delegate;
        }

        @Override
        public String interpolate(String messageTemplate, Context context) {
            return interpolate(messageTemplate, context, Locale.getDefault());
        }

        @Override
        public String interpolate(String messageTemplate, Context context, Locale locale) {
            return delegate.interpolate(resolveConfigured(messageTemplate), context, locale);
        }

        private String resolveConfigured(String messageTemplate) {
            if (messageTemplate == null) {
                return null;
            }
            String trimmed = messageTemplate.trim();
            if (trimmed.length() <= 2 || trimmed.charAt(0) != '{' || trimmed.charAt(trimmed.length() - 1) != '}') {
                return messageTemplate;
            }
            String key = trimmed.substring(1, trimmed.length() - 1);
            if (key.indexOf('{') >= 0 || key.indexOf('}') >= 0) {
                return messageTemplate;
            }
            String configured = properties.resolveValidationMessage(key);
            return configured.isEmpty() ? messageTemplate : configured;
        }
    }
}
