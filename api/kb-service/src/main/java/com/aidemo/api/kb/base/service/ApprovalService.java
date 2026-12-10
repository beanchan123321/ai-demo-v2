package com.aidemo.api.kb.base.service;

import com.aidemo.api.kb.base.entity.KbApprovalRecord;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbApprovalRecordMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.common.approval.ApprovalAction;
import com.aidemo.api.kb.common.approval.ApprovalStateMachine;
import com.aidemo.api.kb.common.approval.ApprovalStatus;
import com.aidemo.api.kb.common.approval.ApprovalTarget;
import com.aidemo.api.kb.common.approval.BizType;
import com.aidemo.api.kb.common.event.KbApprovedEvent;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.ingestion.pipeline.KbDualLaneDispatcher;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** 通用轻量级审批：DOC / WIKI 共用一套状态机与审批记录。 */
@Slf4j
@Service
public class ApprovalService {

    private final Map<BizType, ApprovalTarget> targets = new EnumMap<>(BizType.class);
    private final KbApprovalRecordMapper recordMapper;
    private final SnowflakeIdGenerator idGenerator;
    private final ApplicationEventPublisher publisher;
    @Autowired(required = false)
    private KbDualLaneDispatcher dualLaneDispatcher;
    @Autowired(required = false)
    private KbDocumentMapper documentMapper;

    public void setDualLaneDispatcher(KbDualLaneDispatcher dualLaneDispatcher) {
        this.dualLaneDispatcher = dualLaneDispatcher;
    }

    public void setDocumentMapper(KbDocumentMapper documentMapper) {
        this.documentMapper = documentMapper;
    }

    /** 请求参数缺失或非法。 */
    private static final int BAD_REQUEST = 400;
    /** 状态并发冲突。 */
    private static final int CONFLICT_STATE = 409;

    /** 构造审批服务：注册各业务类型的审批目标适配器。 */
    public ApprovalService(List<ApprovalTarget> targetList, KbApprovalRecordMapper recordMapper,
                           SnowflakeIdGenerator idGenerator, ApplicationEventPublisher publisher) {
        targetList.forEach(item -> targets.put(item.bizType(), item));
        this.recordMapper = recordMapper;
        this.idGenerator = idGenerator;
        this.publisher = publisher;
    }

    /** 提交审批：进入待审批状态。 */
    @Transactional(rollbackFor = Exception.class)
    public KbApprovalRecord submit(BizType bizType, long bizId, String comment) {
        return transit(bizType, bizId, ApprovalAction.SUBMIT, comment);
    }

    /** 唯一的领域事件发布点：事务内落库本地消息表 kb_async_task，仅审批通过成功后发布 {@link KbApprovedEvent}。 */
    @Transactional(rollbackFor = Exception.class)
    public KbApprovalRecord approve(BizType bizType, long bizId, String comment) {
        KbApprovalRecord approval = transit(bizType, bizId, ApprovalAction.APPROVE, comment);
        if (bizType == BizType.DOC && dualLaneDispatcher != null) {
            int docVersion = 1;
            if (documentMapper != null) {
                KbDocument doc = documentMapper.selectById(approval.getTenantId(), bizId);
                if (doc != null && doc.getDocVersion() != null) {
                    docVersion = doc.getDocVersion();
                }
            }
            dualLaneDispatcher.persistApprovedDocTasks(approval.getTenantId(), bizId, docVersion);
        }
        log.info("审批通过并发布入库事件: tenantId={}, bizType={}, bizId={}, operatorId={}",
                approval.getTenantId(), bizType, bizId, approval.getOperatorId());
        publisher.publishEvent(new KbApprovedEvent(approval.getTenantId(), bizType, bizId,
                approval.getOperatorId(), Instant.now()));
        return approval;
    }

    /** 驳回审批：必须填写意见。 */
    @Transactional(rollbackFor = Exception.class)
    public KbApprovalRecord reject(BizType bizType, long bizId, String comment) {
        if (comment == null || comment.isBlank()) {
            throw new BusinessException(BAD_REQUEST, "驳回必须填写意见");
        }
        return transit(bizType, bizId, ApprovalAction.REJECT, comment);
    }

    /** 查询业务对象的审批历史记录。 */
    public List<KbApprovalRecord> history(BizType bizType, long bizId) {
        long tenantId = TenantContext.tenantId();
        ApprovalTarget target = target(bizType);
        target.currentStatus(tenantId, bizId);
        target.assertReadable(tenantId, bizId);
        return recordMapper.selectByBiz(tenantId, bizType.name(), bizId);
    }

    private KbApprovalRecord transit(BizType bizType, long bizId, ApprovalAction action, String comment) {
        long tenantId = TenantContext.tenantId();
        long userId = TenantContext.userId();
        ApprovalTarget target = target(bizType);

        ApprovalStatus from = target.currentStatus(tenantId, bizId);
        target.assertOperable(tenantId, bizId);
        ApprovalStatus to = ApprovalStateMachine.next(from, action);
        if (!target.casStatus(tenantId, bizId, from, to, userId)) {
            log.warn("审批状态并发冲突: tenantId={}, bizType={}, bizId={}, from={}, action={}",
                    tenantId, bizType, bizId, from, action);
            throw new BusinessException(CONFLICT_STATE, "状态已被其他操作变更，请刷新后重试");
        }
        log.info("审批状态流转: tenantId={}, bizType={}, bizId={}, from={}, to={}, action={}, userId={}",
                tenantId, bizType, bizId, from, to, action, userId);

        KbApprovalRecord r = new KbApprovalRecord();
        r.setId(idGenerator.nextId());
        r.setTenantId(tenantId);
        r.setBizType(bizType.name());
        r.setBizId(bizId);
        r.setAction(action.name());
        r.setFromStatus(from.name());
        r.setToStatus(to.name());
        r.setOperatorId(userId);
        r.setOperatorName(TenantContext.operatorName());
        r.setComment(comment);
        r.setCreatedBy(userId);
        r.setUpdatedBy(userId);
        recordMapper.insert(r);
        return r;
    }

    private ApprovalTarget target(BizType bizType) {
        ApprovalTarget t = targets.get(bizType);
        if (t == null) {
            throw new BusinessException(BAD_REQUEST, "不支持的业务类型: " + bizType);
        }
        return t;
    }
}

