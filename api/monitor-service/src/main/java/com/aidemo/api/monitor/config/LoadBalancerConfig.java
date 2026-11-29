//@AI-GEN:2026-11-13 [MOD] by [GLM] CHB - 架构债 A13：AI 报告下线，从 aimonitor.config 迁入 monitor.config；
// 该 RestClient.Builder 是 monitor-service 全服务共用的负载均衡客户端（指标采集仍在使用），不可随报告模块删除。
//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S1176 Bean 方法 Javadoc / S139 尾注独立行
package com.aidemo.api.monitor.config;

import com.aidemo.common.http.RestClients;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/**
 * Load-balanced RestClient configuration for inter-service calls.
 * Enables {@code lb://service-name} URI support via Nacos discovery.
 */
@Configuration
public class LoadBalancerConfig {
    /** 【等保2.0】服务间共享密钥 //@AI-GEN:2026-10-27 [NEW] by [GLM] ZR */
    @org.springframework.beans.factory.annotation.Value("${aidemo.internal-token:}")
    private String internalToken;

    /**
     * 指标采集/取数的连接与读超时。读超时默认 60s：data-warehouse 侧 Doris queryTimeout=30s，留一倍余量；
     * Nacos 可用 {@code monitor.http-client.connect-timeout-ms/read-timeout-ms} 覆盖（改后需重启）。
     */
    //@AI-GEN:2026-11-13 [NEW] by [GLM] CHB
    @Value("${monitor.http-client.connect-timeout-ms:3000}")
    private long connectTimeoutMs;

    @Value("${monitor.http-client.read-timeout-ms:60000}")
    private long readTimeoutMs;

    /**
     * 负载均衡 RestClient 构建器（支持 {@code lb://service-name} URI 走 Nacos 发现）
     *
     * @return 已配置超时与服务间鉴权头的 RestClient.Builder
     */
    @Bean
    @LoadBalanced
    public RestClient.Builder loadBalancedRestClientBuilder() {
        //@AI-GEN:2026-10-27 [MOD] by [GLM] ZR 等保服务间鉴权
        return RestClients.builder(Duration.ofMillis(connectTimeoutMs), Duration.ofMillis(readTimeoutMs))
                .defaultHeader("X-Internal-Token", internalToken);
    }
}
