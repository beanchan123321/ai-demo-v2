package com.aidemo.api.kb.insights.vo;

import java.time.LocalDateTime;
import java.util.List;

/** 知识全景洞察：空间-分类树分布 */
public record CategoryDistributionVO(List<SpaceCategoryItem> items) {

    public record SpaceCategoryItem(
            Long kbId,
            String kbName,
            long totalDocs,
            List<CategoryNode> categories
    ) {}

    public record CategoryNode(
            Long id,
            Long parentId,
            String name,
            long docCount,
            double percentage,
            boolean empty,
            boolean stale,
            LocalDateTime lastUpdatedAt,
            List<CategoryNode> children
    ) {}
}
