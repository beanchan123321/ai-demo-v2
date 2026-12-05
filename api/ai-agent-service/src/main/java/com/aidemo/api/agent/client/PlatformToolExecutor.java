package com.aidemo.api.agent.client;

import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.config.AiAgentProperties.ErrorMessages;
import com.aidemo.api.agent.service.AgentErrorMessages;
import com.aidemo.api.agent.config.TenantContext;
import com.aidemo.api.agent.entity.AiToolRegistry;
import com.aidemo.api.agent.service.McpSyncService;
import com.aidemo.api.agent.service.ToolResultTrimmer;
import com.aidemo.common.auth.InternalAuthToken;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.ServletRequestUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 平台工具执行器：透传身份签名与幂等键，支持 REST/MCP 分派、4KB 结果裁剪与结构化优雅降级。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PlatformToolExecutor {

    private static final String HMAC_ALGORITHM = "HmacSHA256";

    private final RestClient platformRestClient;
    private final AiAgentProperties properties;
    private final ObjectMapper objectMapper;
    private final ToolResultTrimmer trimmer;
    private final McpSyncService mcpSyncService;
    private final AgentErrorMessages errors;
    private OntologyToolClient ontologyToolClient;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setOntologyToolClient(OntologyToolClient ontologyToolClient) {
        this.ontologyToolClient = ontologyToolClient;
    }

    public record ExecutionOutcome(String summary, boolean trimmed, boolean unavailable) {}

    public String execute(AiToolRegistry tool, Map<String, Object> args, TenantContext.Ctx ctx, String traceId) {
        return executeWithOutcome(tool, args, ctx, traceId, null).summary();
    }

    /**
     * 结构化读取通道：不做 4KB 裁剪，返回下游原始 JSON。
     * <p>仅用于系统内部的结构判定（如数据集清单预匹配、按天聚合取值）：清单类响应动辄数 KB，
     * 一旦被裁剪器截断就变成非法 JSON，会让预匹配与可见 ID 集合整体失效。
     * 注入模型上下文前仍由调用方按需截断。
     */
    public String executeRaw(AiToolRegistry tool, Map<String, Object> args, TenantContext.Ctx ctx, String traceId) {
        return executeInternal(tool, args, ctx, traceId, null, false).summary();
    }

    public ExecutionOutcome executeWithOutcome(AiToolRegistry tool, Map<String, Object> args,
                                               TenantContext.Ctx ctx, String traceId, String idempotencyKey) {
        return executeInternal(tool, args, ctx, traceId, idempotencyKey, true);
    }

    private ExecutionOutcome executeInternal(AiToolRegistry tool, Map<String, Object> args,
                                             TenantContext.Ctx ctx, String traceId, String idempotencyKey,
                                             boolean trimResult) {
        try {
            String raw;
            if (ontologyToolClient != null) {
                raw = switch (tool.getCode()) {
                    case "ontology_resolve_context" -> ontologyToolClient.resolveContext(args, ctx);
                    case "ontology_list_actions" -> ontologyToolClient.listActions(args, ctx);
                    case "ontology_preview_objects" -> ontologyToolClient.previewObjects(args, ctx);
                    case "ontology_action_dry_run" -> ontologyToolClient.dryRunAction(args, ctx);
                    case "ontology_action_dispatch" -> ontologyToolClient.dispatchAction(args, ctx, idempotencyKey);
                    default -> null;
                };
            } else {
                raw = null;
            }
            if (raw == null) {
                if ("MCP".equalsIgnoreCase(tool.getSourceType())) {
                    raw = mcpSyncService.callMcpTool(tool, args, ctx.tenantId());
                } else {
                    raw = callRestTool(tool, args, ctx, traceId, idempotencyKey);
                }
            }
            if (!trimResult) {
                return new ExecutionOutcome(raw, false, false);
            }
            ToolResultTrimmer.TrimResult trimmed = trimmer.trim(raw);
            return new ExecutionOutcome(trimmed.content(), trimmed.trimmed(), false);
        } catch (Exception ex) {
            log.warn("工具调用降级: tool={}, tenantId={}, userId={}, err={}",
                    tool.getCode(), ctx.tenantId(), ctx.userId(), ex.getMessage());
            try {
                String fallback = objectMapper.writeValueAsString(Map.of(
                        "status", "UNAVAILABLE",
                        "tool", tool.getCode(),
                        "hint", "下游工具暂不可用或超时，请基于已有上下文继续或向用户说明"));
                return new ExecutionOutcome(fallback, false, true);
            } catch (Exception ignored) {
                return new ExecutionOutcome("{\"status\":\"UNAVAILABLE\"}", false, true);
            }
        }
    }

    private String callRestTool(AiToolRegistry tool, Map<String, Object> args,
                                TenantContext.Ctx ctx, String traceId, String idempotencyKey) {
        String baseUrl = resolveBaseUrl(tool.getTargetService());
        String resolvedPath = resolvePathParams(tool.getEndpointPath(), args);
        String url = baseUrl + resolvedPath;

        long ts = System.currentTimeMillis() / 1000L;
        String userIdStr = String.valueOf(ctx.userId());
        String tenantIdStr = String.valueOf(ctx.tenantId());
        String tsStr = String.valueOf(ts);
        String token = InternalAuthToken.get();
        String sig = signIdentity(token, userIdStr, tsStr);
        String tenantSig = ServletRequestUtil.signTenant(token, userIdStr, tenantIdStr, tsStr);

        Map<String, Object> body = args == null ? new LinkedHashMap<>() : new LinkedHashMap<>(args);
        if ("GET".equalsIgnoreCase(tool.getHttpMethod())) {
            UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(url);
            String rawPath = tool.getEndpointPath() == null ? "" : tool.getEndpointPath();
            for (Map.Entry<String, Object> entry : body.entrySet()) {
                if (entry.getValue() != null && !rawPath.contains("{" + entry.getKey() + "}")) {
                    builder.queryParam(entry.getKey(), entry.getValue());
                }
            }
            RestClient.RequestHeadersSpec<?> getSpec = platformRestClient.get()
                    .uri(builder.build().toUriString())
                    .header("X-Tenant-Id", tenantIdStr)
                    .header("X-Tenant-Sig", tenantSig)
                    .header("X-User-Id", userIdStr)
                    .header("X-Operator-Id", userIdStr)
                    .header("X-User-Ts", tsStr)
                    .header("X-User-Sig", sig)
                    .header("X-Trace-Id", traceId == null ? "" : traceId)
                    .header("X-Internal-Token", token);
            if (idempotencyKey != null && !idempotencyKey.isBlank()) {
                getSpec.header("X-Idempotency-Key", idempotencyKey);
            }
            return getSpec.retrieve().body(String.class);
        }

        RestClient.RequestBodySpec spec = platformRestClient.post()
                .uri(url)
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Tenant-Id", tenantIdStr)
                .header("X-Tenant-Sig", tenantSig)
                .header("X-User-Id", userIdStr)
                .header("X-Operator-Id", userIdStr)
                .header("X-User-Ts", tsStr)
                .header("X-User-Sig", sig)
                .header("X-Trace-Id", traceId == null ? "" : traceId)
                .header("X-Internal-Token", token);

        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            spec.header("X-Idempotency-Key", idempotencyKey);
        }
        return spec.body(body).retrieve().body(String.class);
    }

    private String resolveBaseUrl(String targetService) {
        return switch (targetService) {
            case "kb-service" -> properties.getKbServiceUrl();
            case "monitor-service" -> properties.getMonitorServiceUrl();
            case "ai-gateway-service" -> properties.getAiGatewayUrl();
            case "admin-api" -> properties.getAdminApiUrl();
            case "data-warehouse" -> properties.getDataWarehouseUrl();
            default -> throw errors.error(400, ErrorMessages.UNKNOWN_TOOL_TARGET, "target", targetService);
        };
    }

    private String resolvePathParams(String path, Map<String, Object> args) {
        if (path == null || !path.contains("{") || args == null) {
            return path;
        }
        String resolved = path;
        for (Map.Entry<String, Object> entry : args.entrySet()) {
            String placeholder = "{" + entry.getKey() + "}";
            if (resolved.contains(placeholder) && entry.getValue() != null) {
                resolved = resolved.replace(placeholder, String.valueOf(entry.getValue()));
            }
        }
        return resolved;
    }

    public static String signIdentity(String internalToken, String userId, String ts) {
        if (internalToken == null || internalToken.isBlank()) {
            return "";
        }
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(internalToken.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));
            byte[] raw = mac.doFinal((userId + ":" + ts).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(raw);
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            return "";
        }
    }
}
