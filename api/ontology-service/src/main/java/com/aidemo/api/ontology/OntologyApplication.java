package com.aidemo.api.ontology;

import com.aidemo.common.aspect.OperationLogAspect;
import com.aidemo.common.auth.InternalAuthTokenConfig;
import com.aidemo.common.filter.InternalAuthFilterConfig;
import com.aidemo.common.handler.GlobalExceptionHandler;
import com.aidemo.common.id.SnowflakeIdConfig;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

/**
 * 企业本体语义与三绑定中枢微服务。
 */
@SpringBootApplication
@Import({GlobalExceptionHandler.class, SnowflakeIdConfig.class,
        InternalAuthTokenConfig.class, InternalAuthFilterConfig.class,
        OperationLogAspect.class})
@MapperScan("com.aidemo.api.ontology.mapper")
public class OntologyApplication {

    public static void main(String[] args) {
        SpringApplication.run(OntologyApplication.class, args);
    }
}
