package com.aidemo.api.ontology.config;

import java.util.Collections;
import java.util.Set;

public final class TenantContext {

    public record Ctx(long tenantId, long userId, Set<String> aclRoles) {
        public Ctx(long tenantId, long userId) {
            this(tenantId, userId, Collections.emptySet());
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
        return ctx == null ? new Ctx(1L, 0L, Collections.emptySet()) : ctx;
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
