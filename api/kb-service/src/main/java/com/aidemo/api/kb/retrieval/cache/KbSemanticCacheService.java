package com.aidemo.api.kb.retrieval.cache;

import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.api.kb.retrieval.dto.RetrievalDtos;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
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
    private static final String TENANT_ACL_VER_PREFIX = "kb:acl:ver:";
    private static final String KB_VER_PREFIX = "kb:ver:";

    private final IngestionProperties properties;
    private ObjectMapper objectMapper = new ObjectMapper();
    private final Map<String, CacheEntry> localCache;
    private final ConcurrentHashMap<Long, AtomicLong> localTenantAclVersions = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, AtomicLong> localKbVersions = new ConcurrentHashMap<>();
    @Autowired(required = false)
    private StringRedisTemplate redisTemplate;
    @Autowired(required = false)
    private MeterRegistry meterRegistry;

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
        return buildCacheKey(tenantId, kbId, "v0", permissionHash, query);
    }

    public String buildCacheKey(long tenantId, Long kbId, String kbVersion, String permissionHash, String query) {
        String normalizedQuery = query == null ? "" : query.trim().toLowerCase().replaceAll("\\s+", " ");
        String qHash = sha256Hex(normalizedQuery);
        String ver = StringUtils.hasText(kbVersion) ? kbVersion.trim() : "v0";
        long aclVer = getTenantAclVersion(tenantId);
        long kbVer = kbId != null ? getKbVersion(kbId) : 0L;
        return KEY_PREFIX + tenantId + ":" + (kbId != null ? kbId : 0L)
                + ":av" + aclVer + ":kv" + kbVer + ":" + ver + ":" + permissionHash + ":" + qHash;
    }

    private long getTenantAclVersion(long tenantId) {
        if (redisTemplate != null) {
            try {
                String val = redisTemplate.opsForValue().get(TENANT_ACL_VER_PREFIX + tenantId);
                if (StringUtils.hasText(val)) {
                    return Long.parseLong(val.trim());
                }
            } catch (Exception ex) {
                log.debug("读取 Redis 租户 ACL 版本失败，回退本地版本: tenantId={}, err={}", tenantId, ex.getMessage());
            }
        }
        return localTenantAclVersions.computeIfAbsent(tenantId, k -> new AtomicLong(0L)).get();
    }

    private long getKbVersion(long kbId) {
        if (redisTemplate != null) {
            try {
                String val = redisTemplate.opsForValue().get(KB_VER_PREFIX + kbId);
                if (StringUtils.hasText(val)) {
                    return Long.parseLong(val.trim());
                }
            } catch (Exception ex) {
                log.debug("读取 Redis 知识库版本失败，回退本地版本: kbId={}, err={}", kbId, ex.getMessage());
            }
        }
        return localKbVersions.computeIfAbsent(kbId, k -> new AtomicLong(0L)).get();
    }

    private static String resolveKbVersion(KbBase kbBase) {
        if (kbBase == null || kbBase.getUpdatedAt() == null) {
            return "v0";
        }
        return String.valueOf(kbBase.getUpdatedAt());
    }

    public Optional<RetrievalDtos.RetrievalContext> get(long tenantId, Long kbId,
                                                      String permissionHash, String query, KbBase kbBase) {
        if (!isCacheAllowed(kbBase) || !StringUtils.hasText(query)) {
            return Optional.empty();
        }
        String key = buildCacheKey(tenantId, kbId, resolveKbVersion(kbBase), permissionHash, query);
        try {
            if (redisTemplate != null) {
                String json = redisTemplate.opsForValue().get(key);
                if (StringUtils.hasText(json)) {
                    recordCacheMetric("hit");
                    return Optional.of(objectMapper.readValue(json, RetrievalDtos.RetrievalContext.class));
                }
                recordCacheMetric("miss");
                return Optional.empty();
            }
            CacheEntry entry = localCache.get(key);
            if (entry != null && entry.expiresAtMs() > System.currentTimeMillis()) {
                recordCacheMetric("hit");
                return Optional.of(objectMapper.readValue(entry.json(), RetrievalDtos.RetrievalContext.class));
            }
            if (entry != null) {
                localCache.remove(key);
            }
        } catch (Exception ex) {
            log.warn("读取语义缓存失败（已降级直查）: key={}, err={}", key, ex.getMessage());
        }
        recordCacheMetric("miss");
        return Optional.empty();
    }

    public void put(long tenantId, Long kbId, String permissionHash, String query,
                    KbBase kbBase, RetrievalDtos.RetrievalContext ctx) {
        if (ctx == null || !isCacheAllowed(kbBase) || !StringUtils.hasText(query)) {
            return;
        }
        boolean hasWiki = ctx.getWikiHits() != null && !ctx.getWikiHits().isEmpty();
        boolean hasPassages = ctx.getMergedPassages() != null && !ctx.getMergedPassages().isEmpty();
        if ((ctx.getTrace() != null && ctx.getTrace().isRejected()) || (!hasWiki && !hasPassages)) {
            return;
        }
        String key = buildCacheKey(tenantId, kbId, resolveKbVersion(kbBase), permissionHash, query);
        long ttlSeconds = Math.max(60L, properties.getCache().getTtlSeconds());
        try {
            String json = objectMapper.writeValueAsString(ctx);
            if (redisTemplate != null) {
                redisTemplate.opsForValue().set(key, json, Duration.ofSeconds(ttlSeconds));
                return;
            }
            localCache.put(key, new CacheEntry(json, System.currentTimeMillis() + ttlSeconds * 1000L));
        } catch (Exception ex) {
            log.debug("写入语义缓存忽略异常: key={}, err={}", key, ex.getMessage());
        }
    }

    public void evictByTenant(long tenantId) {
        localTenantAclVersions.computeIfAbsent(tenantId, k -> new AtomicLong(0L)).incrementAndGet();
        if (redisTemplate != null) {
            try {
                redisTemplate.opsForValue().increment(TENANT_ACL_VER_PREFIX + tenantId);
            } catch (Exception ex) {
                log.warn("递增 Redis 租户 ACL 版本失败: tenantId={}, err={}", tenantId, ex.getMessage());
            }
        }
        String prefix = KEY_PREFIX + tenantId + ":";
        synchronized (localCache) {
            localCache.keySet().removeIf(k -> k.startsWith(prefix));
        }
    }

    public void evictByKb(long tenantId, long kbId) {
        localKbVersions.computeIfAbsent(kbId, k -> new AtomicLong(0L)).incrementAndGet();
        if (redisTemplate != null) {
            try {
                redisTemplate.opsForValue().increment(KB_VER_PREFIX + kbId);
            } catch (Exception ex) {
                log.warn("递增 Redis 知识库版本失败: kbId={}, err={}", kbId, ex.getMessage());
            }
        }
        String prefix = KEY_PREFIX + tenantId + ":" + kbId + ":";
        synchronized (localCache) {
            localCache.keySet().removeIf(k -> k.startsWith(prefix));
        }
    }

    private void recordCacheMetric(String result) {
        if (meterRegistry != null) {
            Counter.builder("kb.semantic_cache.access").tag("result", result).register(meterRegistry).increment();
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
