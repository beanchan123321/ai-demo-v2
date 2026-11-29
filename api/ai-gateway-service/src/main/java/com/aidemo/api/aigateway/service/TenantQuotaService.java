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
import java.time.ZoneId;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 多租户 QPS 与每日 Token 熔断服务（优先 Redis，无 Redis 自动降级本地 Caffeine）。
 */
@Slf4j
@Service
public class TenantQuotaService {

    private static final int ERR_CODE_QUOTA_EXCEEDED = 429;
    private static final long MILLIS_PER_SECOND = 1000;
    private static final int QPS_WINDOW_SECONDS = 2;
    private static final long DAILY_CACHE_EXPIRE_HOURS = 25;
    private static final long CACHE_MAX_SIZE = 10_000;

    private final AiTenantQuotaMapper quotaMapper;
    private final StringRedisTemplate redisTemplate;

    private final Cache<String, AtomicLong> localQpsCache = Caffeine.newBuilder()
            .expireAfterWrite(QPS_WINDOW_SECONDS, TimeUnit.SECONDS)
            .maximumSize(CACHE_MAX_SIZE)
            .build();

    private final Cache<String, AtomicLong> localDailyTokenCache = Caffeine.newBuilder()
            .expireAfterWrite(DAILY_CACHE_EXPIRE_HOURS, TimeUnit.HOURS)
            .maximumSize(CACHE_MAX_SIZE)
            .build();

    /**
     * 构造配额服务：优先使用 Redis 计数，无 Redis 时自动降级本地缓存。
     *
     * @param quotaMapper 配额配置 Mapper
     * @param redisTemplateProvider Redis 模板提供者（可缺省）
     */
    public TenantQuotaService(AiTenantQuotaMapper quotaMapper,
                              ObjectProvider<StringRedisTemplate> redisTemplateProvider) {
        this.quotaMapper = quotaMapper;
        this.redisTemplate = redisTemplateProvider.getIfAvailable();
    }

    /**
     * 调用前检查租户 QPS 与每日 Token 配额，超限抛出 429 业务异常。
     *
     * @param tenantId 租户 ID，空则跳过检查
     */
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
                throw new BusinessException(ERR_CODE_QUOTA_EXCEEDED, "租户 QPS 超限 (429 Too Many Requests)");
            }
        }
        if (quota.getDailyTokenLimit() != null && quota.getDailyTokenLimit() > 0) {
            long used = getDailyTokens(tenantId);
            if (used >= quota.getDailyTokenLimit()) {
                throw new BusinessException(ERR_CODE_QUOTA_EXCEEDED, "租户每日 Token 配额已耗尽 (429 Too Many Requests)");
            }
        }
    }

    /**
     * 累计租户当日 Token 用量（Redis 优先，异常降级本地缓存）。
     *
     * @param tenantId 租户 ID
     * @param tokens 本次消耗的 Token 数
     */
    public void recordTokenUsage(Long tenantId, long tokens) {
        if (tenantId == null || tokens <= 0) {
            return;
        }
        String key = dailyKey(tenantId);
        if (redisTemplate != null) {
            try {
                redisTemplate.opsForValue().increment(key, tokens);
                redisTemplate.expire(key, Duration.ofHours(DAILY_CACHE_EXPIRE_HOURS));
                return;
            } catch (Exception ex) {
                log.debug("Redis 记录 Token 降级 Caffeine: {}", ex.getMessage());
            }
        }
        AtomicLong counter = localDailyTokenCache.get(key, k -> new AtomicLong(0));
        counter.addAndGet(tokens);
    }

    private long incrementQps(Long tenantId) {
        long sec = System.currentTimeMillis() / MILLIS_PER_SECOND;
        String key = "ai:gw:qps:" + tenantId + ":" + sec;
        if (redisTemplate != null) {
            try {
                Long val = redisTemplate.opsForValue().increment(key);
                redisTemplate.expire(key, Duration.ofSeconds(QPS_WINDOW_SECONDS));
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
        if (counter == null) {
            return 0L;
        }
        return counter.get();
    }

    private static String dailyKey(Long tenantId) {
        return "ai:gw:tokens:" + tenantId + ":" + LocalDate.now(ZoneId.systemDefault());
    }
}
