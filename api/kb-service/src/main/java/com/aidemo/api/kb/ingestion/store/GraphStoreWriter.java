package com.aidemo.api.kb.ingestion.store;

import java.util.List;
import java.util.Map;

/**
 * 知识图谱写入契约（Neo4j）。
 */
public interface GraphStoreWriter {

    record GraphEntityNode(
            long tenantId,
            long docId,
            long chunkId,
            List<Long> chunkIds,
            String classCode,
            String canonicalName,
            Map<String, Object> properties
    ) {}

    record GraphRelationEdge(
            long tenantId,
            long docId,
            long chunkId,
            List<Long> chunkIds,
            String sourceCanonicalName,
            String relationCode,
            String targetCanonicalName
    ) {}

    void deleteByDoc(long tenantId, long docId);

    void writeGraph(List<GraphEntityNode> nodes, List<GraphRelationEdge> edges);

    default void mergeEntities(long tenantId, String sourceCanonicalName, String targetCanonicalName) {
    }

    default void deleteRelation(long tenantId, String sourceCanonicalName, String relationCode, String targetCanonicalName) {
    }
}
