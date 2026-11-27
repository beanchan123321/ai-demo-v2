package com.aidemo.api.kb.common.approval;

import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static com.aidemo.api.kb.common.approval.ApprovalAction.APPROVE;
import static com.aidemo.api.kb.common.approval.ApprovalAction.REJECT;
import static com.aidemo.api.kb.common.approval.ApprovalAction.SUBMIT;
import static com.aidemo.api.kb.common.approval.ApprovalStatus.APPROVED;
import static com.aidemo.api.kb.common.approval.ApprovalStatus.DRAFT;
import static com.aidemo.api.kb.common.approval.ApprovalStatus.PENDING;
import static com.aidemo.api.kb.common.approval.ApprovalStatus.REJECTED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ApprovalStateMachineTest {

    @ParameterizedTest
    @CsvSource({
            "DRAFT,SUBMIT,PENDING",
            "REJECTED,SUBMIT,PENDING",
            "PENDING,APPROVE,APPROVED",
            "PENDING,REJECT,REJECTED"
    })
    void legalTransitions(ApprovalStatus from, ApprovalAction action, ApprovalStatus expected) {
        assertEquals(expected, ApprovalStateMachine.next(from, action));
    }

    @ParameterizedTest
    @CsvSource({
            "DRAFT,APPROVE", "DRAFT,REJECT",
            "PENDING,SUBMIT",
            "APPROVED,SUBMIT", "APPROVED,APPROVE", "APPROVED,REJECT",
            "REJECTED,APPROVE", "REJECTED,REJECT"
    })
    void illegalTransitionsRejectedWith409(ApprovalStatus from, ApprovalAction action) {
        BusinessException ex = assertThrows(BusinessException.class, () -> ApprovalStateMachine.next(from, action));
        assertEquals(409, ex.getCode());
    }

    @Test
    void onlyDraftAndRejectedAreEditable() {
        assertEquals(true, DRAFT.isEditable());
        assertEquals(true, REJECTED.isEditable());
        assertEquals(false, PENDING.isEditable());
        assertEquals(false, APPROVED.isEditable());
        assertThrows(BusinessException.class, PENDING::assertEditable);
        assertThrows(BusinessException.class, APPROVED::assertEditable);
        // 枚举常量引用，避免未使用导入告警
        assertEquals(SUBMIT, ApprovalAction.valueOf("SUBMIT"));
        assertEquals(APPROVE, ApprovalAction.valueOf("APPROVE"));
        assertEquals(REJECT, ApprovalAction.valueOf("REJECT"));
    }
}
