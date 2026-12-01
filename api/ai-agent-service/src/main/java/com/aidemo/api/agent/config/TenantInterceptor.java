package com.aidemo.api.agent.config;

import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.ServletRequestUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 解析网关签名身份头 X-User-Id / X-Tenant-Id / X-Acl-Roles 并写入 TenantContext。
 */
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
        String operatorName = ServletRequestUtil.getOperatorName(request);
        long tenantId = parseTenant(request.getHeader(TENANT_HEADER));
        Set<String> roles = parseRoles(request.getHeader(ACL_ROLES_HEADER));
        TenantContext.set(new TenantContext.Ctx(
                tenantId,
                userId,
                operatorName == null || operatorName.isBlank() ? "user-" + userId : operatorName,
                roles));
        return true;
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

    private static Set<String> parseRoles(String header) {
        if (header == null || header.isBlank()) {
            return Collections.emptySet();
        }
        Set<String> roles = new LinkedHashSet<>();
        Arrays.stream(header.split(",")).map(String::trim).filter(s -> !s.isEmpty()).forEach(roles::add);
        return Collections.unmodifiableSet(roles);
    }
}
