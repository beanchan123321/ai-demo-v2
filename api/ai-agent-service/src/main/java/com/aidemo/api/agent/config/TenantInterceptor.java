package com.aidemo.api.agent.config;

import com.aidemo.common.auth.RedisPermissionReader;
import com.aidemo.common.util.ServletRequestUtil;
import com.aidemo.api.agent.config.AiAgentProperties.ErrorMessages;
import com.aidemo.api.agent.service.AgentErrorMessages;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Set;

/**
 * 解析网关签名身份头 X-User-Id / X-Tenant-Id / X-Tenant-Sig 并从共享 Redis 读取实时权限写入 TenantContext。
 */
@Slf4j
public class TenantInterceptor implements HandlerInterceptor {

    public static final String TENANT_HEADER = "X-Tenant-Id";

    private final long defaultTenantId;
    private final RedisPermissionReader permissionReader;
    private final AgentErrorMessages errors;

    public TenantInterceptor(long defaultTenantId) {
        this(defaultTenantId, new RedisPermissionReader(null), new AgentErrorMessages(new AiAgentProperties()));
    }

    public TenantInterceptor(long defaultTenantId, RedisPermissionReader permissionReader,
                             AgentErrorMessages errors) {
        this.defaultTenantId = defaultTenantId;
        this.permissionReader = permissionReader != null ? permissionReader : new RedisPermissionReader(null);
        this.errors = errors;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        Long userId = ServletRequestUtil.getOperatorId(request);
        if (userId == null) {
            log.warn("拒绝未登录或身份签名无效请求: path={}", request.getRequestURI());
            throw errors.error(401, ErrorMessages.NOT_AUTHENTICATED);
        }
        String operatorName = ServletRequestUtil.getOperatorName(request);
        long tenantId = ServletRequestUtil.getTrustedTenantId(request, defaultTenantId);
        Set<String> roles = permissionReader.readPermissions(userId);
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
}
