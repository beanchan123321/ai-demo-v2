package com.aidemo.api.warehouse.semantic.metadata.service;

import com.aidemo.common.auth.RedisPermissionReader;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.ServletRequestUtil;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * 语义层管理端权限守卫（服务内 fail-closed 防线）。
 * 核验网关透传的操作人身份在 Redis {@code auth:permissions:{userId}} 中是否持有
 * {@code warehouse:semantic:manage} 或 {@code SUPER_ADMIN}。
 */
@Slf4j
@Component
public class SemanticAccessGuard {

    public static final String SEMANTIC_MANAGE_PERM = "warehouse:semantic:manage";
    private static final String SUPER_ADMIN_ROLE = "SUPER_ADMIN";

    private final RedisPermissionReader permissionReader;

    @Autowired
    public SemanticAccessGuard(@Autowired(required = false) StringRedisTemplate stringRedisTemplate) {
        this.permissionReader = stringRedisTemplate != null
                ? new RedisPermissionReader(stringRedisTemplate)
                : null;
    }

    public void assureManageAccess(HttpServletRequest request) {
        Long operatorId = resolveAuthenticatedUserId(request);
        if (operatorId == null || operatorId <= 0) {
            throw new BusinessException(401, "未登录或缺少有效操作人身份");
        }
        if (permissionReader == null) {
            log.warn("【语义层鉴权】RedisPermissionReader 未就绪，按 fail-closed 拒绝: operatorId={}", operatorId);
            throw new BusinessException(403, "缺少语义层管理权限: " + SEMANTIC_MANAGE_PERM);
        }
        Set<String> perms = permissionReader.readPermissions(operatorId);
        if (perms.contains(SEMANTIC_MANAGE_PERM) || perms.contains(SUPER_ADMIN_ROLE)) {
            return;
        }
        log.warn("【语义层鉴权】拒绝无权限操作: operatorId={}, required={}", operatorId, SEMANTIC_MANAGE_PERM);
        throw new BusinessException(403, "缺少语义层管理权限: " + SEMANTIC_MANAGE_PERM);
    }

    public static Long resolveAuthenticatedUserId(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        Long opId = ServletRequestUtil.getOperatorId(request);
        if (opId != null && opId > 0) {
            return opId;
        }
        String rawUserId = request.getHeader("X-User-Id");
        if (rawUserId != null && !rawUserId.isBlank()) {
            try {
                long parsed = Long.parseLong(rawUserId.trim());
                return parsed > 0 ? parsed : null;
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    public static String resolveAuthenticatedOperatorName(HttpServletRequest request,
                                                          String operatorNameHeader,
                                                          String usernameHeader) {
        String name = operatorNameHeader;
        if ((name == null || name.isBlank()) && request != null) {
            name = request.getHeader("X-Operator-Name");
        }
        if (name == null || name.isBlank()) {
            name = usernameHeader;
        }
        if ((name == null || name.isBlank()) && request != null) {
            name = request.getHeader("X-Username");
        }
        if (name == null || name.isBlank()) {
            Long uid = resolveAuthenticatedUserId(request);
            return uid != null ? String.valueOf(uid) : null;
        }
        return name.trim();
    }
}
