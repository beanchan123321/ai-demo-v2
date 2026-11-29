package com.aidemo.api.bi.config;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import java.time.Duration;
/**
 * BI 模块 Redis 缓存配置
 *
 * <p>缓存策略:
 * <ul>
 *   <li>chart-data: 图表数据查询缓存，TTL 5 分钟</li>
 *   <li>ai-analysis: AI 分析结果缓存，TTL 15 分钟</li>
 * </ul>
 */
@Slf4j
@Configuration
@EnableCaching
public class BiCacheConfig {
    /** 默认缓存过期时间（分钟） */
    private static final long DEFAULT_TTL_MINUTES = 5;
    /** AI 分析缓存过期时间（分钟） */
    private static final long AI_ANALYSIS_TTL_MINUTES = 15;

    /**
    * 处理缓存Manager。
     *
    * @return 结果。
     */
    @Bean
    public CacheManager cacheManager(RedisConnectionFactory connectionFactory) {
        RedisCacheConfiguration defaultConfig = RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(Duration.ofMinutes(DEFAULT_TTL_MINUTES))
                .serializeValuesWith(RedisSerializationContext.SerializationPair
                        .fromSerializer(new GenericJackson2JsonRedisSerializer()))
                .disableCachingNullValues();
        RedisCacheConfiguration aiAnalysisConfig = RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(Duration.ofMinutes(AI_ANALYSIS_TTL_MINUTES))
                .serializeValuesWith(RedisSerializationContext.SerializationPair
                        .fromSerializer(new GenericJackson2JsonRedisSerializer()))
                .disableCachingNullValues();
        RedisCacheManager manager = RedisCacheManager.builder(connectionFactory)
                .cacheDefaults(defaultConfig)
                .withCacheConfiguration("ai-analysis", aiAnalysisConfig)
                .transactionAware()
                .build();
        log.info("BiCacheConfig 初始化完成: chart-data TTL=5min, ai-analysis TTL=15min");
        return manager;
    }
}
