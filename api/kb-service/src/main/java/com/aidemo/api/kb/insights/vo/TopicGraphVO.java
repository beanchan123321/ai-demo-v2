package com.aidemo.api.kb.insights.vo;

import java.util.List;

/** 知识全景洞察：轻量主题关联图（节点严格 <= 80） */
public record TopicGraphVO(
        boolean truncated,
        List<GraphNode> nodes,
        List<GraphLink> links
) {
    public record GraphNode(
            String id,
            String label,
            String category,
            double value,
            Long kbId,
            Long refId
    ) {}

    public record GraphLink(
            String source,
            String target,
            String relation,
            double weight
    ) {}
}
