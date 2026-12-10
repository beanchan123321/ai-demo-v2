package com.aidemo.api.agent.config;

import org.slf4j.MDC;

import java.util.function.Supplier;

/**
 * 异步/虚拟线程上下文透传器：统一透传并清理 {@link TenantContext} 与 MDC {@code traceId}。
 */
public final class AgentContextPropagator {

    private static final String MDC_TRACE_ID = "traceId";

    private AgentContextPropagator() {
    }

    public static Runnable wrap(TenantContext.Ctx ctx, String traceId, Runnable task) {
        return () -> {
            String prevTraceId = MDC.get(MDC_TRACE_ID);
            if (ctx != null) {
                TenantContext.set(ctx);
            }
            if (traceId != null && !traceId.isBlank()) {
                MDC.put(MDC_TRACE_ID, traceId);
            }
            try {
                task.run();
            } finally {
                TenantContext.clear();
                if (prevTraceId != null) {
                    MDC.put(MDC_TRACE_ID, prevTraceId);
                } else {
                    MDC.remove(MDC_TRACE_ID);
                }
            }
        };
    }

    public static <T> Supplier<T> wrap(TenantContext.Ctx ctx, String traceId, Supplier<T> task) {
        return () -> {
            String prevTraceId = MDC.get(MDC_TRACE_ID);
            if (ctx != null) {
                TenantContext.set(ctx);
            }
            if (traceId != null && !traceId.isBlank()) {
                MDC.put(MDC_TRACE_ID, traceId);
            }
            try {
                return task.get();
            } finally {
                TenantContext.clear();
                if (prevTraceId != null) {
                    MDC.put(MDC_TRACE_ID, prevTraceId);
                } else {
                    MDC.remove(MDC_TRACE_ID);
                }
            }
        };
    }
}
