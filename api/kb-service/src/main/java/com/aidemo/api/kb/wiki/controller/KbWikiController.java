package com.aidemo.api.kb.wiki.controller;

import com.aidemo.api.kb.base.entity.KbApprovalRecord;
import com.aidemo.api.kb.wiki.dto.WikiPageUpdateReq;
import com.aidemo.api.kb.wiki.dto.WikiSubmitApprovalReq;
import com.aidemo.api.kb.wiki.service.KbWikiService;
import com.aidemo.api.kb.wiki.vo.KbWikiDetailVO;
import com.aidemo.api.kb.wiki.vo.KbWikiPageVO;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.result.Result;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * LLM Wiki 管理控制器（兼容网关 GET/POST 白名单与标准 PUT 语义）。
 */
@OperationLog(module = "LLM Wiki", operation = "Wiki 管理")
@RestController
@RequestMapping("/api/kb/wiki")
public class KbWikiController {

    private final KbWikiService wikiService;

    public KbWikiController(KbWikiService wikiService) {
        this.wikiService = wikiService;
    }

    public record WikiPageQueryReq(Long kbId, String approvalStatus, String tab, String keyword, Integer pageNum, Integer pageSize) {}

    @OperationLog(module = "LLM Wiki", operation = "查询Wiki词条列表", description = "分页查询知识库LLM Wiki词条")
    @PostMapping("/pages/list")
    public Result<PageResult<KbWikiPageVO>> pagePost(@RequestBody(required = false) WikiPageQueryReq req) {
        return Result.success(wikiService.page(
                req != null ? req.kbId() : null,
                req != null ? req.approvalStatus() : null,
                req != null ? req.tab() : null,
                req != null ? req.keyword() : null,
                req != null && req.pageNum() != null ? req.pageNum() : 1,
                req != null && req.pageSize() != null ? req.pageSize() : 10));
    }

    @OperationLog(module = "LLM Wiki", operation = "查询Wiki词条列表", description = "分页查询知识库LLM Wiki词条")
    @GetMapping("/pages")
    public Result<PageResult<KbWikiPageVO>> page(@RequestParam(required = false) Long kbId,
                                                 @RequestParam(required = false) String approvalStatus,
                                                 @RequestParam(required = false) String keyword,
                                                 @RequestParam(defaultValue = "1") int pageNum,
                                                 @RequestParam(defaultValue = "10") int pageSize) {
        return Result.success(wikiService.page(kbId, approvalStatus, keyword, pageNum, pageSize));
    }

    @OperationLog(module = "LLM Wiki", operation = "查询Wiki词条详情", description = "查询Wiki词条详情与溯源文档")
    @RequestMapping(value = {"/pages/{id}", "/pages/{id}/detail"}, method = {RequestMethod.GET, RequestMethod.POST})
    public Result<KbWikiDetailVO> detail(@PathVariable long id) {
        return Result.success(wikiService.detail(id));
    }

    @OperationLog(module = "LLM Wiki", operation = "编辑Wiki词条", description = "人工修订Wiki词条内容")
    @RequestMapping(value = {"/pages/{id}", "/pages/{id}/update"}, method = {RequestMethod.PUT, RequestMethod.POST})
    public Result<KbWikiDetailVO> update(@PathVariable long id, @Valid @RequestBody WikiPageUpdateReq req) {
        return Result.success(wikiService.update(id, req));
    }

    @OperationLog(module = "LLM Wiki", operation = "重新合成Wiki", description = "基于溯源文档重新合成Wiki词条")
    @PostMapping("/pages/{id}/resynthesize")
    public Result<Map<String, Object>> resynthesize(@PathVariable long id) {
        return Result.success(wikiService.resynthesize(id));
    }

    @OperationLog(module = "LLM Wiki", operation = "提交Wiki审批", description = "提交Wiki词条进入审批流")
    @PostMapping("/pages/{id}/submit-approval")
    public Result<KbApprovalRecord> submitApproval(@PathVariable long id,
                                                   @Valid @RequestBody(required = false) WikiSubmitApprovalReq req) {
        String comment = req != null ? req.getComment() : null;
        return Result.success(wikiService.submitApproval(id, comment));
    }

    @OperationLog(module = "LLM Wiki", operation = "采纳Wiki草稿", description = "采纳冲突或锁定待复核草稿并发布至ES")
    @PostMapping("/pages/{id}/accept-draft")
    public Result<KbWikiDetailVO> acceptDraft(@PathVariable long id) {
        return Result.success(wikiService.acceptDraft(id));
    }

    @OperationLog(module = "LLM Wiki", operation = "保留Wiki原版", description = "放弃待复核草稿并保留现行生效版本")
    @PostMapping("/pages/{id}/keep-current")
    public Result<KbWikiDetailVO> keepCurrent(@PathVariable long id) {
        return Result.success(wikiService.keepCurrent(id));
    }

    public record ToggleLockReq(boolean locked) {}

    @OperationLog(module = "LLM Wiki", operation = "切换Wiki人工锁定", description = "开启或解除Wiki词条HUMAN_LOCKED锁定状态")
    @PostMapping("/pages/{id}/toggle-lock")
    public Result<KbWikiDetailVO> toggleLock(@PathVariable long id, @RequestBody ToggleLockReq req) {
        return Result.success(wikiService.toggleLock(id, req != null && req.locked()));
    }
}
