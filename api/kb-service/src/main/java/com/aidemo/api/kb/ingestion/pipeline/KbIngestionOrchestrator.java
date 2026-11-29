package com.aidemo.api.kb.ingestion.pipeline;

import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.entity.KbChunk;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbBaseMapper;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.common.event.KbIngestionCompletedEvent;
import com.aidemo.api.kb.ingestion.chunk.WindowTextChunker;
import com.aidemo.api.kb.ingestion.clean.DocumentCleaningChain;
import com.aidemo.api.kb.ingestion.client.AiGatewayClient;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.api.kb.ingestion.graph.GraphExtractResult;
import com.aidemo.api.kb.ingestion.graph.OntologySchemaBuilder;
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

    public void ingestApprovedDocument(long tenantId, long docId, long operatorId) {
        KbDocument doc = documentMapper.selectById(tenantId, docId);
        if (doc == null) {
            log.warn("文档不存在或已删除，跳过摄取: tenantId={}, docId={}", tenantId, docId);
            return;
        }
        List<KbChunk> existingChunks = chunkMapper.selectByDoc(tenantId, docId);
        String rawText = reconstructTextWithoutOverlap(existingChunks);
        ingestText(tenantId, doc, rawText, operatorId);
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
            DocumentCleaningChain chain = cleaningChain != null ? cleaningChain : new DocumentCleaningChain();
            String normalizedText = chain.cleanText(rawText);
            if (!StringUtils.hasText(normalizedText)) {
                markSyncedAndResetRetry(tenantId, docId, doc);
                return;
            }

            // 2. Small-to-Big 自动切片并过滤低质/重复切片，落盘 kb_chunk（含 window_start / window_end）
            IngestionProperties.Ingestion cfg = properties.getIngestion();
            List<WindowTextChunker.ChunkSlice> rawSlices = chunker.split(
                    normalizedText, cfg.getChunkSize(), cfg.getChunkOverlap(), cfg.getWindowExpandSize());
            List<WindowTextChunker.ChunkSlice> slices = chain.filterChunks(rawSlices);
            chunkMapper.softDeleteByDoc(tenantId, docId, operatorId);
            if (slices.isEmpty()) {
                markSyncedAndResetRetry(tenantId, docId, doc);
                return;
            }

            List<KbChunk> savedChunks = new ArrayList<>(slices.size());
            for (int i = 0; i < slices.size(); i++) {
                WindowTextChunker.ChunkSlice slice = slices.get(i);
                KbChunk chunk = new KbChunk();
                chunk.setId(idGenerator.nextId());
                chunk.setTenantId(tenantId);
                chunk.setDocId(docId);
                chunk.setContent(slice.content());
                chunk.setWindowContent(slice.windowContent());
                chunk.setWindowStart(slice.windowStart());
                chunk.setWindowEnd(slice.windowEnd());
                chunk.setPageNo(i + 1);
                chunk.setSyncStatus(STATUS_SYNCED);
                chunk.setCreatedBy(operatorId);
                chunk.setUpdatedBy(operatorId);
                chunkMapper.insert(chunk);
                savedChunks.add(chunk);
            }

            KbBase kbBase = kbBaseMapper.selectById(tenantId, doc.getKbId());
            String aclRoles = kbBase != null && kbBase.getAclRoles() != null ? kbBase.getAclRoles() : "";
            long categoryId = doc.getCategoryId() != null ? doc.getCategoryId() : 0L;

            // 3. 调用 ai-gateway 对核心块 content 向量化并写入 Milvus（Metadata 含 window_start/end）& ES
            List<String> contents = savedChunks.stream().map(KbChunk::getContent).toList();
            AiGatewayClient.EmbeddingResult embedRes = aiGatewayClient.embed(tenantId, BIZ_SCENE_EMBED, contents);
            List<float[]> vectors = embedRes.getVectors();
            if (vectors == null || vectors.size() != savedChunks.size()) {
                throw new IllegalStateException("向量返回数量与切片数不一致");
            }

            List<VectorStoreWriter.VectorChunkRecord> milvusRecords = new ArrayList<>(savedChunks.size());
            List<EsStoreWriter.EsChunkDoc> esDocs = new ArrayList<>(savedChunks.size());
            for (int i = 0; i < savedChunks.size(); i++) {
                KbChunk chunk = savedChunks.get(i);
                milvusRecords.add(new VectorStoreWriter.VectorChunkRecord(
                        chunk.getId(), docId, doc.getKbId(), categoryId,
                        tenantId, aclRoles, chunk.getWindowContent(),
                        chunk.getWindowStart() != null ? chunk.getWindowStart() : 0,
                        chunk.getWindowEnd() != null ? chunk.getWindowEnd() : 0,
                        vectors.get(i)));
                esDocs.add(new EsStoreWriter.EsChunkDoc(
                        chunk.getId(), docId, doc.getKbId(), categoryId,
                        tenantId, aclRoles, chunk.getContent(), chunk.getWindowContent()));
            }
            vectorStoreWriter.upsertChunks(milvusRecords);
            esStoreWriter.indexChunks(esDocs);

            // 4. 知识图谱防重复抽取：相邻 N 个核心块拼装为不重叠的约 900 字大块再抽三元组
            List<String> entityIds = extractAndWriteGraph(
                    tenantId, docId, normalizedText, slices, savedChunks, cfg.getKgMergeChunks());

            markSyncedAndResetRetry(tenantId, docId, doc);
            if (eventPublisher != null) {
                eventPublisher.publishEvent(new KbIngestionCompletedEvent(
                        tenantId, doc.getKbId(), docId, doc.getTitle(), entityIds, operatorId, Instant.now()));
            }
        } catch (RuntimeException ex) {
            log.error("文档四库摄取失败: tenantId={}, docId={}, err={}", tenantId, docId, ex.getMessage(), ex);
            String errMsg = ex.getMessage() != null && ex.getMessage().length() > 900
                    ? ex.getMessage().substring(0, 900) : ex.getMessage();
            int retries = doc.getRetryCount() != null ? doc.getRetryCount() : 0;
            documentMapper.updateSyncError(tenantId, docId, "FAILED", retries, errMsg);
            throw ex;
        }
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

        List<GraphStoreWriter.GraphEntityNode> allNodes = new ArrayList<>();
        List<GraphStoreWriter.GraphRelationEdge> allEdges = new ArrayList<>();
        Set<String> canonicalEntities = new LinkedHashSet<>();

        for (int i = 0; i < chunks.size(); i += step) {
            collectGraphFromBlock(tenantId, docId, normalizedText, slices, chunks,
                    systemPrompt, ontology.jsonSchema(), i, step, allNodes, allEdges, canonicalEntities);
        }
        graphStoreWriter.writeGraph(allNodes, allEdges);
        return new ArrayList<>(canonicalEntities);
    }

    /** 单个合并块的图谱抽取：调 LLM -> 实体消歧 -> 节点/边收集（S3776：自 extractAndWriteGraph 提取，语义不变） */
    private void collectGraphFromBlock(long tenantId,
                                       long docId,
                                       String normalizedText,
                                       List<WindowTextChunker.ChunkSlice> slices,
                                       List<KbChunk> chunks,
                                       String systemPrompt,
                                       String jsonSchema,
                                       int blockIdx,
                                       int step,
                                       List<GraphStoreWriter.GraphEntityNode> allNodes,
                                       List<GraphStoreWriter.GraphRelationEdge> allEdges,
                                       Set<String> canonicalEntities) {
        int endIdx = Math.min(chunks.size(), blockIdx + step);
        int spanStart = slices.get(blockIdx).startOffset();
        int spanEnd = slices.get(endIdx - 1).endOffset();
        String mergedBlock = normalizedText.substring(spanStart, spanEnd);

        List<Long> groupChunkIds = chunks.subList(blockIdx, endIdx).stream()
                .map(KbChunk::getId)
                .toList();
        long primaryChunkId = groupChunkIds.getFirst();

        AiGatewayClient.ChatResult chatRes = aiGatewayClient.chatCompletion(
                tenantId, BIZ_SCENE_KG, systemPrompt, mergedBlock, 0.0, jsonSchema);
        if (!StringUtils.hasText(chatRes.getContent())) {
            return;
        }
        GraphExtractResult extracted = objectMapper.readValue(
                stripJsonFence(chatRes.getContent()), GraphExtractResult.class);
        Map<String, String> nameMapping = new HashMap<>();
        collectEntities(tenantId, docId, extracted, groupChunkIds, primaryChunkId, nameMapping, allNodes, canonicalEntities);
        collectRelations(tenantId, docId, extracted, groupChunkIds, primaryChunkId, nameMapping, allEdges);
    }

    /** 实体收集：消歧后登记节点与规范名映射（S3776 拆分，语义不变） */
    private void collectEntities(long tenantId,
                                 long docId,
                                 GraphExtractResult extracted,
                                 List<Long> groupChunkIds,
                                 long primaryChunkId,
                                 Map<String, String> nameMapping,
                                 List<GraphStoreWriter.GraphEntityNode> allNodes,
                                 Set<String> canonicalEntities) {
        if (extracted.getEntities() == null) {
            return;
        }
        for (GraphExtractResult.EntityItem item : extracted.getEntities()) {
            String canonical = esStoreWriter.resolveCanonicalEntityName(
                    tenantId, item.getClassCode(), item.getName(), item.getAliases());
            nameMapping.put(item.getName(), canonical);
            canonicalEntities.add(canonical);
            allNodes.add(new GraphStoreWriter.GraphEntityNode(
                    tenantId, docId, primaryChunkId, groupChunkIds,
                    item.getClassCode(), canonical, item.getProperties()));
        }
    }

    /** 关系收集：源/目标名消歧映射（S3776 拆分，语义不变） */
    private static void collectRelations(long tenantId,
                                         long docId,
                                         GraphExtractResult extracted,
                                         List<Long> groupChunkIds,
                                         long primaryChunkId,
                                         Map<String, String> nameMapping,
                                         List<GraphStoreWriter.GraphRelationEdge> allEdges) {
        if (extracted.getRelations() == null) {
            return;
        }
        for (GraphExtractResult.RelationItem rel : extracted.getRelations()) {
            String src = nameMapping.getOrDefault(rel.getSourceName(), rel.getSourceName());
            String tgt = nameMapping.getOrDefault(rel.getTargetName(), rel.getTargetName());
            allEdges.add(new GraphStoreWriter.GraphRelationEdge(
                    tenantId, docId, primaryChunkId, groupChunkIds, src, rel.getRelationCode(), tgt));
        }
    }

    private String reconstructTextWithoutOverlap(List<KbChunk> chunks) {
        if (chunks == null || chunks.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (KbChunk chunk : chunks) {
            if (!StringUtils.hasText(chunk.getContent())) {
                continue;
            }
            String part = chunk.getContent();
            if (sb.isEmpty()) {
                sb.append(part);
                continue;
            }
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
}
