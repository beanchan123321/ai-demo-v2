package com.aidemo.api.kb.base.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

public record KbBaseReq(
        @NotBlank @Size(max = 128) String name,
        @Size(max = 512) String description,
        @Size(max = 512) String aclRoles,
        List<Long> aclDeptIds,
        List<Long> aclUserIds,
        @Min(100) @Max(2000) Integer ragChunkSize,
        @Min(0) @Max(500) Integer ragChunkOverlap,
        @Min(1) @Max(20) Integer ragTopK,
        Double ragVectorWeight,
        Double ragBm25Weight,
        Boolean ragRerankEnabled,
        Double ragRerankThreshold,
        @Size(max = 64) String ragModelLogicCode
) {
    public KbBaseReq(String name, String description, String aclRoles) {
        this(name, description, aclRoles, null, null, null, null, null, null, null, null, null, null);
    }

    public KbBaseReq(String name, String description, String aclRoles, List<Long> aclDeptIds, List<Long> aclUserIds) {
        this(name, description, aclRoles, aclDeptIds, aclUserIds, null, null, null, null, null, null, null, null);
    }
}
