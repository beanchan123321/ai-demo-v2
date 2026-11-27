package com.aidemo.api.kb.base.service;

import com.aidemo.api.kb.base.mapper.KbWikiPageMapper;
import com.aidemo.api.kb.common.Checks;
import com.aidemo.api.kb.common.approval.ApprovalStatus;
import com.aidemo.api.kb.common.approval.ApprovalTarget;
import com.aidemo.api.kb.common.approval.BizType;
import org.springframework.stereotype.Component;

/**
 * LLM Wiki 词条审批目标适配器（接入通用 ApprovalService）。
 */
@Component
public class WikiApprovalTarget implements ApprovalTarget {

    private final KbWikiPageMapper wikiPageMapper;

    public WikiApprovalTarget(KbWikiPageMapper wikiPageMapper) {
        this.wikiPageMapper = wikiPageMapper;
    }

    @Override
    public BizType bizType() {
        return BizType.WIKI;
    }

    @Override
    public ApprovalStatus currentStatus(long tenantId, long bizId) {
        String s = Checks.found(wikiPageMapper.selectApprovalStatus(tenantId, bizId), "百科词条");
        return ApprovalStatus.of(s);
    }

    @Override
    public boolean casStatus(long tenantId, long bizId, ApprovalStatus from, ApprovalStatus to, long userId) {
        return wikiPageMapper.casApprovalStatus(tenantId, bizId, from.name(), to.name(), userId) == 1;
    }
}
