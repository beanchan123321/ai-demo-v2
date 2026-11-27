package com.aidemo.api.kb.common.event;

import com.aidemo.api.kb.common.approval.BizType;

import java.time.Instant;

/**
 * 审批通过领域事件，仅在 APPROVE 成功后发布。
 * 后期监听器（向量库/图谱同步，或拆出 kb-worker）必须使用
 * {@code @TransactionalEventListener(phase = AFTER_COMMIT)}，避免事务回滚后仍触发同步。
 * 事件只带标识，不带内容，便于改为消息投递。
 */
public record KbApprovedEvent(Long tenantId, BizType bizType, Long bizId, Long operatorId, Instant occurredAt) {
}
