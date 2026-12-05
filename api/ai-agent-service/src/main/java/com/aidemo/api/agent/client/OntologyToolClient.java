package com.aidemo.api.agent.client;

import com.aidemo.api.agent.config.AiAgentProperties.ErrorMessages;
import com.aidemo.api.agent.config.TenantContext;
import com.aidemo.api.agent.entity.AiToolRegistry;
import com.aidemo.api.agent.mapper.AiToolRegistryMapper;
import com.aidemo.api.agent.service.AgentErrorMessages;
import com.aidemo.api.agent.service.ToolResponseCache;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 兼容门面：运行时工具统一由 {@link PlatformToolExecutor} 按 {@code ai_tool_registry} 执行。
 *
 * <p>此类不再持有任何工具编码、业务路径或请求体结构；保留它是为了让历史调用方按工具编码
 * 调用时仍能工作。新代码请直接使用 {@link PlatformToolExecutor}。
 */
@Slf4j
@Component
@Deprecated
@RequiredArgsConstructor
public class OntologyToolClient {

    private final AiToolRegistryMapper toolMapper;
    private final PlatformToolExecutor toolExecutor;
    private final ToolResponseCache toolResponseCache;
    private final AgentErrorMessages errors;
    private final ObjectMapper objectMapper;

    /**
     * 按工具编码执行注册表中的工具。
     *
     * <p>工具不存在时返回结构化错误，不在这里猜测下游地址。
     */
    public String execute(String toolCode, Map<String, Object> args, TenantContext.Ctx ctx, String idempotencyKey) {
        AiToolRegistry tool = toolMapper.findByCode(toolCode);
        if (tool == null) {
            return unavailable(toolCode);
        }
        return toolExecutor.executeWithOutcome(tool, args, ctx, null, idempotencyKey).summary();
    }

    public void evictTenant(long tenantId) {
        toolResponseCache.evictTenant(tenantId);
    }

    /** 工具未登记时的结构化降级结果；提示文案来自配置，不在这里写死。 */
    private String unavailable(String toolCode) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("status", "UNAVAILABLE");
        payload.put("tool", toolCode);
        payload.put("hint", errors.message(ErrorMessages.TOOL_NOT_REGISTERED, "tool", toolCode));
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (Exception ex) {
            return "{\"status\":\"UNAVAILABLE\"}";
        }
    }
}
