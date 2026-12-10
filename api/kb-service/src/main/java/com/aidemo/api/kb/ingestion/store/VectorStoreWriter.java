package com.aidemo.api.kb.ingestion.store;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Set;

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
            float[] vector,
            String docTitle,
            String tags,
            String bizEntity,
            int docVersion,
            String effectiveDate,
            String docStatus,
            String orgScope,
            String visibleRoles,
            double authorityScore,
            String embeddingModelVersion,
            String topicKey,
            String scopeKey,
            String aclMode,
            String aclUsers,
            String permBucketHash
    ) {
        /** 向后兼容 20 参构造器（默认值填充 Step 1 扩展字段）。 */
        public VectorChunkRecord(
                long chunkId,
                long docId,
                long kbId,
                long categoryId,
                long tenantId,
                String aclRoles,
                String windowContent,
                int windowStart,
                int windowEnd,
                float[] vector,
                String docTitle,
                String tags,
                String bizEntity,
                int docVersion,
                String effectiveDate,
                String docStatus,
                String orgScope,
                String visibleRoles,
                double authorityScore,
                String embeddingModelVersion
        ) {
            this(chunkId, docId, kbId, categoryId, tenantId, aclRoles, windowContent,
                    windowStart, windowEnd, vector, docTitle, tags, bizEntity, docVersion,
                    effectiveDate, docStatus, orgScope, visibleRoles, authorityScore,
                    embeddingModelVersion, "", "", "SPACE_INHERIT", "", "");
        }

        /** 向后兼容 10 参构造器（默认值填充 P0 元数据）。 */
        public VectorChunkRecord(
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
            this(chunkId, docId, kbId, categoryId, tenantId, aclRoles, windowContent,
                    windowStart, windowEnd, vector, "", "", "", 1, "", "ACTIVE",
                    "", aclRoles != null ? aclRoles : "", 1.0, "v1",
                    "", "", "SPACE_INHERIT", "", "");
        }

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
                    && docVersion == other.docVersion
                    && Double.compare(authorityScore, other.authorityScore) == 0
                    && Objects.equals(aclRoles, other.aclRoles)
                    && Objects.equals(windowContent, other.windowContent)
                    && Objects.equals(docTitle, other.docTitle)
                    && Objects.equals(tags, other.tags)
                    && Objects.equals(bizEntity, other.bizEntity)
                    && Objects.equals(effectiveDate, other.effectiveDate)
                    && Objects.equals(docStatus, other.docStatus)
                    && Objects.equals(orgScope, other.orgScope)
                    && Objects.equals(visibleRoles, other.visibleRoles)
                    && Objects.equals(embeddingModelVersion, other.embeddingModelVersion)
                    && Objects.equals(topicKey, other.topicKey)
                    && Objects.equals(scopeKey, other.scopeKey)
                    && Objects.equals(aclMode, other.aclMode)
                    && Objects.equals(aclUsers, other.aclUsers)
                    && Objects.equals(permBucketHash, other.permBucketHash)
                    && Arrays.equals(vector, other.vector);
        }

        @Override
        public int hashCode() {
            int result = Objects.hash(chunkId, docId, kbId, categoryId, tenantId,
                    aclRoles, windowContent, windowStart, windowEnd, docTitle, tags,
                    bizEntity, docVersion, effectiveDate, docStatus, orgScope, visibleRoles,
                    authorityScore, embeddingModelVersion, topicKey, scopeKey, aclMode, aclUsers, permBucketHash);
            return 31 * result + Arrays.hashCode(vector);
        }

        @Override
        public String toString() {
            return "VectorChunkRecord[chunkId=" + chunkId + ", docId=" + docId + ", kbId=" + kbId
                    + ", categoryId=" + categoryId + ", tenantId=" + tenantId
                    + ", docStatus=" + docStatus + ", bizEntity=" + bizEntity
                    + ", docVersion=" + docVersion + ", embeddingModelVersion=" + embeddingModelVersion
                    + ", vector=" + Arrays.toString(vector) + "]";
        }
    }

    void deleteByDoc(long tenantId, long docId);

    /** 清理指定文档除 keepDocVersion 之外的历史版本向量（用于零黑洞版本切换后置清理）。 */
    default void deleteByDocExceptVersion(long tenantId, long docId, int keepDocVersion) {
        // 默认空实现以兼容测试替身
    }

    void upsertChunks(List<VectorChunkRecord> records);

    /** 同步更新指定文档在向量库中的 doc_status（如 ACTIVE -> DEPRECATED）。 */
    default void updateDocStatus(long tenantId, long docId, String docStatus) {
        // 默认空实现以兼容测试替身
    }

    /** 仅原地覆盖文档在 Milvus 中的 ACL 标量字段，不重跑 Embedding。 */
    default void updateDocAcl(long tenantId, long docId, String aclMode, String aclRoles,
                              String visibleRoles, String orgScope, String aclUsers, String permBucketHash) {
        // 默认空实现以兼容测试替身
    }

    record DocIdPage(Set<Long> docIds, long nextCursor, boolean hasMore) {}

    /** 采样/列举指定租户在向量库中存在的 doc_id，用于四库对账清理孤儿切片。 */
    default Set<Long> listIndexedDocIds(long tenantId, int limit) {
        return Set.of();
    }

    /** 游标分页列举指定租户在向量库中存在的 doc_id，避免大租户截断。 */
    default DocIdPage listIndexedDocIdsPage(long tenantId, long afterChunkId, int pageSize) {
        if (afterChunkId > 0L) {
            return new DocIdPage(Set.of(), afterChunkId, false);
        }
        return new DocIdPage(listIndexedDocIds(tenantId, pageSize), 0L, false);
    }

    /** 蓝绿重建专用：向指定目标集合写入向量记录。 */
    default void upsertChunksToCollection(String collection, List<VectorChunkRecord> records) {
        upsertChunks(records);
    }

    /** 查询指定集合中的实体数量（用于蓝绿切流前校验）。 */
    default long countCollectionEntities(String collection) {
        return 0L;
    }
}
