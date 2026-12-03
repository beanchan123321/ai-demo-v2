package com.aidemo.api.kb.ontology.client;

import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.common.auth.InternalAuthToken;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 轻量本体服务客户端（指向独立 ontology-service），内置本地短缓存与 RocketMQ 失效联动。
 */
@Slf4j
@Component
public class OntologyClient {

    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final long CACHE_TTL_MS = 60_000L;

    private final RestClient restClient;
    private final String ontologyServiceUrl;
    private final Map<String, CacheEntry> semanticCache = new ConcurrentHashMap<>();

    public record KnowledgeBindingRef(String targetType, Long targetId, double bindingWeight) {}

    public record SemanticContextRef(
            String classCode,
            String className,
            List<String> aliases,
            List<KnowledgeBindingRef> knowledgeBindings
    ) {}

    private record CacheEntry(SemanticContextRef value, long expiresAtMs) {}

    public OntologyClient(@Value("${ontology.service-url:http://ontology-service:8095}") String ontologyServiceUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(1000);
        factory.setReadTimeout(1500);
        this.restClient = RestClient.builder().requestFactory(factory).build();
        this.ontologyServiceUrl = ontologyServiceUrl;
    }

    public List<Map<String, Object>> listClassTree() {
        TenantContext.Ctx ctx = TenantContext.get();
        long tenantId = ctx != null ? ctx.tenantId() : 1L;
        long userId = ctx != null ? ctx.userId() : 0L;
        String ts = String.valueOf(System.currentTimeMillis() / 1000L);
        String sig = sign(InternalAuthToken.get(), String.valueOf(userId), ts);
        try {
            RestClient.RequestBodySpec spec = restClient.post()
                    .uri(ontologyServiceUrl + "/api/ontology/classes/tree")
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-Tenant-Id", String.valueOf(tenantId))
                    .header("X-User-Id", String.valueOf(userId))
                    .header("X-Operator-Id", String.valueOf(userId))
                    .header("X-User-Ts", ts)
                    .header("X-User-Sig", sig)
                    .header("X-Internal-Token", InternalAuthToken.get());
            if (ctx != null && ctx.operatorName() != null && !ctx.operatorName().isBlank()) {
                spec.header("X-Operator-Name", ctx.operatorName());
            }
            Map<String, Object> resp = spec.body(Collections.emptyMap())
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});
            if (resp != null && resp.get("data") instanceof List<?> list) {
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> cast = (List<Map<String, Object>>) list;
                return cast;
            }
            return Collections.emptyList();
        } catch (Exception ex) {
            log.warn("调用 ontology-service 失败，返回空列表降级: tenantId={}, err={}", tenantId, ex.getMessage());
            return Collections.emptyList();
        }
    }

    public SemanticContextRef resolveSemanticContext(long tenantId, String classCode) {
        if (classCode == null || classCode.isBlank()) {
            return null;
        }
        String key = tenantId + ":" + classCode.trim();
        CacheEntry cached = semanticCache.get(key);
        if (cached != null && cached.expiresAtMs() > System.currentTimeMillis()) {
            return cached.value();
        }
        TenantContext.Ctx ctx = TenantContext.get();
        long userId = ctx != null ? ctx.userId() : 0L;
        String ts = String.valueOf(System.currentTimeMillis() / 1000L);
        String sig = sign(InternalAuthToken.get(), String.valueOf(userId), ts);
        try {
            RestClient.RequestHeadersSpec<?> spec = restClient.get()
                    .uri(ontologyServiceUrl + "/api/ontology/classes/{code}/semantic-context", classCode.trim())
                    .header("X-Tenant-Id", String.valueOf(tenantId))
                    .header("X-User-Id", String.valueOf(userId))
                    .header("X-Operator-Id", String.valueOf(userId))
                    .header("X-User-Ts", ts)
                    .header("X-User-Sig", sig)
                    .header("X-Internal-Token", InternalAuthToken.get());
            if (ctx != null && ctx.operatorName() != null && !ctx.operatorName().isBlank()) {
                spec.header("X-Operator-Name", ctx.operatorName());
            }
            Map<String, Object> resp = spec.retrieve()
                    .body(new ParameterizedTypeReference<>() {});
            if (resp != null && resp.get("data") instanceof Map<?, ?> data) {
                SemanticContextRef ref = parseSemanticContext(data);
                semanticCache.put(key, new CacheEntry(ref, System.currentTimeMillis() + CACHE_TTL_MS));
                return ref;
            }
            return null;
        } catch (Exception ex) {
            log.debug("查询本体语义上下文降级: tenantId={}, classCode={}, err={}", tenantId, classCode, ex.getMessage());
            return null;
        }
    }

    public void evictTenant(long tenantId) {
        String prefix = tenantId + ":";
        semanticCache.keySet().removeIf(k -> k.startsWith(prefix));
    }

    private SemanticContextRef parseSemanticContext(Map<?, ?> data) {
        String code = data.get("classCode") != null ? String.valueOf(data.get("classCode")) : "";
        String name = data.get("className") != null ? String.valueOf(data.get("className")) : "";
        List<String> aliases = data.get("aliases") instanceof List<?> list
                ? list.stream().map(String::valueOf).toList()
                : List.of();
        List<KnowledgeBindingRef> kbRefs = data.get("knowledgeBindings") instanceof List<?> kbList
                ? kbList.stream()
                        .filter(Map.class::isInstance)
                        .map(item -> toKnowledgeBindingRef((Map<?, ?>) item))
                        .toList()
                : List.of();
        return new SemanticContextRef(code, name, aliases, kbRefs);
    }

    private KnowledgeBindingRef toKnowledgeBindingRef(Map<?, ?> m) {
        String targetType = m.get("targetType") != null ? String.valueOf(m.get("targetType")) : "";
        Long targetId = m.get("targetId") instanceof Number n ? n.longValue() : 0L;
        return new KnowledgeBindingRef(targetType, targetId, parseBindingWeight(m.get("bindingWeight")));
    }

    private double parseBindingWeight(Object raw) {
        if (raw instanceof BigDecimal bd) {
            return bd.doubleValue();
        }
        if (raw instanceof Number n) {
            return n.doubleValue();
        }
        return 1.0d;
    }

    private String sign(String token, String userId, String ts) {
        if (token == null || token.isBlank()) {
            return "";
        }
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(token.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));
            return HexFormat.of().formatHex(mac.doFinal((userId + ":" + ts).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            return "";
        }
    }
}
