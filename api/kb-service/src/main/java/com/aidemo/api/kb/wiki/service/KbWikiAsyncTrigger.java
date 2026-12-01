package com.aidemo.api.kb.wiki.service;

import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.common.event.KbIngestionCompletedEvent;
import com.aidemo.api.kb.ingestion.pipeline.WikiSynthesizerService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

/**
 * 异步触发 Wiki 重新合成的独立 Spring Bean，确保 @Async AOP 代理生效。
 */
@Slf4j
@Component
public class KbWikiAsyncTrigger {

    private final WikiSynthesizerService wikiSynthesizerService;

    public KbWikiAsyncTrigger(WikiSynthesizerService wikiSynthesizerService) {
        this.wikiSynthesizerService = wikiSynthesizerService;
    }

    @Async
    public void triggerResynthesize(long tenantId, long wikiId, long operatorId, List<KbDocument> sourceDocs) {
        for (KbDocument doc : sourceDocs) {
            try {
                wikiSynthesizerService.synthesizeAndSync(new KbIngestionCompletedEvent(
                        tenantId,
                        doc.getKbId(),
                        doc.getId(),
                        doc.getTitle(),
                        List.of(),
                        operatorId,
                        Instant.now()
                ));
            } catch (Exception ex) {
                log.warn("异步重新合成 Wiki 失败: wikiId={}, docId={}, err={}", wikiId, doc.getId(), ex.getMessage());
            }
        }
    }
}
