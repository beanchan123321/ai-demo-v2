package com.aidemo.api.kb;

import com.aidemo.common.auth.InternalAuthTokenConfig;
import com.aidemo.common.filter.InternalAuthFilterConfig;
import com.aidemo.common.handler.GlobalExceptionHandler;
import com.aidemo.common.id.SnowflakeIdConfig;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

/**
 * 知识库服务（单微服务，内部按领域分包：base / ontology / ingestion / retrieval / chat）。
 * 仅按需引入 common 中的异常处理、雪花 ID 与服务间鉴权，不全量扫描 common。
 */
@SpringBootApplication
@Import({GlobalExceptionHandler.class, SnowflakeIdConfig.class,
        InternalAuthTokenConfig.class, InternalAuthFilterConfig.class})
@MapperScan({"com.aidemo.api.kb.base.mapper", "com.aidemo.api.kb.ontology.mapper"})
public class KbServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(KbServiceApplication.class, args);
    }
}
