package com.aidemo.api.kb.ingestion.store;

import java.util.List;
import java.util.Arrays;
import java.util.Objects;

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
    ) {
        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof VectorChunkRecord other)) {
                return false;
            }
            return chunkId == other.chunkId && docId == other.docId && kbId == other.kbId
                    && categoryId == other.categoryId && tenantId == other.tenantId
                    && windowStart == other.windowStart && windowEnd == other.windowEnd
                    && Objects.equals(aclRoles, other.aclRoles)
                    && Objects.equals(windowContent, other.windowContent)
                    && Arrays.equals(vector, other.vector);
        }

        @Override
        public int hashCode() {
            int result = Objects.hash(chunkId, docId, kbId, categoryId, tenantId,
                    aclRoles, windowContent, windowStart, windowEnd);
            return 31 * result + Arrays.hashCode(vector);
        }

        @Override
        public String toString() {
            return "VectorChunkRecord[chunkId=" + chunkId + ", docId=" + docId + ", kbId=" + kbId
                    + ", categoryId=" + categoryId + ", tenantId=" + tenantId
                    + ", aclRoles=" + aclRoles + ", windowStart=" + windowStart
                    + ", windowEnd=" + windowEnd + ", vector=" + Arrays.toString(vector) + "]";
        }
    }

    void deleteByDoc(long tenantId, long docId);

    void upsertChunks(List<VectorChunkRecord> records);
}
