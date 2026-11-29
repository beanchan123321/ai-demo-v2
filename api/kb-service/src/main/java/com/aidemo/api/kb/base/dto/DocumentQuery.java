package com.aidemo.api.kb.base.dto;

import com.aidemo.common.result.BasePageQuery;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class DocumentQuery extends BasePageQuery {
    // Sonar S2057：Serializable DTO 显式声明 serialVersionUID（机械修复，不影响 Lombok 访问器）
    private static final long serialVersionUID = 1L;

    private Long kbId;
    private Long categoryId;
    private String approvalStatus;
    private String keyword;
}
