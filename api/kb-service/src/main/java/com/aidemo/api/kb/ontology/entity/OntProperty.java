package com.aidemo.api.kb.ontology.entity;

import com.aidemo.api.kb.common.BaseEntity;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class OntProperty extends BaseEntity {
    private Long classId;
    private String code;
    private String name;
    private String dataType;
    private Boolean isRequired;
}
