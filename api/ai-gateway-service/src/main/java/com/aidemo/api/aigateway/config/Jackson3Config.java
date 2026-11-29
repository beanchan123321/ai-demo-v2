package com.aidemo.api.aigateway.config;

import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.ser.std.ToStringSerializer;

/**
 * Jackson 3 全局配置：将 Long 序列化为 String，避免前端 JS 精度丢失。
 */
@Configuration
public class Jackson3Config {

    /**
     * 注册 Long/long 序列化为字符串的自定义器。
     *
     * @return JsonMapper 构建定制器
     */
    @Bean
    public JsonMapperBuilderCustomizer longToStringCustomizer() {
        SimpleModule module = new SimpleModule();
        module.addSerializer(Long.class, ToStringSerializer.instance);
        module.addSerializer(Long.TYPE, ToStringSerializer.instance);
        return builder -> builder.addModule(module);
    }
}
