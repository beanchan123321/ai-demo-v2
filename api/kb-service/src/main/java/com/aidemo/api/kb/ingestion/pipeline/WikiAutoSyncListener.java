package com.aidemo.api.kb.ingestion.pipeline;

import com.aidemo.api.kb.base.entity.KbWikiPage;
import com.aidemo.api.kb.base.mapper.KbWikiPageMapper;
import com.aidemo.api.kb.common.approval.BizType;
import com.aidemo.api.kb.common.event.KbApprovedEvent;
import com.aidemo.api.kb.common.event.KbIngestionCompletedEvent;
import com.aidemo.api.kb.ingestion.store.WikiEsWriter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 异步监听 Phase 1 入库完成事件与 Wiki 审批通过事件。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WikiAutoSyncListener {

    private final WikiSynthesizerService wikiSynthesizerService;
    private final KbWikiPageMapper wikiPageMapper;
    private final WikiEsWriter wikiEsWriter;

    @Async
    @EventListener
    public void onIngestionCompleted(KbIngestionCompletedEvent event) {
        if (event == null) {
            return;
        }
        if (event.skipWikiSynthesis()) {
            log.info("低密度/清单/日志文档跳过 LLM Wiki 合成（成本治理）: tenantId={}, docId={}",
                    event.tenantId(), event.docId());
            return;
        }
        log.info("收到文档入库完成事件，触发 Wiki 自动合成: tenantId={}, docId={}", event.tenantId(), event.docId());
        wikiSynthesizerService.synthesizeAndSync(event);
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onWikiApproved(KbApprovedEvent event) {
        if (event == null || event.bizType() != BizType.WIKI) {
            return;
        }
        KbWikiPage page = wikiPageMapper.selectById(event.tenantId(), event.bizId());
        if (page != null) {
            wikiEsWriter.indexWikiPage(page);
            log.info("Wiki 审批通过，已同步写入 ES kb_wiki_idx: wikiId={}", page.getId());
        }
    }
}
