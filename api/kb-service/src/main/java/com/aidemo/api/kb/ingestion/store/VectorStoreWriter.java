package com.aidemo.api.kb.ingestion.store;

import java.util.List;

/**
 * 向量库写入契约（Milvus）。
 */
public interface VectorStoreWriter {

    record VectorChunkRecord(
            long chunkId,
            long docId,
            long kbId,
            long categoryId,
            long tenantId,
            String aclRoles,
            String windowContent,
            int windowStart,
            int windowEnd,
            float[] vector
    ) {}

    void deleteByDoc(long tenantId, long docId);

    void upsertChunks(List<VectorChunkRecord> records);
}
