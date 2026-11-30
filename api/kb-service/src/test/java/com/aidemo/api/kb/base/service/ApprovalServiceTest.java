package com.aidemo.api.kb.base.service;

import com.aidemo.api.kb.base.entity.KbApprovalRecord;
import com.aidemo.api.kb.base.mapper.KbApprovalRecordMapper;
import com.aidemo.api.kb.common.approval.ApprovalStatus;
import com.aidemo.api.kb.common.approval.ApprovalTarget;
import com.aidemo.api.kb.common.approval.BizType;
import com.aidemo.api.kb.common.event.KbApprovedEvent;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ApprovalServiceTest {

    private static final long TENANT = 1L;
    private static final long USER = 9L;
    private static final long BIZ = 100L;

    @Mock
    private ApprovalTarget target;
    @Mock
    private KbApprovalRecordMapper recordMapper;
    @Mock
    private ApplicationEventPublisher publisher;

    private ApprovalService service;

    @BeforeEach
    void setUp() {
        lenient().when(target.bizType()).thenReturn(BizType.DOC);
        service = new ApprovalService(List.of(target), recordMapper, new SnowflakeIdGenerator(0, 0), publisher);
        TenantContext.set(new TenantContext.Ctx(TENANT, USER, Set.of()));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void approvePublishesEventExactlyOnceAndWritesRecord() {
        when(target.currentStatus(TENANT, BIZ)).thenReturn(ApprovalStatus.PENDING);
        when(target.casStatus(TENANT, BIZ, ApprovalStatus.PENDING, ApprovalStatus.APPROVED, USER)).thenReturn(true);

        KbApprovalRecord approval = service.approve(BizType.DOC, BIZ, "ok");

        assertEquals("PENDING", approval.getFromStatus());
        assertEquals("APPROVED", approval.getToStatus());
        assertEquals("APPROVE", approval.getAction());
        verify(recordMapper).insert(any(KbApprovalRecord.class));
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(publisher).publishEvent(captor.capture());
        KbApprovedEvent event = assertInstanceOf(KbApprovedEvent.class, captor.getValue());
        assertEquals(TENANT, event.tenantId());
        assertEquals(BizType.DOC, event.bizType());
        assertEquals(BIZ, event.bizId());
        assertEquals(USER, event.operatorId());
    }

    @Test
    void submitDoesNotPublishEvent() {
        when(target.currentStatus(TENANT, BIZ)).thenReturn(ApprovalStatus.REJECTED);
        when(target.casStatus(TENANT, BIZ, ApprovalStatus.REJECTED, ApprovalStatus.PENDING, USER)).thenReturn(true);

        KbApprovalRecord approval = service.submit(BizType.DOC, BIZ, null);

        assertEquals("PENDING", approval.getToStatus());
        verify(publisher, never()).publishEvent(any(Object.class));
    }

    @Test
    void rejectWithCommentDoesNotPublishEvent() {
        when(target.currentStatus(TENANT, BIZ)).thenReturn(ApprovalStatus.PENDING);
        when(target.casStatus(TENANT, BIZ, ApprovalStatus.PENDING, ApprovalStatus.REJECTED, USER)).thenReturn(true);

        KbApprovalRecord approval = service.reject(BizType.DOC, BIZ, "内容不全");

        assertEquals("REJECTED", approval.getToStatus());
        assertEquals("内容不全", approval.getComment());
        verify(publisher, never()).publishEvent(any(Object.class));
    }

    @Test
    void rejectWithoutCommentFailsBeforeAnyStateChange() {
        BusinessException ex = assertThrows(BusinessException.class, () -> service.reject(BizType.DOC, BIZ, "  "));
        assertEquals(400, ex.getCode());
        verify(target, never()).casStatus(anyLong(), anyLong(), any(), any(), anyLong());
    }

    @Test
    void illegalTransitionDoesNotTouchStateOrPublish() {
        when(target.currentStatus(TENANT, BIZ)).thenReturn(ApprovalStatus.APPROVED);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.approve(BizType.DOC, BIZ, null));

        assertEquals(409, ex.getCode());
        verify(target, never()).casStatus(anyLong(), anyLong(), any(), any(), anyLong());
        verify(recordMapper, never()).insert(any());
        verify(publisher, never()).publishEvent(any(Object.class));
    }

    @Test
    void concurrentModificationFailsWithoutRecordOrEvent() {
        when(target.currentStatus(TENANT, BIZ)).thenReturn(ApprovalStatus.PENDING);
        when(target.casStatus(TENANT, BIZ, ApprovalStatus.PENDING, ApprovalStatus.APPROVED, USER)).thenReturn(false);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.approve(BizType.DOC, BIZ, null));

        assertEquals(409, ex.getCode());
        verify(recordMapper, never()).insert(any());
        verify(publisher, never()).publishEvent(any(Object.class));
    }

    @Test
    void missingBizObjectPropagatesNotFound() {
        when(target.currentStatus(TENANT, BIZ)).thenThrow(new BusinessException(404, "文档不存在"));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.submit(BizType.DOC, BIZ, null));

        assertEquals(404, ex.getCode());
    }

    @Test
    void unsupportedBizTypeIsRejected() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.submit(BizType.ONTOLOGY, BIZ, null));
        assertEquals(400, ex.getCode());
    }

    @Test
    void historyChecksExistenceThenReadsRecords() {
        when(target.currentStatus(TENANT, BIZ)).thenReturn(ApprovalStatus.DRAFT);
        when(recordMapper.selectByBiz(TENANT, "DOC", BIZ)).thenReturn(List.of(new KbApprovalRecord()));

        assertEquals(1, service.history(BizType.DOC, BIZ).size());
    }
}
