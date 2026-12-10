package com.aidemo.api.kb.ingestion.store;

import com.aidemo.api.kb.base.entity.KbWikiPage;

import java.util.List;
import java.util.Optional;

/**
 * Elasticsearch Wiki 词条索引契约（kb_wiki_idx）。
 */
public interface WikiEsWriter {

    /**
     * 根据文档标题或核心实体列表在 kb_wiki_idx 中查重，命中时返回对应 Wiki ID。
     */
    Optional<Long> findDuplicateWikiId(long tenantId, long kbId, String docTitle, List<String> entityIds);

    /**
     * 将已审批通过的 Wiki 词条同步写入 ES kb_wiki_idx。
     */
    void indexWikiPage(KbWikiPage page);

    /**
     * 将已失效/归档/标 STALE 的 Wiki 词条从 ES kb_wiki_idx 中移除。
     */
    default void deleteWikiPage(long tenantId, long wikiId) {
    }

    /** 确保指定 Wiki 物理索引存在（蓝绿重建使用）。 */
    default void ensureWikiIndex(String indexName) {
    }

    /** 将 Wiki 词条写入指定 ES 物理索引（不触发 LLM 合成）。 */
    default void indexWikiPageToIndex(String indexName, KbWikiPage page) {
        indexWikiPage(page);
    }

    /** 刷新指定 Wiki 索引。 */
    default void refreshIndex(String indexName) {
    }

    /** 原子切换 Wiki 别名到目标物理索引。 */
    default void switchAlias(String aliasName, String newPhysicalIndex) {
    }
}
