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

    public static final int MAX_RETRIES = 5;
    public static final int STALE_SYNCING_MINUTES = 15;
    private static final int BATCH_LIMIT = 20;
    private static final int ORPHAN_PAGE_SIZE = 500;
    /** 异常信息截断长度（与 KbIngestionOrchestrator 落库口径一致） */
    private static final int ERR_MSG_MAX_LEN = 900;

    private final KbDocumentMapper documentMapper;
    private final KbIngestionOrchestrator orchestrator;
    private KbDualLaneDispatcher dualLaneDispatcher;
    private KbDocumentService documentService;
    private VectorStoreWriter vectorStoreWriter;
    private EsStoreWriter esStoreWriter;
    private GraphStoreWriter graphStoreWriter;

    public KbSyncCompensationJob(KbDocumentMapper documentMapper, KbIngestionOrchestrator orchestrator) {
        this.documentMapper = documentMapper;
        this.orchestrator = orchestrator;
    }

    @Autowired(required = false)
    public void setDualLaneDispatcher(KbDualLaneDispatcher dualLaneDispatcher) {
        this.dualLaneDispatcher = dualLaneDispatcher;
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
        if (dualLaneDispatcher != null) {
            dualLaneDispatcher.recoverExpiredLeases();
        }
        archiveExpiredDocuments();
        List<KbDocument> candidates = documentMapper.selectPendingCompensation(
                MAX_RETRIES, STALE_SYNCING_MINUTES, BATCH_LIMIT);
        if (candidates == null || candidates.isEmpty()) {
            return;
        }
        for (KbDocument doc : candidates) {
            int ver = doc.getDocVersion() != null ? doc.getDocVersion() : 1;
            long op = doc.getUpdatedBy() != null ? doc.getUpdatedBy() : 0L;
            if (dualLaneDispatcher != null) {
                try {
                    dualLaneDispatcher.compensateFastDoc(doc.getTenantId(), doc.getId(), ver, op);
                } catch (Exception ex) {
                    String msg = truncateErrMsg(ex.getMessage());
                    int nextRetry = (doc.getRetryCount() != null ? doc.getRetryCount() : 0) + 1;
                    documentMapper.updateSyncError(doc.getTenantId(), doc.getId(), "FAILED", nextRetry, msg);
                    log.warn("快通道补偿分发异常: tenantId={}, docId={}, err={}", doc.getTenantId(), doc.getId(), msg);
                }
                continue;
            }
            int nextRetry = (doc.getRetryCount() != null ? doc.getRetryCount() : 0) + 1;
            doc.setRetryCount(nextRetry);
            try {
                log.info("快通道兜底同步重试({}/{}): tenantId={}, docId={}",
                        nextRetry, MAX_RETRIES, doc.getTenantId(), doc.getId());
                orchestrator.ingestFastIndex(doc.getTenantId(), doc.getId(), op);
            } catch (Exception ex) {
                String msg = truncateErrMsg(ex.getMessage());
                documentMapper.updateSyncError(doc.getTenantId(), doc.getId(), "FAILED", nextRetry, msg);
                if (nextRetry >= MAX_RETRIES) {
                    log.error("[ALERT] 文档快通道同步重试已达上限({}次)，需人工介入: tenantId={}, docId={}, err={}",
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

    /** 按租户游标分页比对外部库(Milvus/ES)与 MySQL 有效文档差集并完整清理孤儿切片（无 2000 上限）。 */
    public int reconcileTenantOrphans(long tenantId) {
        Set<Long> activeSet = loadAllActiveDocIds(tenantId);

        Set<Long> externalDocIds = new LinkedHashSet<>();
        if (vectorStoreWriter != null) {
            long cursor = 0L;
            while (true) {
                VectorStoreWriter.DocIdPage page = vectorStoreWriter.listIndexedDocIdsPage(tenantId, cursor, ORPHAN_PAGE_SIZE);
                if (page == null) {
                    break;
                }
                if (page.docIds() != null) {
                    externalDocIds.addAll(page.docIds());
                }
                if (!page.hasMore() || page.nextCursor() <= cursor) {
                    break;
                }
                cursor = page.nextCursor();
            }
        }
        if (esStoreWriter != null) {
            long cursor = 0L;
            while (true) {
                VectorStoreWriter.DocIdPage page = esStoreWriter.listIndexedDocIdsPage(tenantId, cursor, ORPHAN_PAGE_SIZE);
                if (page == null) {
                    break;
                }
                if (page.docIds() != null) {
                    externalDocIds.addAll(page.docIds());
                }
                if (!page.hasMore() || page.nextCursor() <= cursor) {
                    break;
                }
                cursor = page.nextCursor();
            }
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

    private Set<Long> loadAllActiveDocIds(long tenantId) {
        Set<Long> activeSet = new HashSet<>();
        long afterId = 0L;
        boolean pagedAny = false;
        while (true) {
            List<Long> page = documentMapper.selectActiveDocIdsPage(tenantId, afterId, ORPHAN_PAGE_SIZE);
            if (page == null || page.isEmpty()) {
                break;
            }
            pagedAny = true;
            activeSet.addAll(page);
            long last = page.getLast();
            if (page.size() < ORPHAN_PAGE_SIZE || last <= afterId) {
                break;
            }
            afterId = last;
        }
        if (!pagedAny) {
            List<Long> activeIds = documentMapper.selectAllActiveDocIdsByTenant(tenantId);
            if (activeIds != null) {
                activeSet.addAll(activeIds);
            }
        }
        return activeSet;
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
