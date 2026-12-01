package com.aidemo.api.ontology.vo;

import java.util.ArrayList;
import java.util.List;

public record ClassNode(Long id, Long parentId, String code, String name, Integer version,
                        String approvalStatus, String aliasesJson, Boolean isPlatformBase,
                        List<ClassNode> children) {
    public static ClassNode of(Long id, Long parentId, String code, String name, Integer version,
                               String approvalStatus, String aliasesJson, Boolean isPlatformBase) {
        return new ClassNode(id, parentId, code, name, version, approvalStatus, aliasesJson, isPlatformBase, new ArrayList<>());
    }
}
