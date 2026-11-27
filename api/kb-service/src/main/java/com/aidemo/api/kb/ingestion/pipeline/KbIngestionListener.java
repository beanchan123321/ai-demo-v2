package com.aidemo.api.kb.ingestion.pipeline;

import com.aidemo.api.kb.common.approval.BizType;
import com.aidemo.api.kb.common.event.KbApprovedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 监听 P0 审批通过事件，异步触发文档四库写入管道。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class KbIngestionListener {

    private final KbIngestionOrchestrator orchestrator;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onKbApproved(KbApprovedEvent event) {
        if (event == null || event.bizType() != BizType.DOC) {
            return;
        }
        log.info("收到文档审批通过事件，开始异步四库写入: tenantId={}, docId={}", event.tenantId(), event.bizId());
        orchestrator.ingestApprovedDocument(event.tenantId(), event.bizId(),
                event.operatorId() != null ? event.operatorId() : 0L);
    }
}
