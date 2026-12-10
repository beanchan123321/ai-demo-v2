package com.aidemo.api.kb.base.entity;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 源文档与 Wiki 词条多对多关联实体（对应 kb_doc_wiki_rel 表）。
 */
@Getter
@Setter
public class KbDocWikiRel {
    private Long id;
    private Long tenantId;
    private Long docId;
    private Integer docVersion;
    private Long wikiPageId;
    private String relStatus;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
