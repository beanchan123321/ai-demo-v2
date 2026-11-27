package com.aidemo.api.kb.base.entity;

import com.aidemo.api.kb.common.BaseEntity;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class KbBase extends BaseEntity {
    private String name;
    private String description;
    private String aclRoles;
    private Boolean autoPublishWiki;
}
