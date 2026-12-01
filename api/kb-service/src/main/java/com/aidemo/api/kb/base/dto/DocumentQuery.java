package com.aidemo.api.kb.base.dto;

import com.aidemo.common.result.BasePageQuery;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@EqualsAndHashCode(callSuper = true)
@SuppressWarnings("java:S2160") // 已用 Lombok @EqualsAndHashCode(callSuper=true) 覆盖 equals/hashCode（含父类字段），Sonar 未识别生成方法
public class DocumentQuery extends BasePageQuery {
    // Sonar S2057：Serializable DTO 显式声明 serialVersionUID（机械修复，不影响 Lombok 访问器）
    private static final long serialVersionUID = 1L;

    private Long kbId;
    private Long categoryId;
    private String approvalStatus;
    private String lifecycleStatus;
    private String keyword;
}
