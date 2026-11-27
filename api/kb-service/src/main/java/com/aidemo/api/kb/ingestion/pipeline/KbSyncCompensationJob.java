package com.aidemo.api.kb.ingestion.pipeline;

import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 四库一致性定时补偿任务：扫描 FAILED 或长时间卡在 SYNCING 的文档并自动重试（最多 3 次）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class KbSyncCompensationJob {

    public static final int MAX_RETRIES = 3;
    public static final int STALE_SYNCING_MINUTES = 15;
    private static final int BATCH_LIMIT = 20;

    private final KbDocumentMapper documentMapper;
    private final KbIngestionOrchestrator orchestrator;

    @Scheduled(fixedDelayString = "${kb.ingestion.compensation-interval-ms:60000}")
    public void compensate() {
        List<KbDocument> candidates = documentMapper.selectPendingCompensation(
                MAX_RETRIES, STALE_SYNCING_MINUTES, BATCH_LIMIT);
        if (candidates == null || candidates.isEmpty()) {
            return;
        }
        for (KbDocument doc : candidates) {
            int nextRetry = (doc.getRetryCount() != null ? doc.getRetryCount() : 0) + 1;
            doc.setRetryCount(nextRetry);
            try {
                log.info("四库同步补偿重试({}/{}): tenantId={}, docId={}",
                        nextRetry, MAX_RETRIES, doc.getTenantId(), doc.getId());
                orchestrator.ingestApprovedDocument(doc.getTenantId(), doc.getId(),
                        doc.getUpdatedBy() != null ? doc.getUpdatedBy() : 0L);
            } catch (Exception ex) {
                String msg = ex.getMessage() != null && ex.getMessage().length() > 900
                        ? ex.getMessage().substring(0, 900) : ex.getMessage();
                documentMapper.updateSyncError(doc.getTenantId(), doc.getId(), "FAILED", nextRetry, msg);
                if (nextRetry >= MAX_RETRIES) {
                    log.error("[ALERT] 文档四库同步重试已达上限({}次)，需人工介入: tenantId={}, docId={}, err={}",
                            MAX_RETRIES, doc.getTenantId(), doc.getId(), msg);
                }
            }
        }
    }
}
