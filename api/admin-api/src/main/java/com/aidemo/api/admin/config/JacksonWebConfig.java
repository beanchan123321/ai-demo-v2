package com.aidemo.api.admin.config;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;

/**
 * Jackson 配置，注册 Long 转 String 序列化器
 * 解决前端 JavaScript 解析 64 位 Snowflake ID 精度丢失问题
 */
@Configuration
public class JacksonWebConfig {

    @Bean
    public MappingJackson2HttpMessageConverter mappingJackson2HttpMessageConverter() {
        // 手动注册所需模块：Long转String + Java 8 时间类型
        SimpleModule combinedModule = new SimpleModule("AdminApiModule");
        combinedModule.addSerializer(Long.class, ToStringSerializer.instance);
        combinedModule.addSerializer(Long.TYPE, ToStringSerializer.instance);

        Jackson2ObjectMapperBuilder builder = new Jackson2ObjectMapperBuilder();
        builder.modules(combinedModule, new JavaTimeModule());

        ObjectMapper mapper = builder.build();
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        mapper.configure(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS, false);
        // 显式注册 JavaTimeModule 确保生效
        mapper.registerModule(new JavaTimeModule());
        mapper.registerModule(combinedModule);

        return new MappingJackson2HttpMessageConverter(mapper);
    }
}
