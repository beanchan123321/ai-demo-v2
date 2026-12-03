package com.aidemo.api.kb.eval.service;

import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.entity.KbChunk;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbBaseMapper;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.base.service.KbBaseService;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.eval.entity.KbEvalCase;
import com.aidemo.api.kb.eval.entity.KbEvalRun;
import com.aidemo.api.kb.eval.mapper.KbEvalMapper;
import com.aidemo.api.kb.ingestion.client.AiGatewayClient;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.api.kb.ingestion.pipeline.EmbeddingBlueGreenService;
import com.aidemo.api.kb.ingestion.store.MilvusVectorWriter;
import com.aidemo.api.kb.ingestion.store.VectorStoreWriter;
import com.aidemo.api.kb.retrieval.dto.IntentResult;
import com.aidemo.api.kb.retrieval.dto.RetrievalDtos;
import com.aidemo.api.kb.retrieval.intent.IntentFunnelService;
import com.aidemo.api.kb.retrieval.merge.WindowIntervalMerger;
import com.aidemo.api.kb.retrieval.pipeline.KbRetrievalService;
import com.aidemo.api.kb.retrieval.store.RetrievalStoreClient;
import com.aidemo.api.kb.retrieval.trace.KbRagTraceMapper;
import com.aidemo.api.kb.retrieval.trace.KbRagTraceService;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class KbPhase3ObsAndBlueGreenTest {

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void fastPathAndTimeoutDegradationWorkProperly() {
        IntentFunnelService funnel = mock(IntentFunnelService.class);
        RetrievalStoreClient storeClient = mock(RetrievalStoreClient.class);
        AiGatewayClient aiClient = mock(AiGatewayClient.class);
        IngestionProperties props = new IngestionProperties();
        props.getRetrieval().setTierTimeoutMs(250L);

        KbRetrievalService service = new KbRetrievalService(
                funnel, storeClient, aiClient, new WindowIntervalMerger(), props);

        IntentResult fastIntent = new IntentResult();
        fastIntent.setL1Intent(IntentResult.L1Intent.WIKI_LOOKUP);
        fastIntent.setRewrittenQuery("什么是RAG");
        fastIntent.setNeedDetail(false);
        fastIntent.setNeedGraph(false);
        when(funnel.analyze(1L, "什么是RAG")).thenReturn(fastIntent);
        when(storeClient.searchWiki(eq(1L), anySet(), any(), any(), anyString(), anyInt()))
                .thenReturn(List.of(new RetrievalDtos.WikiHit(1L, "RAG", "检索增强生成", 0.9)));

        RetrievalDtos.RetrievalContext fastCtx = service.retrieve(1L, Set.of("USER"), 10L, null, "什么是RAG");
        assertEquals("FAST", fastCtx.getTrace().getPathMode());
        assertTrue(fastCtx.getTrace().isWikiShortCircuit());

        // 超时降级测试：模拟 BM25 阻塞超过 250ms
        IntentResult slowIntent = new IntentResult();
        slowIntent.setL1Intent(IntentResult.L1Intent.COMPLEX_QA);
        slowIntent.setRewrittenQuery("复杂规则");
        when(funnel.analyze(1L, "复杂规则")).thenReturn(slowIntent);
        when(storeClient.searchWiki(eq(1L), anySet(), any(), any(), anyString(), anyInt())).thenReturn(List.of());
        when(storeClient.searchBm25(eq(1L), anySet(), any(), anyList(), anyString(), anyInt())).thenAnswer(inv -> {
            Thread.sleep(600L);
            return List.of();
        });
        when(aiClient.embed(eq(1L), anyString(), anyList())).thenReturn(new AiGatewayClient.EmbeddingResult());

        RetrievalDtos.RetrievalContext timeoutCtx = service.retrieve(1L, Set.of("USER"), 10L, null, "复杂规则");
        assertEquals("AGENTIC_PARALLEL", timeoutCtx.getTrace().getPathMode());
        assertNotNull(timeoutCtx.getTrace());
    }

    @Test
    void milvusRejectsMixedModelVersionAndBlueGreenSwitchesAfterVerify() {
        IngestionProperties props = new IngestionProperties();
        props.getMilvus().setEnabled(true);
        props.getMilvus().setActiveModelVersion("v1");
        props.getMilvus().setStrictModelVersionGuard(true);

        MilvusVectorWriter writer = new MilvusVectorWriter(props);
        VectorStoreWriter.VectorChunkRecord v2Rec = new VectorStoreWriter.VectorChunkRecord(
                1L, 10L, 20L, 30L, 1L, "", "内容", 0, 10, new float[]{0.1f},
                "标题", "", "", 1, "", "ACTIVE", "", "", 1.0, "v2");
        assertThrows(IllegalStateException.class, () -> writer.upsertChunks(List.of(v2Rec)));

        // 蓝绿重建与校验切流
        KbDocumentMapper docMapper = mock(KbDocumentMapper.class);
        KbBaseMapper baseMapper = mock(KbBaseMapper.class);
        KbChunkMapper chunkMapper = mock(KbChunkMapper.class);
        AiGatewayClient aiClient = mock(AiGatewayClient.class);
        VectorStoreWriter vecWriter = mock(VectorStoreWriter.class);

        KbDocument doc = new KbDocument();
        doc.setId(10L);
        doc.setKbId(20L);
        doc.setCategoryId(30L);
        doc.setTitle("蓝绿测试文档");
        doc.setApprovalStatus("APPROVED");
        when(docMapper.selectAllActiveDocIdsByTenant(1L)).thenReturn(List.of(10L));
        when(docMapper.selectById(1L, 10L)).thenReturn(doc);

        KbChunk chunk = new KbChunk();
        chunk.setId(100L);
        chunk.setDocId(10L);
        chunk.setContent("测试切片内容");
        chunk.setWindowContent("测试切片内容");
        chunk.setWindowStart(0);
        chunk.setWindowEnd(6);
        when(chunkMapper.selectByDoc(1L, 10L)).thenReturn(List.of(chunk));
        when(baseMapper.selectById(1L, 20L)).thenReturn(new KbBase());

        AiGatewayClient.EmbeddingResult emb = new AiGatewayClient.EmbeddingResult();
        emb.setVectors(List.of(new float[]{0.2f, 0.3f}));
        when(aiClient.embed(eq(1L), anyString(), anyList())).thenReturn(emb);
        when(vecWriter.countCollectionEntities("kb_chunk_vec_v2")).thenReturn(1L);

        EmbeddingBlueGreenService bgService = new EmbeddingBlueGreenService(
                docMapper, baseMapper, chunkMapper, aiClient, vecWriter, props);

        // 未重建前禁止切流
        assertThrows(BusinessException.class, () -> bgService.verifyAndSwitch("v2", "kb_chunk_vec_v2"));

        EmbeddingBlueGreenService.BlueGreenStatus rebuildStatus =
                bgService.rebuildTargetCollection(1L, null, "v2", "kb_chunk_vec_v2");
        assertTrue(rebuildStatus.verified());
        assertEquals("READY_TO_SWITCH", rebuildStatus.state());

        EmbeddingBlueGreenService.BlueGreenStatus switched =
                bgService.verifyAndSwitch("v2", "kb_chunk_vec_v2");
        assertEquals("SWITCHED", switched.state());
        assertEquals("kb_chunk_vec_v2", props.getMilvus().getCollection());
        assertEquals("v2", props.getMilvus().getActiveModelVersion());
    }

    @Test
    void ragTracePersistsAndDislikeFeedbackSeeds25ScenariosRegression() {
        KbRagTraceMapper traceMapper = mock(KbRagTraceMapper.class);
        KbRagTraceService traceService = new KbRagTraceService();
        traceService.setTraceMapper(traceMapper);

        RetrievalDtos.RetrievalContext ctx = new RetrievalDtos.RetrievalContext();
        ctx.getTrace().setRewrittenQuery("年假如何申请");
        ctx.getTrace().setRouteTarget("KB");
        ctx.getTrace().setPathMode("AGENTIC_PARALLEL");
        ctx.getTrace().setRetrievalLatencyMs(42L);
        ctx.setMergedPassages(List.of(new RetrievalDtos.MergedPassage(10L, List.of(100L), 0, 20, "年假规定")));

        traceService.recordTrace(1L, "trace-xyz", 55L, 20L, 9L, "年假怎么请", ctx, "system prompt");
        ArgumentCaptor<Map<String, Object>> traceCap = ArgumentCaptor.forClass(Map.class);
        verify(traceMapper).insert(traceCap.capture());
        assertEquals("trace-xyz", traceCap.getValue().get("traceId"));
        assertEquals("年假怎么请", traceCap.getValue().get("rawQuery"));

        // 从 Trace 一键沉淀用例 + 生成 25 类标准回归集
        KbEvalMapper evalMapper = mock(KbEvalMapper.class);
        KbBaseService baseService = mock(KbBaseService.class);
        KbRetrievalService retrievalService = mock(KbRetrievalService.class);
        KbEvalService evalService = new KbEvalService(
                evalMapper, baseService, retrievalService, new SnowflakeIdGenerator(1, 1));
        evalService.setRagTraceService(traceService);

        TenantContext.set(new TenantContext.Ctx(1L, 9L, "tester", Set.of("USER")));
        KbBase kbBase = new KbBase();
        kbBase.setId(20L);
        when(baseService.get(20L)).thenReturn(kbBase);
        when(traceMapper.selectByTraceId(1L, "trace-xyz")).thenReturn(Map.of("raw_query", "年假怎么请"));

        KbEvalCase fromTrace = evalService.createCaseFromTrace(20L, "trace-xyz", List.of(10L), List.of("年假"));
        assertEquals("TRACE_FEEDBACK", fromTrace.getScenarioCode());
        assertEquals("trace-xyz", fromTrace.getSourceTraceId());
        assertEquals("年假怎么请", fromTrace.getQuestion());

        when(evalMapper.selectCasesByKb(1L, 20L)).thenReturn(List.of());
        List<KbEvalCase> seeded25 = evalService.seedStandard25Scenarios(20L);
        assertEquals(25, seeded25.size());
        assertEquals(25, seeded25.stream().map(KbEvalCase::getScenarioCode).distinct().count());

        // 验证 25 类标准集跑批
        when(evalMapper.selectEnabledCasesByKb(1L, 20L)).thenReturn(seeded25);
        when(retrievalService.retrieve(eq(1L), anySet(), eq(20L), isNull(), anyString()))
                .thenAnswer(inv -> {
                    RetrievalDtos.RetrievalContext rc = new RetrievalDtos.RetrievalContext();
                    rc.setMergedPassages(List.of(new RetrievalDtos.MergedPassage(
                            1L, List.of(1L), 0, 100,
                            "ACTIVE 最新 年假 病假 不得 禁止 工号 办公 附件 标准 无权 隔离 计算 补贴 归档 删除 未收录 例外 条款 超时 审批 绩效 考核 安全 docId 向量 版本 百科 去重 财务 研发 权限 实时 本体 Kubernetes 跳过 trace Java开发")));
                    return rc;
                });
        KbEvalRun run = evalService.runEval(20L);
        assertEquals(25, run.getTotalCases());
        assertEquals(1.0, run.getHitRateAt5().doubleValue());
        assertEquals(1.0, run.getKeywordHitRate().doubleValue());
    }
}
