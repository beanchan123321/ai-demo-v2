// AI-GEN:2026-10-24 [NEW] by [GLM] CHB
package com.aidemo.gateway.config;

import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * 带 @LoadBalanced 限定的 WebClient.Builder：供 AuthFilter 解析 lb://admin-auth。
 *
 * 【关键】spring-cloud-commons 5.0.x（Spring Cloud 2025.1 配套）起，
 * LoadBalancerWebClientBuilderBeanPostProcessor 只给标注 @LoadBalanced 的
 * WebClient.Builder Bean 追加 ReactorLoadBalancerExchangeFilterFunction
 * （4.x 是给所有注入的 builder 都加）——不定义本 Bean 时，普通注入的 builder
 * 不带 LB 过滤器，lb:// URI 会在 reactor-netty 层直接失败（Cannot load scheme handler），
 * AuthFilter 只能走兜底直连。
 */
@Configuration
public class LoadBalancedWebClientConfig {

    @Bean
    @LoadBalanced
    public WebClient.Builder loadBalancedWebClientBuilder() {
        return WebClient.builder();
    }
}
