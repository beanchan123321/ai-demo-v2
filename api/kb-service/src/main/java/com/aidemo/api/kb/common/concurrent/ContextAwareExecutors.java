package com.aidemo.api.kb.common.concurrent;

import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.common.trace.TraceContext;
import org.slf4j.MDC;

import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * 虚拟线程上下文透传工具：在派生子虚拟线程前快照 TraceContext、TenantContext 与 SLF4J MDC，
 * 并在子任务入口恢复、finally 彻底清理，杜绝虚拟线程链路断链与上下文泄漏。
 */
public final class ContextAwareExecutors {

    private ContextAwareExecutors() {}

    public static Runnable wrap(Runnable task) {
        String traceId = TraceContext.get();
        TenantContext.Ctx tenantCtx = TenantContext.get();
        Map<String, String> mdc = MDC.getCopyOfContextMap();
        return () -> {
            String prevTrace = TraceContext.get();
            TenantContext.Ctx prevTenant = TenantContext.get();
            Map<String, String> prevMdc = MDC.getCopyOfContextMap();
            try {
                restore(traceId, tenantCtx, mdc);
                task.run();
            } finally {
                restoreOrClear(prevTrace, prevTenant, prevMdc);
            }
        };
    }

    public static <T> Callable<T> wrap(Callable<T> task) {
        String traceId = TraceContext.get();
        TenantContext.Ctx tenantCtx = TenantContext.get();
        Map<String, String> mdc = MDC.getCopyOfContextMap();
        return () -> {
            String prevTrace = TraceContext.get();
            TenantContext.Ctx prevTenant = TenantContext.get();
            Map<String, String> prevMdc = MDC.getCopyOfContextMap();
            try {
                restore(traceId, tenantCtx, mdc);
                return task.call();
            } finally {
                restoreOrClear(prevTrace, prevTenant, prevMdc);
            }
        };
    }

    public static CompletableFuture<Void> runAsync(Runnable task, Executor executor) {
        return CompletableFuture.runAsync(wrap(task), executor);
    }

    public static <T> CompletableFuture<T> supplyAsync(java.util.function.Supplier<T> supplier, Executor executor) {
        String traceId = TraceContext.get();
        TenantContext.Ctx tenantCtx = TenantContext.get();
        Map<String, String> mdc = MDC.getCopyOfContextMap();
        return CompletableFuture.supplyAsync(() -> {
            String prevTrace = TraceContext.get();
            TenantContext.Ctx prevTenant = TenantContext.get();
            Map<String, String> prevMdc = MDC.getCopyOfContextMap();
            try {
                restore(traceId, tenantCtx, mdc);
                return supplier.get();
            } finally {
                restoreOrClear(prevTrace, prevTenant, prevMdc);
            }
        }, executor);
    }

    private static void restore(String traceId, TenantContext.Ctx tenantCtx, Map<String, String> mdc) {
        if (traceId != null) {
            TraceContext.set(traceId);
        } else {
            TraceContext.clear();
        }
        if (tenantCtx != null) {
            TenantContext.set(tenantCtx);
        } else {
            TenantContext.clear();
        }
        if (mdc != null) {
            MDC.setContextMap(mdc);
        } else {
            MDC.clear();
        }
    }

    private static void restoreOrClear(String prevTrace, TenantContext.Ctx prevTenant, Map<String, String> prevMdc) {
        restore(prevTrace, prevTenant, prevMdc);
    }
}
