package com.aidemo.api.kb.common.tenant;

import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.ServletRequestUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 解析 tenant_id / user_id / acl_roles 并写入 {@link TenantContext}。
 * <ul>
 *   <li>user_id：仅取网关签名过的身份头（X-User-Id / X-Operator-Id），签名无效视为未登录；</li>
 *   <li>tenant_id：请求头 X-Tenant-Id，缺省取配置的默认租户（网关会剥离入站该头，防客户端伪造）；</li>
 *   <li>acl_roles：请求头 X-Acl-Roles，逗号分隔，可空。</li>
 * </ul>
 */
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
            throw new BusinessException(401, "未登录或身份签名无效");
        }
        String operatorName = ServletRequestUtil.getOperatorName(request);
        TenantContext.set(new TenantContext.Ctx(
                parseTenant(request.getHeader(TENANT_HEADER)),
                userId,
                operatorName == null || operatorName.isBlank() ? "user-" + userId : operatorName,
                parseRoles(request.getHeader(ACL_ROLES_HEADER))));
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        TenantContext.clear();
    }

    long parseTenant(String header) {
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

    static Set<String> parseRoles(String header) {
        if (header == null || header.isBlank()) {
            return Collections.emptySet();
        }
        Set<String> roles = new LinkedHashSet<>();
        Arrays.stream(header.split(",")).map(String::trim).filter(s -> !s.isEmpty()).forEach(roles::add);
        return Collections.unmodifiableSet(roles);
    }
}
