package com.aidemo.api.agent.client;

import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.config.TenantContext;
import com.aidemo.common.auth.InternalAuthToken;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 本体语义内置工具客户端（ontology_resolve_context / ontology_list_actions），支持本地短缓存与 RocketMQ 失效。
 */
@Slf4j
@Component
public class OntologyToolClient {

    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final long CACHE_TTL_MS = 60_000L;

    private final AiAgentProperties properties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;
    private final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();

    private record CacheEntry(String json, long expiresAtMs) {}

    public OntologyToolClient(AiAgentProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(1000);
        factory.setReadTimeout(2000);
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    public String resolveContext(Map<String, Object> args, TenantContext.Ctx ctx) {
        String classCode = args != null && args.get("classCode") != null
                ? String.valueOf(args.get("classCode")).trim()
                : "";
        if (classCode.isBlank()) {
            return "{\"error\":\"classCode 不能为空\"}";
        }
        String key = ctx.tenantId() + ":ctx:" + classCode;
        CacheEntry cached = cache.get(key);
        if (cached != null && cached.expiresAtMs() > System.currentTimeMillis()) {
            return cached.json();
        }
        long ts = System.currentTimeMillis() / 1000L;
        String userIdStr = String.valueOf(ctx.userId());
        String tsStr = String.valueOf(ts);
        String sig = signIdentity(InternalAuthToken.get(), userIdStr, tsStr);
        String rolesHeader = ctx.aclRoles() == null ? "" : String.join(",", ctx.aclRoles());

        String raw = restClient.get()
                .uri(properties.getOntologyServiceUrl() + "/api/ontology/classes/{code}/semantic-context", classCode)
                .header("X-Tenant-Id", String.valueOf(ctx.tenantId()))
                .header("X-User-Id", userIdStr)
                .header("X-User-Ts", tsStr)
                .header("X-User-Sig", sig)
                .header("X-Acl-Roles", rolesHeader)
                .header("X-Internal-Token", InternalAuthToken.get())
                .retrieve()
                .body(String.class);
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
        long ts = System.currentTimeMillis() / 1000L;
        String userIdStr = String.valueOf(ctx.userId());
        String tsStr = String.valueOf(ts);
        String sig = signIdentity(InternalAuthToken.get(), userIdStr, tsStr);
        String rolesHeader = ctx.aclRoles() == null ? "" : String.join(",", ctx.aclRoles());
        Map<String, Object> body = classIdObj != null ? Map.of("classId", classIdObj) : Collections.emptyMap();

        String raw = restClient.post()
                .uri(properties.getOntologyServiceUrl() + "/api/ontology/actions/list")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Tenant-Id", String.valueOf(ctx.tenantId()))
                .header("X-User-Id", userIdStr)
                .header("X-User-Ts", tsStr)
                .header("X-User-Sig", sig)
                .header("X-Acl-Roles", rolesHeader)
                .header("X-Internal-Token", InternalAuthToken.get())
                .body(body)
                .retrieve()
                .body(String.class);
        if (raw != null && !raw.isBlank()) {
            cache.put(key, new CacheEntry(raw, System.currentTimeMillis() + CACHE_TTL_MS));
        }
        return raw;
    }

    public void evictTenant(long tenantId) {
        String prefix = tenantId + ":";
        cache.keySet().removeIf(k -> k.startsWith(prefix));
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
