package com.aidemo.api.kb.ontology.entity;

import com.aidemo.api.kb.common.BaseEntity;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class OntClass extends BaseEntity {
    private Long parentId;
    private String code;
    private String name;
    private Integer version;
    private String approvalStatus;
}
