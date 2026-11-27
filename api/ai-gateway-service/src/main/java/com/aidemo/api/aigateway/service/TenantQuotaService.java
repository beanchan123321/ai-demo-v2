package com.aidemo.api.aigateway.service;

import com.aidemo.api.aigateway.entity.AiTenantQuota;
import com.aidemo.api.aigateway.mapper.AiTenantQuotaMapper;
import com.aidemo.common.exception.BusinessException;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 多租户 QPS 与每日 Token 熔断服务（优先 Redis，无 Redis 自动降级本地 Caffeine）。
 */
@Slf4j
@Service
public class TenantQuotaService {

    private final AiTenantQuotaMapper quotaMapper;
    private final StringRedisTemplate redisTemplate;

    private final Cache<String, AtomicLong> localQpsCache = Caffeine.newBuilder()
            .expireAfterWrite(2, TimeUnit.SECONDS)
            .maximumSize(10_000)
            .build();

    private final Cache<String, AtomicLong> localDailyTokenCache = Caffeine.newBuilder()
            .expireAfterWrite(25, TimeUnit.HOURS)
            .maximumSize(10_000)
            .build();

    public TenantQuotaService(AiTenantQuotaMapper quotaMapper,
                              ObjectProvider<StringRedisTemplate> redisTemplateProvider) {
        this.quotaMapper = quotaMapper;
        this.redisTemplate = redisTemplateProvider.getIfAvailable();
    }

    public void checkQuotaBeforeCall(Long tenantId) {
        if (tenantId == null) {
            return;
        }
        AiTenantQuota quota = quotaMapper.selectEnabledByTenant(tenantId);
        if (quota == null) {
            return;
        }
        if (quota.getQpsLimit() != null && quota.getQpsLimit() > 0) {
            long qps = incrementQps(tenantId);
            if (qps > quota.getQpsLimit()) {
                throw new BusinessException(429, "租户 QPS 超限 (429 Too Many Requests)");
            }
        }
        if (quota.getDailyTokenLimit() != null && quota.getDailyTokenLimit() > 0) {
            long used = getDailyTokens(tenantId);
            if (used >= quota.getDailyTokenLimit()) {
                throw new BusinessException(429, "租户每日 Token 配额已耗尽 (429 Too Many Requests)");
            }
        }
    }

    public void recordTokenUsage(Long tenantId, long tokens) {
        if (tenantId == null || tokens <= 0) {
            return;
        }
        String key = dailyKey(tenantId);
        if (redisTemplate != null) {
            try {
                redisTemplate.opsForValue().increment(key, tokens);
                redisTemplate.expire(key, Duration.ofHours(25));
                return;
            } catch (Exception ex) {
                log.debug("Redis 记录 Token 降级 Caffeine: {}", ex.getMessage());
            }
        }
        AtomicLong counter = localDailyTokenCache.get(key, k -> new AtomicLong(0));
        counter.addAndGet(tokens);
    }

    private long incrementQps(Long tenantId) {
        long sec = System.currentTimeMillis() / 1000;
        String key = "ai:gw:qps:" + tenantId + ":" + sec;
        if (redisTemplate != null) {
            try {
                Long val = redisTemplate.opsForValue().increment(key);
                redisTemplate.expire(key, Duration.ofSeconds(2));
                if (val != null) {
                    return val;
                }
            } catch (Exception ex) {
                log.debug("Redis QPS 计数降级 Caffeine: {}", ex.getMessage());
            }
        }
        AtomicLong counter = localQpsCache.get(key, k -> new AtomicLong(0));
        return counter.incrementAndGet();
    }

    private long getDailyTokens(Long tenantId) {
        String key = dailyKey(tenantId);
        if (redisTemplate != null) {
            try {
                String v = redisTemplate.opsForValue().get(key);
                if (v != null) {
                    return Long.parseLong(v);
                }
            } catch (Exception ex) {
                log.debug("Redis 读取日 Token 降级 Caffeine: {}", ex.getMessage());
            }
        }
        AtomicLong counter = localDailyTokenCache.getIfPresent(key);
        return counter != null ? counter.get() : 0L;
    }

    private String dailyKey(Long tenantId) {
        return "ai:gw:tokens:" + tenantId + ":" + LocalDate.now();
    }
}
