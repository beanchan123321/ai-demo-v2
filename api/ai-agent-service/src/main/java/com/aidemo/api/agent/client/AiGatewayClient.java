package com.aidemo.api.agent.client;

import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.common.auth.InternalAuthToken;
import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * AI Gateway 客户端：所有模型推理统一经 ai-gateway-service，严禁直连外部 LLM。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiGatewayClient {

    public record ChatResult(String model, String content, int inputTokens, int outputTokens) {
        public int totalTokens() {
            return inputTokens + outputTokens;
        }
    }

    private final RestClient platformRestClient;
    private final AiAgentProperties properties;
    private final ObjectMapper objectMapper;

    public ChatResult chat(long tenantId, String traceId, String bizScene, String logicCode,
                           String systemPrompt, String userPrompt, String jsonSchema) {
        String url = properties.getAiGatewayUrl() + "/internal/ai/v1/chat/completions";
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("logicCode", logicCode == null || logicCode.isBlank() ? "chat-default" : logicCode);
        body.put("systemPrompt", systemPrompt);
        body.put("userPrompt", userPrompt);
        body.put("temperature", 0.2);
        if (jsonSchema != null && !jsonSchema.isBlank()) {
            body.put("jsonSchema", jsonSchema);
        }

        try {
            Map<String, Object> resp = platformRestClient.post()
                    .uri(url)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-Tenant-Id", String.valueOf(tenantId))
                    .header("X-Caller-Service", "ai-agent-service")
                    .header("X-Biz-Scene", bizScene)
                    .header("X-Trace-Id", traceId == null ? "" : traceId)
                    .header("X-Internal-Token", InternalAuthToken.get())
                    .body(body)
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});

            if (resp == null || !Integer.valueOf(200).equals(asInt(resp.get("code")))) {
                String msg = resp != null && resp.get("message") != null ? String.valueOf(resp.get("message")) : "AI Gateway 调用失败";
                throw new BusinessException(502, msg);
            }
            JsonNode data = objectMapper.valueToTree(resp.get("data"));
            return new ChatResult(
                    data.path("model").asText(""),
                    data.path("content").asText(""),
                    data.path("inputTokens").asInt(0),
                    data.path("outputTokens").asInt(0));
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("调用 ai-gateway-service 异常: tenantId={}, traceId={}, err={}", tenantId, traceId, ex.getMessage(), ex);
            throw new BusinessException(502, "模型推理服务暂时不可用: " + ex.getMessage());
        }
    }

    private Integer asInt(Object val) {
        if (val instanceof Number n) {
            return n.intValue();
        }
        return null;
    }
}
