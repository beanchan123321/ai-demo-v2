package com.aidemo.api.kb.ingestion.store;

import java.util.List;
import java.util.Set;

/**
 * Elasticsearch 索引写入与实体别名消歧契约。
 */
public interface EsStoreWriter {

    record EsChunkDoc(
            long chunkId,
            long docId,
            long kbId,
            long categoryId,
            long tenantId,
            String aclRoles,
            String title,
            String content,
            String windowContent,
            String tags,
            String bizEntity,
            int docVersion,
            String effectiveDate,
            String docStatus,
            String orgScope,
            String visibleRoles,
            double authorityScore,
            String embeddingModelVersion,
            String sectionPath,
            String topicKey,
            String scopeKey,
            String aclMode,
            String aclUsers,
            String permBucketHash
    ) {
        /** 向后兼容 18 参构造器（默认值填充 Step 1 扩展字段）。 */
        public EsChunkDoc(
                long chunkId,
                long docId,
                long kbId,
                long categoryId,
                long tenantId,
                String aclRoles,
                String title,
                String content,
                String windowContent,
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
            this(chunkId, docId, kbId, categoryId, tenantId, aclRoles, title, content, windowContent,
                    tags, bizEntity, docVersion, effectiveDate, docStatus, orgScope, visibleRoles,
                    authorityScore, embeddingModelVersion, "", "", "", "SPACE_INHERIT", "", "");
        }

        /** 向后兼容 9 参构造器（默认值填充 P0 元数据）。 */
        public EsChunkDoc(
                long chunkId,
                long docId,
                long kbId,
                long categoryId,
                long tenantId,
                String aclRoles,
                String title,
                String content,
                String windowContent
        ) {
            this(chunkId, docId, kbId, categoryId, tenantId, aclRoles, title, content, windowContent,
                    "", "", 1, "", "ACTIVE", "", aclRoles != null ? aclRoles : "", 1.0, "v1",
                    "", "", "", "SPACE_INHERIT", "", "");
        }
    }

    /** ES 写入刷新策略：单篇正常写入用 WAIT_FOR，批量/清理/补偿用 FALSE。 */
    enum RefreshPolicy {
        TRUE,
        WAIT_FOR,
        FALSE
    }

    void deleteByDoc(long tenantId, long docId);

    default void deleteByDoc(long tenantId, long docId, RefreshPolicy refreshPolicy) {
        deleteByDoc(tenantId, docId);
    }

    /** 清理指定文档除 keepDocVersion 之外的历史版本切片（用于零黑洞版本切换后置清理）。 */
    default void deleteByDocExceptVersion(long tenantId, long docId, int keepDocVersion) {
        // 默认空实现以兼容测试替身
    }

    void indexChunks(List<EsChunkDoc> docs);

    default void indexChunks(List<EsChunkDoc> docs, RefreshPolicy refreshPolicy) {
        indexChunks(docs);
    }

    /** 确保指定物理索引存在并带有 V19 分析器与标量字段映射（蓝绿建索引使用）。 */
    default void ensureChunkIndex(String indexName) {
        // 默认空实现以兼容测试替身
    }

    /** 将切片批量写入指定物理索引（支持蓝绿新索引重建与 RefreshPolicy.FALSE）。 */
    default void indexChunksToIndex(String indexName, List<EsChunkDoc> docs, RefreshPolicy refreshPolicy) {
        indexChunks(docs, refreshPolicy);
    }

    /** 批量写入完成后显式刷新指定 ES 索引或别名。 */
    default void refreshIndex(String indexName) {
        // 默认空实现以兼容测试替身
    }

    /** 原子切换 ES 别名到目标物理索引（updateAliases remove+add，零停机蓝绿切换）。 */
    default void switchAlias(String aliasName, String newPhysicalIndex) {
        // 默认空实现以兼容测试替身
    }

    /** 同步更新指定文档在 ES 中的 doc_status（如 ACTIVE -> DEPRECATED）。 */
    default void updateDocStatus(long tenantId, long docId, String docStatus) {
        // 默认空实现以兼容测试替身
    }

    default void updateDocStatus(long tenantId, long docId, String docStatus, RefreshPolicy refreshPolicy) {
        updateDocStatus(tenantId, docId, docStatus);
    }

    /** 仅原地更新文档在 ES 中的 ACL 标量字段，不重算向量或全文切片。 */
    default void updateDocAcl(long tenantId, long docId, String aclMode, String aclRoles,
                              String visibleRoles, String orgScope, String aclUsers, String permBucketHash) {
        // 默认空实现以兼容测试替身
    }

    /** 采样/列举指定租户在 ES 中存在的 doc_id，用于四库对账清理孤儿切片。 */
    default Set<Long> listIndexedDocIds(long tenantId, int limit) {
        return Set.of();
    }

    /** 游标分页列举指定租户在 ES 中存在的 doc_id，避免大租户截断。 */
    default VectorStoreWriter.DocIdPage listIndexedDocIdsPage(long tenantId, long afterChunkId, int pageSize) {
        if (afterChunkId > 0L) {
            return new VectorStoreWriter.DocIdPage(Set.of(), afterChunkId, false);
        }
        return new VectorStoreWriter.DocIdPage(listIndexedDocIds(tenantId, pageSize), 0L, false);
    }

    /**
     * 基于 kg_entity_alias_idx 检索标准实体名；未命中时返回原名并登记别名。
     */
    String resolveCanonicalEntityName(long tenantId, String classCode, String rawName, List<String> aliases);
}
