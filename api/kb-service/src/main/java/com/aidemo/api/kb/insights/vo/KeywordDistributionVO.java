package com.aidemo.api.kb.insights.vo;

import java.util.List;

/** 知识全景洞察：高频关键词分布（支持 ES 与 DB 降级标识） */
public record KeywordDistributionVO(
        String sourceMode,
        List<KeywordItem> keywords
) {
    public record KeywordItem(
            String keyword,
            double weight,
            long docCount,
            long wikiCount,
            List<Long> sampleDocIds
    ) {}
}
