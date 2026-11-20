//@AI-GEN:2026-11-08 [NEW] by [GLM] CHB - 补齐 AGENTS 16.1 隐患（对齐其余五服务同构配置）；
// /check 响应经网关 Jackson 3 反序列化，String→Long 算子已在 data-bi→warehouse 链路实证兼容
package com.aidemo.api.auth.config;

import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.ser.std.ToStringSerializer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Jackson 3.x Long → String 序列化模块
 * Spring Boot 4.x 自动将 SimpleModule bean 注册到 Jackson 3.x ObjectMapper
 */
@Configuration
public class Jackson3Config {

    @Bean
    public SimpleModule longToStringModule() {
        SimpleModule module = new SimpleModule("LongToString");
        module.addSerializer(Long.class, ToStringSerializer.instance);
        module.addSerializer(Long.TYPE, ToStringSerializer.instance);
        return module;
    }
}
