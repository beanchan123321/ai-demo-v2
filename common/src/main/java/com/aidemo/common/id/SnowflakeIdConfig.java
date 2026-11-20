package com.aidemo.common.id;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 雪花ID生成器配置类
 */
@Configuration
public class SnowflakeIdConfig {

    /**
     * 工作机器ID (默认0)
     */
    @Value("${snowflake.worker-id:0}")
    private long workerId;

    /**
     * 数据中心ID (默认0)
     */
    @Value("${snowflake.data-center-id:0}")
    private long dataCenterId;

    /**
     * 创建雪花ID生成器Bean
     */
    @Bean
    public SnowflakeIdGenerator snowflakeIdGenerator() {
        return new SnowflakeIdGenerator(workerId, dataCenterId);
    }
}
