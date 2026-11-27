package com.aidemo.api.kb.ontology.vo;

import java.util.ArrayList;
import java.util.List;

public record ClassNode(Long id, Long parentId, String code, String name, Integer version,
                        String approvalStatus, List<ClassNode> children) {
    public static ClassNode of(Long id, Long parentId, String code, String name, Integer version, String approvalStatus) {
        return new ClassNode(id, parentId, code, name, version, approvalStatus, new ArrayList<>());
    }
}
