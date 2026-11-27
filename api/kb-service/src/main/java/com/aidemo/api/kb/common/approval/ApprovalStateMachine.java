package com.aidemo.api.kb.common.approval;

import com.aidemo.common.exception.BusinessException;

/**
 * 轻量级审批状态机：
 * DRAFT -SUBMIT-> PENDING -APPROVE-> APPROVED；PENDING -REJECT-> REJECTED -SUBMIT-> PENDING。
 * APPROVED 为终态。
 */
public final class ApprovalStateMachine {

    private ApprovalStateMachine() {
    }

    /** 计算目标状态；(当前状态, 动作) 非法时抛出业务异常。 */
    public static ApprovalStatus next(ApprovalStatus current, ApprovalAction action) {
        ApprovalStatus target = switch (action) {
            case SUBMIT -> (current == ApprovalStatus.DRAFT || current == ApprovalStatus.REJECTED)
                    ? ApprovalStatus.PENDING : null;
            case APPROVE -> current == ApprovalStatus.PENDING ? ApprovalStatus.APPROVED : null;
            case REJECT -> current == ApprovalStatus.PENDING ? ApprovalStatus.REJECTED : null;
        };
        if (target == null) {
            throw new BusinessException(409, "当前状态 " + current + " 不允许执行 " + action);
        }
        return target;
    }
}
