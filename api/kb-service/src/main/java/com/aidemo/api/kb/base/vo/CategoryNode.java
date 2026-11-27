package com.aidemo.api.kb.base.vo;

import java.util.ArrayList;
import java.util.List;

public record CategoryNode(Long id, Long kbId, Long parentId, String name, Integer sortOrder,
                           List<CategoryNode> children) {
    public static CategoryNode of(Long id, Long kbId, Long parentId, String name, Integer sortOrder) {
        return new CategoryNode(id, kbId, parentId, name, sortOrder, new ArrayList<>());
    }
}
