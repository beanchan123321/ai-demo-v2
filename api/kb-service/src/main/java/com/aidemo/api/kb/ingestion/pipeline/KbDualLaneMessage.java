package com.aidemo.api.kb.ingestion.pipeline;

/**
 * RocketMQ 快慢双通道统一消息体。
 */
public record KbDualLaneMessage(
        long taskId,
        long tenantId,
        long docId,
        int docVersion,
        long wikiPageId,
        String lane,
        String taskType,
        long operatorId
) {
    public static final String LANE_FAST = "FAST_INDEX";
    public static final String LANE_SLOW = "SLOW_SEMANTIC";
    public static final String TYPE_DOC_INGEST = "DOC_INGEST";
    public static final String TYPE_DOC_CLEANUP = "DOC_CLEANUP";
    public static final String TYPE_DOC_ACL_SYNC = "DOC_ACL_SYNC";
    public static final String TYPE_WIKI_REBUILD = "WIKI_REBUILD";
    public static final String TOPIC_FAST = "kb-fast-index-topic";
    public static final String TOPIC_SLOW = "kb-slow-semantic-topic";
}
