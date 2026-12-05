package com.aidemo.api.agent.client;

import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.config.TenantContext;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.List;

/**
 * 读取本体中枢的动作目录（治理比对用）。
 *
 * <p>服务名、路径与超时都来自 {@code ai-agent.tool-governance.*} 配置；这里不认识任何
 * 业务动作编码，也不缓存结果——治理比对要求的是当下事实。
 */
@Slf4j
@Component
public class OntologyActionCatalogClient {

    private final RestClient governanceRestClient;
    private final AiAgentProperties properties;
    private final ObjectMapper objectMapper;

    public OntologyActionCatalogClient(@Qualifier("governanceRestClient") RestClient governanceRestClient,
                                       AiAgentProperties properties,
                                       ObjectMapper objectMapper) {
        this.governanceRestClient = governanceRestClient;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    /**
     * 动作快照：只保留治理比对与注册行补齐需要的字段。
     *
     * <p>{@code targetService / httpMethod / endpointPath} 来自本体动作自身，用于在注册行缺失时
     * 以动作事实补齐占位行（保持停用），不需要在代码里维护第二份端点表。
     */
    public record ActionSnapshot(String actionCode,
                                 String actionName,
                                 String description,
                                 String targetType,
                                 String targetCode,
                                 String targetService,
                                 String httpMethod,
                                 String endpointPath,
                                 String classCode,
                                 String riskLevel,
                                 String requiredPerm,
                                 boolean enabled) {
    }

    /**
     * 拉取全量动作目录。
     *
     * @return 动作列表；下游不可达或响应非法时返回 {@code null}（与「空目录」区分）
     */
    public List<ActionSnapshot> listActions(TenantContext.Ctx ctx) {
        AiAgentProperties.Governance governance = properties.getToolGovernance();
        String baseUrl = properties.resolveServiceUrl(governance.getActionCatalogService());
        if (baseUrl == null) {
            log.warn("动作目录服务未配置: service={}", governance.getActionCatalogService());
            return null;
        }
        String url = baseUrl + governance.getActionCatalogPath();
        try {
            RestClient.RequestBodySpec spec = governanceRestClient.post()
                    .uri(url)
                    .contentType(MediaType.APPLICATION_JSON);
            PlatformRequestSigner.apply(spec, ctx, null, null);
            String raw = spec.body(java.util.Map.of()).retrieve().body(String.class);
            return parse(raw);
        } catch (Exception ex) {
            log.warn("读取本体动作目录失败: url={}, err={}", url, ex.getMessage());
            return null;
        }
    }

    List<ActionSnapshot> parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            JsonNode root = objectMapper.readTree(raw);
            JsonNode data = root.isArray() ? root : root.path("data");
            if (!data.isArray()) {
                return null;
            }
            List<ActionSnapshot> actions = new ArrayList<>(data.size());
            for (JsonNode node : data) {
                actions.add(new ActionSnapshot(
                        text(node, "actionCode"),
                        text(node, "actionName"),
                        text(node, "description"),
                        text(node, "targetType"),
                        text(node, "targetCode"),
                        text(node, "targetService"),
                        text(node, "httpMethod"),
                        text(node, "endpointPath"),
                        text(node, "classCode"),
                        text(node, "riskLevel"),
                        text(node, "requiredPermCode"),
                        node.path("enabled").asBoolean(true)));
            }
            return actions;
        } catch (Exception ex) {
            log.warn("解析本体动作目录失败: err={}", ex.getMessage());
            return null;
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }
}
