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
    private String title;
    private String aliases;
    private String summary;
    private String sourceDocIds;
    private String entityIds;
    private String approvalStatus;
    private Integer version;
    private String lastChangeLog;
    private Boolean needReview;
}
