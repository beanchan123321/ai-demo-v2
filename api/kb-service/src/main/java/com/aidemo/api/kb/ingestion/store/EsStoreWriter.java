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
            String embeddingModelVersion
    ) {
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
                    "", "", 1, "", "ACTIVE", "", aclRoles != null ? aclRoles : "", 1.0, "v1");
        }
    }

    void deleteByDoc(long tenantId, long docId);

    void indexChunks(List<EsChunkDoc> docs);

    /** 同步更新指定文档在 ES 中的 doc_status（如 ACTIVE -> DEPRECATED）。 */
    default void updateDocStatus(long tenantId, long docId, String docStatus) {
        // 默认空实现以兼容测试替身
    }

    /** 采样/列举指定租户在 ES 中存在的 doc_id，用于四库对账清理孤儿切片。 */
    default Set<Long> listIndexedDocIds(long tenantId, int limit) {
        return Set.of();
    }

    /**
     * 基于 kg_entity_alias_idx 检索标准实体名；未命中时返回原名并登记别名。
     */
    String resolveCanonicalEntityName(long tenantId, String classCode, String rawName, List<String> aliases);
}
