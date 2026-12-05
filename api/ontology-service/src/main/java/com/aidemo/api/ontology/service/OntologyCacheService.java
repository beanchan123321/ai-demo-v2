package com.aidemo.api.ontology.service;

import com.aidemo.api.ontology.config.OntologyProperties;
import com.aidemo.api.ontology.dto.OntologyHubDtos;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 本体语义上下文多级缓存（L1 本地短缓存 + L2 Redis 可选分布式缓存）。
 */
@Slf4j
@Service
public class OntologyCacheService {

    private static final int MAX_LOCAL_ENTRIES = 1000;
    private static final String REDIS_PREFIX = "ont:sem:";

    private final OntologyProperties properties;
    private final ObjectMapper objectMapper;
    private StringRedisTemplate redisTemplate;

    private final Map<String, LocalEntry> localCache = new ConcurrentHashMap<>();

    private record LocalEntry(OntologyHubDtos.SemanticContextVO value, long expiresAtMs) {}

    public OntologyCacheService(OntologyProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Autowired(required = false)
    public void setRedisTemplate(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    public OntologyHubDtos.SemanticContextVO get(long tenantId, String classCode) {
        String key = buildKey(tenantId, classCode);
        long now = System.currentTimeMillis();
        LocalEntry local = localCache.get(key);
        if (local != null && local.expiresAtMs() > now) {
            return local.value();
        }
        localCache.remove(key);

        if (redisTemplate != null) {
            try {
                String json = redisTemplate.opsForValue().get(REDIS_PREFIX + key);
                if (json != null && !json.isBlank()) {
                    OntologyHubDtos.SemanticContextVO vo = objectMapper.readValue(
                            json, OntologyHubDtos.SemanticContextVO.class);
                    putLocal(key, vo);
                    return vo;
                }
            } catch (Exception ex) {
                log.debug("读取 Redis 本体缓存失败，回源 DB: key={}, err={}", key, ex.getMessage());
            }
        }
        return null;
    }

    public void put(long tenantId, String classCode, OntologyHubDtos.SemanticContextVO vo) {
        String key = buildKey(tenantId, classCode);
        putLocal(key, vo);
        if (redisTemplate != null) {
            try {
                String json = objectMapper.writeValueAsString(vo);
                redisTemplate.opsForValue().set(
                        REDIS_PREFIX + key,
                        json,
                        Duration.ofSeconds(Math.max(30, properties.getCacheRedisTtlSeconds())));
            } catch (Exception ex) {
                log.debug("写入 Redis 本体缓存失败: key={}, err={}", key, ex.getMessage());
            }
        }
    }

    public void evictTenant(long tenantId) {
        String prefix = tenantId + ":";
        localCache.keySet().removeIf(k -> k.startsWith(prefix));
        if (redisTemplate != null) {
            try {
                var keys = redisTemplate.keys(REDIS_PREFIX + prefix + "*");
                if (keys != null && !keys.isEmpty()) {
                    redisTemplate.delete(keys);
                }
            } catch (Exception ex) {
                log.debug("清理 Redis 租户本体缓存失败: tenantId={}, err={}", tenantId, ex.getMessage());
            }
        }
    }

    /**
     * 失效单个类的语义上下文缓存。
     *
     * <p>审批状态等治理字段变更后必须立即失效，避免缓存命中绕过门禁；也用于丢弃缺少新增字段的旧缓存。
     */
    public void evict(long tenantId, String classCode) {
        String key = buildKey(tenantId, classCode);
        localCache.remove(key);
        if (redisTemplate != null) {
            try {
                redisTemplate.delete(REDIS_PREFIX + key);
            } catch (Exception ex) {
                log.debug("清理 Redis 本体缓存失败: key={}, err={}", key, ex.getMessage());
            }
        }
    }

    private void putLocal(String key, OntologyHubDtos.SemanticContextVO vo) {
        if (localCache.size() >= MAX_LOCAL_ENTRIES) {
            localCache.clear();
        }
        long ttlMs = Math.max(5, properties.getCacheLocalTtlSeconds()) * 1000L;
        localCache.put(key, new LocalEntry(vo, System.currentTimeMillis() + ttlMs));
    }

    private static String buildKey(long tenantId, String classCode) {
        return tenantId + ":" + (classCode == null ? "" : classCode.trim());
    }
}
