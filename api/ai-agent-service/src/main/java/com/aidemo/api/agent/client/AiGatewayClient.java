package com.aidemo.api.agent.client;

import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.config.AiAgentProperties.ErrorMessages;
import com.aidemo.api.agent.service.AgentErrorMessages;
import com.aidemo.common.auth.InternalAuthToken;
import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * AI Gateway 客户端：所有模型推理统一经 ai-gateway-service，严禁直连外部 LLM。
 */
@Slf4j
@Component
public class AiGatewayClient {

    public record ChatResult(String model, String content, int inputTokens, int outputTokens) {
        public int totalTokens() {
            return inputTokens + outputTokens;
        }
    }

    private final AiAgentProperties properties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;
    private final AgentErrorMessages errors;

    /** 推理读超时下限，避免配置成 0/负值后退化为无限等待或立即失败 */
    private static final int MIN_CHAT_READ_TIMEOUT_MS = 10_000;
    private static final int CONNECT_TIMEOUT_MS = 3_000;

    /**
     * 推理调用独立于工具调用：模型生成耗时（尤其携带数据集清单的长提示）常超过 tool-timeout-ms，
     * 复用工具超时会把正常推理误判为下游不可用。这里用 ai-chat-timeout-ms 单独控制读超时。
     */
    public AiGatewayClient(AiAgentProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.errors = new AgentErrorMessages(properties);
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(CONNECT_TIMEOUT_MS);
        factory.setReadTimeout(Math.max(properties.getAiChatTimeoutMs(), MIN_CHAT_READ_TIMEOUT_MS));
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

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
            Map<String, Object> resp = restClient.post()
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
                String msg = resp != null && resp.get("message") != null
                        ? String.valueOf(resp.get("message"))
                        : errors.message(ErrorMessages.GATEWAY_CALL_FAILED);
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
            throw errors.error(502, ErrorMessages.MODEL_SERVICE_UNAVAILABLE, "reason", ex.getMessage());
        }
    }

    public ChatResult streamChat(long tenantId, String traceId, String bizScene, String logicCode,
                                 String systemPrompt, String userPrompt,
                                 Consumer<String> onDelta, AtomicBoolean cancelFlag) {
        String url = properties.getAiGatewayUrl() + "/internal/ai/v1/chat/stream";
        String effectiveLogic = logicCode == null || logicCode.isBlank() ? "chat-default" : logicCode;
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("logicCode", effectiveLogic);
        body.put("systemPrompt", systemPrompt);
        body.put("userPrompt", userPrompt);
        body.put("temperature", 0.2);

        try {
            StringBuilder full = new StringBuilder();
            restClient.post()
                    .uri(url)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.TEXT_EVENT_STREAM)
                    .header("X-Tenant-Id", String.valueOf(tenantId))
                    .header("X-Caller-Service", "ai-agent-service")
                    .header("X-Biz-Scene", bizScene)
                    .header("X-Trace-Id", traceId == null ? "" : traceId)
                    .header("X-Internal-Token", InternalAuthToken.get())
                    .body(body)
                    .exchange((req, resp) -> {
                        if (!resp.getStatusCode().is2xxSuccessful()) {
                            throw new BusinessException(502, errors.message(ErrorMessages.GATEWAY_CALL_FAILED));
                        }
                        try (BufferedReader reader = new BufferedReader(
                                new InputStreamReader(resp.getBody(), StandardCharsets.UTF_8))) {
                            String line;
                            while ((line = reader.readLine()) != null) {
                                if (cancelFlag != null && cancelFlag.get()) {
                                    break;
                                }
                                if (line.startsWith("data:")) {
                                    String data = line.length() > 5 && line.charAt(5) == ' '
                                            ? line.substring(6) : line.substring(5);
                                    if (!data.isEmpty() && !"[DONE]".equals(data)) {
                                        full.append(data);
                                        if (onDelta != null) {
                                            onDelta.accept(data);
                                        }
                                    }
                                }
                            }
                        }
                        return null;
                    });
            String content = full.toString();
            int estOutTokens = Math.max(1, content.length() / 4);
            return new ChatResult(effectiveLogic, content, 0, estOutTokens);
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            log.debug("流式网关不可用，降级同步 chat: traceId={}, err={}", traceId, ex.getMessage());
            ChatResult fallback = chat(tenantId, traceId, bizScene, logicCode, systemPrompt, userPrompt, null);
            if (onDelta != null && fallback.content() != null && !fallback.content().isEmpty()
                    && (cancelFlag == null || !cancelFlag.get())) {
                onDelta.accept(fallback.content());
            }
            return fallback;
        }
    }

    private Integer asInt(Object val) {
        if (val instanceof Number n) {
            return n.intValue();
        }
        return null;
    }
}
