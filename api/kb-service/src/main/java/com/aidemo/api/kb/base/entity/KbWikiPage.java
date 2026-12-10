package com.aidemo.api.kb.base.entity;

import com.aidemo.api.kb.common.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * LLM 自动生成的企业百科词条实体（对应 kb_wiki_page 表）。
 */
@Getter
@Setter
public class KbWikiPage extends BaseEntity {
    private Long kbId;
    private Long categoryId;
    private String permBucketHash;
    private String orgScope;
    private String aclRoles;
    private String title;
    private String aliases;
    private String summary;
    private String sourceDocIds;
    private String entityIds;
    /** 实体类型（Ontology Class code），ENTITY_RECALL_MODE 使用。 */
    private String entityType;
    private String topicKey;
    private String scopeKey;
    private String approvalStatus;
    private String governanceStatus;
    private String sourceMode;
    private Integer version;
    private String lastChangeLog;
    private String draftTitle;
    private String draftSummary;
    private String conflictDetail;
    private Boolean needReview;
}
