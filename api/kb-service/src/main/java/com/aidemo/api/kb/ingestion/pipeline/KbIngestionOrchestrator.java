package com.aidemo.api.kb.ingestion.pipeline;

import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.entity.KbChunk;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbBaseMapper;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.ingestion.chunk.WindowTextChunker;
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
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * kb-service Phase 1 四库写入编排器：
 * MySQL (SYNCING->SYNCED/FAILED) + Milvus + Elasticsearch + Neo4j。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KbIngestionOrchestrator {

    private static final String BIZ_SCENE_EMBED = "kb-chunk-embed";
    private static final String BIZ_SCENE_KG = "kb-kg-extract";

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

    public void ingestApprovedDocument(long tenantId, long docId, long operatorId) {
        KbDocument doc = documentMapper.selectById(tenantId, docId);
        if (doc == null) {
            log.warn("文档不存在或已删除，跳过摄取: tenantId={}, docId={}", tenantId, docId);
            return;
        }
        List<KbChunk> existingChunks = chunkMapper.selectByDoc(tenantId, docId);
        String rawText = existingChunks.stream()
                .map(KbChunk::getContent)
                .filter(StringUtils::hasText)
                .collect(Collectors.joining("\n"));
        ingestText(tenantId, doc, rawText, operatorId);
    }

    public void ingestText(long tenantId, KbDocument doc, String rawText, long operatorId) {
        long docId = doc.getId();
        documentMapper.updateSyncStatus(tenantId, docId, "SYNCING");
        try {
            // 1. 按 doc_id 清理三库旧数据，保证幂等重写
            vectorStoreWriter.deleteByDoc(tenantId, docId);
            esStoreWriter.deleteByDoc(tenantId, docId);
            graphStoreWriter.deleteByDoc(tenantId, docId);

            if (!StringUtils.hasText(rawText)) {
                documentMapper.updateSyncStatus(tenantId, docId, "SYNCED");
                return;
            }

            // 2. 前后比例上下文切片并落盘 kb_chunk
            List<WindowTextChunker.ChunkSlice> slices = chunker.split(
                    rawText,
                    properties.getIngestion().getChunkSize(),
                    properties.getIngestion().getContextRatio()
            );
            chunkMapper.softDeleteByDoc(tenantId, docId, operatorId);

            List<KbChunk> savedChunks = new ArrayList<>(slices.size());
            for (int i = 0; i < slices.size(); i++) {
                WindowTextChunker.ChunkSlice slice = slices.get(i);
                KbChunk chunk = new KbChunk();
                chunk.setId(idGenerator.nextId());
                chunk.setTenantId(tenantId);
                chunk.setDocId(docId);
                chunk.setContent(slice.content());
                chunk.setWindowContent(slice.windowContent());
                chunk.setPageNo(i + 1);
                chunk.setSyncStatus("SYNCED");
                chunk.setCreatedBy(operatorId);
                chunk.setUpdatedBy(operatorId);
                chunkMapper.insert(chunk);
                savedChunks.add(chunk);
            }

            KbBase kbBase = kbBaseMapper.selectById(tenantId, doc.getKbId());
            String aclRoles = kbBase != null && kbBase.getAclRoles() != null ? kbBase.getAclRoles() : "";
            long categoryId = doc.getCategoryId() != null ? doc.getCategoryId() : 0L;

            // 3. 调用 ai-gateway 对 content 向量化并写入 Milvus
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
                        tenantId, aclRoles, chunk.getWindowContent(), vectors.get(i)));
                esDocs.add(new EsStoreWriter.EsChunkDoc(
                        chunk.getId(), docId, doc.getKbId(), categoryId,
                        tenantId, aclRoles, chunk.getContent(), chunk.getWindowContent()));
            }
            vectorStoreWriter.upsertChunks(milvusRecords);
            esStoreWriter.indexChunks(esDocs);

            // 4. 基于已审批本体 + JSON Schema 抽取图谱并消歧写入 Neo4j
            extractAndWriteGraph(tenantId, docId, savedChunks);

            documentMapper.updateSyncStatus(tenantId, docId, "SYNCED");
        } catch (RuntimeException ex) {
            log.error("文档四库摄取失败: tenantId={}, docId={}, err={}", tenantId, docId, ex.getMessage(), ex);
            documentMapper.updateSyncStatus(tenantId, docId, "FAILED");
            throw ex;
        }
    }

    private void extractAndWriteGraph(long tenantId, long docId, List<KbChunk> chunks) {
        OntologySchemaBuilder.OntologySnapshot ontology = ontologySchemaBuilder.buildForTenant(tenantId);
        if (ontology.empty()) {
            return;
        }
        String systemPrompt = "你是企业知识图谱抽取专家。请严格按以下本体定义和 JSON Schema 从文本中抽取实体和关系：\n"
                + ontology.promptDescription();

        List<GraphStoreWriter.GraphEntityNode> allNodes = new ArrayList<>();
        List<GraphStoreWriter.GraphRelationEdge> allEdges = new ArrayList<>();

        for (KbChunk chunk : chunks) {
            AiGatewayClient.ChatResult chatRes = aiGatewayClient.chatCompletion(
                    tenantId, BIZ_SCENE_KG, systemPrompt, chunk.getWindowContent(), 0.0, ontology.jsonSchema());
            if (!StringUtils.hasText(chatRes.getContent())) {
                continue;
            }
            GraphExtractResult extracted = objectMapper.readValue(chatRes.getContent(), GraphExtractResult.class);
            Map<String, String> nameMapping = new HashMap<>();
            if (extracted.getEntities() != null) {
                for (GraphExtractResult.EntityItem item : extracted.getEntities()) {
                    String canonical = esStoreWriter.resolveCanonicalEntityName(
                            tenantId, item.getClassCode(), item.getName(), item.getAliases());
                    nameMapping.put(item.getName(), canonical);
                    allNodes.add(new GraphStoreWriter.GraphEntityNode(
                            tenantId, docId, chunk.getId(),
                            item.getClassCode(), canonical, item.getProperties()));
                }
            }
            if (extracted.getRelations() != null) {
                for (GraphExtractResult.RelationItem rel : extracted.getRelations()) {
                    String src = nameMapping.getOrDefault(rel.getSourceName(), rel.getSourceName());
                    String tgt = nameMapping.getOrDefault(rel.getTargetName(), rel.getTargetName());
                    allEdges.add(new GraphStoreWriter.GraphRelationEdge(
                            tenantId, docId, chunk.getId(), src, rel.getRelationCode(), tgt));
                }
            }
        }
        graphStoreWriter.writeGraph(allNodes, allEdges);
    }
}
