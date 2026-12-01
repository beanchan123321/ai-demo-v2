package com.aidemo.api.kb.insights.vo;

import java.util.List;

/** 知识全景洞察：内容格式、状态、切片密度与周期趋势 */
public record ContentDistributionVO(
        List<BucketCount> fileTypes,
        List<BucketCount> approvalStatuses,
        List<BucketCount> syncStatuses,
        List<BucketCount> chunkDensity,
        List<PeriodTrend> weeklyTrends
) {
    public record BucketCount(String name, long count) {}
    public record PeriodTrend(String period, long docCount) {}
}
