package com.aidemo.api.kb;

import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.chat.entity.KbChatMessage;
import com.aidemo.api.kb.chat.service.CoreferenceResolver;
import com.aidemo.api.kb.chat.service.KbChatService;
import com.aidemo.api.kb.ingestion.client.AiGatewayClient;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.api.kb.ingestion.graph.OntologySchemaBuilder;
import com.aidemo.api.kb.retrieval.dto.IntentResult;
import com.aidemo.api.kb.retrieval.dto.RetrievalDtos;
import com.aidemo.api.kb.retrieval.intent.IntentFunnelService;
import com.aidemo.api.kb.retrieval.mapper.KbKnowledgeGapMapper;
import com.aidemo.api.kb.retrieval.merge.WindowIntervalMerger;
import com.aidemo.api.kb.retrieval.pipeline.KbRetrievalService;
import com.aidemo.api.kb.retrieval.pipeline.MmrReranker;
import com.aidemo.api.kb.retrieval.store.RetrievalStoreClient;
import com.aidemo.common.id.SnowflakeIdGenerator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Step 4（B3-1 ~ B3-7 & B4-4/B4-5）在线检索路由、精排/Prompt 与缺口去重单测。
 */
@ExtendWith(MockitoExtension.class)
class Step4OnlineRetrievalAndPromptTest {

    private static final long TENANT_ID = 1L;
    private static final long KB_ID = 10L;

    @Mock
    private IntentFunnelService intentFunnelService;
    @Mock
    private RetrievalStoreClient storeClient;
    @Mock
    private AiGatewayClient aiGatewayClient;
    @Mock
    private KbDocumentMapper documentMapper;
    @Mock
    private KbKnowledgeGapMapper gapMapper;

    private KbRetrievalService newRetrievalService(IngestionProperties props) {
        KbRetrievalService svc = new KbRetrievalService(
                intentFunnelService, storeClient, aiGatewayClient, new WindowIntervalMerger(), props);
        svc.setDocumentMapper(documentMapper);
        svc.setGapMapper(gapMapper);
        svc.setIdGenerator(new SnowflakeIdGenerator(1, 1));
        return svc;
    }

    @Test
    void b31_coreferenceSkipsTopicSwitchAndL2PreservesNegationQualifiers() {
        IngestionProperties props = new IngestionProperties();
        CoreferenceResolver resolver = new CoreferenceResolver(aiGatewayClient, props);

        KbChatMessage prevUser = new KbChatMessage();
        prevUser.setRole("USER");
        prevUser.setContent("差旅报销住宿标准是多少？");
        KbChatMessage prevAst = new KbChatMessage();
        prevAst.setRole("ASSISTANT");
        prevAst.setContent("一线城市住宿上限 600 元/晚。");

        // 1. 话题切换且无指代词 -> 跳过 LLM 指代消解，直接透传原句
        String switched = "S5700-28P 交换机端口 VLAN 如何配置？";
        assertFalse(resolver.shouldResolve(List.of(prevUser, prevAst), switched));
        assertEquals(switched, resolver.resolve(TENANT_ID, List.of(prevUser, prevAst), switched));
        verify(aiGatewayClient, never()).chatCompletion(anyLong(), anyString(), anyString(), anyString(), anyString(), anyDouble(), any());

        // 2. 含指代词追问 -> 触发消解
        assertTrue(resolver.shouldResolve(List.of(prevUser, prevAst), "那餐饮补贴呢？"));

        // 3. L2 改写丢失否定/限定词 -> 强制回退原问句保真
        OntologySchemaBuilder schemaBuilder = mock(OntologySchemaBuilder.class);
        OntologySchemaBuilder.OntologySnapshot emptySnap = mock(OntologySchemaBuilder.OntologySnapshot.class);
        when(emptySnap.empty()).thenReturn(true);
        when(schemaBuilder.buildForTenant(TENANT_ID)).thenReturn(emptySnap);
        AiGatewayClient.ChatResult l1Res = new AiGatewayClient.ChatResult();
        l1Res.setContent("{\"intent\":\"COMPLEX_QA\"}");
        AiGatewayClient.ChatResult l2Res = new AiGatewayClient.ChatResult();
        l2Res.setContent("{\"rewrittenQuery\":\"报销头等舱机票规定\",\"entities\":[],\"categoryIds\":[],\"needGraph\":false,\"needDetail\":true}");
        when(aiGatewayClient.chatCompletion(eq(TENANT_ID), eq("kb-intent-l1"), anyString(), anyString(), anyString(), anyDouble(), anyString()))
                .thenReturn(l1Res);
        when(aiGatewayClient.chatCompletion(eq(TENANT_ID), eq("kb-intent-l2"), anyString(), anyString(), anyString(), anyDouble(), anyString()))
                .thenReturn(l2Res);

        IntentFunnelService funnel = new IntentFunnelService(aiGatewayClient, schemaBuilder, props, new ObjectMapper());
        String negQuery = "哪些情况不得报销头等舱机票？";
        IntentResult intent = funnel.analyze(TENANT_ID, negQuery);
        assertEquals(negQuery, intent.getRewrittenQuery());
    }

    @Test
    void b32_b36_scopeFilterFallbackCollisionClarifyAndComparisonPerDocQuota() {
        IngestionProperties props = new IngestionProperties();
        KbRetrievalService svc = newRetrievalService(props);

        // 1. 单限定对象：下发 scope_key 硬过滤；双空时走 entityFilterFallback 去掉 scope_key 重查
        IntentResult scopedIntent = new IntentResult();
        scopedIntent.setL1Intent(IntentResult.L1Intent.COMPLEX_QA);
        scopedIntent.setRewrittenQuery("S5700-28P 端口配置");
        scopedIntent.setTargetScopeKeys(List.of("S5700-28P"));
        scopedIntent.setQueryShape(IntentResult.QueryShape.SINGLE_ENTITY);
        when(intentFunnelService.analyze(TENANT_ID, "S5700-28P 端口配置")).thenReturn(scopedIntent);
        when(storeClient.searchWiki(anyLong(), any(), any(), any(), anyString(), anyInt())).thenReturn(List.of());
        when(aiGatewayClient.embed(eq(TENANT_ID), anyString(), anyList())).thenReturn(new AiGatewayClient.EmbeddingResult());

        RetrievalDtos.ChunkCandidate fallbackHit = new RetrievalDtos.ChunkCandidate(
                11L, 101L, "端口配置说明文本。", "端口配置说明文本。", 0, 10, 5.0, "端口配置");
        when(storeClient.searchBm25(eq(TENANT_ID), any(), eq(KB_ID), any(), any(), any(),
                argThat(pf -> pf != null && "S5700-28P".equals(pf.scopeKey())), anyString(), anyInt()))
                .thenReturn(List.of());
        when(storeClient.searchBm25(eq(TENANT_ID), any(), eq(KB_ID), any(), any(), any(),
                argThat(pf -> pf != null && pf.scopeKey() == null && pf.titleBoostOnFallback()), anyString(), anyInt()))
                .thenReturn(List.of(fallbackHit));

        AiGatewayClient.RerankResult okRr = new AiGatewayClient.RerankResult();
        okRr.setResults(List.of(new AiGatewayClient.RerankItem(0, 0.85)));
        when(aiGatewayClient.rerank(eq(TENANT_ID), anyString(), anyString(), anyList(), anyInt())).thenReturn(okRr);

        KbDocument d101 = new KbDocument();
        d101.setId(101L);
        d101.setTitle("通用交换机手册");
        d101.setDocStatus("ACTIVE");
        d101.setLifecycleStatus("ACTIVE");
        when(documentMapper.selectByIds(eq(TENANT_ID), anyList())).thenReturn(List.of(d101));
        when(documentMapper.selectActiveDocIds(eq(TENANT_ID), anyList())).thenReturn(List.of(101L));

        RetrievalDtos.RetrievalContext ctx1 = svc.retrieve(TENANT_ID, Set.of("ROLE_USER"), KB_ID, null, "S5700-28P 端口配置");
        assertTrue(ctx1.getTrace().isEntityFilterFallback());
        assertFalse(ctx1.getTrace().isRejected());

        // 2. 同 topic_key 不同 scope_key 碰撞澄清（即使 titleHits 非空也不跳过）
        IntentResult genericIntent = new IntentResult();
        genericIntent.setL1Intent(IntentResult.L1Intent.COMPLEX_QA);
        genericIntent.setRewrittenQuery("网络安全预案处置时限");
        genericIntent.setQueryShape(IntentResult.QueryShape.SINGLE_ENTITY);
        when(intentFunnelService.analyze(TENANT_ID, "网络安全预案处置时限")).thenReturn(genericIntent);

        RetrievalDtos.ChunkCandidate c201 = new RetrievalDtos.ChunkCandidate(201L, 1001L, "一级预案15分钟内处置。", "一级预案15分钟内处置。", 0, 12, 0.88, "响应");
        RetrievalDtos.ChunkCandidate c202 = new RetrievalDtos.ChunkCandidate(202L, 1002L, "二级预案30分钟内处置。", "二级预案30分钟内处置。", 0, 12, 0.86, "响应");
        when(storeClient.searchBm25(eq(TENANT_ID), any(), eq(KB_ID), any(), anyString(), anyInt()))
                .thenReturn(List.of(c201, c202));
        AiGatewayClient.RerankResult rr2 = new AiGatewayClient.RerankResult();
        rr2.setResults(List.of(new AiGatewayClient.RerankItem(0, 0.88), new AiGatewayClient.RerankItem(1, 0.86)));
        when(aiGatewayClient.rerank(eq(TENANT_ID), anyString(), anyString(), anyList(), anyInt())).thenReturn(rr2);

        KbDocument doc1 = new KbDocument();
        doc1.setId(1001L);
        doc1.setTitle("一级网络安全预案");
        doc1.setTopicKey("网络安全预案");
        doc1.setScopeKey("一级");
        doc1.setDocStatus("ACTIVE");
        doc1.setLifecycleStatus("ACTIVE");
        KbDocument doc2 = new KbDocument();
        doc2.setId(1002L);
        doc2.setTitle("二级网络安全预案");
        doc2.setTopicKey("网络安全预案");
        doc2.setScopeKey("二级");
        doc2.setDocStatus("ACTIVE");
        doc2.setLifecycleStatus("ACTIVE");
        when(documentMapper.selectByIds(eq(TENANT_ID), anyList())).thenReturn(List.of(doc1, doc2));
        when(documentMapper.selectActiveDocIds(eq(TENANT_ID), anyList())).thenReturn(List.of(1001L, 1002L));

        RetrievalDtos.RetrievalContext clarifyCtx = svc.retrieve(TENANT_ID, Set.of("ROLE_USER"), KB_ID, null, "网络安全预案处置时限");
        assertTrue(clarifyCtx.getTrace().isNeedClarify());
        assertTrue(clarifyCtx.getClarifyTopics().containsAll(List.of("一级", "二级")));

        // 3. 对比/汇总意图：触发 Per-Doc Quota 且突破默认 Top 5（允许 > 5 切片）
        IntentResult cmpIntent = new IntentResult();
        cmpIntent.setL1Intent(IntentResult.L1Intent.COMPLEX_QA);
        cmpIntent.setRewrittenQuery("对比所有预案等级处置要求");
        cmpIntent.setQueryShape(IntentResult.QueryShape.COMPARISON);
        when(intentFunnelService.analyze(TENANT_ID, "对比所有预案等级处置要求")).thenReturn(cmpIntent);

        List<RetrievalDtos.ChunkCandidate> many = new ArrayList<>();
        List<AiGatewayClient.RerankItem> rrItems = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            long docId = (i < 6) ? 1001L : 1002L;
            many.add(new RetrievalDtos.ChunkCandidate(300L + i, docId, "条款" + i, "条款" + i, i * 10, i * 10 + 5, 0.9 - i * 0.01, "节" + i));
            rrItems.add(new AiGatewayClient.RerankItem(i, 0.9 - i * 0.01));
        }
        when(storeClient.searchBm25(eq(TENANT_ID), any(), eq(KB_ID), any(), anyString(), anyInt())).thenReturn(many);
        AiGatewayClient.RerankResult rrMany = new AiGatewayClient.RerankResult();
        rrMany.setResults(rrItems);
        when(aiGatewayClient.rerank(eq(TENANT_ID), anyString(), anyString(), anyList(), anyInt())).thenReturn(rrMany);

        RetrievalDtos.RetrievalContext cmpCtx = svc.retrieve(TENANT_ID, Set.of("ROLE_USER"), KB_ID, null, "对比所有预案等级处置要求");
        int totalChunks = cmpCtx.getMergedPassages().stream().mapToInt(p -> p.chunkIds().size()).sum();
        assertTrue(totalChunks > 5, "对比意图应突破默认 Top 5 截断: " + totalChunks);
        assertTrue(cmpCtx.getMergedPassages().stream().anyMatch(p -> p.docId() == 1002L), "Per-Doc Quota 应保底保留第二篇文档");
    }

    @Test
    void b33_wikiCalibrationRejectsDegradedShortCircuitAndPseudoNormalization() {
        IngestionProperties props = new IngestionProperties();
        KbRetrievalService svc = newRetrievalService(props);

        IntentResult wikiIntent = new IntentResult();
        wikiIntent.setL1Intent(IntentResult.L1Intent.WIKI_LOOKUP);
        wikiIntent.setRewrittenQuery("报销制度");
        wikiIntent.setNeedDetail(false);
        when(intentFunnelService.analyze(TENANT_ID, "报销制度")).thenReturn(wikiIntent);

        // Wiki rawScore=6.0（旧版会自除成 1.0 短路），当 Rerank 语义校准降级/异常时，严禁短路
        RetrievalDtos.WikiHit rawWiki = new RetrievalDtos.WikiHit(1L, "报销制度", "总则说明", 6.0, "报销", "");
        when(storeClient.searchWiki(eq(TENANT_ID), any(), eq(KB_ID), any(), anyString(), anyInt()))
                .thenReturn(List.of(rawWiki));
        when(aiGatewayClient.rerank(eq(TENANT_ID), anyString(), anyString(), anyList(), anyInt()))
                .thenThrow(new RuntimeException("rerank timeout"));
        when(storeClient.searchBm25(eq(TENANT_ID), any(), eq(KB_ID), any(), anyString(), anyInt()))
                .thenReturn(List.of());
        when(aiGatewayClient.embed(eq(TENANT_ID), anyString(), anyList()))
                .thenReturn(new AiGatewayClient.EmbeddingResult());

        RetrievalDtos.RetrievalContext ctx = svc.retrieve(TENANT_ID, Set.of("ROLE_USER"), KB_ID, null, "报销制度");
        assertFalse(ctx.getTrace().isWikiShortCircuit(), "语义校准失败降级时严禁 Wiki 短路");
        assertTrue(ctx.getTrace().isVectorFallback(), "应进入第二梯队混合检索兜底");
    }

    @Test
    void b34_b35_rerankUsesContextualText450CapAndRejectsDegradedGenericBm25() {
        IngestionProperties props = new IngestionProperties();
        KbRetrievalService svc = newRetrievalService(props);

        IntentResult intent = new IntentResult();
        intent.setL1Intent(IntentResult.L1Intent.COMPLEX_QA);
        intent.setRewrittenQuery("量子计算量子比特量子纠错参数");
        when(intentFunnelService.analyze(TENANT_ID, "量子计算量子比特量子纠错参数")).thenReturn(intent);
        when(storeClient.searchWiki(anyLong(), any(), any(), any(), anyString(), anyInt())).thenReturn(List.of());
        when(aiGatewayClient.embed(eq(TENANT_ID), anyString(), anyList())).thenReturn(new AiGatewayClient.EmbeddingResult());

        String longCore = "公司考勤打卡规范条款。".repeat(45); // > 450 字符
        String longWin = "扩窗900字背景前缀。".repeat(20) + longCore;
        RetrievalDtos.ChunkCandidate genericBm25 = new RetrievalDtos.ChunkCandidate(
                88L, 808L, longCore, longWin, 0, 900, 1.1, "考勤规则");
        when(storeClient.searchBm25(eq(TENANT_ID), any(), eq(KB_ID), any(), anyString(), anyInt()))
                .thenReturn(List.of(genericBm25));

        KbDocument d808 = new KbDocument();
        d808.setId(808L);
        d808.setTitle("员工手册");
        d808.setScopeKey("通用");
        d808.setDocStatus("ACTIVE");
        d808.setLifecycleStatus("ACTIVE");
        when(documentMapper.selectByIds(eq(TENANT_ID), anyList())).thenReturn(List.of(d808));
        when(documentMapper.selectActiveDocIds(eq(TENANT_ID), anyList())).thenReturn(List.of(808L));

        // Rerank 超时降级 + vecList 为空 + BM25 仅命中泛词(覆盖率<0.5且分<1.5) -> 必须触发 rejected=true
        when(aiGatewayClient.rerank(eq(TENANT_ID), anyString(), anyString(), anyList(), anyInt()))
                .thenThrow(new RuntimeException("rerank down"));

        RetrievalDtos.RetrievalContext ctx = svc.retrieve(TENANT_ID, Set.of("ROLE_USER"), KB_ID, null, "量子计算量子比特量子纠错参数");
        assertTrue(ctx.getTrace().isRerankDegraded());
        assertTrue(ctx.getTrace().isRejected(), "Rerank 降级且空向量时泛词 BM25 必须被拒答拦截");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<String>> rerankDocsCaptor = ArgumentCaptor.forClass(List.class);
        verify(aiGatewayClient).rerank(eq(TENANT_ID), anyString(), anyString(), rerankDocsCaptor.capture(), anyInt());
        String fedToRerank = rerankDocsCaptor.getValue().getFirst();
        assertTrue(fedToRerank.length() <= 450, "精排输入必须受 450 字符上限保护");
        assertTrue(fedToRerank.contains("[限定对象: 通用] 【员工手册】 考勤规则"));
        assertFalse(fedToRerank.contains("扩窗900字背景前缀"));
    }

    @Test
    void b36_mmrUsesCoreContentAndDoesNotDropDistinctClausesInSameDoc() {
        MmrReranker mmr = new MmrReranker();
        String sharedWindow = "总则背景铺垫文本内容一致。".repeat(30);
        RetrievalDtos.ChunkCandidate c1 = new RetrievalDtos.ChunkCandidate(
                1L, 50L, "研发部门报销审批需总监签字确认。", sharedWindow, 0, 900, 0.95, "第一章 > 研发");
        RetrievalDtos.ChunkCandidate c2 = new RetrievalDtos.ChunkCandidate(
                2L, 50L, "财务部门核算发票须校验税号与开票日期。", sharedWindow, 50, 950, 0.90, "第二章 > 财务");
        List<RetrievalDtos.ChunkCandidate> selected = mmr.selectWithMmr(List.of(c1, c2), 2, 0.7);
        assertEquals(2, selected.size());
        assertEquals(1L, selected.get(0).chunkId());
        assertEquals(2L, selected.get(1).chunkId());
    }

    @Test
    void b37_knowledgeGapNormalizesQueryIntoDeterministicSha256() {
        String h1 = KbKnowledgeGapMapper.normalizeAndHash("  报销标准   是多少？ ");
        String h2 = KbKnowledgeGapMapper.normalizeAndHash("报销标准 是多少");
        assertEquals(h1, h2);
        assertEquals(64, h1.length());
    }

    @Test
    void b44_b45_buildSystemPromptOutputsXmlDocumentsAndTrimsWithinTokenBudget() {
        KbChatService chatService = new KbChatService(mock(KbRetrievalService.class), aiGatewayClient);
        RetrievalDtos.RetrievalContext ctx = new RetrievalDtos.RetrievalContext();
        ctx.getTrace().setL1Intent("COMPLEX_QA");
        ctx.setGraphPaths(List.of("一级预案 -[适用]-> 严重故障", "二级预案 -[适用]-> 一般故障"));
        ctx.setDocMetas(List.of(
                new RetrievalDtos.DocAuthorityMeta(101L, "一级网络安全预案", 1L, 1.0, "一级"),
                new RetrievalDtos.DocAuthorityMeta(102L, "二级网络安全预案", 2L, 0.8, "二级")
        ));
        String longBody = "第一条详细处置流程包含资产隔离与日志留存要求。".repeat(40);
        ctx.setMergedPassages(List.of(
                new RetrievalDtos.MergedPassage(101L, List.of(1001L), 0, 500, "一级预案要求 15 分钟内处置。" + longBody),
                new RetrievalDtos.MergedPassage(102L, List.of(1002L), 0, 500, "二级预案要求 30 分钟内处置。" + longBody)
        ));

        String prompt = ReflectionTestUtils.invokeMethod(chatService, "buildSystemPrompt", ctx, 950);
        assertNotNullPromptAndValidXml(prompt);
        assertTrue(KbChatService.estimateTokens(prompt) <= 1050);
    }

    private static void assertNotNullPromptAndValidXml(String prompt) {
        assertTrue(prompt.contains("<document doc_id=\"101\" title=\"一级网络安全预案\" scope=\"一级\" authority=\"1.0\">"));
        assertTrue(prompt.contains("</document>"));
        assertTrue(prompt.endsWith("</retrieved_context>"));
    }
}
