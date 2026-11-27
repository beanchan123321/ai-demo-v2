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
}
