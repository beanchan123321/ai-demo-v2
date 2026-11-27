package com.aidemo.api.kb.common.trace;

import java.util.UUID;

/**
 * 端到端链路追踪上下文（X-Trace-Id），贯穿 kb-service 对话持久化与 ai-gateway-service 调用日志。
 */
public final class TraceContext {

    public static final String TRACE_HEADER = "X-Trace-Id";
    private static final ThreadLocal<String> HOLDER = new ThreadLocal<>();

    private TraceContext() {}

    public static String get() {
        return HOLDER.get();
    }

    public static String getOrCreate() {
        String id = HOLDER.get();
        if (id == null || id.isBlank()) {
            id = UUID.randomUUID().toString().replace("-", "");
            HOLDER.set(id);
        }
        return id;
    }

    public static void set(String traceId) {
        if (traceId == null || traceId.isBlank()) {
            HOLDER.remove();
        } else {
            HOLDER.set(traceId.trim());
        }
    }

    public static void clear() {
        HOLDER.remove();
    }
}
