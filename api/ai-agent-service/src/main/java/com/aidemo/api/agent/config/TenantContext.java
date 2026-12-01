package com.aidemo.api.agent.config;

import java.util.Collections;
import java.util.Set;

/**
 * 线程级租户与用户上下文。
 */
public final class TenantContext {

    public record Ctx(long tenantId, long userId, String username, Set<String> aclRoles) {
        public boolean hasPermissionOrAdmin(String requiredPerm) {
            if (requiredPerm == null || requiredPerm.isBlank()) {
                return true;
            }
            if (aclRoles == null || aclRoles.isEmpty()) {
                return true; // 网关未透传细粒度按钮权限时由下游服务兜底校验
            }
            return aclRoles.contains("SUPER_ADMIN")
                    || aclRoles.contains("ADMIN")
                    || aclRoles.contains(requiredPerm);
        }
    }

    private static final ThreadLocal<Ctx> HOLDER = new ThreadLocal<>();

    private TenantContext() {
    }

    public static void set(Ctx ctx) {
        HOLDER.set(ctx);
    }

    public static Ctx get() {
        return HOLDER.get();
    }

    public static Ctx require() {
        Ctx ctx = HOLDER.get();
        if (ctx == null) {
            return new Ctx(1L, 0L, "system", Collections.emptySet());
        }
        return ctx;
    }

    public static void clear() {
        HOLDER.remove();
    }
}
