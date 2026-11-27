package com.aidemo.api.kb.base.service;

import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.common.Checks;
import com.aidemo.api.kb.common.approval.ApprovalStatus;
import com.aidemo.api.kb.common.approval.ApprovalTarget;
import com.aidemo.api.kb.common.approval.BizType;
import org.springframework.stereotype.Component;

@Component
public class DocApprovalTarget implements ApprovalTarget {

    private final KbDocumentMapper documentMapper;

    public DocApprovalTarget(KbDocumentMapper documentMapper) {
        this.documentMapper = documentMapper;
    }

    @Override
    public BizType bizType() {
        return BizType.DOC;
    }

    @Override
    public ApprovalStatus currentStatus(long tenantId, long bizId) {
        return ApprovalStatus.of(Checks.found(documentMapper.selectApprovalStatus(tenantId, bizId), "文档"));
    }

    @Override
    public boolean casStatus(long tenantId, long bizId, ApprovalStatus from, ApprovalStatus to, long operatorId) {
        return documentMapper.casApprovalStatus(tenantId, bizId, from.name(), to.name(), operatorId) == 1;
    }
}
