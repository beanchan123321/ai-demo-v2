//@AI-GEN:2026-11-13 [MOD] by [GLM] CHB - 架构债 A13：AI 报告下线，从 aimonitor.config 迁入 monitor.config；
// 规则/告警/通知雪花 ID（19 位）超 JS 安全整数会被舍入，全服务 HTTP 响应仍依赖本配置。
// 与 admin-log / data-warehouse 等服务的 Jackson3Config 同构。
//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S1176 Bean 方法 Javadoc
package com.aidemo.api.monitor.config;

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

    /**
     * 注册 Long → String 序列化模块（防止雪花 ID 在浏览器端精度丢失）
     *
     * @return Jackson 3.x SimpleModule bean（Boot 自动注册）
     */
    @Bean
    public SimpleModule longToStringModule() {
        SimpleModule module = new SimpleModule("LongToString");
        module.addSerializer(Long.class, ToStringSerializer.instance);
        module.addSerializer(Long.TYPE, ToStringSerializer.instance);
        return module;
    }
}
