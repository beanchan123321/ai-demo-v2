//@AI-GEN:2026-10-22 [NEW] by [GLM] CHB
package com.aidemo.common.cluster;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;

/**
 * 集群定时任务互斥的装配。
 *
 * <p>依赖全部走 {@link ObjectProvider}：有就用，没有就降级。
 * 类级别用字符串形式的 {@link ConditionalOnClass}，没有引入 Redis starter 的服务
 * 根本不会加载这个配置类，也就不会出现 NoClassDefFoundError。</p>
 *
 * <pre>
 * aidemo:
 *   cluster:
 *     job-lock:
 *       enabled: true                # false 则不装配，行为回到单机（每个节点各跑一次）
 *       table: sys_scheduler_job_slot
 *       auto-create: true            # 启动时 CREATE TABLE IF NOT EXISTS，各服务分库各自建表
 * </pre>
 */
@Slf4j
@Configuration(proxyBeanMethods = false)
@ConditionalOnClass(name = "org.springframework.data.redis.core.StringRedisTemplate")
@ConditionalOnProperty(prefix = "aidemo.cluster.job-lock", name = "enabled",
        havingValue = "true", matchIfMissing = true)
public class ClusterJobLockConfig {

    @Bean
    @ConditionalOnMissingBean
    public ClusterJobLock clusterJobLock(ObjectProvider<StringRedisTemplate> redisProvider,
                                         ObjectProvider<DataSource> dataSourceProvider,
                                         Environment environment) {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis == null) {
            log.warn("[ClusterJobLockConfig] 未检测到 StringRedisTemplate：判重只依赖数据库");
        }

        SchedulerSlotStore slotStore = null;
        DataSource dataSource = dataSourceProvider.getIfAvailable();
        if (dataSource != null) {
            String table = environment.getProperty(
                    "aidemo.cluster.job-lock.table", "sys_scheduler_job_slot");
            slotStore = new SchedulerSlotStore(new JdbcTemplate(dataSource), table);
            if (environment.getProperty("aidemo.cluster.job-lock.auto-create", Boolean.class, true)) {
                slotStore.ensureTable();
            }
        } else {
            log.warn("[ClusterJobLockConfig] 未检测到 DataSource：判重只依赖 Redis，"
                    + "Redis 主备切换瞬间可能重复执行");
        }

        return new ClusterJobLock(redis, slotStore);
    }
}
