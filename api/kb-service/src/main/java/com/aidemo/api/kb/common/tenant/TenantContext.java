package com.aidemo.api.kb.common.tenant;

import com.aidemo.common.exception.BusinessException;

import java.util.Set;

/**
 * 请求级租户/用户上下文（ThreadLocal）。由 {@link TenantInterceptor} 写入并在请求结束时清理。
 */
public final class TenantContext {

    /** 当前请求的租户、用户、名称与访问角色。 */
    public record Ctx(Long tenantId, Long userId, String operatorName, Set<String> aclRoles) {
        public Ctx(Long tenantId, Long userId, Set<String> aclRoles) {
            this(tenantId, userId, "user-" + userId, aclRoles);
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

    public static void clear() {
        HOLDER.remove();
    }

    public static long tenantId() {
        return require().tenantId();
    }

    public static long userId() {
        return require().userId();
    }

    public static String operatorName() {
        String name = require().operatorName();
        return (name == null || name.isBlank()) ? "user-" + require().userId() : name;
    }

    public static Set<String> aclRoles() {
        return require().aclRoles();
    }

    private static Ctx require() {
        Ctx ctx = HOLDER.get();
        if (ctx == null) {
            throw new BusinessException(401, "缺少租户上下文");
        }
        return ctx;
    }
}
