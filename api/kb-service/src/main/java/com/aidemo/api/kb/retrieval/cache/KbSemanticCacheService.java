package com.aidemo.api.kb.retrieval.cache;

import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.api.kb.retrieval.dto.RetrievalDtos;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 权限分区语义缓存服务：
 * 1. 缓存 Key 强制包含 tenant_id + kb_id + permission_hash（组织范围与可见角色指纹）；
 * 2. 高密级（HIGH/STRICT）或配置了强权限隔离（aclRoles/aclDeptIds/aclUserIds）的知识库强制关闭共享缓存。
 */
@Slf4j
@Service
public class KbSemanticCacheService {

    private static final String KEY_PREFIX = "kb:semcache:";

    private final IngestionProperties properties;
    private ObjectMapper objectMapper = new ObjectMapper();
    private final Map<String, CacheEntry> localCache;

    public KbSemanticCacheService(IngestionProperties properties) {
        this.properties = properties;
        int cap = Math.max(64, properties.getCache().getMaxEntries());
        this.localCache = Collections.synchronizedMap(new LinkedHashMap<>(cap, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, CacheEntry> eldest) {
                return size() > cap;
            }
        });
    }

    @Autowired(required = false)
    public void setObjectMapper(ObjectMapper objectMapper) {
        if (objectMapper != null) {
            this.objectMapper = objectMapper;
        }
    }

    /** 高密级或强权限隔离知识库强制关闭共享缓存。 */
    public boolean isCacheAllowed(KbBase kbBase) {
        if (!properties.getCache().isEnabled()) {
            return false;
        }
        if (kbBase == null) {
            return true;
        }
        String level = kbBase.getSecurityLevel();
        if ("HIGH".equalsIgnoreCase(level) || "STRICT".equalsIgnoreCase(level)) {
            return false;
        }
        return !StringUtils.hasText(kbBase.getAclRoles())
                && !StringUtils.hasText(kbBase.getAclDeptIds())
                && !StringUtils.hasText(kbBase.getAclUserIds());
    }

    /** 计算用户组织与角色指纹，确保跨权限不串话。 */
    public String computePermissionHash(Set<String> orgScope, Set<String> visibleRoles) {
        String orgPart = orgScope == null ? "" : orgScope.stream()
                .filter(StringUtils::hasText)
                .map(String::trim)
                .sorted()
                .collect(Collectors.joining(","));
        String rolePart = visibleRoles == null ? "" : visibleRoles.stream()
                .filter(StringUtils::hasText)
                .map(String::trim)
                .sorted()
                .collect(Collectors.joining(","));
        return sha256Hex("org=" + orgPart + "|roles=" + rolePart);
    }

    public String buildCacheKey(long tenantId, Long kbId, String permissionHash, String query) {
        String normalizedQuery = query == null ? "" : query.trim().toLowerCase().replaceAll("\\s+", " ");
        String qHash = sha256Hex(normalizedQuery);
        return KEY_PREFIX + tenantId + ":" + (kbId != null ? kbId : 0L) + ":" + permissionHash + ":" + qHash;
    }

    public Optional<RetrievalDtos.RetrievalContext> get(long tenantId, Long kbId,
                                                      String permissionHash, String query, KbBase kbBase) {
        if (!isCacheAllowed(kbBase) || !StringUtils.hasText(query)) {
            return Optional.empty();
        }
        String key = buildCacheKey(tenantId, kbId, permissionHash, query);
        try {
            CacheEntry entry = localCache.get(key);
            if (entry != null && entry.expiresAtMs() > System.currentTimeMillis()) {
                return Optional.of(objectMapper.readValue(entry.json(), RetrievalDtos.RetrievalContext.class));
            }
            if (entry != null) {
                localCache.remove(key);
            }
        } catch (Exception ex) {
            log.warn("读取语义缓存失败（已降级直查）: key={}, err={}", key, ex.getMessage());
        }
        return Optional.empty();
    }

    public void put(long tenantId, Long kbId, String permissionHash, String query,
                    KbBase kbBase, RetrievalDtos.RetrievalContext ctx) {
        if (!isCacheAllowed(kbBase) || !StringUtils.hasText(query) || ctx == null) {
            return;
        }
        String key = buildCacheKey(tenantId, kbId, permissionHash, query);
        long ttlSeconds = Math.max(10L, properties.getCache().getTtlSeconds());
        try {
            String json = objectMapper.writeValueAsString(ctx);
            localCache.put(key, new CacheEntry(json, System.currentTimeMillis() + ttlSeconds * 1000L));
        } catch (Exception ex) {
            log.warn("写入语义缓存失败（已忽略）: key={}, err={}", key, ex.getMessage());
        }
    }

    public void evictByTenant(long tenantId) {
        String prefix = KEY_PREFIX + tenantId + ":";
        synchronized (localCache) {
            localCache.keySet().removeIf(k -> k.startsWith(prefix));
        }
    }

    private static String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private record CacheEntry(String json, long expiresAtMs) {}
}
