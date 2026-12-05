package com.aidemo.api.agent.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * 跨服务调用 RestClient 配置（带连接与读取超时，防止下游拖垮）。
 */
@Configuration
public class RestClientConfig {

    private static final int CONNECT_TIMEOUT_MS = 3000;
    private static final long DEFAULT_GOVERNANCE_TIMEOUT_MS = 8000L;

    @Bean
    @Primary
    public RestClient platformRestClient(AiAgentProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(CONNECT_TIMEOUT_MS);
        factory.setReadTimeout(Math.max(properties.getToolTimeoutMs(), 5000));
        return RestClient.builder().requestFactory(factory).build();
    }

    /**
     * 治理比对专用的 RestClient：读取超时取自 {@code ai-agent.tool-governance.timeout-ms}。
     *
     * <p>动作目录是「治理快照」类调用，与工具执行的超时口径不同：工具执行允许长耗时，
     * 一致性检查宁可快速失败也不要挂住调用方，因此单独建一个客户端而不是复用
     * {@code platformRestClient} 的 {@code tool-timeout-ms}。
     */
    @Bean("governanceRestClient")
    public RestClient governanceRestClient(AiAgentProperties properties) {
        long configured = properties.getToolGovernance() == null
                ? DEFAULT_GOVERNANCE_TIMEOUT_MS
                : properties.getToolGovernance().getTimeoutMs();
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(CONNECT_TIMEOUT_MS);
        factory.setReadTimeout((int) Math.max(configured, 1000L));
        return RestClient.builder().requestFactory(factory).build();
    }
}
