package com.aidemo.api.ontology.config;

import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.ServletRequestUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Arrays;
import java.util.Collections;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
public class TenantInterceptor implements HandlerInterceptor {

    public static final String TENANT_HEADER = "X-Tenant-Id";
    public static final String ACL_ROLES_HEADER = "X-Acl-Roles";

    private final long defaultTenantId;

    public TenantInterceptor(long defaultTenantId) {
        this.defaultTenantId = defaultTenantId;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        Long userId = ServletRequestUtil.getOperatorId(request);
        if (userId == null) {
            log.warn("拒绝未登录或身份签名无效请求: path={}", request.getRequestURI());
            throw new BusinessException(401, "未登录或身份签名无效");
        }
        long tenantId = parseTenant(request.getHeader(TENANT_HEADER));
        Set<String> aclRoles = parseRoles(request.getHeader(ACL_ROLES_HEADER));
        TenantContext.set(new TenantContext.Ctx(tenantId, userId, aclRoles));
        return true;
    }

    private Set<String> parseRoles(String header) {
        if (header == null || header.isBlank()) {
            return Collections.emptySet();
        }
        return Arrays.stream(header.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        TenantContext.clear();
    }

    private long parseTenant(String header) {
        if (header == null || header.isBlank()) {
            return defaultTenantId;
        }
        try {
            long tenantId = Long.parseLong(header.trim());
            if (tenantId <= 0) {
                throw new BusinessException(400, "X-Tenant-Id 非法");
            }
            return tenantId;
        } catch (NumberFormatException e) {
            throw new BusinessException(400, "X-Tenant-Id 非法");
        }
    }
}
