package com.aidemo.api.kb;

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

/**
 * 知识库服务（单微服务，内部按领域分包：base / ontology / ingestion / retrieval / chat）。
 * 按需引入 common 中的异常处理、雪花 ID、服务间鉴权与操作日志切面。
 */
@SpringBootApplication
@Import({GlobalExceptionHandler.class, SnowflakeIdConfig.class,
        InternalAuthTokenConfig.class, InternalAuthFilterConfig.class,
        OperationLogAspect.class})
@MapperScan({
        "com.aidemo.api.kb.base.mapper",
        "com.aidemo.api.kb.ontology.mapper",
        "com.aidemo.api.kb.eval.mapper",
        "com.aidemo.api.kb.internal.mapper",
        "com.aidemo.api.kb.retrieval.mapper"
})
public class KbServiceApplication {

    @Bean
    @ConditionalOnMissingBean(com.fasterxml.jackson.databind.ObjectMapper.class)
    public com.fasterxml.jackson.databind.ObjectMapper operationLogObjectMapper() {
        return new com.fasterxml.jackson.databind.ObjectMapper();
    }

    public static void main(String[] args) {
        SpringApplication.run(KbServiceApplication.class, args);
    }
}
