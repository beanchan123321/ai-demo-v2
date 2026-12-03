package com.aidemo.api.kb.base.controller;

import com.aidemo.api.kb.base.dto.ApprovalReq;
import com.aidemo.api.kb.base.entity.KbApprovalRecord;
import com.aidemo.api.kb.base.service.ApprovalService;
import com.aidemo.api.kb.common.approval.BizType;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.Result;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 通用审批接口，bizType = DOC / WIKI。 */
@OperationLog(module = "知识库审批", operation = "审批流转")
@RestController
@RequestMapping("/api/kb/approvals/{bizType}/{bizId}")
public class ApprovalController {

    private final ApprovalService service;

    public ApprovalController(ApprovalService service) {
        this.service = service;
    }

    @OperationLog(module = "知识库审批", operation = "提交审批", description = "提交文档或Wiki进入待审批状态")
    @PostMapping("/submit")
    public Result<KbApprovalRecord> submit(@PathVariable String bizType, @PathVariable long bizId,
                                           @Valid @RequestBody(required = false) ApprovalReq req) {
        return Result.success(service.submit(BizType.of(bizType), bizId, comment(req)));
    }

    @OperationLog(module = "知识库审批", operation = "审批通过", description = "审批通过并触发向量/全文/图谱入库及Wiki合成")
    @PostMapping("/approve")
    public Result<KbApprovalRecord> approve(@PathVariable String bizType, @PathVariable long bizId,
                                            @Valid @RequestBody(required = false) ApprovalReq req) {
        return Result.success(service.approve(BizType.of(bizType), bizId, comment(req)));
    }

    @OperationLog(module = "知识库审批", operation = "审批驳回", description = "驳回文档或Wiki审批请求并记录意见")
    @PostMapping("/reject")
    public Result<KbApprovalRecord> reject(@PathVariable String bizType, @PathVariable long bizId,
                                           @Valid @RequestBody(required = false) ApprovalReq req) {
        return Result.success(service.reject(BizType.of(bizType), bizId, comment(req)));
    }

    @OperationLog(module = "知识库审批", operation = "查询审批历史", description = "查询文档或Wiki的历史审批记录")
    @org.springframework.web.bind.annotation.RequestMapping(value = "/history", method = {org.springframework.web.bind.annotation.RequestMethod.GET, org.springframework.web.bind.annotation.RequestMethod.POST})
    public Result<List<KbApprovalRecord>> history(@PathVariable String bizType, @PathVariable long bizId) {
        return Result.success(service.history(BizType.of(bizType), bizId));
    }

    private static String comment(ApprovalReq req) {
        return req == null ? null : req.comment();
    }
}
