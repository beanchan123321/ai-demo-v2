package com.aidemo.api.agent.dag;

import com.aidemo.api.agent.client.PlatformRequestSigner;
import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.config.TenantContext;
import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Map;

/**
 * DAG 节点专用跨服务 HTTP 客户端：统一走 {@link PlatformRequestSigner} 签名头与 {@link AiAgentProperties#resolveServiceUrl}。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InternalServiceClient {

    public static final String SVC_KB = "kb-service";
    public static final String SVC_ONTOLOGY = "ontology-service";
    public static final String SVC_DW = "data-warehouse";

    private final RestClient platformRestClient;
    private final AiAgentProperties properties;
    private final ObjectMapper objectMapper;

    public JsonNode postJson(String serviceCode, String path, Object body, TenantContext.Ctx ctx, String traceId) {
        String baseUrl = requireServiceUrl(serviceCode);
        RestClient.RequestBodySpec spec = platformRestClient.post()
                .uri(baseUrl + path)
                .contentType(MediaType.APPLICATION_JSON);
        if (ctx != null) {
            PlatformRequestSigner.apply(spec, ctx, traceId, null);
        }
        if (body != null) {
            spec.body(body);
        }
        String raw = spec.retrieve().body(String.class);
        return unwrapResultData(raw, serviceCode, path);
    }

    public JsonNode getJson(String serviceCode, String path, TenantContext.Ctx ctx, String traceId) {
        String baseUrl = requireServiceUrl(serviceCode);
        RestClient.RequestHeadersSpec<?> spec = platformRestClient.get().uri(baseUrl + path);
        if (ctx != null) {
            PlatformRequestSigner.apply(spec, ctx, traceId, null);
        }
        String raw = spec.retrieve().body(String.class);
        return unwrapResultData(raw, serviceCode, path);
    }

    /**
     * 查询本体实体的 KnowledgeEntityBinding + DataBinding 视图；未配置时返回 null。
     */
    public EntityBindingInfo fetchEntityBinding(String entityType, TenantContext.Ctx ctx, String traceId) {
        if (entityType == null || entityType.isBlank()) {
            return null;
        }
        try {
            JsonNode data = getJson(SVC_ONTOLOGY, "/api/ontology/classes/" + entityType.trim() + "/entity-binding",
                    ctx, traceId);
            if (data == null || data.isNull()) {
                return null;
            }
            return objectMapper.treeToValue(data, EntityBindingInfo.class);
        } catch (BusinessException ex) {
            if (ex.getCode() == 404) {
                return null;
            }
            throw ex;
        } catch (Exception ex) {
            log.warn("查询实体绑定失败: entityType={}, err={}", entityType, ex.getMessage());
            return null;
        }
    }

    private String requireServiceUrl(String serviceCode) {
        String url = properties.resolveServiceUrl(serviceCode);
        if (url == null || url.isBlank()) {
            throw new BusinessException(500, "Missing service URL config: " + serviceCode);
        }
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private JsonNode unwrapResultData(String raw, String serviceCode, String path) {
        if (raw == null || raw.isBlank()) {
            return objectMapper.createObjectNode();
        }
        try {
            JsonNode root = objectMapper.readTree(raw);
            if (root.has("code") && root.get("code").asInt(200) != 200) {
                int code = root.get("code").asInt(500);
                String msg = root.path("message").asText(serviceCode + " call failed: " + path);
                throw new BusinessException(code, msg);
            }
            return root.has("data") ? root.get("data") : root;
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(502, serviceCode + " returned non-JSON response: " + ex.getMessage());
        }
    }

    public record EntityBindingInfo(
            String classCode,
            Long classId,
            String idStrategy,
            String metadataField,
            String sensitivity,
            String datasetOrTable,
            String primaryKeyField,
            String displayField,
            String rowScopeField,
            java.util.List<String> maskRuleCodes
    ) {
        public Map<String, Object> toBriefMap() {
            return Map.of(
                    "classCode", classCode == null ? "" : classCode,
                    "idStrategy", idStrategy == null ? "" : idStrategy,
                    "datasetOrTable", datasetOrTable == null ? "" : datasetOrTable,
                    "primaryKeyField", primaryKeyField == null ? "" : primaryKeyField);
        }
    }
}
