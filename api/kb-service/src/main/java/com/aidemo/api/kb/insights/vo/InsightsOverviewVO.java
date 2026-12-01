package com.aidemo.api.kb.insights.vo;

import java.util.List;

/** 知识全景洞察：总览 KPI 与近期趋势 */
public record InsightsOverviewVO(
        long totalDocuments,
        long publishedWikis,
        long totalWikis,
        long coveredCategories,
        long totalCategories,
        long totalChunks,
        long recentDocs7d,
        long recentDocs30d,
        List<DailyTrend> dailyTrends
) {
    public record DailyTrend(String date, long docCount, long wikiCount) {}
}
