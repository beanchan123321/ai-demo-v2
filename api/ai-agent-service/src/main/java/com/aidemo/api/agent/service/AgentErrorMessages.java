package com.aidemo.api.agent.service;

import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.common.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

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

    public AgentErrorMessages(AiAgentProperties properties) {
        AiAgentProperties.ErrorMessages configured = properties == null ? null : properties.getErrorMessages();
        this.templates = configured == null ? Map.of() : configured.asMap();
    }

    /** 渲染消息文本；键未配置时回落到键名并告警。 */
    public String message(String key, String... keyValues) {
        String template = templates.get(key);
        if (template == null || template.isBlank()) {
            log.warn("错误文案键未配置: key={}", key);
            return key;
        }
        return TemplateRenderer.render(template, keyValues);
    }

    /** 构造业务异常：错误码由调用点给定，消息来自配置。 */
    public BusinessException error(int code, String key, String... keyValues) {
        return new BusinessException(code, message(key, keyValues));
    }
}
