package com.aidemo.api.agent.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * 跨服务调用 RestClient 配置（带连接与读取超时，防止下游拖垮）。
 */
@Configuration
public class RestClientConfig {

    private static final int CONNECT_TIMEOUT_MS = 3000;

    @Bean
    public RestClient platformRestClient(AiAgentProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(CONNECT_TIMEOUT_MS);
        factory.setReadTimeout(Math.max(properties.getToolTimeoutMs(), 5000));
        return RestClient.builder().requestFactory(factory).build();
    }
}
