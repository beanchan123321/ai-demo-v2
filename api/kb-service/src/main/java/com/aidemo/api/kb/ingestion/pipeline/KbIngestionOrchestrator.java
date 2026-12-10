package com.aidemo.api.kb.ingestion.pipeline;

import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.entity.KbChunk;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbBaseMapper;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.common.concurrent.ContextAwareExecutors;
import com.aidemo.api.kb.common.event.KbIngestionCompletedEvent;
import com.aidemo.api.kb.common.org.PermissionBucketUtil;
import com.aidemo.api.kb.common.util.AiResultJsonCleaner;
import com.aidemo.api.kb.ingestion.chunk.ContextualTextBuilder;
import com.aidemo.api.kb.ingestion.chunk.MarkdownStructureChunker;
import com.aidemo.api.kb.ingestion.chunk.WindowTextChunker;
import com.aidemo.api.kb.ingestion.clean.ContentDensityEvaluator;
import com.aidemo.api.kb.ingestion.clean.DocumentCleaningChain;
import com.aidemo.api.kb.ingestion.clean.VariantScopeExtractor;
import com.aidemo.api.kb.ingestion.client.AiGatewayClient;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.api.kb.ingestion.graph.GraphExtractResult;
import com.aidemo.api.kb.ingestion.graph.OntologySchemaBuilder;
import com.aidemo.api.kb.ingestion.parser.DocumentParserRouter;
import com.aidemo.api.kb.ingestion.parser.ParseContext;
import com.aidemo.api.kb.ingestion.parser.ParsedDocument;
import com.aidemo.api.kb.ingestion.store.EsStoreWriter;
import com.aidemo.api.kb.ingestion.store.GraphStoreWriter;
import com.aidemo.api.kb.ingestion.store.VectorStoreWriter;
import com.aidemo.common.id.SnowflakeIdGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * kb-service Phase 1 四库写入编排器（Small-to-Big + 3块合并抽图谱省Token）：
 * MySQL (SYNCING->SYNCED/FAILED) + Milvus + Elasticsearch + Neo4j。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KbIngestionOrchestrator {

    private static final String BIZ_SCENE_EMBED = "kb-chunk-embed";
    private static final String BIZ_SCENE_KG = "kb-kg-extract";
    // Sonar S1192：同步状态提取常量
    private static final String STATUS_SYNCED = "SYNCED";
    private static final String STATUS_INDEXED = "INDEXED";
    private static final String STATUS_SYNCING = "SYNCING";

    private final KbDocumentMapper documentMapper;
    private final KbBaseMapper kbBaseMapper;
    private final KbChunkMapper chunkMapper;
    private final WindowTextChunker chunker;
    private final AiGatewayClient aiGatewayClient;
    private final OntologySchemaBuilder ontologySchemaBuilder;
    private final VectorStoreWriter vectorStoreWriter;
    private final EsStoreWriter esStoreWriter;
    private final GraphStoreWriter graphStoreWriter;
    private final IngestionProperties properties;
    private final SnowflakeIdGenerator idGenerator;
    private final ObjectMapper objectMapper;
    @Autowired(required = false)
    private ApplicationEventPublisher eventPublisher;
    @Autowired(required = false)
    private DocumentCleaningChain cleaningChain = new DocumentCleaningChain();
    @Autowired(required = false)
    private DocumentParserRouter parserRouter;
    @Autowired(required = false)
    private MarkdownStructureChunker markdownStructureChunker;
    @Autowired(required = false)
    private WikiSynthesizerService wikiSynthesizerService;
    @Autowired(required = false)
    private com.aidemo.api.kb.retrieval.cache.KbSemanticCacheService semanticCacheService;

    private static final int MYSQL_CHUNK_BATCH_SIZE = 200;

    /** 快通道：仅执行 300 字切片 + ±300 窗口 + Embedding + Milvus/ES 写入，秒级达到 INDEXED 可检索状态。 */
    public void ingestFastIndex(long tenantId, long docId, long operatorId) {
        ingestFastIndex(tenantId, docId, operatorId, null);
    }

    /** 快通道（带预期 docVersion 栅栏与零黑洞双版本切换）。 */
    public void ingestFastIndex(long tenantId, long docId, long operatorId, Integer expectedDocVersion) {
        KbDocument doc = documentMapper.selectById(tenantId, docId);
        if (doc == null) {
            log.warn("快通道文档不存在或已删除: tenantId={}, docId={}", tenantId, docId);
            return;
        }
        int currentVersion = effectiveDocVersion(doc);
        if (expectedDocVersion != null && expectedDocVersion.intValue() != currentVersion) {
            log.info("快通道版本栅栏命中，跳过过期任务: tenantId={}, docId={}, expectedVersion={}, currentVersion={}",
                    tenantId, docId, expectedDocVersion, currentVersion);
            return;
        }
        int targetVersion = expectedDocVersion != null ? expectedDocVersion : currentVersion;
        String rawText = resolveRawText(tenantId, docId, doc, null);
        if (!updateSyncStatusWithFence(tenantId, docId, STATUS_SYNCING, expectedDocVersion)) {
            log.info("快通道状态流转版本栅栏命中，跳过过期任务: tenantId={}, docId={}, expectedVersion={}",
                    tenantId, docId, expectedDocVersion);
            return;
        }
        try {
            if (!StringUtils.hasText(rawText)) {
                vectorStoreWriter.deleteByDoc(tenantId, docId);
                esStoreWriter.deleteByDoc(tenantId, docId);
                updateSyncErrorWithFence(tenantId, docId, STATUS_INDEXED, 0, null, expectedDocVersion);
                return;
            }
            String normalizedText = cleanText(rawText);
            if (!StringUtils.hasText(normalizedText)) {
                vectorStoreWriter.deleteByDoc(tenantId, docId);
                esStoreWriter.deleteByDoc(tenantId, docId);
                updateSyncErrorWithFence(tenantId, docId, STATUS_INDEXED, 0, null, expectedDocVersion);
                return;
            }
            DocumentCleaningChain chain = cleaningChain != null ? cleaningChain : new DocumentCleaningChain();
            long simhash = chain.computeSimHash(normalizedText);
            ContentDensityEvaluator.DensityResult density = chain.evaluateContentDensity(doc.getTitle(), normalizedText);
            doc.setSimhash(simhash != 0L ? simhash : null);
            doc.setContentDensity(density.level().name());
            documentMapper.updateSimHashAndDensity(tenantId, docId, doc.getSimhash(), doc.getContentDensity());
            ensureTopicAndScope(doc, normalizedText);

            if (!density.skipGraphAndWiki() && isMostlyForeignLanguage(normalizedText)) {
                String summaryZh = generateForeignSummaryZh(tenantId, doc.getTitle(), normalizedText);
                if (StringUtils.hasText(summaryZh)) {
                    doc.setSummaryZh(summaryZh);
                    documentMapper.updateSummaryZh(tenantId, docId, summaryZh);
                    normalizedText = "[中文摘要索引] " + summaryZh + "\n\n" + normalizedText;
                }
            }

            IngestionProperties.Ingestion cfg = properties.getIngestion();
            List<WindowTextChunker.ChunkSlice> slices = splitAndFilterChunks(normalizedText, doc.getTitle(), cfg);
            if (slices.isEmpty()) {
                chunkMapper.softDeleteByDoc(tenantId, docId, operatorId);
                vectorStoreWriter.deleteByDoc(tenantId, docId);
                esStoreWriter.deleteByDoc(tenantId, docId);
                updateSyncErrorWithFence(tenantId, docId, STATUS_INDEXED, 0, null, expectedDocVersion);
                return;
            }
            KbBase kbBase = kbBaseMapper.selectById(tenantId, doc.getKbId());
            String aclRoles = resolveAclRoles(kbBase);
            long categoryId = doc.getCategoryId() != null ? doc.getCategoryId() : 0L;
            String orgScope = resolveOrgScope(doc);
            if (!StringUtils.hasText(doc.getOrgScope())) {
                doc.setOrgScope(orgScope);
            }
            if (!StringUtils.hasText(doc.getVisibleRoles())) {
                doc.setVisibleRoles(aclRoles);
            }
            String bucketHash = PermissionBucketUtil.computeBucketHash(tenantId, doc.getOrgScope(), doc.getVisibleRoles());
            doc.setPermBucketHash(bucketHash);
            documentMapper.updatePermBucketHash(tenantId, docId, bucketHash);

            List<KbChunk> candidateChunks = buildChunks(tenantId, doc, slices, operatorId);
            List<float[]> vectors = embedChunkContents(tenantId, doc, candidateChunks);

            if (isVersionStale(tenantId, docId, expectedDocVersion)) {
                log.info("快通道写入前版本栅栏命中，放弃覆盖: tenantId={}, docId={}, expectedVersion={}",
                        tenantId, docId, expectedDocVersion);
                return;
            }
            chunkMapper.softDeleteByDoc(tenantId, docId, operatorId);
            List<KbChunk> savedChunks = persistBuiltChunks(candidateChunks);
            writeVectorStores(doc, savedChunks, vectors, aclRoles, categoryId);
            // 零黑洞替换：仅当新版 Milvus + ES 均写入成功后，才删除旧版本切片
            vectorStoreWriter.deleteByDocExceptVersion(tenantId, docId, targetVersion);
            esStoreWriter.deleteByDocExceptVersion(tenantId, docId, targetVersion);

            deprecatePreviousVersionsByBizEntity(doc, operatorId);
            updateSyncErrorWithFence(tenantId, docId, STATUS_INDEXED, 0, null, expectedDocVersion);
            if (semanticCacheService != null) {
                semanticCacheService.evictByTenant(tenantId);
            }
            log.info("快通道检索索引完成(INDEXED): tenantId={}, docId={}, version={}, chunks={}",
                    tenantId, docId, targetVersion, savedChunks.size());
        } catch (RuntimeException ex) {
            log.error("快通道检索索引失败: tenantId={}, docId={}, err={}", tenantId, docId, ex.getMessage(), ex);
            int retries = doc.getRetryCount() != null ? doc.getRetryCount() : 0;
            updateSyncErrorWithFence(tenantId, docId, "FAILED", retries + 1,
                    truncateErrorMessage(ex.getMessage()), expectedDocVersion);
            throw ex;
        }
    }

    /** 慢通道：独立执行 900 字 Neo4j 图谱抽取与 LLM Wiki 合成，异常绝不回滚快通道与审批态。 */
    public void ingestSlowSemantic(long tenantId, long docId, long operatorId) {
        ingestSlowSemantic(tenantId, docId, operatorId, null);
    }

    /** 慢通道（带预期 docVersion 栅栏，防过期慢任务覆写新版图谱/Wiki）。 */
    public void ingestSlowSemantic(long tenantId, long docId, long operatorId, Integer expectedDocVersion) {
        KbDocument doc = documentMapper.selectById(tenantId, docId);
        if (doc == null) {
            log.warn("慢通道文档不存在或已删除: tenantId={}, docId={}", tenantId, docId);
            return;
        }
        int currentVersion = effectiveDocVersion(doc);
        if (expectedDocVersion != null && expectedDocVersion.intValue() != currentVersion) {
            log.info("慢通道版本栅栏命中，跳过过期任务: tenantId={}, docId={}, expectedVersion={}, currentVersion={}",
                    tenantId, docId, expectedDocVersion, currentVersion);
            return;
        }
        if (!updateGraphStatusWithFence(tenantId, docId, "RUNNING", expectedDocVersion)) {
            log.info("慢通道图谱状态流转版本栅栏命中，跳过过期任务: tenantId={}, docId={}, expectedVersion={}",
                    tenantId, docId, expectedDocVersion);
            return;
        }
        int prevWikiRetry = doc.getWikiRetryCount() != null ? doc.getWikiRetryCount() : 0;
        if (!updateWikiStatusWithFence(tenantId, docId, "RUNNING", prevWikiRetry, null, expectedDocVersion)) {
            log.info("慢通道 Wiki 状态流转版本栅栏命中，跳过过期任务: tenantId={}, docId={}, expectedVersion={}",
                    tenantId, docId, expectedDocVersion);
            return;
        }

        List<KbChunk> savedChunks = chunkMapper.selectByDoc(tenantId, docId);
        if (savedChunks == null || savedChunks.isEmpty()) {
            updateGraphStatusWithFence(tenantId, docId, "SKIPPED", expectedDocVersion);
            updateWikiStatusWithFence(tenantId, docId, "SKIPPED", prevWikiRetry, null, expectedDocVersion);
            return;
        }
        String normalizedText = reconstructTextWithoutOverlap(savedChunks);
        DocumentCleaningChain chain = cleaningChain != null ? cleaningChain : new DocumentCleaningChain();
        ContentDensityEvaluator.DensityResult density = chain.evaluateContentDensity(doc.getTitle(), normalizedText);
        if (density.skipGraphAndWiki()) {
            updateGraphStatusWithFence(tenantId, docId, "SKIPPED", expectedDocVersion);
            updateWikiStatusWithFence(tenantId, docId, "SKIPPED", prevWikiRetry, null, expectedDocVersion);
            return;
        }

        List<String> entityIds = List.of();
        try {
            if (isVersionStale(tenantId, docId, expectedDocVersion)) {
                log.info("慢通道图谱写入前版本栅栏命中，中止写入: tenantId={}, docId={}, expectedVersion={}",
                        tenantId, docId, expectedDocVersion);
                return;
            }
            graphStoreWriter.deleteByDoc(tenantId, docId);
            IngestionProperties.Ingestion cfg = properties.getIngestion();
            List<WindowTextChunker.ChunkSlice> slices = savedChunks.stream()
                    .map(c -> {
                        int ws = c.getWindowStart() != null ? c.getWindowStart() : 0;
                        int we = c.getWindowEnd() != null ? c.getWindowEnd() : 0;
                        return new WindowTextChunker.ChunkSlice(c.getContent(), c.getWindowContent(), ws, we, ws, we);
                    })
                    .toList();
            entityIds = extractAndWriteGraph(tenantId, docId, normalizedText, slices, savedChunks, cfg.getKgMergeChunks());
            updateGraphStatusWithFence(tenantId, docId, "SYNCED", expectedDocVersion);
        } catch (RuntimeException ex) {
            log.warn("慢通道 Neo4j 图谱抽取失败（不回滚索引）: tenantId={}, docId={}, err={}", tenantId, docId, ex.getMessage());
            updateGraphStatusWithFence(tenantId, docId, "FAILED", expectedDocVersion);
        }

        try {
            if (isVersionStale(tenantId, docId, expectedDocVersion)) {
                log.info("慢通道 Wiki 合成前版本栅栏命中，中止写入: tenantId={}, docId={}, expectedVersion={}",
                        tenantId, docId, expectedDocVersion);
                return;
            }
            if (wikiSynthesizerService != null) {
                var page = wikiSynthesizerService.synthesizeAndSync(new KbIngestionCompletedEvent(
                        tenantId, doc.getKbId(), docId, doc.getTitle(), entityIds, operatorId, Instant.now(), false));
                String wikiStatus = (page != null && Boolean.TRUE.equals(page.getNeedReview()))
                        ? "DRAFT_CONFLICT" : "SYNCED";
                updateWikiStatusWithFence(tenantId, docId, wikiStatus, prevWikiRetry, null, expectedDocVersion);
            } else {
                updateWikiStatusWithFence(tenantId, docId, "SKIPPED", prevWikiRetry, null, expectedDocVersion);
            }
            if (semanticCacheService != null) {
                semanticCacheService.evictByTenant(tenantId);
            }
        } catch (RuntimeException ex) {
            log.warn("慢通道 LLM Wiki 合成失败（不回滚索引）: tenantId={}, docId={}, err={}", tenantId, docId, ex.getMessage());
            updateWikiStatusWithFence(tenantId, docId, "FAILED", prevWikiRetry + 1,
                    truncateErrorMessage(ex.getMessage()), expectedDocVersion);
            throw ex;
        }
    }

    private String resolveRawText(long tenantId, long docId, KbDocument doc, byte[] rawBytes) {
        if (rawBytes != null && rawBytes.length > 0 && parserRouter != null) {
            ParsedDocument parsed = parserRouter.parse(
                    rawBytes,
                    ParseContext.of(tenantId, doc.getFileUrl(), doc.getFileType(), doc.getTitle(), false));
            return parsed.markdownContent();
        }
        List<KbChunk> existingChunks = chunkMapper.selectByDoc(tenantId, docId);
        String rawText = reconstructTextWithoutOverlap(existingChunks);
        if (!StringUtils.hasText(rawText) && StringUtils.hasText(doc.getContentText())) {
            rawText = normalizeInlineContent(tenantId, doc);
        }
        return rawText;
    }

    public void ingestApprovedDocument(long tenantId, long docId, long operatorId) {
        ingestApprovedDocument(tenantId, docId, operatorId, null);
    }

    public void ingestApprovedDocument(long tenantId, long docId, long operatorId, byte[] rawBytes) {
        KbDocument doc = documentMapper.selectById(tenantId, docId);
        if (doc == null) {
            log.warn("文档不存在或已删除，跳过摄取: tenantId={}, docId={}", tenantId, docId);
            return;
        }
        String rawText;
        if (rawBytes != null && rawBytes.length > 0 && parserRouter != null) {
            ParsedDocument parsed = parserRouter.parse(
                    rawBytes,
                    ParseContext.of(tenantId, doc.getFileUrl(), doc.getFileType(), doc.getTitle(), false));
            rawText = parsed.markdownContent();
        } else {
            List<KbChunk> existingChunks = chunkMapper.selectByDoc(tenantId, docId);
            rawText = reconstructTextWithoutOverlap(existingChunks);
            if (!StringUtils.hasText(rawText) && StringUtils.hasText(doc.getContentText())) {
                rawText = normalizeInlineContent(tenantId, doc);
            }
        }
        ingestText(tenantId, doc, rawText, operatorId);
    }

    private String normalizeInlineContent(long tenantId, KbDocument doc) {
        String contentText = doc.getContentText();
        if (parserRouter != null && StringUtils.hasText(doc.getFileType())
                && ("csv".equalsIgnoreCase(doc.getFileType()) || "json".equalsIgnoreCase(doc.getFileType()))) {
            return parserRouter.parse(
                    contentText.getBytes(StandardCharsets.UTF_8),
                    ParseContext.of(tenantId, doc.getFileUrl(), doc.getFileType(), doc.getTitle(), false))
                    .markdownContent();
        }
        return contentText;
    }

    public void ingestText(long tenantId, KbDocument doc, String rawText, long operatorId) {
        long docId = doc.getId();
        documentMapper.updateSyncStatus(tenantId, docId, STATUS_SYNCING);
        try {
            if (!StringUtils.hasText(rawText)) {
                vectorStoreWriter.deleteByDoc(tenantId, docId);
                esStoreWriter.deleteByDoc(tenantId, docId);
                graphStoreWriter.deleteByDoc(tenantId, docId);
                markSyncedAndResetRetry(tenantId, docId, doc);
                return;
            }
            String normalizedText = cleanText(rawText);
            if (!StringUtils.hasText(normalizedText)) {
                vectorStoreWriter.deleteByDoc(tenantId, docId);
                esStoreWriter.deleteByDoc(tenantId, docId);
                graphStoreWriter.deleteByDoc(tenantId, docId);
                markSyncedAndResetRetry(tenantId, docId, doc);
                return;
            }

            // 1.1 计算 SimHash 指纹与文档信息密度分级（纯设备清单/原始日志/低密度数据表跳过图谱与Wiki合成）
            DocumentCleaningChain chain = cleaningChain != null ? cleaningChain : new DocumentCleaningChain();
            long simhash = chain.computeSimHash(normalizedText);
            ContentDensityEvaluator.DensityResult density = chain.evaluateContentDensity(doc.getTitle(), normalizedText);
            doc.setSimhash(simhash != 0L ? simhash : null);
            doc.setContentDensity(density.level().name());
            documentMapper.updateSimHashAndDensity(tenantId, docId, doc.getSimhash(), doc.getContentDensity());
            ensureTopicAndScope(doc, normalizedText);

            // 1.2 外文核心文档（非低密度）自动生成中文摘要索引，弥合跨语言检索断层（#22）
            if (!density.skipGraphAndWiki() && isMostlyForeignLanguage(normalizedText)) {
                String summaryZh = generateForeignSummaryZh(tenantId, doc.getTitle(), normalizedText);
                if (StringUtils.hasText(summaryZh)) {
                    doc.setSummaryZh(summaryZh);
                    documentMapper.updateSummaryZh(tenantId, docId, summaryZh);
                    normalizedText = "[中文摘要索引] " + summaryZh + "\n\n" + normalizedText;
                }
            }

            // 2. Small-to-Big 自动切片并过滤低质/重复切片，落盘 kb_chunk（含 window_start / window_end）
            IngestionProperties.Ingestion cfg = properties.getIngestion();
            List<WindowTextChunker.ChunkSlice> slices = splitAndFilterChunks(normalizedText, doc.getTitle(), cfg);
            chunkMapper.softDeleteByDoc(tenantId, docId, operatorId);
            if (slices.isEmpty()) {
                markSyncedAndResetRetry(tenantId, docId, doc);
                return;
            }

            List<KbChunk> savedChunks = persistChunks(tenantId, doc, slices, operatorId);

            KbBase kbBase = kbBaseMapper.selectById(tenantId, doc.getKbId());
            String aclRoles = resolveAclRoles(kbBase);
            long categoryId = doc.getCategoryId() != null ? doc.getCategoryId() : 0L;
            String orgScope = resolveOrgScope(doc);
            if (!StringUtils.hasText(doc.getOrgScope())) {
                doc.setOrgScope(orgScope);
            }
            if (!StringUtils.hasText(doc.getVisibleRoles())) {
                doc.setVisibleRoles(aclRoles);
            }

            // 3. 调用 ai-gateway 对核心块 content（附带文档标题语义）向量化并写入 Milvus（Metadata 含 window_start/end）& ES
            List<float[]> vectors = embedChunkContents(tenantId, doc, savedChunks);
            writeVectorStores(doc, savedChunks, vectors, aclRoles, categoryId);
            int targetVersion = effectiveDocVersion(doc);
            vectorStoreWriter.deleteByDocExceptVersion(tenantId, docId, targetVersion);
            esStoreWriter.deleteByDocExceptVersion(tenantId, docId, targetVersion);

            // 4. 知识图谱防重复抽取：低密度/清单/日志文档跳过图谱与Wiki合成，仅建基础向量/ES索引
            List<String> entityIds = List.of();
            if (density.skipGraphAndWiki()) {
                log.info("低密度/结构化清单/原始日志文档跳过 Neo4j 图谱抽取（成本治理）: tenantId={}, docId={}, category={}, reason={}",
                        tenantId, docId, density.category(), density.reason());
            } else {
                graphStoreWriter.deleteByDoc(tenantId, docId);
                entityIds = extractAndWriteGraph(
                        tenantId, docId, normalizedText, slices, savedChunks, cfg.getKgMergeChunks());
            }

            // 5. 新版生效自动将同 biz_entity 旧版标记为 DEPRECATED 并同步更新 Milvus/ES 状态
            deprecatePreviousVersionsByBizEntity(doc, operatorId);

            markSyncedAndResetRetry(tenantId, docId, doc);
            if (eventPublisher != null) {
                eventPublisher.publishEvent(new KbIngestionCompletedEvent(
                        tenantId, doc.getKbId(), docId, doc.getTitle(), entityIds, operatorId, Instant.now(),
                        density.skipGraphAndWiki()));
            }
        } catch (RuntimeException ex) {
            log.error("文档四库摄取失败: tenantId={}, docId={}, err={}", tenantId, docId, ex.getMessage(), ex);
            String errMsg = truncateErrorMessage(ex.getMessage());
            int retries = doc.getRetryCount() != null ? doc.getRetryCount() : 0;
            documentMapper.updateSyncError(tenantId, docId, "FAILED", retries, errMsg);
            throw ex;
        }
    }

    /** S1541/S3776 拆分辅助：清洗链兜底 + 清洗正文。 // by [GLM] CHB */
    private String cleanText(String rawText) {
        DocumentCleaningChain chain = cleaningChain != null ? cleaningChain : new DocumentCleaningChain();
        return chain.cleanText(rawText);
    }

    /** S1541/S3776 拆分辅助：Small-to-Big 切片（结构感知优先，支持配置降级窗口切片） + 低质/重复过滤。 */
    private List<WindowTextChunker.ChunkSlice> splitAndFilterChunks(String normalizedText,
                                                                    String docTitle,
                                                                    IngestionProperties.Ingestion cfg) {
        IngestionProperties.Chunk chunkCfg = properties.getChunk();
        List<WindowTextChunker.ChunkSlice> rawSlices;
        if (chunkCfg == null || chunkCfg.getStrategy() == IngestionProperties.ChunkStrategy.MARKDOWN_STRUCTURE) {
            MarkdownStructureChunker structChunker = markdownStructureChunker != null
                    ? markdownStructureChunker
                    : new MarkdownStructureChunker(chunker);
            boolean preserveTableHeader = chunkCfg == null || chunkCfg.isPreserveTableHeader();
            boolean adaptiveTier = cfg.getChunkSize() == 300;
            rawSlices = structChunker.split(normalizedText, docTitle, new MarkdownStructureChunker.Options(
                    cfg.getChunkSize(), cfg.getChunkOverlap(), cfg.getWindowExpandSize(),
                    false, preserveTableHeader, adaptiveTier));
        } else {
            rawSlices = chunker.split(
                    normalizedText, cfg.getChunkSize(), cfg.getChunkOverlap(), cfg.getWindowExpandSize());
        }
        return (cleaningChain != null ? cleaningChain : new DocumentCleaningChain()).filterChunks(rawSlices);
    }

    /** S1541/S3776 拆分辅助：切片落盘 kb_chunk（200 条/批批量写入），返回保存后的实体列表。 */
    private List<KbChunk> persistChunks(long tenantId, KbDocument doc,
                                        List<WindowTextChunker.ChunkSlice> slices, long operatorId) {
        return persistBuiltChunks(buildChunks(tenantId, doc, slices, operatorId));
    }

    private List<KbChunk> buildChunks(long tenantId, KbDocument doc,
                                      List<WindowTextChunker.ChunkSlice> slices, long operatorId) {
        List<KbChunk> chunks = new ArrayList<>(slices.size());
        for (int i = 0; i < slices.size(); i++) {
            chunks.add(newChunk(tenantId, doc, slices.get(i), i + 1, operatorId));
        }
        return chunks;
    }

    private List<KbChunk> persistBuiltChunks(List<KbChunk> chunks) {
        if (chunks == null || chunks.isEmpty()) {
            return List.of();
        }
        for (int i = 0; i < chunks.size(); i += MYSQL_CHUNK_BATCH_SIZE) {
            List<KbChunk> batch = chunks.subList(i, Math.min(i + MYSQL_CHUNK_BATCH_SIZE, chunks.size()));
            int inserted = chunkMapper.insertBatch(batch);
            if (inserted <= 0) {
                for (KbChunk chunk : batch) {
                    chunkMapper.insert(chunk);
                }
            }
        }
        return chunks;
    }

    private static int effectiveDocVersion(KbDocument doc) {
        return doc != null && doc.getDocVersion() != null ? doc.getDocVersion() : 1;
    }

    private boolean isVersionStale(long tenantId, long docId, Integer expectedDocVersion) {
        if (expectedDocVersion == null) {
            return false;
        }
        KbDocument latest = documentMapper.selectById(tenantId, docId);
        return latest == null || effectiveDocVersion(latest) != expectedDocVersion.intValue();
    }

    private boolean updateSyncStatusWithFence(long tenantId, long docId, String syncStatus, Integer expectedDocVersion) {
        if (expectedDocVersion == null) {
            documentMapper.updateSyncStatus(tenantId, docId, syncStatus);
            return true;
        }
        return documentMapper.updateSyncStatusIfVersion(tenantId, docId, syncStatus, expectedDocVersion) > 0;
    }

    private void updateSyncErrorWithFence(long tenantId, long docId, String syncStatus, int retryCount,
                                          String errorMsg, Integer expectedDocVersion) {
        if (expectedDocVersion == null) {
            documentMapper.updateSyncError(tenantId, docId, syncStatus, retryCount, errorMsg);
            return;
        }
        documentMapper.updateSyncErrorIfVersion(tenantId, docId, syncStatus, retryCount, errorMsg, expectedDocVersion);
    }

    private boolean updateGraphStatusWithFence(long tenantId, long docId, String graphStatus, Integer expectedDocVersion) {
        if (expectedDocVersion == null) {
            documentMapper.updateGraphStatus(tenantId, docId, graphStatus);
            return true;
        }
        return documentMapper.updateGraphStatusIfVersion(tenantId, docId, graphStatus, expectedDocVersion) > 0;
    }

    private boolean updateWikiStatusWithFence(long tenantId, long docId, String wikiStatus, int retryCount,
                                              String errorMsg, Integer expectedDocVersion) {
        if (expectedDocVersion == null) {
            documentMapper.updateWikiStatus(tenantId, docId, wikiStatus, retryCount, errorMsg);
            return true;
        }
        return documentMapper.updateWikiStatusIfVersion(tenantId, docId, wikiStatus, retryCount, errorMsg, expectedDocVersion) > 0;
    }

    /** S1541/S3776 拆分辅助：单切片实体构建（window 元数据沿用切片值）。 // by [GLM] CHB */
    private KbChunk newChunk(long tenantId, KbDocument doc, WindowTextChunker.ChunkSlice slice,
                             int pageNo, long operatorId) {
        KbChunk chunk = new KbChunk();
        chunk.setId(idGenerator.nextId());
        chunk.setTenantId(tenantId);
        chunk.setDocId(doc.getId());
        chunk.setContent(slice.content());
        chunk.setWindowContent(slice.windowContent());
        chunk.setWindowStart(slice.windowStart());
        chunk.setWindowEnd(slice.windowEnd());
        chunk.setPageNo(pageNo);
        chunk.setTags(doc.getTags());
        chunk.setBizEntity(doc.getBizEntity());
        chunk.setDocVersion(doc.getDocVersion() != null ? doc.getDocVersion() : 1);
        chunk.setDocStatus(StringUtils.hasText(doc.getDocStatus()) ? doc.getDocStatus() : "ACTIVE");
        chunk.setOrgScope(resolveOrgScope(doc));
        chunk.setVisibleRoles(doc.getVisibleRoles());
        chunk.setAuthorityScore(doc.getAuthorityScore() != null ? doc.getAuthorityScore() : 1.0);
        chunk.setEmbeddingModelVersion(StringUtils.hasText(doc.getEmbeddingModelVersion())
                ? doc.getEmbeddingModelVersion() : "v1");
        chunk.setSyncStatus(STATUS_SYNCED);
        chunk.setSectionPath(slice.sectionPath());
        chunk.setCreatedBy(operatorId);
        chunk.setUpdatedBy(operatorId);
        return chunk;
    }

    /** S1541/S3776 拆分辅助：知识库 ACL 角色串（空库/空配置给空串）。 // by [GLM] CHB */
    private static String resolveAclRoles(KbBase kbBase) {
        return kbBase != null && kbBase.getAclRoles() != null ? kbBase.getAclRoles() : "";
    }

    /** S1541/S3776 拆分辅助：核心块向量化（通过 ContextualTextBuilder 组装上下文，不污染落盘正文）。 */
    private List<float[]> embedChunkContents(long tenantId, KbDocument doc, List<KbChunk> savedChunks) {
        String docTitle = doc != null ? doc.getTitle() : "";
        String scopeKey = doc != null ? doc.getScopeKey() : "";
        List<String> contents = savedChunks.stream()
                .map(c -> ContextualTextBuilder.build(docTitle, scopeKey, c.getSectionPath(), c.getContent()))
                .toList();
        AiGatewayClient.EmbeddingResult embedRes = aiGatewayClient.embed(tenantId, BIZ_SCENE_EMBED, contents);
        List<float[]> vectors = embedRes.getVectors();
        if (vectors == null || vectors.size() != savedChunks.size()) {
            throw new IllegalStateException("向量返回数量与切片数不一致");
        }
        return vectors;
    }

    private void ensureTopicAndScope(KbDocument doc, String normalizedText) {
        if (doc == null) {
            return;
        }
        if (StringUtils.hasText(doc.getTopicKey()) && StringUtils.hasText(doc.getScopeKey())) {
            return;
        }
        VariantScopeExtractor.TopicScope extracted = VariantScopeExtractor.extract(doc, normalizedText);
        boolean changed = false;
        if (!StringUtils.hasText(doc.getTopicKey()) && StringUtils.hasText(extracted.topicKey())) {
            doc.setTopicKey(extracted.topicKey());
            changed = true;
        }
        if (!StringUtils.hasText(doc.getScopeKey()) && StringUtils.hasText(extracted.scopeKey())) {
            doc.setScopeKey(extracted.scopeKey());
            changed = true;
        }
        if (changed) {
            documentMapper.updateTopicAndScope(doc.getTenantId(), doc.getId(), doc.getTopicKey(), doc.getScopeKey());
        }
    }

    /** 异步高优清理外部索引（Milvus + ES + Neo4j），并重置 sync_status 为 NONE。 */
    public void cleanupDocExternalIndexes(long tenantId, long docId) {
        try (ExecutorService vte = Executors.newVirtualThreadPerTaskExecutor()) {
            CompletableFuture<Void> milvusFuture = ContextAwareExecutors.runAsync(
                    () -> vectorStoreWriter.deleteByDoc(tenantId, docId), vte);
            CompletableFuture<Void> esFuture = ContextAwareExecutors.runAsync(
                    () -> esStoreWriter.deleteByDoc(tenantId, docId), vte);
            CompletableFuture<Void> graphFuture = ContextAwareExecutors.runAsync(
                    () -> {
                        if (graphStoreWriter != null) {
                            graphStoreWriter.deleteByDoc(tenantId, docId);
                        }
                    }, vte);
            CompletableFuture.allOf(milvusFuture, esFuture, graphFuture).join();
        } catch (CompletionException ex) {
            if (ex.getCause() instanceof RuntimeException re) {
                throw re;
            }
            throw new IllegalStateException("清理文档外部索引失败: " + ex.getMessage(), ex.getCause());
        }
        documentMapper.updateSyncStatus(tenantId, docId, "NONE");
        if (semanticCacheService != null) {
            semanticCacheService.evictByTenant(tenantId);
        }
        log.info("外部索引高优清理完成: tenantId={}, docId={}", tenantId, docId);
    }

    /** 原地同步文档 ACL 标量到 ES 与 Milvus（严禁重跑 Embedding）。 */
    public void syncDocAcl(long tenantId, long docId) {
        KbDocument doc = documentMapper.selectById(tenantId, docId);
        if (doc == null) {
            return;
        }
        KbBase kbBase = kbBaseMapper.selectById(tenantId, doc.getKbId());
        String aclRoles = resolveAclRoles(kbBase);
        String orgScope = resolveOrgScope(doc);
        String visibleRoles = StringUtils.hasText(doc.getVisibleRoles()) ? doc.getVisibleRoles() : aclRoles;
        String aclMode = resolveAclMode(doc);
        String bucketHash = PermissionBucketUtil.computeBucketHash(tenantId, orgScope, visibleRoles);
        documentMapper.updatePermBucketHash(tenantId, docId, bucketHash);
        try (ExecutorService vte = Executors.newVirtualThreadPerTaskExecutor()) {
            CompletableFuture<Void> esFuture = ContextAwareExecutors.runAsync(
                    () -> esStoreWriter.updateDocAcl(tenantId, docId, aclMode, aclRoles, visibleRoles, orgScope, "", bucketHash), vte);
            CompletableFuture<Void> milvusFuture = ContextAwareExecutors.runAsync(
                    () -> vectorStoreWriter.updateDocAcl(tenantId, docId, aclMode, aclRoles, visibleRoles, orgScope, "", bucketHash), vte);
            CompletableFuture.allOf(esFuture, milvusFuture).join();
        } catch (CompletionException ex) {
            if (ex.getCause() instanceof RuntimeException re) {
                throw re;
            }
            throw new IllegalStateException("同步文档 ACL 标量失败: " + ex.getMessage(), ex.getCause());
        }
        if (semanticCacheService != null) {
            semanticCacheService.evictByKb(tenantId, doc.getKbId());
        }
    }

    /** S1541/S3776 拆分辅助：Milvus + ES 双库并行幂等写入，任一失败即抛异常触发重试。 // by [GLM] CHB */
    private void writeVectorStores(KbDocument doc, List<KbChunk> savedChunks, List<float[]> vectors,
                                   String aclRoles, long categoryId) {
        List<VectorStoreWriter.VectorChunkRecord> milvusRecords = new ArrayList<>(savedChunks.size());
        List<EsStoreWriter.EsChunkDoc> esDocs = new ArrayList<>(savedChunks.size());
        for (int i = 0; i < savedChunks.size(); i++) {
            KbChunk chunk = savedChunks.get(i);
            milvusRecords.add(newMilvusRecord(chunk, doc, categoryId, aclRoles, vectors.get(i)));
            esDocs.add(newEsDoc(chunk, doc, categoryId, aclRoles));
        }
        try (ExecutorService vte = Executors.newVirtualThreadPerTaskExecutor()) {
            CompletableFuture<Void> milvusFuture = ContextAwareExecutors.runAsync(
                    () -> vectorStoreWriter.upsertChunks(milvusRecords), vte);
            CompletableFuture<Void> esFuture = ContextAwareExecutors.runAsync(
                    () -> esStoreWriter.indexChunks(esDocs), vte);
            CompletableFuture.allOf(milvusFuture, esFuture).join();
        } catch (CompletionException ex) {
            if (ex.getCause() instanceof RuntimeException re) {
                throw re;
            }
            throw new IllegalStateException("并行写入 Milvus/ES 失败: " + ex.getMessage(), ex.getCause());
        }
    }

    /** S1541/S3776 拆分辅助：单条 Milvus 向量记录（window 边界 null 兜底 0）。 // by [GLM] CHB */
    private static VectorStoreWriter.VectorChunkRecord newMilvusRecord(KbChunk chunk, KbDocument doc,
                                                                       long categoryId, String aclRoles,
                                                                       float[] vector) {
        String effectiveRoles = StringUtils.hasText(doc.getVisibleRoles()) ? doc.getVisibleRoles() : aclRoles;
        return new VectorStoreWriter.VectorChunkRecord(
                chunk.getId(), doc.getId(), doc.getKbId(), categoryId,
                chunk.getTenantId(), aclRoles, chunk.getWindowContent(),
                chunk.getWindowStart() != null ? chunk.getWindowStart() : 0,
                chunk.getWindowEnd() != null ? chunk.getWindowEnd() : 0,
                vector,
                doc.getTitle() != null ? doc.getTitle() : "",
                doc.getTags() != null ? doc.getTags() : "",
                doc.getBizEntity() != null ? doc.getBizEntity() : "",
                doc.getDocVersion() != null ? doc.getDocVersion() : 1,
                doc.getEffectiveDate() != null ? doc.getEffectiveDate().toString() : "",
                StringUtils.hasText(doc.getDocStatus()) ? doc.getDocStatus() : "ACTIVE",
                resolveOrgScope(doc),
                effectiveRoles != null ? effectiveRoles : "",
                doc.getAuthorityScore() != null ? doc.getAuthorityScore() : 1.0,
                StringUtils.hasText(doc.getEmbeddingModelVersion()) ? doc.getEmbeddingModelVersion() : "v1",
                doc.getTopicKey() != null ? doc.getTopicKey() : "",
                doc.getScopeKey() != null ? doc.getScopeKey() : "",
                resolveAclMode(doc),
                "",
                doc.getPermBucketHash() != null ? doc.getPermBucketHash() : "");
    }

    /** S1541/S3776 拆分辅助：单条 ES 文档记录。 // by [GLM] CHB */
    private static EsStoreWriter.EsChunkDoc newEsDoc(KbChunk chunk, KbDocument doc,
                                                     long categoryId, String aclRoles) {
        String title = doc.getTitle() != null ? doc.getTitle() : "";
        String effectiveRoles = StringUtils.hasText(doc.getVisibleRoles()) ? doc.getVisibleRoles() : aclRoles;
        return new EsStoreWriter.EsChunkDoc(
                chunk.getId(), doc.getId(), doc.getKbId(), categoryId,
                chunk.getTenantId(), aclRoles, title, chunk.getContent(), chunk.getWindowContent(),
                doc.getTags() != null ? doc.getTags() : "",
                doc.getBizEntity() != null ? doc.getBizEntity() : "",
                doc.getDocVersion() != null ? doc.getDocVersion() : 1,
                doc.getEffectiveDate() != null ? doc.getEffectiveDate().toString() : "",
                StringUtils.hasText(doc.getDocStatus()) ? doc.getDocStatus() : "ACTIVE",
                resolveOrgScope(doc),
                effectiveRoles != null ? effectiveRoles : "",
                doc.getAuthorityScore() != null ? doc.getAuthorityScore() : 1.0,
                StringUtils.hasText(doc.getEmbeddingModelVersion()) ? doc.getEmbeddingModelVersion() : "v1",
                chunk.getSectionPath() != null ? chunk.getSectionPath() : "",
                doc.getTopicKey() != null ? doc.getTopicKey() : "",
                doc.getScopeKey() != null ? doc.getScopeKey() : "",
                resolveAclMode(doc),
                "",
                doc.getPermBucketHash() != null ? doc.getPermBucketHash() : "");
    }

    private static String resolveAclMode(KbDocument doc) {
        if (StringUtils.hasText(doc.getAclMode())) {
            return doc.getAclMode().trim();
        }
        return "SELECTED_DEPTS".equalsIgnoreCase(doc.getShareType()) ? "CUSTOM" : "SPACE_INHERIT";
    }

    private void deprecatePreviousVersionsByBizEntity(KbDocument newDoc, long operatorId) {
        if (!StringUtils.hasText(newDoc.getBizEntity())) {
            return;
        }
        List<KbDocument> oldDocs = documentMapper.selectActiveByBizEntity(
                newDoc.getTenantId(), newDoc.getKbId(), newDoc.getBizEntity().trim(), newDoc.getId());
        if (oldDocs == null || oldDocs.isEmpty()) {
            return;
        }
        String newScope = normalizeScope(newDoc.getScopeKey());
        for (KbDocument oldDoc : oldDocs) {
            String oldScope = normalizeScope(oldDoc.getScopeKey());
            if (!newScope.equalsIgnoreCase(oldScope)) {
                log.debug("同族多变体 scope_key 不同，保留兄弟文档不被下线: bizEntity={}, newScope={}, oldScope={}, oldDocId={}",
                        newDoc.getBizEntity(), newScope, oldScope, oldDoc.getId());
                continue;
            }
            documentMapper.deprecateOldVersion(newDoc.getTenantId(), oldDoc.getId(), newDoc.getId(), operatorId);
            chunkMapper.updateDocStatusByDoc(newDoc.getTenantId(), oldDoc.getId(), "DEPRECATED", operatorId);
            vectorStoreWriter.updateDocStatus(newDoc.getTenantId(), oldDoc.getId(), "DEPRECATED");
            esStoreWriter.updateDocStatus(newDoc.getTenantId(), oldDoc.getId(), "DEPRECATED");
            log.info("新版文档生效，自动下线同实体同范围旧版: tenantId={}, bizEntity={}, scopeKey={}, oldDocId={}, newDocId={}",
                    newDoc.getTenantId(), newDoc.getBizEntity(), newScope, oldDoc.getId(), newDoc.getId());
        }
    }

    private static String normalizeScope(String scopeKey) {
        return StringUtils.hasText(scopeKey) ? scopeKey.trim() : "";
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

    /** S1541/S3776 拆分辅助：同步错误信息截断到 900 字符（与列宽对齐）。 // by [GLM] CHB */
    private static String truncateErrorMessage(String message) {
        return message != null && message.length() > 900 ? message.substring(0, 900) : message;
    }

    /** 成功终态：置 SYNCED，且历史错误残留时清空 retry/error（S1192 收敛重复段落，语义不变） */
    private void markSyncedAndResetRetry(long tenantId, long docId, KbDocument doc) {
        documentMapper.updateSyncStatus(tenantId, docId, STATUS_SYNCED);
        if ((doc.getRetryCount() != null && doc.getRetryCount() > 0) || doc.getErrorMsg() != null) {
            documentMapper.updateSyncError(tenantId, docId, STATUS_SYNCED, 0, null);
        }
    }

    private List<String> extractAndWriteGraph(long tenantId,
                                              long docId,
                                              String normalizedText,
                                              List<WindowTextChunker.ChunkSlice> slices,
                                              List<KbChunk> chunks,
                                              int mergeCount) {
        OntologySchemaBuilder.OntologySnapshot ontology = ontologySchemaBuilder.buildForTenant(tenantId);
        if (ontology.empty() || chunks.isEmpty()) {
            return List.of();
        }
        int step = Math.max(1, mergeCount);
        String systemPrompt = "你是企业知识图谱抽取专家。请严格按以下本体定义和 JSON Schema 从文本中抽取实体和关系：\n"
                + ontology.promptDescription();

        GraphAccumulator acc = new GraphAccumulator();
        GraphExtractContext ctx = new GraphExtractContext(tenantId, docId, normalizedText, slices, chunks,
                systemPrompt, ontology.jsonSchema(), step,
                ontology.allowedClassCodes() != null ? ontology.allowedClassCodes() : Set.of(), acc);

        for (int i = 0; i < chunks.size(); i += step) {
            collectGraphFromBlock(ctx, i);
        }
        graphStoreWriter.writeGraph(acc.nodes, acc.edges);
        return new ArrayList<>(acc.canonicalEntities);
    }

    private static final Set<String> NOISE_ENTITY_NAMES = Set.of(
            "公司", "企业", "集团", "员工", "人员", "用户", "客户", "系统", "平台",
            "管理员", "部门", "团队", "项目", "文件", "文档", "制度", "规定", "流程",
            "数据", "信息", "其他", "无", "未知", "company", "user", "system", "admin"
    );

    /** 图谱抽取共享上下文（S107 参数打包）：跨块不变的入参 + 跨块累加器 */
    private record GraphExtractContext(long tenantId, long docId, String normalizedText,
                                       List<WindowTextChunker.ChunkSlice> slices, List<KbChunk> chunks,
                                       String systemPrompt, String jsonSchema, int step,
                                       Set<String> allowedClassCodes, GraphAccumulator acc) {}

    /** 图谱抽取累加器：节点/边/规范实体名跨块收集 */
    private static final class GraphAccumulator {
        private final List<GraphStoreWriter.GraphEntityNode> nodes = new ArrayList<>();
        private final List<GraphStoreWriter.GraphRelationEdge> edges = new ArrayList<>();
        private final Set<String> canonicalEntities = new LinkedHashSet<>();
    }

    /** 单个合并块的图谱抽取：调 LLM -> 实体消歧 -> 节点/边收集（S3776：自 extractAndWriteGraph 提取，语义不变） */
    private void collectGraphFromBlock(GraphExtractContext ctx, int blockIdx) {
        int endIdx = Math.min(ctx.chunks().size(), blockIdx + ctx.step());
        int spanStart = ctx.slices().get(blockIdx).startOffset();
        int spanEnd = ctx.slices().get(endIdx - 1).endOffset();
        String mergedBlock = ctx.normalizedText().substring(spanStart, spanEnd);

        List<Long> groupChunkIds = ctx.chunks().subList(blockIdx, endIdx).stream()
                .map(KbChunk::getId)
                .toList();
        long primaryChunkId = groupChunkIds.getFirst();

        AiGatewayClient.ChatResult chatRes = aiGatewayClient.chatCompletion(
                ctx.tenantId(), BIZ_SCENE_KG, ctx.systemPrompt(), mergedBlock, 0.0, ctx.jsonSchema());
        if (!StringUtils.hasText(chatRes.getContent())) {
            return;
        }
        GraphExtractResult extracted = objectMapper.readValue(
                AiResultJsonCleaner.clean(chatRes.getContent()), GraphExtractResult.class);
        Map<String, String> nameMapping = new HashMap<>();
        collectEntities(ctx, extracted, groupChunkIds, primaryChunkId, nameMapping);
        collectRelations(ctx, extracted, groupChunkIds, primaryChunkId, nameMapping);
    }

    /** 实体收集：泛词黑名单 + 本体类白名单过滤后，消歧登记节点与规范名映射（B6-3） */
    private void collectEntities(GraphExtractContext ctx,
                                 GraphExtractResult extracted,
                                 List<Long> groupChunkIds,
                                 long primaryChunkId,
                                 Map<String, String> nameMapping) {
        if (extracted.getEntities() == null) {
            return;
        }
        for (GraphExtractResult.EntityItem item : extracted.getEntities()) {
            if (!isValidGraphEntity(item, ctx.allowedClassCodes())) {
                continue;
            }
            String canonical = esStoreWriter.resolveCanonicalEntityName(
                    ctx.tenantId(), item.getClassCode(), item.getName(), item.getAliases());
            nameMapping.put(item.getName(), canonical);
            ctx.acc().canonicalEntities.add(canonical);
            ctx.acc().nodes.add(new GraphStoreWriter.GraphEntityNode(
                    ctx.tenantId(), ctx.docId(), primaryChunkId, groupChunkIds,
                    item.getClassCode(), canonical, item.getProperties()));
        }
    }

    public static boolean isValidGraphEntity(GraphExtractResult.EntityItem item, Set<String> allowedClassCodes) {
        if (item == null || !StringUtils.hasText(item.getName())) {
            return false;
        }
        String trimmed = item.getName().trim();
        if (trimmed.length() < 2 || NOISE_ENTITY_NAMES.contains(trimmed.toLowerCase(java.util.Locale.ROOT))) {
            return false;
        }
        if (allowedClassCodes != null && !allowedClassCodes.isEmpty()) {
            return StringUtils.hasText(item.getClassCode()) && allowedClassCodes.contains(item.getClassCode().trim());
        }
        return true;
    }

    /** 关系收集：仅保留两端实体均通过过滤与消歧的关系边（B6-3） */
    private static void collectRelations(GraphExtractContext ctx,
                                         GraphExtractResult extracted,
                                         List<Long> groupChunkIds,
                                         long primaryChunkId,
                                         Map<String, String> nameMapping) {
        if (extracted.getRelations() == null) {
            return;
        }
        for (GraphExtractResult.RelationItem rel : extracted.getRelations()) {
            String src = nameMapping.get(rel.getSourceName());
            String tgt = nameMapping.get(rel.getTargetName());
            if (!StringUtils.hasText(src) || !StringUtils.hasText(tgt) || src.equals(tgt)) {
                continue;
            }
            ctx.acc().edges.add(new GraphStoreWriter.GraphRelationEdge(
                    ctx.tenantId(), ctx.docId(), primaryChunkId, groupChunkIds, src, rel.getRelationCode(), tgt));
        }
    }

    private String reconstructTextWithoutOverlap(List<KbChunk> chunks) {
        if (chunks == null || chunks.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (KbChunk chunk : chunks) {
            String part = chunk.getContent();
            if (!StringUtils.hasText(part)) {
                continue;
            }
            if (sb.isEmpty()) {
                sb.append(part);
            } else {
                int maxOverlap = Math.min(80, Math.min(sb.length(), part.length()));
                int overlap = 0;
                for (int k = maxOverlap; k >= 5; k--) {
                    if (sb.substring(sb.length() - k).equals(part.substring(0, k))) {
                        overlap = k;
                        break;
                    }
                }
                sb.append(part.substring(overlap));
            }
        }
        return sb.toString();
    }

    private static boolean isMostlyForeignLanguage(String text) {
        if (!StringUtils.hasText(text) || text.length() < 80) {
            return false;
        }
        int asciiLetters = 0;
        int cjkChars = 0;
        int sampleLen = Math.min(text.length(), 2000);
        for (int i = 0; i < sampleLen; i++) {
            char c = text.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) {
                asciiLetters++;
            } else if (c >= '\u4e00' && c <= '\u9fff') {
                cjkChars++;
            }
        }
        return asciiLetters >= 40 && cjkChars * 5 < asciiLetters;
    }

    private String generateForeignSummaryZh(long tenantId, String docTitle, String text) {
        try {
            String snippet = text.length() > 2000 ? text.substring(0, 2000) : text;
            AiGatewayClient.ChatResult res = aiGatewayClient.chatCompletion(
                    tenantId, "kb-foreign-summary", properties.getAiGateway().getChatFastLogicCode(),
                    "请用简洁中文总结以下外文文档的核心主题、关键实体与适用规则（120字以内），用于跨语言检索索引。",
                    "标题: " + (docTitle != null ? docTitle : "") + "\n" + snippet, 0.0, null);
            return res != null && StringUtils.hasText(res.getContent()) ? res.getContent().trim() : null;
        } catch (Exception ex) {
            log.debug("外文文档中文摘要生成失败（已跳过）: err={}", ex.getMessage());
            return null;
        }
    }
}
