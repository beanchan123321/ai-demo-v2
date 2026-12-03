package com.aidemo.api.ontology.config;

import com.aidemo.common.auth.RedisPermissionReader;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.ServletRequestUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Set;

@Slf4j
public class TenantInterceptor implements HandlerInterceptor {

    public static final String TENANT_HEADER = "X-Tenant-Id";

    private final long defaultTenantId;
    private final RedisPermissionReader permissionReader;

    public TenantInterceptor(long defaultTenantId) {
        this(defaultTenantId, new RedisPermissionReader(null));
    }

    public TenantInterceptor(long defaultTenantId, RedisPermissionReader permissionReader) {
        this.defaultTenantId = defaultTenantId;
        this.permissionReader = permissionReader != null ? permissionReader : new RedisPermissionReader(null);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        Long userId = ServletRequestUtil.getOperatorId(request);
        if (userId == null) {
            log.warn("拒绝未登录或身份签名无效请求: path={}", request.getRequestURI());
            throw new BusinessException(401, "未登录或身份签名无效");
        }
        long tenantId = ServletRequestUtil.getTrustedTenantId(request, defaultTenantId);
        Set<String> aclRoles = permissionReader.readPermissions(userId);
        String operatorName = ServletRequestUtil.getOperatorName(request);
        String requestId = ServletRequestUtil.getRequestId(request);
        TenantContext.set(new TenantContext.Ctx(tenantId, userId, aclRoles, operatorName, requestId));
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        TenantContext.clear();
    }
}
