package com.aidemo.api.aigateway;

import com.aidemo.common.aspect.OperationLogAspect;
import com.aidemo.common.auth.InternalAuthTokenConfig;
import com.aidemo.common.filter.InternalAuthFilterConfig;
import com.aidemo.common.handler.GlobalExceptionHandler;
import com.aidemo.common.id.SnowflakeIdConfig;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * AI 调用网关微服务（Spring Boot 4.2 + Spring AI 2.1）。
 */
@SpringBootApplication
@EnableAsync
@Import({GlobalExceptionHandler.class, SnowflakeIdConfig.class,
        InternalAuthTokenConfig.class, InternalAuthFilterConfig.class,
        OperationLogAspect.class})
@MapperScan("com.aidemo.api.aigateway.mapper")
public class AiGatewayApplication {

    @Bean
    @ConditionalOnMissingBean(com.fasterxml.jackson.databind.ObjectMapper.class)
    public com.fasterxml.jackson.databind.ObjectMapper operationLogObjectMapper() {
        return new com.fasterxml.jackson.databind.ObjectMapper();
    }

    /**
     * 应用入口。
     *
     * @param args 启动参数
     */
    public static void main(String[] args) {
        SpringApplication.run(AiGatewayApplication.class, args);
    }
}
