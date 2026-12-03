package com.aidemo.api.kb.ingestion.pipeline;

import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.entity.KbChunk;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbBaseMapper;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.common.event.KbIngestionCompletedEvent;
import com.aidemo.api.kb.ingestion.chunk.MarkdownStructureChunker;
import com.aidemo.api.kb.ingestion.chunk.WindowTextChunker;
import com.aidemo.api.kb.ingestion.clean.ContentDensityEvaluator;
import com.aidemo.api.kb.ingestion.clean.DocumentCleaningChain;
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
            // 1. 按 doc_id 清理三库旧数据，保证幂等重写
            vectorStoreWriter.deleteByDoc(tenantId, docId);
            esStoreWriter.deleteByDoc(tenantId, docId);
            graphStoreWriter.deleteByDoc(tenantId, docId);

            if (!StringUtils.hasText(rawText)) {
                markSyncedAndResetRetry(tenantId, docId, doc);
                return;
            }
            String normalizedText = cleanText(rawText);
            if (!StringUtils.hasText(normalizedText)) {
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
            List<float[]> vectors = embedChunkContents(tenantId, doc.getTitle(), savedChunks);
            writeVectorStores(doc, savedChunks, vectors, aclRoles, categoryId);

            // 4. 知识图谱防重复抽取：低密度/清单/日志文档跳过图谱与Wiki合成，仅建基础向量/ES索引
            List<String> entityIds = List.of();
            if (density.skipGraphAndWiki()) {
                log.info("低密度/结构化清单/原始日志文档跳过 Neo4j 图谱抽取（成本治理）: tenantId={}, docId={}, category={}, reason={}",
                        tenantId, docId, density.category(), density.reason());
            } else {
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
            boolean injectBreadcrumb = chunkCfg == null || chunkCfg.isInjectBreadcrumb();
            boolean preserveTableHeader = chunkCfg == null || chunkCfg.isPreserveTableHeader();
            rawSlices = structChunker.split(normalizedText, docTitle, new MarkdownStructureChunker.Options(
                    cfg.getChunkSize(), cfg.getChunkOverlap(), cfg.getWindowExpandSize(),
                    injectBreadcrumb, preserveTableHeader));
        } else {
            rawSlices = chunker.split(
                    normalizedText, cfg.getChunkSize(), cfg.getChunkOverlap(), cfg.getWindowExpandSize());
        }
        return (cleaningChain != null ? cleaningChain : new DocumentCleaningChain()).filterChunks(rawSlices);
    }

    /** S1541/S3776 拆分辅助：切片落盘 kb_chunk，返回保存后的实体列表。 // by [GLM] CHB */
    private List<KbChunk> persistChunks(long tenantId, KbDocument doc,
                                        List<WindowTextChunker.ChunkSlice> slices, long operatorId) {
        List<KbChunk> savedChunks = new ArrayList<>(slices.size());
        for (int i = 0; i < slices.size(); i++) {
            WindowTextChunker.ChunkSlice slice = slices.get(i);
            KbChunk chunk = newChunk(tenantId, doc, slice, i + 1, operatorId);
            chunkMapper.insert(chunk);
            savedChunks.add(chunk);
        }
        return savedChunks;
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
        chunk.setCreatedBy(operatorId);
        chunk.setUpdatedBy(operatorId);
        return chunk;
    }

    /** S1541/S3776 拆分辅助：知识库 ACL 角色串（空库/空配置给空串）。 // by [GLM] CHB */
    private static String resolveAclRoles(KbBase kbBase) {
        return kbBase != null && kbBase.getAclRoles() != null ? kbBase.getAclRoles() : "";
    }

    /** S1541/S3776 拆分辅助：核心块向量化（附带文档标题上下文），返回数量与切片一致。 // by [GLM] CHB */
    private List<float[]> embedChunkContents(long tenantId, String docTitle, List<KbChunk> savedChunks) {
        String titlePrefix = StringUtils.hasText(docTitle) ? docTitle.trim() + "\n" : "";
        List<String> contents = savedChunks.stream()
                .map(c -> titlePrefix.isEmpty() ? c.getContent() : titlePrefix + c.getContent())
                .toList();
        AiGatewayClient.EmbeddingResult embedRes = aiGatewayClient.embed(tenantId, BIZ_SCENE_EMBED, contents);
        List<float[]> vectors = embedRes.getVectors();
        if (vectors == null || vectors.size() != savedChunks.size()) {
            throw new IllegalStateException("向量返回数量与切片数不一致");
        }
        return vectors;
    }

    /** S1541/S3776 拆分辅助：Milvus + ES 双库写入记录构建与落库。 // by [GLM] CHB */
    private void writeVectorStores(KbDocument doc, List<KbChunk> savedChunks, List<float[]> vectors,
                                   String aclRoles, long categoryId) {
        List<VectorStoreWriter.VectorChunkRecord> milvusRecords = new ArrayList<>(savedChunks.size());
        List<EsStoreWriter.EsChunkDoc> esDocs = new ArrayList<>(savedChunks.size());
        for (int i = 0; i < savedChunks.size(); i++) {
            KbChunk chunk = savedChunks.get(i);
            milvusRecords.add(newMilvusRecord(chunk, doc, categoryId, aclRoles, vectors.get(i)));
            esDocs.add(newEsDoc(chunk, doc, categoryId, aclRoles));
        }
        vectorStoreWriter.upsertChunks(milvusRecords);
        esStoreWriter.indexChunks(esDocs);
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
                StringUtils.hasText(doc.getEmbeddingModelVersion()) ? doc.getEmbeddingModelVersion() : "v1");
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
                StringUtils.hasText(doc.getEmbeddingModelVersion()) ? doc.getEmbeddingModelVersion() : "v1");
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
        for (KbDocument oldDoc : oldDocs) {
            documentMapper.deprecateOldVersion(newDoc.getTenantId(), oldDoc.getId(), newDoc.getId(), operatorId);
            chunkMapper.updateDocStatusByDoc(newDoc.getTenantId(), oldDoc.getId(), "DEPRECATED", operatorId);
            vectorStoreWriter.updateDocStatus(newDoc.getTenantId(), oldDoc.getId(), "DEPRECATED");
            esStoreWriter.updateDocStatus(newDoc.getTenantId(), oldDoc.getId(), "DEPRECATED");
            log.info("新版文档生效，自动下线同实体旧版: tenantId={}, bizEntity={}, oldDocId={}, newDocId={}",
                    newDoc.getTenantId(), newDoc.getBizEntity(), oldDoc.getId(), newDoc.getId());
        }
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
                systemPrompt, ontology.jsonSchema(), step, acc);

        for (int i = 0; i < chunks.size(); i += step) {
            collectGraphFromBlock(ctx, i);
        }
        graphStoreWriter.writeGraph(acc.nodes, acc.edges);
        return new ArrayList<>(acc.canonicalEntities);
    }

    /** 图谱抽取共享上下文（S107 参数打包）：跨块不变的入参 + 跨块累加器 */
    private record GraphExtractContext(long tenantId, long docId, String normalizedText,
                                       List<WindowTextChunker.ChunkSlice> slices, List<KbChunk> chunks,
                                       String systemPrompt, String jsonSchema, int step,
                                       GraphAccumulator acc) {}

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
                stripJsonFence(chatRes.getContent()), GraphExtractResult.class);
        Map<String, String> nameMapping = new HashMap<>();
        collectEntities(ctx, extracted, groupChunkIds, primaryChunkId, nameMapping);
        collectRelations(ctx, extracted, groupChunkIds, primaryChunkId, nameMapping);
    }

    /** 实体收集：消歧后登记节点与规范名映射（S3776 拆分，语义不变） */
    private void collectEntities(GraphExtractContext ctx,
                                 GraphExtractResult extracted,
                                 List<Long> groupChunkIds,
                                 long primaryChunkId,
                                 Map<String, String> nameMapping) {
        if (extracted.getEntities() == null) {
            return;
        }
        for (GraphExtractResult.EntityItem item : extracted.getEntities()) {
            String canonical = esStoreWriter.resolveCanonicalEntityName(
                    ctx.tenantId(), item.getClassCode(), item.getName(), item.getAliases());
            nameMapping.put(item.getName(), canonical);
            ctx.acc().canonicalEntities.add(canonical);
            ctx.acc().nodes.add(new GraphStoreWriter.GraphEntityNode(
                    ctx.tenantId(), ctx.docId(), primaryChunkId, groupChunkIds,
                    item.getClassCode(), canonical, item.getProperties()));
        }
    }

    /** 关系收集：源/目标名消歧映射（S3776 拆分，语义不变） */
    private static void collectRelations(GraphExtractContext ctx,
                                         GraphExtractResult extracted,
                                         List<Long> groupChunkIds,
                                         long primaryChunkId,
                                         Map<String, String> nameMapping) {
        if (extracted.getRelations() == null) {
            return;
        }
        for (GraphExtractResult.RelationItem rel : extracted.getRelations()) {
            String src = nameMapping.getOrDefault(rel.getSourceName(), rel.getSourceName());
            String tgt = nameMapping.getOrDefault(rel.getTargetName(), rel.getTargetName());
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

    private String stripJsonFence(String raw) {
        String s = raw.trim();
        if (s.startsWith("```")) {
            int firstNl = s.indexOf('\n');
            if (firstNl > 0) {
                s = s.substring(firstNl + 1);
            }
            if (s.endsWith("```")) {
                s = s.substring(0, s.length() - 3);
            }
        }
        return s.trim();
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
