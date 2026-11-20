//@AI-GEN:2026-11-08 [NEW] by [GLM] CHB - 补齐 AGENTS 16.1 隐患：Boot 4.x HTTP 序列化走 Jackson 3，
// admin-api 未注册 Long→String，用户/角色/菜单等雪花 ID（19 位）超 JS 安全整数会被舍入，
// 编辑/详情类接口按舍入后的 id 回查必然报"不存在"（与 admin-log 2026-11-07 实测案例同因）。
// 与 data-warehouse / data-bi / terminal-monitoring / video-detection-service / admin-log 的 Jackson3Config 同构。
package com.aidemo.api.admin.config;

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
