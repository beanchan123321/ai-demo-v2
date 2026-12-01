package com.aidemo.api.agent;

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
 * 业务级多 Agent 与渐进式 Skill 编排微服务。
 */
@SpringBootApplication
@EnableAsync
@Import({GlobalExceptionHandler.class, SnowflakeIdConfig.class,
        InternalAuthTokenConfig.class, InternalAuthFilterConfig.class,
        OperationLogAspect.class})
@MapperScan("com.aidemo.api.agent.mapper")
public class AiAgentApplication {

    @Bean
    @ConditionalOnMissingBean(com.fasterxml.jackson.databind.ObjectMapper.class)
    public com.fasterxml.jackson.databind.ObjectMapper operationLogObjectMapper() {
        return new com.fasterxml.jackson.databind.ObjectMapper();
    }

    public static void main(String[] args) {
        SpringApplication.run(AiAgentApplication.class, args);
    }
}
