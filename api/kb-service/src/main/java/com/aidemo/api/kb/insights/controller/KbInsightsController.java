package com.aidemo.api.kb.insights.controller;

import com.aidemo.api.kb.insights.service.KbInsightsService;
import com.aidemo.api.kb.insights.vo.CategoryDistributionVO;
import com.aidemo.api.kb.insights.vo.ContentDistributionVO;
import com.aidemo.api.kb.insights.vo.InsightsOverviewVO;
import com.aidemo.api.kb.insights.vo.KeywordDistributionVO;
import com.aidemo.api.kb.insights.vo.TopicGraphVO;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.Result;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 知识全景洞察 REST 控制器。
 */
@OperationLog(module = "知识全景洞察", operation = "洞察查询")
@RestController
@RequestMapping("/api/kb/insights")
public class KbInsightsController {

    private final KbInsightsService insightsService;

    public KbInsightsController(KbInsightsService insightsService) {
        this.insightsService = insightsService;
    }

    public record InsightsReq(Long kbId, Integer days, Integer topN, Integer maxNodes) {}

    @OperationLog(module = "知识全景洞察", operation = "查询洞察概览", description = "统计知识库文档总量、Wiki覆盖率与健康度")
    @org.springframework.web.bind.annotation.PostMapping("/overview")
    public Result<InsightsOverviewVO> overviewPost(@RequestBody(required = false) InsightsReq req) {
        return Result.success(insightsService.overview(req != null ? req.kbId() : null, req != null ? req.days() : null));
    }

    @OperationLog(module = "知识全景洞察", operation = "查询洞察概览", description = "统计知识库文档总量、Wiki覆盖率与健康度")
    @GetMapping("/overview")
    public Result<InsightsOverviewVO> overview(@RequestParam(required = false) Long kbId,
                                               @RequestParam(required = false) Integer days) {
        return Result.success(insightsService.overview(kbId, days));
    }

    @OperationLog(module = "知识全景洞察", operation = "查询分类分布", description = "统计各分类下文档数量分布")
    @org.springframework.web.bind.annotation.PostMapping("/category-distribution")
    public Result<CategoryDistributionVO> categoryDistributionPost(@RequestBody(required = false) InsightsReq req) {
        return Result.success(insightsService.categoryDistribution(req != null ? req.kbId() : null, req != null ? req.days() : null));
    }

    @OperationLog(module = "知识全景洞察", operation = "查询分类分布", description = "统计各分类下文档数量分布")
    @GetMapping("/category-distribution")
    public Result<CategoryDistributionVO> categoryDistribution(@RequestParam(required = false) Long kbId,
                                                               @RequestParam(required = false) Integer days) {
        return Result.success(insightsService.categoryDistribution(kbId, days));
    }

    @OperationLog(module = "知识全景洞察", operation = "查询热词分布", description = "聚合知识库高频关键词分布")
    @org.springframework.web.bind.annotation.PostMapping("/keyword-distribution")
    public Result<KeywordDistributionVO> keywordDistributionPost(@RequestBody(required = false) InsightsReq req) {
        return Result.success(insightsService.keywordDistribution(
                req != null ? req.kbId() : null,
                req != null ? req.days() : null,
                req != null ? req.topN() : null));
    }

    @OperationLog(module = "知识全景洞察", operation = "查询热词分布", description = "聚合知识库高频关键词分布")
    @GetMapping("/keyword-distribution")
    public Result<KeywordDistributionVO> keywordDistribution(@RequestParam(required = false) Long kbId,
                                                             @RequestParam(required = false) Integer days,
                                                             @RequestParam(required = false) Integer topN) {
        return Result.success(insightsService.keywordDistribution(kbId, days, topN));
    }

    @OperationLog(module = "知识全景洞察", operation = "查询内容格式分布", description = "统计不同文件类型的文档占比")
    @org.springframework.web.bind.annotation.PostMapping("/content-distribution")
    public Result<ContentDistributionVO> contentDistributionPost(@RequestBody(required = false) InsightsReq req) {
        return Result.success(insightsService.contentDistribution(req != null ? req.kbId() : null, req != null ? req.days() : null));
    }

    @OperationLog(module = "知识全景洞察", operation = "查询内容格式分布", description = "统计不同文件类型的文档占比")
    @GetMapping("/content-distribution")
    public Result<ContentDistributionVO> contentDistribution(@RequestParam(required = false) Long kbId,
                                                             @RequestParam(required = false) Integer days) {
        return Result.success(insightsService.contentDistribution(kbId, days));
    }

    @OperationLog(module = "知识全景洞察", operation = "查询主题关联图", description = "生成知识库主题聚类关联图谱数据")
    @org.springframework.web.bind.annotation.PostMapping("/topic-graph")
    public Result<TopicGraphVO> topicGraphPost(@RequestBody(required = false) InsightsReq req) {
        return Result.success(insightsService.topicGraph(
                req != null ? req.kbId() : null,
                req != null ? req.days() : null,
                req != null ? req.maxNodes() : null));
    }

    @OperationLog(module = "知识全景洞察", operation = "查询主题关联图", description = "生成知识库主题聚类关联图谱数据")
    @GetMapping("/topic-graph")
    public Result<TopicGraphVO> topicGraph(@RequestParam(required = false) Long kbId,
                                           @RequestParam(required = false) Integer days,
                                           @RequestParam(required = false) Integer maxNodes) {
        return Result.success(insightsService.topicGraph(kbId, days, maxNodes));
    }
}
