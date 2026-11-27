package com.aidemo.api.kb.base.dto;

import com.aidemo.common.result.BasePageQuery;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class DocumentQuery extends BasePageQuery {
    private Long kbId;
    private Long categoryId;
    private String approvalStatus;
    private String keyword;
}
