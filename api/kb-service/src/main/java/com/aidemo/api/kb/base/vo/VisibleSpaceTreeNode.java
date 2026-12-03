package com.aidemo.api.kb.base.vo;

import java.util.List;

/**
 * 知识空间 + 多级分类树节点（用于 /kb/documents 左侧导航树）。
 */
public record VisibleSpaceTreeNode(
        Long id,
        String name,
        String description,
        List<CategoryNode> categories,
        List<Long> aclDeptIdList
) {
    public VisibleSpaceTreeNode(Long id, String name, String description, List<CategoryNode> categories) {
        this(id, name, description, categories, List.of());
    }
}
