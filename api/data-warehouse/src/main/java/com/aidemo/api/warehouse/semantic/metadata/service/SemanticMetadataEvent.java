package com.aidemo.api.warehouse.semantic.metadata.service;

/**
 * 语义元数据发布/下线/变更事件，由 {@code @TransactionalEventListener(AFTER_COMMIT)} 消费，
 * 触发 Redis 缓存刷新与 {@code kb-service} 异步索引同步。
 */
public record SemanticMetadataEvent(
        String entityType,
        Long entityId,
        String code,
        String action
) {
    public static final String TYPE_MODEL = "MODEL";
    public static final String TYPE_DIMENSION = "DIMENSION";
    public static final String TYPE_METRIC = "METRIC";

    public static final String ACTION_UPSERT = "UPSERT";
    public static final String ACTION_DELETE = "DELETE";
}
