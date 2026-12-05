package com.aidemo.api.agent.client;

import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.config.AiAgentProperties.ErrorMessages;
import com.aidemo.api.agent.service.AgentErrorMessages;
import com.aidemo.api.agent.config.TenantContext;
import com.aidemo.api.agent.entity.AiToolRegistry;
import com.aidemo.api.agent.service.McpSyncService;
import com.aidemo.api.agent.service.ToolResponseCache;
import com.aidemo.api.agent.service.ToolResultTrimmer;
import com.aidemo.common.auth.InternalAuthToken;
import com.aidemo.common.util.ServletRequestUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.util.Collection;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 平台工具执行器：完全按 {@code ai_tool_registry} 元数据执行工具。
 *
 * <p>执行器不认识具体工具编码、业务路径或请求体结构：目标服务、HTTP 方法、路径、
 * 请求体模板与输入 schema 都来自注册表；服务基址来自配置。新增工具只改数据与配置，
 * 不在这里增加分支。REST 调用统一透传身份签名与幂等键，并支持 4KB 结果裁剪与结构化降级。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PlatformToolExecutor {

    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final Pattern PATH_PARAM = Pattern.compile("\\{([A-Za-z0-9_]+)}");
    private static final Pattern BODY_TOKEN = Pattern.compile("\\{\\{([A-Za-z0-9_]+)}}");
    private static final Set<String> SUPPORTED_METHODS =
            Set.of("GET", "HEAD", "POST", "PUT", "PATCH", "DELETE");

    private final RestClient platformRestClient;
    private final AiAgentProperties properties;
    private final ObjectMapper objectMapper;
    private final ToolResultTrimmer trimmer;
    private final McpSyncService mcpSyncService;
    private final AgentErrorMessages errors;
    private final ToolResponseCache toolResponseCache;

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
            Map<String, Object> effectiveArgs = args == null ? Map.of() : args;
            boolean cacheable = "REST".equalsIgnoreCase(tool.getSourceType())
                    && properties.isCacheableToolCode(tool.getCode());
            String raw = cacheable
                    ? toolResponseCache.get(tool.getCode(), effectiveArgs, ctx.tenantId())
                    : null;
            if (raw == null) {
                if ("MCP".equalsIgnoreCase(tool.getSourceType())) {
                    raw = mcpSyncService.callMcpTool(tool, effectiveArgs, ctx.tenantId());
                } else {
                    raw = callRestTool(tool, effectiveArgs, ctx, traceId, idempotencyKey);
                }
                if (cacheable) {
                    toolResponseCache.put(tool.getCode(), effectiveArgs, ctx.tenantId(), raw);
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
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("status", "UNAVAILABLE");
                payload.put("tool", tool.getCode());
                String hint = properties.getFeedback() == null
                        ? null : properties.getFeedback().getToolUnavailableHint();
                if (hint != null && !hint.isBlank()) {
                    payload.put("hint", hint);
                }
                String fallback = objectMapper.writeValueAsString(payload);
                return new ExecutionOutcome(fallback, false, true);
            } catch (Exception ignored) {
                return new ExecutionOutcome("{\"status\":\"UNAVAILABLE\"}", false, true);
            }
        }
    }

    private String callRestTool(AiToolRegistry tool, Map<String, Object> args,
                                TenantContext.Ctx ctx, String traceId, String idempotencyKey) {
        String baseUrl = resolveBaseUrl(tool.getTargetService());
        ResolvedPath resolved = resolvePathParams(tool, tool.getEndpointPath(), args);
        String method = normalizeMethod(tool.getHttpMethod());
        if (!SUPPORTED_METHODS.contains(method)) {
            throw errors.error(400, ErrorMessages.TOOL_HTTP_METHOD_UNSUPPORTED, "method", method);
        }

        if ("GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method)) {
            UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(baseUrl).path(resolved.path());
            for (Map.Entry<String, Object> entry : args.entrySet()) {
                if (resolved.consumed().contains(entry.getKey()) || entry.getValue() == null) {
                    continue;
                }
                appendQueryParam(builder, entry.getKey(), entry.getValue());
            }
            RestClient.RequestHeadersSpec<?> getSpec = applySignedHeaders(
                    platformRestClient.method(HttpMethod.valueOf(method))
                            .uri(builder.build().encode().toUri()),
                    ctx, traceId, idempotencyKey);
            return getSpec.retrieve().body(String.class);
        }

        RestClient.RequestBodySpec spec = platformRestClient.method(HttpMethod.valueOf(method))
                .uri(UriComponentsBuilder.fromUriString(baseUrl).path(resolved.path()).build().encode().toUri())
                .contentType(MediaType.APPLICATION_JSON);
        applySignedHeaders(spec, ctx, traceId, idempotencyKey);

        Object body = buildRequestBody(tool, args, resolved.consumed());
        if (body != null) {
            spec.body(body);
        }
        return spec.retrieve().body(String.class);
    }

    private static void appendQueryParam(UriComponentsBuilder builder, String key, Object value) {
        if (value instanceof Collection<?> collection) {
            collection.stream().filter(item -> item != null)
                    .forEach(item -> builder.queryParam(key, item));
            return;
        }
        if (value.getClass().isArray()) {
            Object[] array = (Object[]) value;
            for (Object item : array) {
                if (item != null) {
                    builder.queryParam(key, item);
                }
            }
            return;
        }
        builder.queryParam(key, value);
    }

    private RestClient.RequestHeadersSpec<?> applySignedHeaders(RestClient.RequestHeadersSpec<?> spec,
                                                               TenantContext.Ctx ctx,
                                                               String traceId,
                                                               String idempotencyKey) {
        long ts = System.currentTimeMillis() / 1000L;
        String userIdStr = String.valueOf(ctx.userId());
        String tenantIdStr = String.valueOf(ctx.tenantId());
        String tsStr = String.valueOf(ts);
        String token = InternalAuthToken.get();
        spec.header("X-Tenant-Id", tenantIdStr)
                .header("X-Tenant-Sig", ServletRequestUtil.signTenant(token, userIdStr, tenantIdStr, tsStr))
                .header("X-User-Id", userIdStr)
                .header("X-Operator-Id", userIdStr)
                .header("X-User-Ts", tsStr)
                .header("X-User-Sig", signIdentity(token, userIdStr, tsStr))
                .header("X-Trace-Id", traceId == null ? "" : traceId)
                .header("X-Internal-Token", token);
        if (ctx.username() != null && !ctx.username().isBlank()) {
            spec.header("X-Operator-Name", ctx.username());
        }
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            spec.header("X-Idempotency-Key", idempotencyKey);
        }
        return spec;
    }

    /**
     * 按注册表模板生成下游请求体。
     *
     * <p>模板为空时把「路径已消费之外」的入参原样作为请求体；模板存在时支持
     * {@code {{name}}}、{@code {{params}}}、{@code {{rest}}} 三种占位符。
     * 未提供的占位符按 null 渲染后移除，避免向下游发送无意义的空字段。
     */
    private Object buildRequestBody(AiToolRegistry tool, Map<String, Object> args, Set<String> consumed) {
        Map<String, Object> rest = new LinkedHashMap<>(args);
        consumed.forEach(rest::remove);
        String template = tool.getRequestBodyTemplate();
        if (template == null || template.isBlank()) {
            return rest;
        }
        Map<String, Object> paramsFallback = new LinkedHashMap<>(rest);
        paramsFallback.remove("params");
        paramsFallback.remove("approvalTicketId");
        Object params = args.get("params") instanceof Map<?, ?> map
                ? toStringKeyedMap(map)
                : paramsFallback;
        Matcher matcher = BODY_TOKEN.matcher(template);
        StringBuilder rendered = new StringBuilder();
        while (matcher.find()) {
            String token = matcher.group(1);
            Object value;
            if ("params".equals(token)) {
                value = params;
            } else if ("rest".equals(token)) {
                value = rest;
            } else {
                value = args.get(token);
            }
            matcher.appendReplacement(rendered, Matcher.quoteReplacement(toJson(value)));
        }
        matcher.appendTail(rendered);
        try {
            Object parsed = objectMapper.readValue(rendered.toString(), Object.class);
            if (parsed instanceof Map<?, ?> map) {
                Map<String, Object> body = toStringKeyedMap(map);
                body.entrySet().removeIf(entry -> entry.getValue() == null);
                return body;
            }
            return parsed;
        } catch (Exception ex) {
            log.warn("工具请求体模板解析失败: tool={}, err={}", tool.getCode(), ex.getMessage());
            throw errors.error(400, ErrorMessages.TOOL_SCHEMA_PARSE_FAILED, "reason", ex.getMessage());
        }
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            return "null";
        }
    }

    private static Map<String, Object> toStringKeyedMap(Map<?, ?> map) {
        Map<String, Object> result = new LinkedHashMap<>();
        map.forEach((key, value) -> result.put(String.valueOf(key), value));
        return result;
    }

    private static String normalizeMethod(String method) {
        String normalized = method == null ? "" : method.trim().toUpperCase();
        if (normalized.isEmpty()) {
            return "POST";
        }
        return normalized;
    }

    private String resolveBaseUrl(String targetService) {
        String baseUrl = properties.resolveServiceUrl(targetService);
        if (baseUrl == null) {
            throw errors.error(400, ErrorMessages.UNKNOWN_TOOL_TARGET, "target", targetService);
        }
        return baseUrl;
    }

    private ResolvedPath resolvePathParams(AiToolRegistry tool, String path, Map<String, Object> args) {
        if (path == null || !path.contains("{")) {
            return new ResolvedPath(path, Set.of());
        }
        Matcher matcher = PATH_PARAM.matcher(path);
        StringBuilder resolved = new StringBuilder();
        Set<String> consumed = new HashSet<>();
        while (matcher.find()) {
            String name = matcher.group(1);
            Object value = args.get(name);
            if (value == null || String.valueOf(value).isBlank()) {
                throw errors.error(400, ErrorMessages.TOOL_REQUIRED_PARAM_MISSING,
                        "tool", tool.getCode(), "params", name);
            }
            consumed.add(name);
            matcher.appendReplacement(resolved,
                    Matcher.quoteReplacement(String.valueOf(value)));
        }
        matcher.appendTail(resolved);
        return new ResolvedPath(resolved.toString(), consumed);
    }

    private record ResolvedPath(String path, Set<String> consumed) {}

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
