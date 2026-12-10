package com.aidemo.api.kb.ingestion.pipeline;

import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.entity.KbCategory;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbBaseMapper;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.base.mapper.KbWikiPageMapper;
import com.aidemo.api.kb.base.service.KbBaseService;
import com.aidemo.api.kb.base.service.KbCategoryService;
import com.aidemo.api.kb.base.service.KbDocumentService;
import com.aidemo.api.kb.common.event.KbIngestionCompletedEvent;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.ingestion.chunk.MarkdownStructureChunker;
import com.aidemo.api.kb.ingestion.chunk.WindowTextChunker;
import com.aidemo.api.kb.ingestion.clean.ContentDensityEvaluator;
import com.aidemo.api.kb.ingestion.clean.SimHashDeduplicator;
import com.aidemo.api.kb.ingestion.client.AiGatewayClient;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.api.kb.ingestion.graph.OntologySchemaBuilder;
import com.aidemo.api.kb.ingestion.parser.ExternalLayoutParser;
import com.aidemo.api.kb.ingestion.parser.ParseContext;
import com.aidemo.api.kb.ingestion.parser.ParsedDocument;
import com.aidemo.api.kb.ingestion.store.EsStoreWriter;
import com.aidemo.api.kb.ingestion.store.GraphStoreWriter;
import com.aidemo.api.kb.ingestion.store.VectorStoreWriter;
import com.aidemo.api.kb.ingestion.store.WikiEsWriter;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class KbPhase1IngestionGovernanceTest {

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void vlmFallbackRequestsMermaidAndStepInstructions() {
        IngestionProperties props = new IngestionProperties();
        props.getParser().setMode(IngestionProperties.ParserMode.VLM_FALLBACK);
        AiGatewayClient aiClient = mock(AiGatewayClient.class);
        AiGatewayClient.ChatResult chatRes = new AiGatewayClient.ChatResult();
        chatRes.setContent("# 审批流\n```mermaid\ngraph LR\nA-->B\n```\n步骤说明：\n1. 提交");
        when(aiClient.chatCompletionWithImages(
                eq(1L), eq("kb-vlm-parse"), anyString(), anyString(), anyString(), anyDouble(), isNull(), anyList()))
                .thenReturn(chatRes);

        ExternalLayoutParser parser = new ExternalLayoutParser(props, aiClient, new ObjectMapper());
        ParsedDocument doc = parser.parse("fake-img".getBytes(StandardCharsets.UTF_8),
                ParseContext.of(1L, "flow.png", "png", "审批流程图", false), 1);

        assertTrue(doc.markdownContent().contains("```mermaid"));
        ArgumentCaptor<String> sysPromptCap = ArgumentCaptor.forClass(String.class);
        verify(aiClient).chatCompletionWithImages(eq(1L), eq("kb-vlm-parse"), anyString(),
                sysPromptCap.capture(), anyString(), anyDouble(), isNull(), anyList());
        assertTrue(sysPromptCap.getValue().contains("mermaid"));
        assertTrue(sysPromptCap.getValue().contains("步骤说明"));
    }

    @Test
    void markdownChunkerPreservesConditionalAndNegationClauseIntegrity() {
        MarkdownStructureChunker chunker = new MarkdownStructureChunker();
        String text = "# 差旅规定\n\n"
                + "公司鼓励员工合理安排出行方式以降低运营成本，优先选择高铁二等座或经济舱出行。"
                + "如果员工因紧急项目需要跨城市出差。但是未经部门总监书面审批不得报销头等舱或商务座费用。";
        List<WindowTextChunker.ChunkSlice> slices = chunker.split(
                text, "差旅规范", new MarkdownStructureChunker.Options(75, 10, 80, true, true));

        assertFalse(slices.isEmpty());
        boolean keptTogether = slices.stream().anyMatch(s ->
                s.content().contains("如果员工因紧急项目需要跨城市出差")
                        && s.content().contains("不得报销头等舱"));
        assertTrue(keptTogether, "条件句与紧随的否定/例外条款应保留在同一切片中");
    }

    @Test
    void simHashDetectsNearDuplicateAfterRenameAndFormatConversion() {
        SimHashDeduplicator dedup = new SimHashDeduplicator();
        String mdDoc = "# 信息安全管理制度\n\n所有研发人员不得将生产环境数据库密码、API Key 或私钥硬编码至代码仓库。";
        String txtDoc = "信息安全管理制度\n所有研发人员不得将生产环境数据库密码 API Key 或私钥硬编码至代码仓库。";
        String otherDoc = "2026年春节放假通知：除夕至初六放假调休共7天，请提前安排值班人员。";

        long h1 = dedup.computeSimHash(mdDoc);
        long h2 = dedup.computeSimHash(txtDoc);
        long h3 = dedup.computeSimHash(otherDoc);

        assertTrue(dedup.isNearDuplicate(h1, h2));
        assertFalse(dedup.isNearDuplicate(h1, h3));

        // 集成 KbDocumentService 拦截近似副本
        KbDocumentMapper docMapper = mock(KbDocumentMapper.class);
        KbChunkMapper chunkMapper = mock(KbChunkMapper.class);
        KbBaseService baseService = mock(KbBaseService.class);
        KbCategoryService categoryService = mock(KbCategoryService.class);
        KbDocumentService docService = new KbDocumentService(
                docMapper, chunkMapper, baseService, categoryService, new SnowflakeIdGenerator(1, 1));
        docService.setSimHashDeduplicator(dedup);

        TenantContext.set(new TenantContext.Ctx(1L, 10L, "tester", Set.of("USER")));
        KbBase base = new KbBase();
        base.setId(5L);
        when(baseService.get(5L)).thenReturn(base);
        KbCategory cat = new KbCategory();
        cat.setId(6L);
        cat.setKbId(5L);
        when(categoryService.get(6L)).thenReturn(cat);

        KbDocument oldDoc = new KbDocument();
        oldDoc.setId(100L);
        oldDoc.setTitle("安全规范.md");
        oldDoc.setSimhash(h1);
        when(docMapper.selectByFileHash(eq(1L), eq(5L), anyString())).thenReturn(null);
        when(docMapper.selectSimHashesByKb(1L, 5L, null)).thenReturn(List.of(oldDoc));

        byte[] bytes = txtDoc.getBytes(StandardCharsets.UTF_8);
        BusinessException ex = assertThrows(BusinessException.class, () ->
                docService.upload(5L, 6L, "安全规范副本", "安全规范副本.txt", bytes, false));
        assertEquals(409, ex.getCode());
    }

    @Test
    void lowDensityDocsSkipGraphExtractionAndWikiSynthesis() {
        ContentDensityEvaluator evaluator = new ContentDensityEvaluator();
        String rawLogs = """
                2026-12-03 10:00:01 INFO  [main] Server started on port 8092
                2026-12-03 10:00:02 WARN  [pool-1] Slow query detected: 420ms
                2026-12-03 10:00:03 ERROR [pool-2] Connection timeout to 10.0.0.12
                2026-12-03 10:00:04 INFO  [main] Retrying connection...
                """;
        ContentDensityEvaluator.DensityResult logRes = evaluator.evaluate("app.log", rawLogs);
        assertTrue(logRes.skipGraphAndWiki());
        assertEquals(ContentDensityEvaluator.DocCategory.RAW_LOG, logRes.category());

        String deviceList = """
                SN: DEV-2026-0001 IP: 10.1.1.11
                SN: DEV-2026-0002 IP: 10.1.1.12
                SN: DEV-2026-0003 IP: 10.1.1.13
                SN: DEV-2026-0004 IP: 10.1.1.14
                """;
        ContentDensityEvaluator.DensityResult invRes = evaluator.evaluate("机房设备台账", deviceList);
        assertTrue(invRes.skipGraphAndWiki());
        assertEquals(ContentDensityEvaluator.DocCategory.DEVICE_INVENTORY, invRes.category());

        // 验证 Orchestrator 跳过抽图谱且发送 skipWikiSynthesis=true 事件
        KbDocumentMapper docMapper = mock(KbDocumentMapper.class);
        KbBaseMapper baseMapper = mock(KbBaseMapper.class);
        KbChunkMapper chunkMapper = mock(KbChunkMapper.class);
        AiGatewayClient aiClient = mock(AiGatewayClient.class);
        OntologySchemaBuilder schemaBuilder = mock(OntologySchemaBuilder.class);
        VectorStoreWriter vecWriter = mock(VectorStoreWriter.class);
        EsStoreWriter esWriter = mock(EsStoreWriter.class);
        GraphStoreWriter graphWriter = mock(GraphStoreWriter.class);
        ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);

        KbIngestionOrchestrator orchestrator = new KbIngestionOrchestrator(
                docMapper, baseMapper, chunkMapper, new WindowTextChunker(),
                aiClient, schemaBuilder, vecWriter, esWriter, graphWriter,
                new IngestionProperties(), new SnowflakeIdGenerator(1, 1), new ObjectMapper());
        setPublisher(orchestrator, publisher);

        KbDocument doc = new KbDocument();
        doc.setId(300L);
        doc.setTenantId(1L);
        doc.setKbId(10L);
        doc.setCategoryId(20L);
        doc.setTitle("app.log");

        AiGatewayClient.EmbeddingResult embRes = new AiGatewayClient.EmbeddingResult();
        embRes.setVectors(List.of(new float[]{0.1f, 0.2f}));
        when(aiClient.embed(eq(1L), anyString(), anyList())).thenReturn(embRes);

        orchestrator.ingestText(1L, doc, rawLogs, 9L);

        verify(schemaBuilder, never()).buildForTenant(anyLong());
        verify(graphWriter, never()).writeGraph(anyList(), anyList());
        ArgumentCaptor<KbIngestionCompletedEvent> eventCap = ArgumentCaptor.forClass(KbIngestionCompletedEvent.class);
        verify(publisher).publishEvent(eventCap.capture());
        assertTrue(eventCap.getValue().skipWikiSynthesis());

        // 验证 WikiAutoSyncListener 跳过 Wiki 合成
        WikiSynthesizerService wikiSynth = mock(WikiSynthesizerService.class);
        WikiAutoSyncListener listener = new WikiAutoSyncListener(
                wikiSynth, mock(KbWikiPageMapper.class), mock(WikiEsWriter.class));
        listener.onIngestionCompleted(new KbIngestionCompletedEvent(
                1L, 10L, 300L, "app.log", List.of(), 9L, Instant.now(), true));
        verify(wikiSynth, never()).synthesizeAndSync(any());
    }

    private static void setPublisher(KbIngestionOrchestrator orchestrator, ApplicationEventPublisher publisher) {
        try {
            var f = KbIngestionOrchestrator.class.getDeclaredField("eventPublisher");
            f.setAccessible(true);
            f.set(orchestrator, publisher);
        } catch (Exception ex) {
            throw new RuntimeException(ex);
        }
    }
}
