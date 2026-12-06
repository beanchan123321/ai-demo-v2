package com.aidemo.api.agent.controller;

import com.aidemo.api.agent.config.TenantContext;
import com.aidemo.api.agent.dto.ContentVersionDtos;
import com.aidemo.api.agent.entity.AiContentSummary;
import com.aidemo.api.agent.entity.AiContentVersion;
import com.aidemo.api.agent.service.AnswerTemplateProvider;
import com.aidemo.api.agent.service.ContentVersionService;
import com.aidemo.api.agent.service.MessageTemplateProvider;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 内容型配置版本管理：提示词、技能 SOP、工具说明、话术、消息。
 */
@OperationLog(module = "智能体内容版本", operation = "内容版本管理")
@RestController
@RequestMapping("/api/agent/contents")
@RequiredArgsConstructor
public class AgentContentController {

    private final ContentVersionService contentVersionService;
    private final AnswerTemplateProvider answerTemplateProvider;
    private final MessageTemplateProvider messageTemplateProvider;

    @OperationLog(module = "智能体内容版本", operation = "查询内容版本列表",
            description = "按类型/编码聚合展示最大版本与当前生效版本")
    @PostMapping("/list")
    public Result<List<AiContentSummary>> list(@RequestBody(required = false) ContentVersionDtos.QueryReq req) {
        long tenantId = TenantContext.require().tenantId();
        ContentVersionDtos.QueryReq query = req == null
                ? new ContentVersionDtos.QueryReq(null, null, null) : req;
        int limit = query.limit() == null ? 200 : query.limit();
        return Result.success(contentVersionService.listSummaries(
                tenantId, query.contentType(), query.contentCode(), limit));
    }

    @OperationLog(module = "智能体内容版本", operation = "查询内容版本详情",
            description = "返回生效正文、全部版本与最近变更流水")
    @PostMapping("/detail")
    public Result<ContentVersionDtos.ContentDetail> detail(
            @Valid @RequestBody ContentVersionDtos.DetailReq req) {
        long tenantId = TenantContext.require().tenantId();
        List<AiContentVersion> versions = contentVersionService.listVersions(
                tenantId, req.contentType(), req.contentCode());
        Integer publishedVersion = versions.stream()
                .filter(v -> "PUBLISHED".equalsIgnoreCase(v.getStatus()))
                .map(AiContentVersion::getVersion)
                .findFirst()
                .orElse(null);
        String effectiveBody = contentVersionService.publishedBody(
                tenantId, req.contentType(), req.contentCode()).orElse(null);
        return Result.success(new ContentVersionDtos.ContentDetail(
                req.contentType(), req.contentCode(), effectiveBody, publishedVersion,
                versions, contentVersionService.history(
                        tenantId, req.contentType(), req.contentCode(), 50)));
    }

    @OperationLog(module = "智能体内容版本", operation = "保存内容草稿",
            description = "追加新版本草稿，不改变当前生效版本")
    @PostMapping("/save-draft")
    public Result<Map<String, Integer>> saveDraft(
            @Valid @RequestBody ContentVersionDtos.SaveDraftReq req) {
        long tenantId = TenantContext.require().tenantId();
        int version = contentVersionService.saveDraft(tenantId, req.contentType(), req.contentCode(),
                req.body(), req.changeNote(), TenantContext.require().username());
        return Result.success(Map.of("version", version));
    }

    @OperationLog(module = "智能体内容版本", operation = "发布内容版本",
            description = "将指定版本设为唯一生效版本并失效缓存")
    @PostMapping("/publish")
    public Result<Void> publish(@Valid @RequestBody ContentVersionDtos.VersionReq req) {
        long tenantId = TenantContext.require().tenantId();
        contentVersionService.publish(tenantId, req.contentType(), req.contentCode(),
                req.version(), req.changeNote(), TenantContext.require().username());
        return Result.success();
    }

    @OperationLog(module = "智能体内容版本", operation = "回滚内容版本",
            description = "把历史版本重新发布为生效版本并记录来源")
    @PostMapping("/rollback")
    public Result<Void> rollback(@Valid @RequestBody ContentVersionDtos.VersionReq req) {
        long tenantId = TenantContext.require().tenantId();
        contentVersionService.rollback(tenantId, req.contentType(), req.contentCode(),
                req.version(), req.changeNote(), TenantContext.require().username());
        return Result.success();
    }

    @OperationLog(module = "智能体内容版本", operation = "归档内容版本",
            description = "归档指定版本；归档生效版本后读取侧回退到配置兜底")
    @PostMapping("/archive")
    public Result<Void> archive(@Valid @RequestBody ContentVersionDtos.VersionReq req) {
        long tenantId = TenantContext.require().tenantId();
        contentVersionService.archive(tenantId, req.contentType(), req.contentCode(),
                req.version(), req.changeNote(), TenantContext.require().username());
        return Result.success();
    }

    @OperationLog(module = "智能体内容版本", operation = "查询内容变更历史",
            description = "查询指定内容编码的发布、回滚、归档审计流水")
    @PostMapping("/history")
    public Result<List<com.aidemo.api.agent.entity.AiContentChangeLog>> history(
            @Valid @RequestBody ContentVersionDtos.HistoryReq req) {
        long tenantId = TenantContext.require().tenantId();
        int limit = req.limit() == null ? 100 : req.limit();
        return Result.success(contentVersionService.history(
                tenantId, req.contentType(), req.contentCode(), limit));
    }

    @OperationLog(module = "智能体内容版本", operation = "导入话术草稿",
            description = "把当前绑定配置中的话术导入为草稿，人工确认后再发布")
    @PostMapping("/import-answer-templates")
    public Result<ContentVersionDtos.ImportResult> importAnswerTemplates() {
        Map<String, Integer> versions = answerTemplateProvider.importFromConfig(
                TenantContext.require().username());
        return Result.success(new ContentVersionDtos.ImportResult(
                ContentVersionService.TYPE_ANSWER_TEMPLATE, versions.size(), versions));
    }

    @OperationLog(module = "智能体内容版本", operation = "导入消息草稿",
            description = "把当前绑定配置中的消息、反馈、错误文案导入为草稿")
    @PostMapping("/import-messages")
    public Result<ContentVersionDtos.ImportResult> importMessages() {
        Map<String, Integer> versions = messageTemplateProvider.importFromConfig(
                TenantContext.require().username());
        return Result.success(new ContentVersionDtos.ImportResult(
                ContentVersionService.TYPE_MESSAGE, versions.size(), versions));
    }

    @OperationLog(module = "智能体内容版本", operation = "清理内容缓存",
            description = "清理指定编码或全部生效内容缓存")
    @PostMapping("/evict-cache")
    public Result<Void> evictCache(@RequestBody(required = false) ContentVersionDtos.EvictReq req) {
        if (req == null || req.contentType() == null || req.contentType().isBlank()
                || req.contentCode() == null || req.contentCode().isBlank()) {
            contentVersionService.evictAll();
        } else {
            contentVersionService.evict(TenantContext.require().tenantId(),
                    req.contentType(), req.contentCode());
        }
        return Result.success();
    }
}
