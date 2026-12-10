package com.aidemo.api.kb.ingestion.pipeline;

import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.entity.KbChunk;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.entity.KbWikiPage;
import com.aidemo.api.kb.base.mapper.KbBaseMapper;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.base.mapper.KbWikiPageMapper;
import com.aidemo.api.kb.ingestion.clean.VariantScopeExtractor;
import com.aidemo.api.kb.ingestion.store.EsStoreWriter;
import com.aidemo.api.kb.ingestion.store.WikiEsWriter;
import com.aidemo.api.kb.retrieval.cache.KbSemanticCacheService;
import com.aidemo.api.kb.common.org.PermissionBucketUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Step 5 存量数据回填、快通道安全重刷与 ES 别名蓝绿切流闭环服务。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KbGovernanceClosureService {

    private static final int DEFAULT_BATCH_SIZE = 100;
    private static final int MIN_BATCH_SIZE = 10;
    private static final int MAX_BATCH_SIZE = 500;
    private static final int SAMPLE_LIMIT = 20;

    private final KbDocumentMapper documentMapper;
    private final KbBaseMapper kbBaseMapper;
    private final KbChunkMapper chunkMapper;
    private final KbWikiPageMapper wikiPageMapper;
    private final EsStoreWriter esStoreWriter;
    private final WikiEsWriter wikiEsWriter;

    private KbDualLaneDispatcher dualLaneDispatcher;
    private KbSemanticCacheService semanticCacheService;

    @Autowired(required = false)
    public void setDualLaneDispatcher(KbDualLaneDispatcher dualLaneDispatcher) {
        this.dualLaneDispatcher = dualLaneDispatcher;
    }

    @Autowired(required = false)
    public void setSemanticCacheService(KbSemanticCacheService semanticCacheService) {
        this.semanticCacheService = semanticCacheService;
    }

    public record BackfillSample(long docId, String topicKey, String scopeKey, String aclMode, String permBucketHash) {}

    public record BackfillResult(
            boolean dryRun,
            int scanned,
            int updated,
            long lastId,
            List<BackfillSample> samples
    ) {}

    public record FastLaneReindexResult(
            boolean dryRun,
            int scannedDocs,
            int reindexedDocs,
            int reindexedChunks,
            int enqueuedFastTasks,
            int reindexedWikis,
            boolean slowLaneSkipped,
            boolean cacheInvalidated,
            long lastDocId
    ) {}

    /**
     * 游标分页回填存量 ACTIVE 文档的 topic_key / scope_key 与 acl_mode / visible_roles / org_scope / perm_bucket_hash。
     */
    public BackfillResult backfillMetadata(Long tenantId, Long kbId, boolean dryRun, Integer batchSize) {
        int safeBatch = clampBatchSize(batchSize);
        long afterId = 0L;
        int scanned = 0;
        int updated = 0;
        List<BackfillSample> samples = new ArrayList<>();
        Map<String, KbBase> baseCache = new HashMap<>();
        Set<Long> touchedTenants = new LinkedHashSet<>();
        Set<String> touchedKbs = new LinkedHashSet<>();

        while (true) {
            List<KbDocument> page = documentMapper.selectActiveDocsPageForBackfill(tenantId, kbId, afterId, safeBatch);
            if (page == null || page.isEmpty()) {
                break;
            }
            for (KbDocument doc : page) {
                scanned++;
                afterId = Math.max(afterId, doc.getId());
                BackfillFields fields = computeBackfillFields(doc, baseCache);
                if (!hasMetadataDiff(doc, fields)) {
                    continue;
                }
                updated++;
                if (samples.size() < SAMPLE_LIMIT) {
                    samples.add(new BackfillSample(
                            doc.getId(), fields.topicKey(), fields.scopeKey(), fields.aclMode(), fields.permBucketHash()));
                }
                if (!dryRun) {
                    documentMapper.updateBackfillMetadata(
                            doc.getTenantId(), doc.getId(),
                            fields.topicKey(), fields.scopeKey(),
                            fields.aclMode(), fields.visibleRoles(),
                            fields.orgScope(), fields.permBucketHash());
                    touchedTenants.add(doc.getTenantId());
                    touchedKbs.add(doc.getTenantId() + ":" + doc.getKbId());
                }
            }
            if (page.size() < safeBatch) {
                break;
            }
        }

        if (!dryRun && updated > 0) {
            invalidateCaches(touchedTenants, touchedKbs);
        }
        log.info("存量元数据回填完成: tenantId={}, kbId={}, dryRun={}, scanned={}, updated={}",
                tenantId, kbId, dryRun, scanned, updated);
        return new BackfillResult(dryRun, scanned, updated, afterId, samples);
    }

    /**
     * 快通道安全重刷：仅重刷快通道切片/ES 索引（可选同步 ACTIVE Wiki 到 ES），严禁触发慢通道图谱与 Wiki LLM 合成。
     */
    public FastLaneReindexResult reindexFastLane(Long tenantId,
                                                 Long kbId,
                                                 boolean dryRun,
                                                 boolean includeWikiEsReindex,
                                                 String targetChunkIndex,
                                                 String targetWikiIndex,
                                                 Integer batchSize,
                                                 boolean useAsyncQueue,
                                                 long operatorId) {
        int safeBatch = clampBatchSize(batchSize);
        long afterId = 0L;
        int scannedDocs = 0;
        int reindexedDocs = 0;
        int reindexedChunks = 0;
        int enqueuedFastTasks = 0;
        int reindexedWikis = 0;
        Map<String, KbBase> baseCache = new HashMap<>();
        Set<Long> touchedTenants = new LinkedHashSet<>();
        Set<String> touchedKbs = new LinkedHashSet<>();

        if (!dryRun && !useAsyncQueue && StringUtils.hasText(targetChunkIndex)) {
            esStoreWriter.ensureChunkIndex(targetChunkIndex.trim());
        }

        while (true) {
            List<KbDocument> page = documentMapper.selectApprovedActiveDocsPage(tenantId, kbId, afterId, safeBatch);
            if (page == null || page.isEmpty()) {
                break;
            }
            for (KbDocument doc : page) {
                scannedDocs++;
                afterId = Math.max(afterId, doc.getId());
                if (dryRun) {
                    continue;
                }
                touchedTenants.add(doc.getTenantId());
                touchedKbs.add(doc.getTenantId() + ":" + doc.getKbId());
                if (useAsyncQueue && dualLaneDispatcher != null) {
                    int docVer = doc.getDocVersion() != null ? doc.getDocVersion() : 1;
                    dualLaneDispatcher.dispatchFastLaneOnly(doc.getTenantId(), doc.getId(), docVer, operatorId);
                    enqueuedFastTasks++;
                    reindexedDocs++;
                } else {
                    int written = reindexDocChunksToEs(doc, targetChunkIndex, baseCache);
                    reindexedChunks += written;
                    reindexedDocs++;
                }
            }
            if (page.size() < safeBatch) {
                break;
            }
        }

        if (!dryRun && includeWikiEsReindex) {
            reindexedWikis = reindexActiveWikisToEs(
                    tenantId, kbId, targetWikiIndex, safeBatch, touchedTenants, touchedKbs);
        }

        boolean cacheInvalidated = false;
        if (!dryRun) {
            if (!useAsyncQueue && reindexedDocs > 0) {
                esStoreWriter.refreshIndex(targetChunkIndex);
            }
            if (includeWikiEsReindex && reindexedWikis > 0) {
                wikiEsWriter.refreshIndex(targetWikiIndex);
            }
            cacheInvalidated = invalidateCaches(touchedTenants, touchedKbs);
        }

        log.info("快通道安全重刷完成: tenantId={}, kbId={}, dryRun={}, scanned={}, reindexedDocs={}, chunks={}, wikis={}",
                tenantId, kbId, dryRun, scannedDocs, reindexedDocs, reindexedChunks, reindexedWikis);
        return new FastLaneReindexResult(
                dryRun, scannedDocs, reindexedDocs, reindexedChunks,
                enqueuedFastTasks, reindexedWikis, true, cacheInvalidated, afterId);
    }

    public void switchEsAlias(String aliasName, String newPhysicalIndex, boolean wikiIndex) {
        if (wikiIndex) {
            wikiEsWriter.switchAlias(aliasName, newPhysicalIndex);
        } else {
            esStoreWriter.switchAlias(aliasName, newPhysicalIndex);
        }
    }

    private int reindexDocChunksToEs(KbDocument doc, String targetChunkIndex, Map<String, KbBase> baseCache) {
        List<KbChunk> chunks = chunkMapper.selectByDoc(doc.getTenantId(), doc.getId());
        if (chunks == null || chunks.isEmpty()) {
            return 0;
        }
        KbBase base = resolveBase(doc.getTenantId(), doc.getKbId(), baseCache);
        String aclRoles = base != null && StringUtils.hasText(base.getAclRoles()) ? base.getAclRoles().trim() : "ALL";
        String orgScope = resolveOrgScope(doc);
        String visibleRoles = StringUtils.hasText(doc.getVisibleRoles()) ? doc.getVisibleRoles().trim() : aclRoles;
        String aclMode = resolveAclMode(doc);
        String permBucketHash = StringUtils.hasText(doc.getPermBucketHash())
                ? doc.getPermBucketHash().trim()
                : PermissionBucketUtil.computeBucketHash(doc.getTenantId(), orgScope, visibleRoles);
        long categoryId = doc.getCategoryId() != null ? doc.getCategoryId() : 0L;
        int docVersion = doc.getDocVersion() != null ? doc.getDocVersion() : 1;
        String effectiveDate = doc.getEffectiveDate() != null ? doc.getEffectiveDate().toString() : "";
        String docStatus = StringUtils.hasText(doc.getDocStatus()) ? doc.getDocStatus() : "ACTIVE";
        double authorityScore = doc.getAuthorityScore() != null ? doc.getAuthorityScore() : 1.0;
        String modelVersion = StringUtils.hasText(doc.getEmbeddingModelVersion()) ? doc.getEmbeddingModelVersion() : "v1";

        List<EsStoreWriter.EsChunkDoc> esDocs = new ArrayList<>(chunks.size());
        for (KbChunk chunk : chunks) {
            esDocs.add(new EsStoreWriter.EsChunkDoc(
                    chunk.getId(),
                    doc.getId(),
                    doc.getKbId(),
                    categoryId,
                    doc.getTenantId(),
                    aclRoles,
                    nullToEmpty(doc.getTitle()),
                    nullToEmpty(chunk.getContent()),
                    nullToEmpty(chunk.getWindowContent()),
                    nullToEmpty(doc.getTags()),
                    nullToEmpty(doc.getBizEntity()),
                    docVersion,
                    effectiveDate,
                    docStatus,
                    orgScope,
                    visibleRoles,
                    authorityScore,
                    modelVersion,
                    nullToEmpty(chunk.getSectionPath()),
                    nullToEmpty(doc.getTopicKey()),
                    nullToEmpty(doc.getScopeKey()),
                    aclMode,
                    "",
                    permBucketHash));
        }
        esStoreWriter.indexChunksToIndex(targetChunkIndex, esDocs, EsStoreWriter.RefreshPolicy.FALSE);
        return esDocs.size();
    }

    private int reindexActiveWikisToEs(Long tenantId,
                                       Long kbId,
                                       String targetWikiIndex,
                                       int safeBatch,
                                       Set<Long> touchedTenants,
                                       Set<String> touchedKbs) {
        if (StringUtils.hasText(targetWikiIndex)) {
            wikiEsWriter.ensureWikiIndex(targetWikiIndex.trim());
        }
        long afterId = 0L;
        int count = 0;
        while (true) {
            List<KbWikiPage> pages = wikiPageMapper.selectActiveWikisPage(tenantId, kbId, afterId, safeBatch);
            if (pages == null || pages.isEmpty()) {
                break;
            }
            for (KbWikiPage page : pages) {
                afterId = Math.max(afterId, page.getId());
                wikiEsWriter.indexWikiPageToIndex(targetWikiIndex, page);
                touchedTenants.add(page.getTenantId());
                touchedKbs.add(page.getTenantId() + ":" + page.getKbId());
                count++;
            }
            if (pages.size() < safeBatch) {
                break;
            }
        }
        return count;
    }

    private boolean invalidateCaches(Set<Long> touchedTenants, Set<String> touchedKbs) {
        if (semanticCacheService == null) {
            return false;
        }
        for (Long tId : touchedTenants) {
            semanticCacheService.evictByTenant(tId);
        }
        for (String key : touchedKbs) {
            String[] parts = key.split(":");
            if (parts.length == 2) {
                semanticCacheService.evictByKb(Long.parseLong(parts[0]), Long.parseLong(parts[1]));
            }
        }
        return !touchedTenants.isEmpty() || !touchedKbs.isEmpty();
    }

    private BackfillFields computeBackfillFields(KbDocument doc, Map<String, KbBase> baseCache) {
        VariantScopeExtractor.TopicScope ts = VariantScopeExtractor.extract(doc, doc.getContentText());
        String topicKey = StringUtils.hasText(ts.topicKey()) ? ts.topicKey().trim() : null;
        String scopeKey = StringUtils.hasText(ts.scopeKey()) ? ts.scopeKey().trim() : null;
        String aclMode = resolveAclMode(doc);
        String orgScope = resolveOrgScope(doc);
        KbBase base = resolveBase(doc.getTenantId(), doc.getKbId(), baseCache);
        String baseRoles = base != null && StringUtils.hasText(base.getAclRoles()) ? base.getAclRoles().trim() : "ALL";
        String visibleRoles = StringUtils.hasText(doc.getVisibleRoles()) ? doc.getVisibleRoles().trim() : baseRoles;
        String permBucketHash = PermissionBucketUtil.computeBucketHash(doc.getTenantId(), orgScope, visibleRoles);
        return new BackfillFields(topicKey, scopeKey, aclMode, visibleRoles, orgScope, permBucketHash);
    }

    private static boolean hasMetadataDiff(KbDocument doc, BackfillFields f) {
        return !Objects.equals(emptyToNull(doc.getTopicKey()), f.topicKey())
                || !Objects.equals(emptyToNull(doc.getScopeKey()), f.scopeKey())
                || !Objects.equals(emptyToNull(doc.getAclMode()), f.aclMode())
                || !Objects.equals(emptyToNull(doc.getVisibleRoles()), f.visibleRoles())
                || !Objects.equals(emptyToNull(doc.getOrgScope()), emptyToNull(f.orgScope()))
                || !Objects.equals(emptyToNull(doc.getPermBucketHash()), f.permBucketHash());
    }

    private KbBase resolveBase(long tenantId, long kbId, Map<String, KbBase> cache) {
        return cache.computeIfAbsent(tenantId + ":" + kbId, k -> kbBaseMapper.selectById(tenantId, kbId));
    }

    private static String resolveAclMode(KbDocument doc) {
        if (StringUtils.hasText(doc.getAclMode())) {
            return doc.getAclMode().trim();
        }
        return "SELECTED_DEPTS".equalsIgnoreCase(doc.getShareType()) ? "CUSTOM" : "SPACE_INHERIT";
    }

    private static String resolveOrgScope(KbDocument doc) {
        if (StringUtils.hasText(doc.getOrgScope())) {
            return doc.getOrgScope().trim();
        }
        Set<String> depts = new LinkedHashSet<>();
        if (doc.getDeptId() != null && doc.getDeptId() > 0) {
            depts.add(String.valueOf(doc.getDeptId()));
        }
        if ("SELECTED_DEPTS".equalsIgnoreCase(doc.getShareType()) && StringUtils.hasText(doc.getAclDeptIds())) {
            for (String part : doc.getAclDeptIds().split(",")) {
                if (StringUtils.hasText(part)) {
                    depts.add(part.trim());
                }
            }
        }
        return String.join(",", depts);
    }

    private static int clampBatchSize(Integer batchSize) {
        if (batchSize == null) {
            return DEFAULT_BATCH_SIZE;
        }
        return Math.clamp(batchSize, MIN_BATCH_SIZE, MAX_BATCH_SIZE);
    }

    private static String emptyToNull(String s) {
        return StringUtils.hasText(s) ? s.trim() : null;
    }

    private static String nullToEmpty(String s) {
        return s != null ? s : "";
    }

    private record BackfillFields(
            String topicKey,
            String scopeKey,
            String aclMode,
            String visibleRoles,
            String orgScope,
            String permBucketHash
    ) {}
}
