package com.aidemo.api.kb.base.entity;

import com.aidemo.api.kb.common.BaseEntity;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class KbChunk extends BaseEntity {
    private Long docId;
    private String content;
    private String windowContent;
    private Integer windowStart;
    private Integer windowEnd;
    private Integer pageNo;
    private String sectionPath;
    private String tags;
    private String bizEntity;
    private String topicKey;
    private String scopeKey;
    private Integer docVersion;
    private String docStatus;
    private String orgScope;
    private String visibleRoles;
    private Double authorityScore;
    private String embeddingModelVersion;
    private String syncStatus;
}
