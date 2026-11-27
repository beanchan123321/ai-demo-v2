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
    private String syncStatus;
}
