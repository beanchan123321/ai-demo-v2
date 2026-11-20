package com.aidemo.api.admin.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/**
 * 安全相关 Bean 配置
 * 提供全局 BCryptPasswordEncoder 实例，strength=10（默认值，满足安全要求）
 */
@Configuration
public class SecurityBeanConfig {

    /**
     * BCrypt 密码编码器
     * strength=10 是 BCrypt 默认值，约 100ms/次哈希，兼顾安全性与性能
     */
    @Bean
    public BCryptPasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(10);
    }
}
