package com.aidemo.common.aspect;

/**
 * 操作日志线程上下文：供业务 Service 在方法执行期补充精准的 resourceId 与变更前后快照。
 * <p>由 {@link OperationLogAspect} 在 around 结束后统一清理，业务侧写入原始对象即可，切面会统一执行敏感字段脱敏。</p>
 */
public final class OperationLogContext {

    private static final ThreadLocal<ContextHolder> HOLDER = new ThreadLocal<>();

    private OperationLogContext() {
    }

    public static void setResourceId(Object resourceId) {
        if (resourceId != null) {
            ensureHolder().resourceId = String.valueOf(resourceId);
        }
    }

    public static void setBeforeValue(Object beforeValue) {
        ensureHolder().beforeValue = beforeValue;
    }

    public static void setAfterValue(Object afterValue) {
        ensureHolder().afterValue = afterValue;
    }

    static String getResourceId() {
        ContextHolder h = HOLDER.get();
        return h == null ? null : h.resourceId;
    }

    static Object getBeforeValue() {
        ContextHolder h = HOLDER.get();
        return h == null ? null : h.beforeValue;
    }

    static Object getAfterValue() {
        ContextHolder h = HOLDER.get();
        return h == null ? null : h.afterValue;
    }

    static void clear() {
        HOLDER.remove();
    }

    private static ContextHolder ensureHolder() {
        ContextHolder h = HOLDER.get();
        if (h == null) {
            h = new ContextHolder();
            HOLDER.set(h);
        }
        return h;
    }

    private static final class ContextHolder {
        private String resourceId;
        private Object beforeValue;
        private Object afterValue;
    }
}
