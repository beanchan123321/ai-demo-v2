package com.aidemo.api.kb.common.approval;

import com.aidemo.common.exception.BusinessException;

public enum ApprovalStatus {
    DRAFT, PENDING, APPROVED, REJECTED;

    /** 仅草稿与已驳回状态允许修改/删除。 */
    public boolean isEditable() {
        return this == DRAFT || this == REJECTED;
    }

    public void assertEditable() {
        if (!isEditable()) {
            throw new BusinessException(409, "当前状态 " + this + " 不允许修改，仅 DRAFT/REJECTED 可编辑");
        }
    }

    public static ApprovalStatus of(String value) {
        try {
            return valueOf(value);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(500, "未知审批状态: " + value);
        }
    }
}
