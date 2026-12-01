package com.aidemo.api.ontology.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class OntVersionSnapshot {
    private Long id;
    private Long tenantId;
    private String versionTag;
    private String snapshotJson;
    private Long publishedBy;
    private LocalDateTime createdAt;
}
