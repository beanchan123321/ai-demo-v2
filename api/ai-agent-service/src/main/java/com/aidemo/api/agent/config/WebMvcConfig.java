package com.aidemo.api.agent.config;

import com.aidemo.common.auth.RedisPermissionReader;
import com.aidemo.api.agent.service.AgentErrorMessages;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web MVC 拦截器配置：对 /api/agent/** 强制校验网关身份签名并从共享 Redis 读取实时权限。
 */
@Configuration
@RequiredArgsConstructor
public class WebMvcConfig implements WebMvcConfigurer {

    private final AiAgentProperties properties;

    @Autowired(required = false)
    private StringRedisTemplate redisTemplate;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new TenantInterceptor(
                properties.getDefaultTenantId(), new RedisPermissionReader(redisTemplate),
                new AgentErrorMessages(properties)))
                .addPathPatterns("/api/agent/**");
    }
}
