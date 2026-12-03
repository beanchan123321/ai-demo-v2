package com.aidemo.api.ontology.config;

import com.aidemo.common.auth.RedisPermissionReader;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    @Value("${ontology.default-tenant-id:1}")
    private long defaultTenantId;

    @Autowired(required = false)
    private StringRedisTemplate redisTemplate;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new TenantInterceptor(defaultTenantId, new RedisPermissionReader(redisTemplate)))
                .addPathPatterns("/api/ontology/**");
    }
}
