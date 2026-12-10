package com.aidemo.api.kb;

import com.aidemo.api.kb.base.entity.KbApprovalRecord;
import com.aidemo.api.kb.base.entity.KbAsyncTask;
import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.entity.KbChunk;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbApprovalRecordMapper;
import com.aidemo.api.kb.base.mapper.KbAsyncTaskMapper;
import com.aidemo.api.kb.base.mapper.KbBaseMapper;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.base.mapper.KbDocWikiRelMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.base.mapper.KbWikiPageMapper;
import com.aidemo.api.kb.base.service.ApprovalService;
import com.aidemo.api.kb.base.service.KbBaseService;
import com.aidemo.api.kb.base.service.KbCategoryService;
import com.aidemo.api.kb.base.service.KbDocumentService;
import com.aidemo.api.kb.common.approval.ApprovalStatus;
import com.aidemo.api.kb.common.approval.ApprovalTarget;
import com.aidemo.api.kb.common.approval.BizType;
import com.aidemo.api.kb.common.event.KbApprovedEvent;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.ingestion.chunk.WindowTextChunker;
import com.aidemo.api.kb.ingestion.client.AiGatewayClient;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.api.kb.ingestion.controller.KbGovernanceController;
import com.aidemo.api.kb.ingestion.graph.OntologySchemaBuilder;
import com.aidemo.api.kb.ingestion.pipeline.EmbeddingBlueGreenService;
import com.aidemo.api.kb.ingestion.pipeline.KbDualLaneDispatcher;
import com.aidemo.api.kb.ingestion.pipeline.KbDualLaneMessage;
import com.aidemo.api.kb.ingestion.pipeline.KbIngestionListener;
import com.aidemo.api.kb.ingestion.pipeline.KbIngestionOrchestrator;
import com.aidemo.api.kb.ingestion.store.EsIndexWriter;
import com.aidemo.api.kb.ingestion.store.EsStoreWriter;
import com.aidemo.api.kb.ingestion.store.GraphStoreWriter;
import com.aidemo.api.kb.ingestion.store.MilvusVectorWriter;
import com.aidemo.api.kb.ingestion.store.Neo4jGraphWriter;
import com.aidemo.api.kb.ingestion.store.VectorStoreWriter;
import com.aidemo.api.kb.ingestion.store.WikiEsWriter;
import com.aidemo.api.kb.retrieval.dto.RetrievalDtos;
import com.aidemo.api.kb.retrieval.store.HybridRetrievalStoreClient;
import com.aidemo.common.id.SnowflakeIdGenerator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.neo4j.driver.Driver;
import org.neo4j.driver.Session;
import org.neo4j.driver.TransactionCallback;
import org.neo4j.driver.TransactionContext;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Step 3A（B2-1 ~ B2-8）入库一致性与存储稳定性单元测试。
 */
@ExtendWith(MockitoExtension.class)
class Step3aStorageConsistencyTest {

    private static final long TENANT_ID = 1L;
    private static final long DOC_ID = 1001L;
    private static final long KB_ID = 10L;
    private static final long USER_ID = 88L;

    @Mock
    private KbDocumentMapper documentMapper;
    @Mock
    private KbBaseMapper kbBaseMapper;
    @Mock
    private KbChunkMapper chunkMapper;
    @Mock
    private AiGatewayClient aiGatewayClient;
    @Mock
    private OntologySchemaBuilder ontologySchemaBuilder;
    @Mock
    private VectorStoreWriter vectorStoreWriter;
    @Mock
    private EsStoreWriter esStoreWriter;
    @Mock
    private GraphStoreWriter graphStoreWriter;
    @Mock
    private KbAsyncTaskMapper taskMapper;

    @AfterEach
    void cleanup() {
        TenantContext.clear();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private KbIngestionOrchestrator newOrchestrator(IngestionProperties props) {
        AtomicLong seq = new AtomicLong(5000L);
        SnowflakeIdGenerator idGen = mock(SnowflakeIdGenerator.class);
        lenient().when(idGen.nextId()).thenAnswer(inv -> seq.incrementAndGet());
        return new KbIngestionOrchestrator(
                documentMapper,
                kbBaseMapper,
                chunkMapper,
                new WindowTextChunker(),
                aiGatewayClient,
                ontologySchemaBuilder,
                vectorStoreWriter,
                esStoreWriter,
                graphStoreWriter,
                props,
                idGen,
                new ObjectMapper()
        );
    }

    private KbDocument sampleDoc(int docVersion, String text) {
        KbDocument doc = new KbDocument();
        doc.setId(DOC_ID);
        doc.setTenantId(TENANT_ID);
        doc.setKbId(KB_ID);
        doc.setTitle("报销制度");
        doc.setDocVersion(docVersion);
        doc.setDocStatus("ACTIVE");
        doc.setContentText(text);
        doc.setRetryCount(0);
        return doc;
    }

    @Test
    void b22_versionFenceSkipsStaleFastAndSlowTasks() {
        IngestionProperties props = new IngestionProperties();
        KbIngestionOrchestrator orchestrator = newOrchestrator(props);
        KbDocument latestV2 = sampleDoc(2, "新版报销制度内容足够长，确保不会为空。");
        when(documentMapper.selectById(TENANT_ID, DOC_ID)).thenReturn(latestV2);

        // 过期 v1 快任务到达时，必须直接跳过，不得清理或覆写 v2 数据
        orchestrator.ingestFastIndex(TENANT_ID, DOC_ID, USER_ID, 1);
        orchestrator.ingestSlowSemantic(TENANT_ID, DOC_ID, USER_ID, 1);

        verify(vectorStoreWriter, never()).deleteByDoc(anyLong(), anyLong());
        verify(vectorStoreWriter, never()).upsertChunks(anyList());
        verify(esStoreWriter, never()).deleteByDoc(anyLong(), anyLong());
        verify(esStoreWriter, never()).indexChunks(anyList());
        verify(graphStoreWriter, never()).deleteByDoc(anyLong(), anyLong());
        verify(chunkMapper, never()).softDeleteByDoc(anyLong(), anyLong(), anyLong());
    }

    @Test
    void b21_zeroBlackoutReindexPreservesOldOnFailureAndDeletesOldAfterSuccess() {
        IngestionProperties props = new IngestionProperties();
        KbIngestionOrchestrator orchestrator = newOrchestrator(props);
        KbDocument docV2 = sampleDoc(2, "第二版报销流程规定差旅住宿标准与发票核验要求，内容完整清晰。");
        KbBase kb = new KbBase();
        kb.setId(KB_ID);
        kb.setTenantId(TENANT_ID);
        kb.setAclRoles("ROLE_USER");

        when(documentMapper.selectById(TENANT_ID, DOC_ID)).thenReturn(docV2);
        when(documentMapper.updateSyncStatusIfVersion(TENANT_ID, DOC_ID, "SYNCING", 2)).thenReturn(1);
        when(kbBaseMapper.selectById(TENANT_ID, KB_ID)).thenReturn(kb);

        // 场景 A：Embedding 中途失败 -> 严禁提前删除旧版 Milvus / ES，避免检索黑洞
        when(aiGatewayClient.embed(eq(TENANT_ID), anyString(), anyList()))
                .thenThrow(new IllegalStateException("GPU 显存不足"));
        assertThrows(IllegalStateException.class,
                () -> orchestrator.ingestFastIndex(TENANT_ID, DOC_ID, USER_ID, 2));
        verify(vectorStoreWriter, never()).deleteByDoc(anyLong(), anyLong());
        verify(esStoreWriter, never()).deleteByDoc(anyLong(), anyLong());
        verify(vectorStoreWriter, never()).deleteByDocExceptVersion(anyLong(), anyLong(), anyInt());
        verify(esStoreWriter, never()).deleteByDocExceptVersion(anyLong(), anyLong(), anyInt());

        // 场景 B：Embedding 与双写成功 -> 先写入 v2，再按 keepDocVersion=2 清理旧版切片
        AiGatewayClient.EmbeddingResult okEmbed = new AiGatewayClient.EmbeddingResult();
        okEmbed.setVectors(List.of(new float[]{0.1f, 0.2f}));
        when(aiGatewayClient.embed(eq(TENANT_ID), anyString(), anyList())).thenReturn(okEmbed);
        when(chunkMapper.insertBatch(anyList())).thenReturn(1);

        orchestrator.ingestFastIndex(TENANT_ID, DOC_ID, USER_ID, 2);

        InOrder order = inOrder(vectorStoreWriter, esStoreWriter);
        order.verify(vectorStoreWriter).upsertChunks(anyList());
        order.verify(vectorStoreWriter).deleteByDocExceptVersion(TENANT_ID, DOC_ID, 2);
        InOrder esOrder = inOrder(esStoreWriter);
        esOrder.verify(esStoreWriter).indexChunks(anyList());
        esOrder.verify(esStoreWriter).deleteByDocExceptVersion(TENANT_ID, DOC_ID, 2);
        verify(vectorStoreWriter, never()).deleteByDoc(anyLong(), anyLong());
        verify(esStoreWriter, never()).deleteByDoc(anyLong(), anyLong());
    }

    @Test
    void b25_leaseRecoveryAndDeadTaskReplayWorkEndToEnd() {
        KbIngestionOrchestrator mockOrchestrator = mock(KbIngestionOrchestrator.class);
        SnowflakeIdGenerator idGen = mock(SnowflakeIdGenerator.class);
        KbDualLaneDispatcher dispatcher = new KbDualLaneDispatcher(
                taskMapper, mockOrchestrator, idGen, new ObjectMapper());

        // 1. 认领执行时必须写入 lockedBy + leaseExpireAt，并透传 docVersion=3
        when(taskMapper.casClaimRunning(eq(9001L), anyString(), any(LocalDateTime.class))).thenReturn(1);
        dispatcher.executeTask(new KbDualLaneMessage(
                9001L, TENANT_ID, DOC_ID, 3, 0L,
                KbDualLaneMessage.LANE_FAST, KbDualLaneMessage.TYPE_DOC_INGEST, USER_ID));
        verify(taskMapper).casClaimRunning(eq(9001L), anyString(), any(LocalDateTime.class));
        verify(mockOrchestrator).ingestFastIndex(TENANT_ID, DOC_ID, USER_ID, 3);
        verify(taskMapper).markSucceeded(9001L);

        // 2. 租约超期扫描：第 2 次重试标 FAILED 立即重试；第 5 次标 DEAD
        KbAsyncTask tRetry = new KbAsyncTask();
        tRetry.setId(9002L);
        tRetry.setTenantId(TENANT_ID);
        tRetry.setDocId(DOC_ID);
        tRetry.setDocVersion(3);
        tRetry.setLane(KbDualLaneMessage.LANE_FAST);
        tRetry.setTaskType(KbDualLaneMessage.TYPE_DOC_INGEST);
        tRetry.setRetryCount(1);
        tRetry.setLockedBy("pod-1");

        KbAsyncTask tDead = new KbAsyncTask();
        tDead.setId(9003L);
        tDead.setTenantId(TENANT_ID);
        tDead.setDocId(DOC_ID);
        tDead.setDocVersion(3);
        tDead.setLane(KbDualLaneMessage.LANE_SLOW);
        tDead.setTaskType(KbDualLaneMessage.TYPE_DOC_INGEST);
        tDead.setRetryCount(4);
        tDead.setLockedBy("pod-2");

        when(taskMapper.selectExpiredLeases(20)).thenReturn(List.of(tRetry, tDead));
        int recovered = dispatcher.recoverExpiredLeases();
        assertEquals(2, recovered);
        verify(taskMapper).markFailed(eq(9002L), eq("FAILED"), eq(2), any(LocalDateTime.class), anyString());
        verify(taskMapper).markFailed(eq(9003L), eq("DEAD"), eq(5), eq(null), anyString());

        // 3. 治理接口分页查询死信 + 人工重放
        TenantContext.set(new TenantContext.Ctx(TENANT_ID, USER_ID, "ADMIN", Set.of("ROLE_ADMIN")));
        tDead.setStatus("DEAD");
        when(taskMapper.selectDeadTasks(TENANT_ID, 0, 20)).thenReturn(List.of(tDead));
        when(taskMapper.countDeadTasksByTenant(TENANT_ID)).thenReturn(1L);
        when(taskMapper.selectById(9003L)).thenReturn(tDead);
        when(taskMapper.replayDeadTask(TENANT_ID, 9003L)).thenReturn(1);

        KbGovernanceController controller = new KbGovernanceController(
                documentMapper, mockOrchestrator, graphStoreWriter, esStoreWriter);
        controller.setDualLaneDispatcher(dispatcher);

        Map<String, Object> deadPage = controller.listDeadTasks(1, 20).getData();
        assertEquals(1L, deadPage.get("total"));
        Map<String, Object> replayRes = controller.replayDeadTasks(
                new KbGovernanceController.DeadTaskReplayReq(9003L, null)).getData();
        assertEquals(1, replayRes.get("replayed"));
        verify(taskMapper).replayDeadTask(TENANT_ID, 9003L);
    }

    @Test
    void b24_approvalPersistsAsyncTasksInTransactionAndCompensationCoversApprovedNone() throws Exception {
        TenantContext.set(new TenantContext.Ctx(TENANT_ID, USER_ID, "USER", Set.of("ROLE_USER")));
        ApprovalTarget docTarget = mock(ApprovalTarget.class);
        when(docTarget.bizType()).thenReturn(BizType.DOC);
        when(docTarget.currentStatus(TENANT_ID, DOC_ID)).thenReturn(ApprovalStatus.PENDING);
        when(docTarget.casStatus(TENANT_ID, DOC_ID, ApprovalStatus.PENDING, ApprovalStatus.APPROVED, USER_ID))
                .thenReturn(true);

        KbApprovalRecordMapper recordMapper = mock(KbApprovalRecordMapper.class);
        ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
        SnowflakeIdGenerator idGen = mock(SnowflakeIdGenerator.class);
        when(idGen.nextId()).thenReturn(7001L, 7002L, 7003L);

        KbDualLaneDispatcher dispatcher = new KbDualLaneDispatcher(
                taskMapper, mock(KbIngestionOrchestrator.class), idGen, new ObjectMapper());
        KbDocument approvedDoc = sampleDoc(2, "ok");
        when(documentMapper.selectById(TENANT_ID, DOC_ID)).thenReturn(approvedDoc);

        ApprovalService approvalService = new ApprovalService(
                List.of(docTarget), recordMapper, idGen, publisher);
        approvalService.setDualLaneDispatcher(dispatcher);
        approvalService.setDocumentMapper(documentMapper);

        KbApprovalRecord rec = approvalService.approve(BizType.DOC, DOC_ID, "通过");
        assertNotNull(rec);
        verify(taskMapper).upsertPending(anyLong(), eq(TENANT_ID), eq(DOC_ID), eq(2), eq(0L),
                eq(KbDualLaneMessage.LANE_FAST), eq(KbDualLaneMessage.TYPE_DOC_INGEST));
        verify(taskMapper).upsertPending(anyLong(), eq(TENANT_ID), eq(DOC_ID), eq(2), eq(0L),
                eq(KbDualLaneMessage.LANE_SLOW), eq(KbDualLaneMessage.TYPE_DOC_INGEST));

        // 监听器 AFTER_COMMIT 仅投递 MQ
        KbDualLaneDispatcher spyDispatcher = mock(KbDualLaneDispatcher.class);
        KbIngestionListener listener = new KbIngestionListener(mock(KbIngestionOrchestrator.class));
        ReflectionTestUtils.setField(listener, "dualLaneDispatcher", spyDispatcher);
        ReflectionTestUtils.setField(listener, "documentMapper", documentMapper);
        listener.onKbApproved(new KbApprovedEvent(TENANT_ID, BizType.DOC, DOC_ID, USER_ID, Instant.now()));
        verify(spyDispatcher).dispatchApprovedDocMqOnly(TENANT_ID, DOC_ID, 2, USER_ID);

        // 校验 KbDocumentMapper.xml 补偿扫描 SQL 已覆盖 APPROVED + NONE > 60s 漏网文档
        String xml = Files.readString(Path.of("src/main/resources/mapper/KbDocumentMapper.xml"));
        assertTrue(xml.contains("approval_status = 'APPROVED'"));
        assertTrue(xml.contains("sync_status = 'NONE'"));
        assertTrue(xml.contains("kb_async_task"));
    }

    @Test
    void b26_b28_batchingAcrossMysqlMilvusEsEmbedAndRefreshPolicy() {
        // 1. 400 个切片在 MySQL insertBatch 按 200 条/批写入（共 2 次）
        IngestionProperties props = new IngestionProperties();
        props.getChunk().setStrategy(IngestionProperties.ChunkStrategy.WINDOW_FALLBACK);
        props.getIngestion().setChunkSize(30);
        props.getIngestion().setChunkOverlap(0);
        props.getIngestion().setWindowExpandSize(30);
        KbIngestionOrchestrator orchestrator = newOrchestrator(props);

        StringBuilder bigText = new StringBuilder();
        for (int i = 0; i < 600; i++) {
            bigText.append("第").append(i).append("条差旅报销规范与财务合规审计细则编号").append(i * 17).append("。\n");
        }
        KbDocument doc = sampleDoc(1, bigText.toString());
        KbBase kb = new KbBase();
        kb.setId(KB_ID);
        kb.setTenantId(TENANT_ID);
        kb.setAclRoles("ROLE_USER");
        when(documentMapper.selectById(TENANT_ID, DOC_ID)).thenReturn(doc);
        when(documentMapper.updateSyncStatusIfVersion(TENANT_ID, DOC_ID, "SYNCING", 1)).thenReturn(1);
        when(kbBaseMapper.selectById(TENANT_ID, KB_ID)).thenReturn(kb);
        when(chunkMapper.insertBatch(anyList())).thenAnswer(inv -> ((List<?>) inv.getArgument(0)).size());
        when(aiGatewayClient.embed(eq(TENANT_ID), anyString(), anyList())).thenAnswer(inv -> {
            List<?> inputs = inv.getArgument(2);
            AiGatewayClient.EmbeddingResult res = new AiGatewayClient.EmbeddingResult();
            List<float[]> vecs = new ArrayList<>(inputs.size());
            for (int i = 0; i < inputs.size(); i++) {
                vecs.add(new float[]{0.1f, 0.2f});
            }
            res.setVectors(vecs);
            return res;
        });

        orchestrator.ingestFastIndex(TENANT_ID, DOC_ID, USER_ID, 1);
        verify(chunkMapper, org.mockito.Mockito.atLeast(2)).insertBatch(anyList());

        // 2. Milvus 与 ES 双阈值分批（<=150 条且 <6MB）：400 条 -> 150 + 150 + 100
        List<VectorStoreWriter.VectorChunkRecord> milvusRecs = new ArrayList<>(400);
        List<EsStoreWriter.EsChunkDoc> esDocs = new ArrayList<>(400);
        for (int i = 0; i < 400; i++) {
            milvusRecs.add(new VectorStoreWriter.VectorChunkRecord(
                    i + 1L, DOC_ID, KB_ID, 0L, TENANT_ID, "ROLE_USER",
                    "chunk-" + i, 0, 10, new float[]{0.1f, 0.2f}));
            esDocs.add(new EsStoreWriter.EsChunkDoc(
                    i + 1L, DOC_ID, KB_ID, 0L, TENANT_ID, "ROLE_USER",
                    "title", "content-" + i, "window-" + i));
        }
        List<List<VectorStoreWriter.VectorChunkRecord>> milvusBatches =
                MilvusVectorWriter.partitionBatches(milvusRecs, 150, 6L * 1024 * 1024);
        assertEquals(3, milvusBatches.size());
        assertEquals(150, milvusBatches.get(0).size());
        assertEquals(150, milvusBatches.get(1).size());
        assertEquals(100, milvusBatches.get(2).size());

        List<List<EsStoreWriter.EsChunkDoc>> esBatches =
                EsIndexWriter.partitionBatches(esDocs, 150, 6L * 1024 * 1024);
        assertEquals(3, esBatches.size());
        assertEquals(150, esBatches.get(0).size());
        assertEquals(150, esBatches.get(1).size());
        assertEquals(100, esBatches.get(2).size());

        // 3. Embedding 字符数 + 条数双阈值分批（<=64 条且 <=32000 字符）
        List<String> longTexts = List.of("a".repeat(20_000), "b".repeat(20_000), "c".repeat(100));
        List<List<String>> embedBatches = AiGatewayClient.partitionEmbedBatches(longTexts, 64, 32_000);
        assertEquals(2, embedBatches.size());
        assertEquals(1, embedBatches.get(0).size());
        assertEquals(2, embedBatches.get(1).size());
    }

    @Test
    void b27_milvusFilterIncludesEmbeddingModelVersionAndRedisBlueGreenSync() {
        RetrievalDtos.PreFilter pf = new RetrievalDtos.PreFilter(Set.of("DEPT_RD"), null, null, false);
        String filter = HybridRetrievalStoreClient.buildMilvusFilter(
                TENANT_ID, KB_ID, null, null, null, Set.of("ROLE_USER"), pf, "bge-m3-v2");
        assertTrue(filter.contains("embedding_model_version == \"bge-m3-v2\""));
        assertTrue(filter.contains("acl_mode == \"SPACE_INHERIT\""));

        // 蓝绿切流写入 Redis 并支持多 Pod 读取
        IngestionProperties props = new IngestionProperties();
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.get(EmbeddingBlueGreenService.REDIS_KEY_ACTIVE_COLLECTION))
                .thenReturn("kb_chunk_vec_v2");
        when(valueOps.get(EmbeddingBlueGreenService.REDIS_KEY_ACTIVE_MODEL_VERSION))
                .thenReturn("v2");

        EmbeddingBlueGreenService blueGreen = new EmbeddingBlueGreenService(
                documentMapper, kbBaseMapper, chunkMapper, aiGatewayClient, vectorStoreWriter, props);
        blueGreen.setStringRedisTemplate(redis);
        ReflectionTestUtils.setField(blueGreen, "lastStatus",
                new java.util.concurrent.atomic.AtomicReference<>(
                        new EmbeddingBlueGreenService.BlueGreenStatus(
                                "v1", "kb_chunk_vec", "v2", "kb_chunk_vec_v2", 10L, 10L, true, "READY_TO_SWITCH")));

        EmbeddingBlueGreenService.BlueGreenStatus switched =
                blueGreen.verifyAndSwitch("v2", "kb_chunk_vec_v2");
        assertEquals("SWITCHED", switched.state());
        verify(valueOps).set(EmbeddingBlueGreenService.REDIS_KEY_ACTIVE_COLLECTION, "kb_chunk_vec_v2");
        verify(valueOps).set(EmbeddingBlueGreenService.REDIS_KEY_ACTIVE_MODEL_VERSION, "v2");

        EmbeddingBlueGreenService.ActiveEmbeddingConfig active = blueGreen.resolveActiveConfig();
        assertEquals("kb_chunk_vec_v2", active.collection());
        assertEquals("v2", active.modelVersion());
    }

    @Test
    @SuppressWarnings("unchecked")
    void b23_neo4jUsesDocIdsArrayAndWikiEsDeleteRunsAfterCommit() {
        // 1. Neo4j deleteByDoc 执行关系清理 + doc_ids 摘除 + 仅孤儿无引用节点删除
        Driver driver = mock(Driver.class);
        Session session = mock(Session.class);
        TransactionContext tx = mock(TransactionContext.class);
        when(driver.session()).thenReturn(session);
        when(session.executeWrite(any(TransactionCallback.class))).thenAnswer(inv -> {
            TransactionCallback<?> cb = inv.getArgument(0);
            return cb.execute(tx);
        });

        IngestionProperties props = new IngestionProperties();
        props.getNeo4j().setEnabled(true);
        Neo4jGraphWriter neo4jWriter = new Neo4jGraphWriter(props);
        ReflectionTestUtils.setField(neo4jWriter, "driver", driver);

        neo4jWriter.deleteByDoc(TENANT_ID, DOC_ID);
        verify(tx).run(contains("DELETE r"), eq(Map.of("tenantId", TENANT_ID, "docId", DOC_ID)));
        verify(tx).run(contains("n.doc_ids = [d IN coalesce(n.doc_ids, []) WHERE d <> $docId]"),
                eq(Map.of("tenantId", TENANT_ID, "docId", DOC_ID)));
        verify(tx).run(contains("size(coalesce(n.doc_ids, [])) = 0"), eq(Map.of("tenantId", TENANT_ID)));

        // 2. KbDocumentService#markRelatedWikiNeedReview 将 wikiEsWriter.deleteWikiPage 延后到 afterCommit
        KbDocWikiRelMapper relMapper = mock(KbDocWikiRelMapper.class);
        KbWikiPageMapper wikiMapper = mock(KbWikiPageMapper.class);
        WikiEsWriter wikiEsWriter = mock(WikiEsWriter.class);
        KbDocumentService docService = new KbDocumentService(
                documentMapper, chunkMapper, mock(KbBaseService.class), mock(KbCategoryService.class), mock(SnowflakeIdGenerator.class));
        ReflectionTestUtils.setField(docService, "docWikiRelMapper", relMapper);
        ReflectionTestUtils.setField(docService, "wikiPageMapper", wikiMapper);
        ReflectionTestUtils.setField(docService, "wikiEsWriter", wikiEsWriter);

        when(relMapper.selectWikiIdsByDoc(TENANT_ID, DOC_ID)).thenReturn(List.of(301L));

        TransactionSynchronizationManager.initSynchronization();
        ReflectionTestUtils.invokeMethod(docService, "markRelatedWikiNeedReview", TENANT_ID, DOC_ID, USER_ID);
        verify(wikiEsWriter, never()).deleteWikiPage(anyLong(), anyLong());

        for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
            sync.afterCommit();
        }
        verify(wikiEsWriter, atLeastOnce()).deleteWikiPage(TENANT_ID, 301L);
    }

    private static String contains(String sub) {
        return org.mockito.ArgumentMatchers.argThat(s -> s != null && s.contains(sub));
    }
}
