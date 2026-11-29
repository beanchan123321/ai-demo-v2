// by [GLM] CHB - 架构债 A10：data-bi → data-warehouse 改 lb:// 服务发现，提供 @LoadBalanced RestClient.Builder（与 monitor-service/gateway 同模式）
package com.aidemo.api.bi.config;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;
/**
 * 服务间负载均衡 RestClient 配置。
 *
 * <p>data-bi 调用 data-warehouse 由硬编码 {@code http://data-warehouse:9087} 改为
 * {@code lb://data-warehouse}：经 Nacos 服务发现 + Spring Cloud LoadBalancer 选实例，
 * 地址可通过 {@code warehouse.base-url} 配置覆盖（回退直连只需改配置，无需改代码）。</p>
 *
 * <p>注意：{@link RestClient.Builder} 是共享 Bean（SC 2025.1 只给标注 {@code @LoadBalanced}
 * 的 Builder Bean 追加 LoadBalancer 拦截器），注入方必须 {@code clone()} 后再改
 * baseUrl/interceptor，避免污染其它调用。</p>
 */
@Configuration
public class LoadBalancedRestClientConfig {
    /**
    * 对BalancedRestClientBuilder 执行加载 操作。
     *
    * @return 结果。
     */
    @Bean
    @LoadBalanced
    public RestClient.Builder loadBalancedRestClientBuilder() {
        return RestClient.builder();
    }
}
