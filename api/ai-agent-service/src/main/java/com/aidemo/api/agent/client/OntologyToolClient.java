package com.aidemo.api.agent.client;

import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.config.TenantContext;
import com.aidemo.common.auth.InternalAuthToken;
import com.aidemo.common.util.ServletRequestUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 本体语义与运行时内置工具客户端：
 * 1. ontology_resolve_context / ontology_list_actions（支持本地短缓存与 RocketMQ 失效）；
 * 2. ontology_preview_objects / ontology_action_dry_run / ontology_action_dispatch（统一透传 X-Tenant-Sig 与 X-User-Sig）。
 */
@Slf4j
@Component
public class OntologyToolClient {

    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final long CACHE_TTL_MS = 60_000L;

    private final AiAgentProperties properties;
    private final RestClient restClient;
    private final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();

    private record CacheEntry(String json, long expiresAtMs) {}

    public OntologyToolClient(AiAgentProperties properties) {
        this.properties = properties;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(1500);
        // 本体动作会直连数仓做真实聚合，5s 会把正常查询误判为超时；与工具预算对齐并预留 1s 收尾
        factory.setReadTimeout(Math.max(properties.getToolTimeoutMs() - 1000, 5000));
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    public String resolveContext(Map<String, Object> args, TenantContext.Ctx ctx) {
        String classCode = extractString(args, "classCode", "code");
        if (classCode.isBlank()) {
            return "{\"error\":\"classCode 不能为空\"}";
        }
        String key = ctx.tenantId() + ":ctx:" + classCode;
        CacheEntry cached = cache.get(key);
        if (cached != null && cached.expiresAtMs() > System.currentTimeMillis()) {
            return cached.json();
        }
        RestClient.RequestHeadersSpec<?> spec = restClient.get()
                .uri(properties.getOntologyServiceUrl() + "/api/ontology/classes/{code}/semantic-context", classCode);
        applySignedHeaders(spec, ctx, null);
        String raw = spec.retrieve().body(String.class);
        if (raw != null && !raw.isBlank()) {
            cache.put(key, new CacheEntry(raw, System.currentTimeMillis() + CACHE_TTL_MS));
        }
        return raw;
    }

    public String listActions(Map<String, Object> args, TenantContext.Ctx ctx) {
        Object classIdObj = args != null ? args.get("classId") : null;
        String key = ctx.tenantId() + ":actions:" + (classIdObj == null ? "all" : classIdObj);
        CacheEntry cached = cache.get(key);
        if (cached != null && cached.expiresAtMs() > System.currentTimeMillis()) {
            return cached.json();
        }
        Map<String, Object> body = classIdObj != null ? Map.of("classId", classIdObj) : Collections.emptyMap();
        RestClient.RequestBodySpec spec = restClient.post()
                .uri(properties.getOntologyServiceUrl() + "/api/ontology/actions/list")
                .contentType(MediaType.APPLICATION_JSON);
        applySignedHeaders(spec, ctx, null);
        String raw = spec.body(body).retrieve().body(String.class);
        if (raw != null && !raw.isBlank()) {
            cache.put(key, new CacheEntry(raw, System.currentTimeMillis() + CACHE_TTL_MS));
        }
        return raw;
    }

    public String previewObjects(Map<String, Object> args, TenantContext.Ctx ctx) {
        String classCode = extractString(args, "classCode", "code");
        if (classCode.isBlank()) {
            return "{\"error\":\"classCode 不能为空\"}";
        }
        Map<String, Object> body = new LinkedHashMap<>();
        if (args != null) {
            for (String field : new String[]{
                    "keyword", "filters", "filterSpecs", "groups", "metrics", "orders",
                    "expandRelations", "pageNum", "pageSize"}) {
                if (args.containsKey(field) && args.get(field) != null) {
                    body.put(field, args.get(field));
                }
            }
        }
        RestClient.RequestBodySpec spec = restClient.post()
                .uri(properties.getOntologyServiceUrl() + "/api/ontology/classes/{code}/preview-objects", classCode)
                .contentType(MediaType.APPLICATION_JSON);
        applySignedHeaders(spec, ctx, null);
        return spec.body(body).retrieve().body(String.class);
    }

    public String dryRunAction(Map<String, Object> args, TenantContext.Ctx ctx) {
        String actionCode = extractString(args, "actionCode");
        if (actionCode.isBlank()) {
            return "{\"error\":\"actionCode 不能为空\"}";
        }
        Map<String, Object> body = buildActionDispatchBody(args);
        RestClient.RequestBodySpec spec = restClient.post()
                .uri(properties.getOntologyServiceUrl() + "/api/ontology/actions/{actionCode}/dry-run", actionCode)
                .contentType(MediaType.APPLICATION_JSON);
        applySignedHeaders(spec, ctx, null);
        return spec.body(body).retrieve().body(String.class);
    }

    public String dispatchAction(Map<String, Object> args, TenantContext.Ctx ctx, String idempotencyKey) {
        String actionCode = extractString(args, "actionCode");
        if (actionCode.isBlank()) {
            return "{\"error\":\"actionCode 不能为空\"}";
        }
        String effectiveKey = (idempotencyKey != null && !idempotencyKey.isBlank())
                ? idempotencyKey
                : UUID.randomUUID().toString().replace("-", "");
        Map<String, Object> body = buildActionDispatchBody(args);
        RestClient.RequestBodySpec spec = restClient.post()
                .uri(properties.getOntologyServiceUrl() + "/api/ontology/actions/{actionCode}/dispatch", actionCode)
                .contentType(MediaType.APPLICATION_JSON);
        applySignedHeaders(spec, ctx, effectiveKey);
        return spec.body(body).retrieve().body(String.class);
    }

    public void evictTenant(long tenantId) {
        String prefix = tenantId + ":";
        cache.keySet().removeIf(k -> k.startsWith(prefix));
    }

    private static Map<String, Object> buildActionDispatchBody(Map<String, Object> args) {
        Map<String, Object> body = new LinkedHashMap<>();
        if (args == null) {
            body.put("params", Collections.emptyMap());
            return body;
        }
        Object paramsObj = args.get("params");
        if (paramsObj instanceof Map<?, ?> m) {
            body.put("params", m);
        } else {
            Map<String, Object> extracted = new LinkedHashMap<>(args);
            extracted.remove("actionCode");
            extracted.remove("approvalTicketId");
            body.put("params", extracted);
        }
        if (args.get("approvalTicketId") != null) {
            body.put("approvalTicketId", String.valueOf(args.get("approvalTicketId")));
        }
        return body;
    }

    private static String extractString(Map<String, Object> args, String... keys) {
        if (args == null) {
            return "";
        }
        for (String key : keys) {
            Object val = args.get(key);
            if (val != null) {
                String s = String.valueOf(val).trim();
                if (!s.isEmpty()) {
                    return s;
                }
            }
        }
        return "";
    }

    private void applySignedHeaders(RestClient.RequestHeadersSpec<?> spec,
                                    TenantContext.Ctx ctx,
                                    String idempotencyKey) {
        long ts = System.currentTimeMillis() / 1000L;
        String userIdStr = String.valueOf(ctx.userId());
        String tenantIdStr = String.valueOf(ctx.tenantId());
        String tsStr = String.valueOf(ts);
        String token = InternalAuthToken.get();
        String sig = signIdentity(token, userIdStr, tsStr);
        String tenantSig = ServletRequestUtil.signTenant(token, userIdStr, tenantIdStr, tsStr);

        spec.header("X-Tenant-Id", tenantIdStr)
                .header("X-Tenant-Sig", tenantSig)
                .header("X-User-Id", userIdStr)
                .header("X-Operator-Id", userIdStr)
                .header("X-User-Ts", tsStr)
                .header("X-User-Sig", sig)
                .header("X-Internal-Token", token);
        if (ctx.username() != null && !ctx.username().isBlank()) {
            spec.header("X-Operator-Name", ctx.username());
        }
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            spec.header("X-Idempotency-Key", idempotencyKey);
        }
    }

    private String signIdentity(String token, String userId, String ts) {
        if (token == null || token.isBlank()) {
            return "";
        }
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(token.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));
            return HexFormat.of().formatHex(mac.doFinal((userId + ":" + ts).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            return "";
        }
    }
}
