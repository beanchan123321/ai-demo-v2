//@AI-GEN:2026-11-07 [NEW] by [GLM] CHB - 补齐 AGENTS 16.1 已知隐患：Boot 4.x HTTP 序列化走 Jackson 3，
// admin-log 此前未注册 Long→String，日志雪花 ID（19 位）超过 JS 安全整数被舍入，
// 详情接口收到舍入后的 id 必然报"日志不存在"（2026-11-07 26 环境端到端验证实测复现）。
// 与 data-warehouse / data-bi / terminal-monitoring / video-detection-service 的 Jackson3Config 同构。
package com.aidemo.api.log.config;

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
