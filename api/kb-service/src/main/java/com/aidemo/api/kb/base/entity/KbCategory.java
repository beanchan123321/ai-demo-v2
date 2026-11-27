package com.aidemo.api.kb.base.entity;

import com.aidemo.api.kb.common.BaseEntity;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class KbCategory extends BaseEntity {
    private Long kbId;
    private Long parentId;
    private String ancestors;
    private String name;
    private Integer sortOrder;
}
