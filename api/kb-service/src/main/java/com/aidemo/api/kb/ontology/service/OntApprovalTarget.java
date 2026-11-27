package com.aidemo.api.kb.ontology.service;

import com.aidemo.api.kb.common.Checks;
import com.aidemo.api.kb.common.approval.ApprovalStatus;
import com.aidemo.api.kb.common.approval.ApprovalTarget;
import com.aidemo.api.kb.common.approval.BizType;
import com.aidemo.api.kb.ontology.mapper.OntClassMapper;
import org.springframework.stereotype.Component;

@Component
public class OntApprovalTarget implements ApprovalTarget {

    private final OntClassMapper classMapper;

    public OntApprovalTarget(OntClassMapper classMapper) {
        this.classMapper = classMapper;
    }

    @Override
    public BizType bizType() {
        return BizType.ONTOLOGY;
    }

    @Override
    public ApprovalStatus currentStatus(long tenantId, long bizId) {
        return ApprovalStatus.of(Checks.found(classMapper.selectApprovalStatus(tenantId, bizId), "本体类"));
    }

    @Override
    public boolean casStatus(long tenantId, long bizId, ApprovalStatus from, ApprovalStatus to, long operatorId) {
        return classMapper.casApprovalStatus(tenantId, bizId, from.name(), to.name(), operatorId) == 1;
    }
}
