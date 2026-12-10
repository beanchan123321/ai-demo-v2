package com.aidemo.api.kb.ingestion.pipeline;

import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.entity.KbChunk;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbBaseMapper;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.common.approval.ApprovalStatus;
import com.aidemo.api.kb.ingestion.chunk.WindowTextChunker;
import com.aidemo.api.kb.ingestion.client.AiGatewayClient;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.api.kb.ingestion.graph.OntologySchemaBuilder;
import com.aidemo.api.kb.ingestion.store.EsStoreWriter;
import com.aidemo.api.kb.ingestion.store.GraphStoreWriter;
import com.aidemo.api.kb.ingestion.store.VectorStoreWriter;
import com.aidemo.api.kb.ontology.entity.OntClass;
import com.aidemo.api.kb.ontology.entity.OntRelation;
import com.aidemo.api.kb.ontology.mapper.OntClassMapper;
import com.aidemo.api.kb.ontology.mapper.OntPropertyMapper;
import com.aidemo.api.kb.ontology.mapper.OntRelationMapper;
import com.aidemo.common.id.SnowflakeIdGenerator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class KbIngestionOrchestratorTest {

    @Mock
    private KbDocumentMapper documentMapper;
    @Mock
    private KbBaseMapper kbBaseMapper;
    @Mock
    private KbChunkMapper chunkMapper;
    @Mock
    private AiGatewayClient aiGatewayClient;
    @Mock
    private OntClassMapper ontClassMapper;
    @Mock
    private OntPropertyMapper ontPropertyMapper;
    @Mock
    private OntRelationMapper ontRelationMapper;
    @Mock
    private VectorStoreWriter vectorStoreWriter;
    @Mock
    private EsStoreWriter esStoreWriter;
    @Mock
    private GraphStoreWriter graphStoreWriter;

    private KbIngestionOrchestrator orchestrator;

    @BeforeEach
    void setUp() {
        IngestionProperties props = new IngestionProperties();
        props.getIngestion().setChunkSize(60);
        props.getIngestion().setChunkOverlap(10);
        props.getIngestion().setWindowExpandSize(40);
        props.getIngestion().setKgMergeChunks(3);

        ObjectMapper objectMapper = new ObjectMapper();
        OntologySchemaBuilder schemaBuilder = new OntologySchemaBuilder(
                ontClassMapper, ontPropertyMapper, ontRelationMapper, objectMapper);
        orchestrator = new KbIngestionOrchestrator(
                documentMapper, kbBaseMapper, chunkMapper, new WindowTextChunker(),
                aiGatewayClient, schemaBuilder, vectorStoreWriter, esStoreWriter,
                graphStoreWriter, props, new SnowflakeIdGenerator(1, 1), objectMapper);
    }

    @Test
    void ingestApprovedDocumentShouldMerge3ChunksForKgAndWriteWindowOffsets() {
        long tenantId = 1L;
        long docId = 1001L;

        KbDocument doc = new KbDocument();
        doc.setId(docId);
        doc.setTenantId(tenantId);
        doc.setKbId(10L);
        doc.setCategoryId(20L);
        doc.setTitle("企业智能中枢架构设计");

        // 约 140 字文本，chunkSize=60/overlap=10 时会切成 3 个核心块
        KbChunk oldChunk = new KbChunk();
        oldChunk.setDocId(docId);
        oldChunk.setContent("张三负责企业智能中枢架构设计。企业智能中枢包含知识库服务与检索网关。"
                + "向量检索写入Milvus集合并保留前后扩展上下文窗口。知识图谱通过三块合并抽取减少重复Token消耗。");

        KbBase kb = new KbBase();
        kb.setId(10L);
        kb.setAclRoles("ROLE_ADMIN,ROLE_RD");

        OntClass personClass = new OntClass();
        personClass.setId(1L);
        personClass.setCode("Person");
        personClass.setName("人员");
        personClass.setApprovalStatus(ApprovalStatus.APPROVED.name());

        OntClass systemClass = new OntClass();
        systemClass.setId(2L);
        systemClass.setCode("System");
        systemClass.setName("系统");
        systemClass.setApprovalStatus(ApprovalStatus.APPROVED.name());

        OntRelation ownsRel = new OntRelation();
        ownsRel.setId(3L);
        ownsRel.setSourceClassId(1L);
        ownsRel.setTargetClassId(2L);
        ownsRel.setCode("OWNS");
        ownsRel.setName("负责");

        when(documentMapper.selectById(tenantId, docId)).thenReturn(doc);
        when(chunkMapper.selectByDoc(tenantId, docId)).thenReturn(List.of(oldChunk));
        when(kbBaseMapper.selectById(tenantId, 10L)).thenReturn(kb);
        when(ontClassMapper.selectAll(tenantId)).thenReturn(List.of(personClass, systemClass));
        when(ontPropertyMapper.selectByClass(eq(tenantId), anyLong())).thenReturn(List.of());
        when(ontRelationMapper.selectByClass(tenantId, null)).thenReturn(List.of(ownsRel));

        AiGatewayClient.EmbeddingResult embedRes = new AiGatewayClient.EmbeddingResult();
        embedRes.setModel("embedding-3");
        embedRes.setVectors(List.of(new float[]{0.1f}, new float[]{0.2f}, new float[]{0.3f}));
        when(aiGatewayClient.embed(eq(tenantId), eq("kb-chunk-embed"), anyList())).thenReturn(embedRes);

        AiGatewayClient.ChatResult chatRes = new AiGatewayClient.ChatResult();
        chatRes.setModel("deepseek-chat");
        chatRes.setContent("""
                {
                  "entities": [
                    {"name": "张三", "classCode": "Person", "aliases": ["San Zhang"], "properties": {}},
                    {"name": "企业智能中枢", "classCode": "System", "aliases": [], "properties": {}}
                  ],
                  "relations": [
                    {"sourceName": "张三", "relationCode": "OWNS", "targetName": "企业智能中枢"}
                  ]
                }
                """);
        when(aiGatewayClient.chatCompletion(eq(tenantId), eq("kb-kg-extract"), anyString(), anyString(), eq(0.0), anyString()))
                .thenReturn(chatRes);

        when(esStoreWriter.resolveCanonicalEntityName(eq(tenantId), eq("Person"), eq("张三"), anyList()))
                .thenReturn("张三（架构师）");
        when(esStoreWriter.resolveCanonicalEntityName(eq(tenantId), eq("System"), eq("企业智能中枢"), anyList()))
                .thenReturn("企业智能中枢");

        orchestrator.ingestApprovedDocument(tenantId, docId, 99L);

        InOrder order = inOrder(documentMapper, vectorStoreWriter, esStoreWriter, graphStoreWriter);
        order.verify(documentMapper).updateSyncStatus(tenantId, docId, "SYNCING");
        order.verify(vectorStoreWriter).upsertChunks(anyList());
        order.verify(vectorStoreWriter).deleteByDocExceptVersion(tenantId, docId, 1);
        order.verify(graphStoreWriter).deleteByDoc(tenantId, docId);
        verify(esStoreWriter).indexChunks(anyList());
        verify(esStoreWriter).deleteByDocExceptVersion(tenantId, docId, 1);
        order.verify(graphStoreWriter).writeGraph(anyList(), anyList());
        order.verify(documentMapper).updateSyncStatus(tenantId, docId, "SYNCED");

        // 3 个核心块只调用 1 次图谱抽取，不重复抽取
        verify(aiGatewayClient, times(1))
                .chatCompletion(eq(tenantId), eq("kb-kg-extract"), anyString(), anyString(), eq(0.0), anyString());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<VectorStoreWriter.VectorChunkRecord>> vecCaptor = ArgumentCaptor.forClass(List.class);
        verify(vectorStoreWriter).upsertChunks(vecCaptor.capture());
        assertEquals(3, vecCaptor.getValue().size());
        assertEquals(0, vecCaptor.getValue().getFirst().windowStart());
        assertTrue(vecCaptor.getValue().getFirst().windowEnd() > 0);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<EsStoreWriter.EsChunkDoc>> esCaptor = ArgumentCaptor.forClass(List.class);
        verify(esStoreWriter).indexChunks(esCaptor.capture());
        assertEquals(3, esCaptor.getValue().size());
        assertEquals("企业智能中枢架构设计", esCaptor.getValue().getFirst().title());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<GraphStoreWriter.GraphRelationEdge>> edgeCaptor = ArgumentCaptor.forClass(List.class);
        verify(graphStoreWriter).writeGraph(anyList(), edgeCaptor.capture());
        assertEquals(1, edgeCaptor.getValue().size());
        assertEquals(3, edgeCaptor.getValue().getFirst().chunkIds().size());
    }

    @Test
    void gatewayFailureShouldMarkDocumentSyncFailed() {
        long tenantId = 1L;
        long docId = 1002L;

        KbDocument doc = new KbDocument();
        doc.setId(docId);
        doc.setTenantId(tenantId);
        doc.setKbId(10L);

        KbChunk oldChunk = new KbChunk();
        oldChunk.setDocId(docId);
        oldChunk.setContent("测试异常回滚状态的完整文档切片内容，确保长度满足质量过滤阈值。");

        when(documentMapper.selectById(tenantId, docId)).thenReturn(doc);
        when(chunkMapper.selectByDoc(tenantId, docId)).thenReturn(List.of(oldChunk));
        when(aiGatewayClient.embed(eq(tenantId), eq("kb-chunk-embed"), anyList()))
                .thenThrow(new RuntimeException("gateway timeout"));

        assertThrows(RuntimeException.class, () -> orchestrator.ingestApprovedDocument(tenantId, docId, 99L));
        verify(documentMapper).updateSyncStatus(tenantId, docId, "SYNCING");
        verify(documentMapper).updateSyncError(tenantId, docId, "FAILED", 0, "gateway timeout");
    }
}
