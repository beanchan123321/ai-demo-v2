package com.aidemo.api.ontology.config;

import com.aidemo.common.exception.BusinessException;

import java.util.Collections;
import java.util.Set;

public final class TenantContext {

    public record Ctx(long tenantId, long userId, Set<String> aclRoles, String operatorName, String requestId) {
        public Ctx(long tenantId, long userId) {
            this(tenantId, userId, Collections.emptySet(), null, null);
        }

        public Ctx(long tenantId, long userId, Set<String> aclRoles) {
            this(tenantId, userId, aclRoles, null, null);
        }
    }

    private static final ThreadLocal<Ctx> HOLDER = new ThreadLocal<>();

    private TenantContext() {
    }

    public static void set(Ctx ctx) {
        HOLDER.set(ctx);
    }

    public static Ctx require() {
        Ctx ctx = HOLDER.get();
        if (ctx == null) {
            throw new BusinessException(401, "缺少租户或操作人上下文");
        }
        return ctx;
    }

    public static long tenantId() {
        return require().tenantId();
    }

    public static long userId() {
        return require().userId();
    }

    public static Set<String> aclRoles() {
        Set<String> roles = require().aclRoles();
        return roles == null ? Collections.emptySet() : roles;
    }

    public static void clear() {
        HOLDER.remove();
    }
}
