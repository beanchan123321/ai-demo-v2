package com.aidemo.api.kb.base.controller;

import com.aidemo.api.kb.base.dto.ApprovalReq;
import com.aidemo.api.kb.base.entity.KbApprovalRecord;
import com.aidemo.api.kb.base.service.ApprovalService;
import com.aidemo.api.kb.common.approval.BizType;
import com.aidemo.common.result.Result;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 通用审批接口，bizType = DOC / ONTOLOGY。 */
@RestController
@RequestMapping("/api/kb/approvals/{bizType}/{bizId}")
public class ApprovalController {

    private final ApprovalService service;

    public ApprovalController(ApprovalService service) {
        this.service = service;
    }

    @PostMapping("/submit")
    public Result<KbApprovalRecord> submit(@PathVariable String bizType, @PathVariable long bizId,
                                           @Valid @RequestBody(required = false) ApprovalReq req) {
        return Result.success(service.submit(BizType.of(bizType), bizId, comment(req)));
    }

    @PostMapping("/approve")
    public Result<KbApprovalRecord> approve(@PathVariable String bizType, @PathVariable long bizId,
                                            @Valid @RequestBody(required = false) ApprovalReq req) {
        return Result.success(service.approve(BizType.of(bizType), bizId, comment(req)));
    }

    @PostMapping("/reject")
    public Result<KbApprovalRecord> reject(@PathVariable String bizType, @PathVariable long bizId,
                                           @Valid @RequestBody(required = false) ApprovalReq req) {
        return Result.success(service.reject(BizType.of(bizType), bizId, comment(req)));
    }

    @GetMapping("/history")
    public Result<List<KbApprovalRecord>> history(@PathVariable String bizType, @PathVariable long bizId) {
        return Result.success(service.history(BizType.of(bizType), bizId));
    }

    private static String comment(ApprovalReq req) {
        return req == null ? null : req.comment();
    }
}
