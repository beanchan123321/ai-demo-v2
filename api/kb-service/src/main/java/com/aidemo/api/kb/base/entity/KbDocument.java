package com.aidemo.api.kb.base.entity;

import com.aidemo.api.kb.common.BaseEntity;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class KbDocument extends BaseEntity {
    private Long kbId;
    private Long categoryId;
    private String title;
    private String fileUrl;
    private String fileType;
    private String fileHash;
    private String approvalStatus;
    private String syncStatus;
    private Integer retryCount;
    private String errorMsg;
}
