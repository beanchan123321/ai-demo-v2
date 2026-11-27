package com.aidemo.api.kb.common.tenant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    private final long defaultTenantId;

    public WebMvcConfig(@Value("${kb.tenant.default-id:1}") long defaultTenantId) {
        this.defaultTenantId = defaultTenantId;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new TenantInterceptor(defaultTenantId)).addPathPatterns("/api/kb/**");
    }
}
