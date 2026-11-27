package com.aidemo.api.kb.base.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

public record KbBaseReq(
        @NotBlank @Size(max = 128) String name,
        @Size(max = 512) String description,
        @Size(max = 512) String aclRoles,
        List<Long> aclDeptIds,
        List<Long> aclUserIds
) {
    public KbBaseReq(String name, String description, String aclRoles) {
        this(name, description, aclRoles, null, null);
    }
}
