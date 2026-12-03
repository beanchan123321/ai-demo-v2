package com.aidemo.api.kb.ingestion.pipeline;

import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.base.service.KbDocumentService;
import com.aidemo.api.kb.ingestion.store.EsStoreWriter;
import com.aidemo.api.kb.ingestion.store.GraphStoreWriter;
import com.aidemo.api.kb.ingestion.store.VectorStoreWriter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 四库一致性定时补偿任务：扫描 FAILED 或长时间卡在 SYNCING 的文档并自动重试（最多 3 次），
 * 并兜底扫描已到期的现行文档执行 EXPIRED 归档与索引清理。
 */
@Slf4j
@Component
public class KbSyncCompensationJob {

    public static final int MAX_RETRIES = 3;
    public static final int STALE_SYNCING_MINUTES = 15;
    private static final int BATCH_LIMIT = 20;
    /** 异常信息截断长度（与 KbIngestionOrchestrator 落库口径一致） */
    private static final int ERR_MSG_MAX_LEN = 900;

    private final KbDocumentMapper documentMapper;
    private final KbIngestionOrchestrator orchestrator;
    private KbDocumentService documentService;
    private VectorStoreWriter vectorStoreWriter;
    private EsStoreWriter esStoreWriter;
    private GraphStoreWriter graphStoreWriter;

    public KbSyncCompensationJob(KbDocumentMapper documentMapper, KbIngestionOrchestrator orchestrator) {
        this.documentMapper = documentMapper;
        this.orchestrator = orchestrator;
    }

    @Autowired(required = false)
    public void setDocumentService(KbDocumentService documentService) {
        this.documentService = documentService;
    }

    @Autowired(required = false)
    public void setVectorStoreWriter(VectorStoreWriter vectorStoreWriter) {
        this.vectorStoreWriter = vectorStoreWriter;
    }

    @Autowired(required = false)
    public void setEsStoreWriter(EsStoreWriter esStoreWriter) {
        this.esStoreWriter = esStoreWriter;
    }

    @Autowired(required = false)
    public void setGraphStoreWriter(GraphStoreWriter graphStoreWriter) {
        this.graphStoreWriter = graphStoreWriter;
    }

    @Scheduled(fixedDelayString = "${kb.ingestion.compensation-interval-ms:60000}")
    public void compensate() {
        archiveExpiredDocuments();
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
                String msg = truncateErrMsg(ex.getMessage());
                documentMapper.updateSyncError(doc.getTenantId(), doc.getId(), "FAILED", nextRetry, msg);
                if (nextRetry >= MAX_RETRIES) {
                    log.error("[ALERT] 文档四库同步重试已达上限({}次)，需人工介入: tenantId={}, docId={}, err={}",
                            MAX_RETRIES, doc.getTenantId(), doc.getId(), msg);
                }
            }
        }
    }

    /** 扫描已到期的 ACTIVE 文档并下线清理索引。 */
    public void archiveExpiredDocuments() {
        if (documentService == null) {
            return;
        }
        List<KbDocument> expired = documentMapper.selectExpiredActiveDocs(BATCH_LIMIT);
        if (expired == null || expired.isEmpty()) {
            return;
        }
        for (KbDocument doc : expired) {
            try {
                log.info("文档已过有效期，自动归档并清理索引: tenantId={}, docId={}", doc.getTenantId(), doc.getId());
                documentService.expireDocument(doc.getTenantId(), doc.getId(), 0L);
            } catch (Exception ex) {
                log.warn("自动归档过期文档失败: docId={}, err={}", doc.getId(), ex.getMessage());
            }
        }
    }

    /**
     * 四库定期对账与孤儿切片清理：
     * 1. 清理已软删或 DEPRECATED/ARCHIVED/EXPIRED 但 sync_status 仍为 SYNCED 的残留索引；
     * 2. 对账 Milvus/ES 中的 doc_id 与 MySQL 有效文档差集，自动清理孤儿切片。
     */
    @Scheduled(fixedDelayString = "${kb.ingestion.reconcile-interval-ms:300000}")
    public int reconcileGhostData() {
        int cleanedCount = 0;
        List<KbDocument> ghosts = documentMapper.selectGhostDocsForReconcile(BATCH_LIMIT);
        Set<Long> tenantIds = new LinkedHashSet<>();
        if (ghosts != null) {
            for (KbDocument ghost : ghosts) {
                if (ghost.getTenantId() != null) {
                    tenantIds.add(ghost.getTenantId());
                    cleanupOrphanDoc(ghost.getTenantId(), ghost.getId());
                    documentMapper.updateSyncStatus(ghost.getTenantId(), ghost.getId(), "NONE");
                    cleanedCount++;
                }
            }
        }
        for (Long tenantId : tenantIds) {
            cleanedCount += reconcileTenantOrphans(tenantId);
        }
        return cleanedCount;
    }

    /** 按租户比对外部库(Milvus/ES)与 MySQL 有效文档差集并清理孤儿切片。 */
    public int reconcileTenantOrphans(long tenantId) {
        List<Long> activeIds = documentMapper.selectAllActiveDocIdsByTenant(tenantId);
        Set<Long> activeSet = activeIds != null ? new HashSet<>(activeIds) : Set.of();

        Set<Long> externalDocIds = new LinkedHashSet<>();
        if (vectorStoreWriter != null) {
            externalDocIds.addAll(vectorStoreWriter.listIndexedDocIds(tenantId, 2000));
        }
        if (esStoreWriter != null) {
            externalDocIds.addAll(esStoreWriter.listIndexedDocIds(tenantId, 2000));
        }

        int cleaned = 0;
        for (Long docId : externalDocIds) {
            if (docId != null && !activeSet.contains(docId)) {
                log.warn("[RECONCILE] 发现孤儿/幽灵文档切片，执行四库清理: tenantId={}, docId={}", tenantId, docId);
                cleanupOrphanDoc(tenantId, docId);
                cleaned++;
            }
        }
        return cleaned;
    }

    private void cleanupOrphanDoc(long tenantId, long docId) {
        try {
            if (vectorStoreWriter != null) {
                vectorStoreWriter.deleteByDoc(tenantId, docId);
            }
            if (esStoreWriter != null) {
                esStoreWriter.deleteByDoc(tenantId, docId);
            }
            if (graphStoreWriter != null) {
                graphStoreWriter.deleteByDoc(tenantId, docId);
            }
        } catch (Exception ex) {
            log.warn("四库对账清理幽灵文档异常: tenantId={}, docId={}, err={}", tenantId, docId, ex.getMessage());
        }
    }

    /** 异常信息截断（S3776 条件收敛，语义不变） */
    private static String truncateErrMsg(String raw) {
        if (raw != null && raw.length() > ERR_MSG_MAX_LEN) {
            return raw.substring(0, ERR_MSG_MAX_LEN);
        }
        return raw;
    }
}
