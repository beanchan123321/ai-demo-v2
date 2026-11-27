package com.aidemo.api.kb.ingestion.store;

import java.util.List;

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
            String content,
            String windowContent
    ) {}

    void deleteByDoc(long tenantId, long docId);

    void indexChunks(List<EsChunkDoc> docs);

    /**
     * 基于 kg_entity_alias_idx 检索标准实体名；未命中时返回原名并登记别名。
     */
    String resolveCanonicalEntityName(long tenantId, String classCode, String rawName, List<String> aliases);
}
