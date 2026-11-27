package com.aidemo.api.kb.ontology.entity;

import com.aidemo.api.kb.common.BaseEntity;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class OntRelation extends BaseEntity {
    private Long sourceClassId;
    private Long targetClassId;
    private String code;
    private String name;
}
