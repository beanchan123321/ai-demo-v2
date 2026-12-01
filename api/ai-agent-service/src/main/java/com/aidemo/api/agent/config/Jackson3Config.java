package com.aidemo.api.agent.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.ser.std.ToStringSerializer;

/**
 * Jackson 3.x Long → String 序列化模块：
 * 19 位雪花 ID 超过 JS 安全整数（2^53-1），必须以字符串返回前端防精度丢失。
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
