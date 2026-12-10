package com.aidemo.api.kb.ingestion.pipeline;

import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.common.approval.BizType;
import com.aidemo.api.kb.common.event.KbApprovedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 监听 P0 审批通过事件，异步触发快慢双通道入库（兼容旧测试回退）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class KbIngestionListener {

    private final KbIngestionOrchestrator orchestrator;
    @Autowired(required = false)
    private KbDualLaneDispatcher dualLaneDispatcher;
    @Autowired(required = false)
    private KbDocumentMapper documentMapper;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onKbApproved(KbApprovedEvent event) {
        if (event == null || event.bizType() != BizType.DOC) {
            return;
        }
        long op = event.operatorId() != null ? event.operatorId() : 0L;
        if (dualLaneDispatcher != null && documentMapper != null) {
            KbDocument doc = documentMapper.selectById(event.tenantId(), event.bizId());
            int ver = doc != null && doc.getDocVersion() != null ? doc.getDocVersion() : 1;
            log.info("收到文档审批通过事件，事务提交后投递快慢双通道 MQ: tenantId={}, docId={}, v={}",
                    event.tenantId(), event.bizId(), ver);
            dualLaneDispatcher.dispatchApprovedDocMqOnly(event.tenantId(), event.bizId(), ver, op);
            return;
        }
        log.info("收到文档审批通过事件，开始异步四库写入: tenantId={}, docId={}", event.tenantId(), event.bizId());
        orchestrator.ingestApprovedDocument(event.tenantId(), event.bizId(), op);
    }
}
