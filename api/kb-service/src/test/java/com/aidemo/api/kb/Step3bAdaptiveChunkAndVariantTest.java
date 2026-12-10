package com.aidemo.api.kb;

import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import com.aidemo.api.kb.base.dto.DocumentReq;
import com.aidemo.api.kb.base.entity.KbApprovalRecord;
import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.entity.KbCategory;
import com.aidemo.api.kb.base.entity.KbChunk;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.entity.KbWikiPage;
import com.aidemo.api.kb.base.mapper.KbApprovalRecordMapper;
import com.aidemo.api.kb.base.mapper.KbBaseMapper;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.base.mapper.KbDocWikiRelMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.base.mapper.KbWikiPageMapper;
import com.aidemo.api.kb.base.service.KbBaseService;
import com.aidemo.api.kb.base.service.KbCategoryService;
import com.aidemo.api.kb.base.service.KbDocumentService;
import com.aidemo.api.kb.common.event.KbIngestionCompletedEvent;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.ingestion.chunk.ContextualTextBuilder;
import com.aidemo.api.kb.ingestion.chunk.MarkdownStructureChunker;
import com.aidemo.api.kb.ingestion.chunk.WindowTextChunker;
import com.aidemo.api.kb.ingestion.clean.SimHashDeduplicator;
import com.aidemo.api.kb.ingestion.client.AiGatewayClient;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.api.kb.ingestion.graph.OntologySchemaBuilder;
import com.aidemo.api.kb.ingestion.parser.OfficeDocumentParser;
import com.aidemo.api.kb.ingestion.parser.ParseContext;
import com.aidemo.api.kb.ingestion.parser.ParsedDocument;
import com.aidemo.api.kb.ingestion.pipeline.KbIngestionOrchestrator;
import com.aidemo.api.kb.ingestion.pipeline.WikiSynthesizerService;
import com.aidemo.api.kb.ingestion.store.EsStoreWriter;
import com.aidemo.api.kb.ingestion.store.GraphStoreWriter;
import com.aidemo.api.kb.ingestion.store.VectorStoreWriter;
import com.aidemo.api.kb.ingestion.store.WikiEsWriter;
import com.aidemo.api.kb.retrieval.dto.RetrievalDtos;
import com.aidemo.api.kb.retrieval.merge.WindowIntervalMerger;
import com.aidemo.api.kb.retrieval.store.HybridRetrievalStoreClient;
import com.aidemo.common.id.SnowflakeIdGenerator;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTcPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STMerge;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Step 3B（B1-1 ~ B1-5、B1-7 ~ B1-10）自适应切片、复杂文档解析与同族多变体建模单测。
 */
@ExtendWith(MockitoExtension.class)
class Step3bAdaptiveChunkAndVariantTest {

    private static final long TENANT_ID = 1L;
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

    @AfterEach
    void cleanup() {
        TenantContext.clear();
    }

    @Test
    void b11_adaptiveThreeTierRoutingMicroMediumLarge() {
        MarkdownStructureChunker chunker = new MarkdownStructureChunker();
        MarkdownStructureChunker.Options opts = MarkdownStructureChunker.Options.defaults();

        // 1. 微文档（<=500 字）：整篇直出 1 块，windowStart=0, windowEnd=len
        String micro = "这是一篇简短的通知文档，说明本周五下午三点进行系统升级维护，请各部门提前保存工作进度。".repeat(3);
        assertTrue(micro.length() <= 500);
        List<WindowTextChunker.ChunkSlice> microSlices = chunker.split(micro, "维护通知", opts);
        assertEquals(1, microSlices.size());
        assertEquals(0, microSlices.getFirst().windowStart());
        assertEquals(micro.length(), microSlices.getFirst().windowEnd());

        // 2. 中小文档（501~2000 字）：自然段聚合至 350~500 字，不拆分自然段内部
        StringBuilder medium = new StringBuilder("# 操作规程\n\n");
        for (int i = 0; i < 8; i++) {
            medium.append("第").append(i + 1).append("段：差旅报销需要在出差结束后五个工作日内提交电子发票与行程单，审批通过后统一打款。".repeat(2)).append("\n\n");
        }
        String medStr = medium.toString().trim();
        assertTrue(medStr.length() > 500 && medStr.length() <= 2000);
        List<WindowTextChunker.ChunkSlice> medSlices = chunker.split(medStr, "报销规程", opts);
        assertTrue(medSlices.size() >= 2);
        for (WindowTextChunker.ChunkSlice s : medSlices) {
            assertTrue(s.content().length() <= 550);
        }

        // 3. 大文档（>2000 字）：标题层级 -> 自然段 -> 超长段按整句切分
        StringBuilder large = new StringBuilder("# 第一章 总则\n\n");
        large.append("企业知识管理平台需要统一治理多源异构文档，确保检索准确与权限安全。".repeat(40)).append("\n\n");
        large.append("## 1.1 实施细则\n\n");
        large.append("所有上线文档必须通过审批流并经过切片清洗与向量索引，严禁未授权文档进入检索召回池。".repeat(40));
        String largeStr = large.toString();
        assertTrue(largeStr.length() > 2000);
        List<WindowTextChunker.ChunkSlice> largeSlices = chunker.split(largeStr, "治理规范", opts);
        assertTrue(largeSlices.size() >= 4);
        assertTrue(largeSlices.stream().anyMatch(s -> s.sectionPath().contains("1.1 实施细则")));
    }

    @Test
    void b12_sentenceOverlapListProtectionAndCodeTableRegression() {
        MarkdownStructureChunker chunker = new MarkdownStructureChunker();
        String para = "第一句阐述背景与目标范围。" + "第二句补充具体参数说明与限制条件。".repeat(8)
                + "第三句明确例外场景不得越权操作。" + "第四句给出最终验收标准与归档要求。".repeat(6);
        String md = """
                # 操作清单

                适用范围如下：
                1. 登录统一认证中心并校验当前租户与角色权限配置。
                2. 上传待解析文档并等待安全魔数校验与 SimHash 去重通过。
                3. 发起审批流程并确认快通道索引状态达到 INDEXED。

                ## 超长段落

                %s

                ```java
                public class KeepIntact {
                    public String run() { return "atomic-code-block-must-not-be-split"; }
                }
                ```

                | 列A | 列B |
                | --- | --- |
                | R1 | 数值一 |
                | R2 | 数值二 |
                | R3 | 数值三 |
                | R4 | 数值四 |
                """.formatted(para);

        MarkdownStructureChunker.Options opts = new MarkdownStructureChunker.Options(100, 40, 200, false, true, false);
        List<WindowTextChunker.ChunkSlice> slices = chunker.split(md, "测试文档", opts);

        // 代码块原子保护未回退
        assertTrue(slices.stream().anyMatch(s -> s.content().contains("```java") && s.content().contains("atomic-code-block-must-not-be-split")));
        // LIST 块保护：有序列表项未被拦腰截断
        assertTrue(slices.stream().anyMatch(s -> s.content().contains("1. 登录统一认证中心") && s.content().contains("2. 上传待解析文档")));
        // 表格分片仍保留表头
        assertTrue(slices.stream().filter(s -> s.content().contains("| R")).allMatch(s -> s.content().contains("| 列A | 列B |")));
        // 整句回溯 Overlap：超长段落切片均以完整句开头（不以标点后半截词残片开头）
        List<WindowTextChunker.ChunkSlice> paraSlices = slices.stream()
                .filter(s -> s.content().contains("第二句补充") || s.content().contains("第四句给出"))
                .toList();
        assertTrue(paraSlices.size() >= 2);
        for (WindowTextChunker.ChunkSlice s : paraSlices) {
            char last = s.content().charAt(s.content().length() - 1);
            assertTrue("。！？；.!?\n".indexOf(last) >= 0, "切片应结束于完整句末标点: " + s.content());
        }
    }

    @Test
    void b15_windowBoundarySnappingAndCrossSectionMergerHeader() {
        String text = "第一句是前置背景说明，必须保持完整。第二句进入核心条款描述：差旅住宿标准按城市级别划分。第三句是补充说明，同样需要完整边界。";
        int chunkStart = text.indexOf("第二句");
        int chunkEnd = text.indexOf("第三句");
        int snappedStart = WindowTextChunker.snapWindowStart(text, chunkStart, 18);
        int snappedEnd = WindowTextChunker.snapWindowEnd(text, chunkEnd, text.length(), 22);
        assertEquals(0, snappedStart);
        assertEquals(text.length(), snappedEnd);

        WindowIntervalMerger merger = new WindowIntervalMerger();
        List<RetrievalDtos.MergedPassage> merged = merger.merge(List.of(
                new RetrievalDtos.ChunkCandidate(1L, 100L, "c1", "第一章总则内容。", 0, 10, 0.9, "第一章 总则"),
                new RetrievalDtos.ChunkCandidate(2L, 100L, "c2", "总则内容。第二章细则规定。", 5, 20, 0.85, "第二章 细则")
        ));
        assertEquals(1, merged.size());
        assertTrue(merged.getFirst().text().contains("\n### 第二章 细则\n"));
    }

    @Test
    void b14_chunkContentCleanWhileEmbedReceivesContextualText() {
        IngestionProperties props = new IngestionProperties();
        AtomicLong seq = new AtomicLong(5000L);
        SnowflakeIdGenerator idGen = mock(SnowflakeIdGenerator.class);
        lenient().when(idGen.nextId()).thenAnswer(inv -> seq.incrementAndGet());

        KbIngestionOrchestrator orchestrator = new KbIngestionOrchestrator(
                documentMapper, kbBaseMapper, chunkMapper, new WindowTextChunker(),
                aiGatewayClient, ontologySchemaBuilder, vectorStoreWriter, esStoreWriter,
                graphStoreWriter, props, idGen, new ObjectMapper());

        KbDocument doc = new KbDocument();
        doc.setId(2001L);
        doc.setTenantId(TENANT_ID);
        doc.setKbId(KB_ID);
        doc.setTitle("S5700-28P 交换机手册");
        doc.setScopeKey("S5700-28P");
        doc.setDocVersion(1);
        doc.setDocStatus("ACTIVE");
        doc.setContentText("# 安装指南\n\n请使用标准电源线接入交流 220V 供电并检查指示灯状态，确保接地良好。");

        KbBase kb = new KbBase();
        kb.setId(KB_ID);
        kb.setTenantId(TENANT_ID);
        kb.setAclRoles("ROLE_USER");
        when(documentMapper.selectById(TENANT_ID, 2001L)).thenReturn(doc);
        when(documentMapper.updateSyncStatusIfVersion(TENANT_ID, 2001L, "SYNCING", 1)).thenReturn(1);
        when(kbBaseMapper.selectById(TENANT_ID, KB_ID)).thenReturn(kb);
        when(chunkMapper.insertBatch(anyList())).thenReturn(1);
        AiGatewayClient.EmbeddingResult embedRes = new AiGatewayClient.EmbeddingResult();
        embedRes.setVectors(List.of(new float[]{0.1f, 0.2f}));
        when(aiGatewayClient.embed(eq(TENANT_ID), anyString(), anyList())).thenReturn(embedRes);

        orchestrator.ingestFastIndex(TENANT_ID, 2001L, USER_ID, 1);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<KbChunk>> chunkCaptor = ArgumentCaptor.forClass(List.class);
        verify(chunkMapper).insertBatch(chunkCaptor.capture());
        KbChunk saved = chunkCaptor.getValue().getFirst();
        assertFalse(saved.getContent().contains("【S5700-28P 交换机手册】"));
        assertFalse(saved.getContent().startsWith("[S5700-28P"));
        assertEquals("安装指南", saved.getSectionPath());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<String>> embedCaptor = ArgumentCaptor.forClass(List.class);
        verify(aiGatewayClient).embed(eq(TENANT_ID), anyString(), embedCaptor.capture());
        String embedInput = embedCaptor.getValue().getFirst();
        assertTrue(embedInput.contains("[限定对象: S5700-28P]"));
        assertTrue(embedInput.contains("【S5700-28P 交换机手册】"));
        assertTrue(embedInput.contains("安装指南"));
    }

    @Test
    void b13_officeDocumentParserHandlesGridSpanAndVMergeWithoutColumnShift() throws Exception {
        byte[] docxBytes;
        try (XWPFDocument doc = new XWPFDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            XWPFTable table = doc.createTable(3, 3);
            // 第 0 行：Col0 纵向合并起点 + Col1~2 横向 gridSpan=2
            XWPFTableRow r0 = table.getRow(0);
            setVMerge(r0.getCell(0), true);
            r0.getCell(0).setText("类别");
            setGridSpan(r0.getCell(1), 2);
            r0.getCell(1).setText("参数指标");
            r0.removeCell(2);

            // 第 1 行：Col0 纵向合并延续 + Col1 + Col2
            XWPFTableRow r1 = table.getRow(1);
            setVMerge(r1.getCell(0), false);
            r1.getCell(1).setText("端口数");
            r1.getCell(2).setText("24");

            // 第 2 行：Col0 + Col1 + Col2
            XWPFTableRow r2 = table.getRow(2);
            r2.getCell(0).setText("电源");
            r2.getCell(1).setText("功耗");
            r2.getCell(2).setText("30W");

            doc.write(out);
            docxBytes = out.toByteArray();
        }

        OfficeDocumentParser parser = new OfficeDocumentParser();
        ParsedDocument parsed = parser.parse(docxBytes, ParseContext.of(TENANT_ID, "spec.docx", "docx", "规格书", false));
        String md = parsed.markdownContent();
        assertTrue(md.contains("| 类别 | 参数指标 | 参数指标 |"));
        assertTrue(md.contains("| 类别 | 端口数 | 24 |"));
        assertTrue(md.contains("| 电源 | 功耗 | 30W |"));
    }

    @Test
    void b17_b18_simHashAllowsSameFamilyVariantsAndDeprecateRespectsScopeKey() {
        TenantContext.set(new TenantContext.Ctx(TENANT_ID, USER_ID, "USER", Set.of("ROLE_USER")));
        SimHashDeduplicator dedup = new SimHashDeduplicator();
        String body = "网络安全事件发生后，应急响应小组须在 15 分钟内完成资产隔离、日志封存与上报通报流程。".repeat(3);
        long sim = dedup.computeSimHash(body);

        KbDocument existingDoc = new KbDocument();
        existingDoc.setId(501L);
        existingDoc.setTitle("一级网络安全预案");
        existingDoc.setSimhash(sim);

        KbBase kb = new KbBase();
        kb.setId(KB_ID);
        kb.setTenantId(TENANT_ID);
        KbBaseService baseService = mock(KbBaseService.class);
        when(baseService.get(KB_ID)).thenReturn(kb);
        KbCategory cat = new KbCategory();
        cat.setId(20L);
        cat.setKbId(KB_ID);
        KbCategoryService categoryService = mock(KbCategoryService.class);
        when(categoryService.get(20L)).thenReturn(cat);
        when(documentMapper.selectSimHashesByKbPage(TENANT_ID, KB_ID, null, 0L, 500))
                .thenReturn(List.of(existingDoc));

        SnowflakeIdGenerator idGen = mock(SnowflakeIdGenerator.class);
        when(idGen.nextId()).thenReturn(502L);
        KbDocumentService docService = new KbDocumentService(
                documentMapper, chunkMapper, baseService, categoryService, idGen);

        DocumentReq req = new DocumentReq(
                KB_ID, 20L, "二级网络安全预案", null, "md", null, "SELF_DEPT", null, body);
        KbDocument created = docService.create(req);
        assertEquals("网络安全预案", created.getTopicKey());
        assertEquals("二级", created.getScopeKey());
        verify(documentMapper).updateTopicAndScope(TENANT_ID, 501L, "网络安全预案", "一级");

        // B1-8: deprecatePreviousVersionsByBizEntity 不得误杀不同 scope_key 的兄弟变体
        IngestionProperties props = new IngestionProperties();
        KbIngestionOrchestrator orchestrator = new KbIngestionOrchestrator(
                documentMapper, kbBaseMapper, chunkMapper, new WindowTextChunker(),
                aiGatewayClient, ontologySchemaBuilder, vectorStoreWriter, esStoreWriter,
                graphStoreWriter, props, idGen, new ObjectMapper());
        KbDocument newVariant = new KbDocument();
        newVariant.setId(502L);
        newVariant.setTenantId(TENANT_ID);
        newVariant.setKbId(KB_ID);
        newVariant.setBizEntity("网络安全预案");
        newVariant.setScopeKey("二级");
        KbDocument siblingVariant = new KbDocument();
        siblingVariant.setId(501L);
        siblingVariant.setTenantId(TENANT_ID);
        siblingVariant.setBizEntity("网络安全预案");
        siblingVariant.setScopeKey("一级");

        when(documentMapper.selectActiveByBizEntity(TENANT_ID, KB_ID, "网络安全预案", 502L))
                .thenReturn(List.of(siblingVariant));
        ReflectionTestUtils.invokeMethod(orchestrator, "deprecatePreviousVersionsByBizEntity", newVariant, USER_ID);
        verify(documentMapper, never()).deprecateOldVersion(anyLong(), anyLong(), anyLong(), anyLong());
    }

    @Test
    void b19_wikiSynthesizerMergesDifferentScopesIntoComparisonTableWithoutConflict() throws Exception {
        KbWikiPageMapper wikiMapper = mock(KbWikiPageMapper.class);
        WikiEsWriter wikiEsWriter = mock(WikiEsWriter.class);
        KbDocWikiRelMapper relMapper = mock(KbDocWikiRelMapper.class);
        IngestionProperties props = new IngestionProperties();
        SnowflakeIdGenerator idGen = mock(SnowflakeIdGenerator.class);
        lenient().when(idGen.nextId()).thenReturn(8001L);

        WikiSynthesizerService wikiService = new WikiSynthesizerService(
                kbBaseMapper, chunkMapper, wikiMapper, mock(KbApprovalRecordMapper.class),
                wikiEsWriter, aiGatewayClient, props, idGen, new ObjectMapper());
        ReflectionTestUtils.setField(wikiService, "documentMapper", documentMapper);
        ReflectionTestUtils.setField(wikiService, "docWikiRelMapper", relMapper);

        KbChunk c = new KbChunk();
        c.setId(1L);
        c.setContent("二级预案要求 30 分钟内完成处置。");
        when(chunkMapper.selectByDoc(TENANT_ID, 502L)).thenReturn(List.of(c));

        KbDocument doc2 = new KbDocument();
        doc2.setId(502L);
        doc2.setTenantId(TENANT_ID);
        doc2.setKbId(KB_ID);
        doc2.setTitle("二级网络安全预案");
        doc2.setTopicKey("网络安全预案");
        doc2.setScopeKey("二级");
        doc2.setDocVersion(1);
        when(documentMapper.selectById(TENANT_ID, 502L)).thenReturn(doc2);

        KbWikiPage existing = new KbWikiPage();
        existing.setId(700L);
        existing.setTenantId(TENANT_ID);
        existing.setKbId(KB_ID);
        existing.setTitle("网络安全预案");
        existing.setTopicKey("网络安全预案");
        existing.setScopeKey("一级");
        existing.setSummary("| 等级 | 时限 |\n| --- | --- |\n| 一级 | 15分钟 |");
        existing.setPermBucketHash(com.aidemo.api.kb.common.org.PermissionBucketUtil.computeBucketHash(TENANT_ID, null, null));
        existing.setSourceDocIds("[501]");
        existing.setEntityIds("[]");
        existing.setVersion(1);
        when(wikiEsWriter.findDuplicateWikiId(eq(TENANT_ID), eq(KB_ID), anyString(), anyList()))
                .thenReturn(Optional.of(700L));
        when(wikiMapper.selectById(TENANT_ID, 700L)).thenReturn(existing);
        when(wikiMapper.updateWithVersion(any(KbWikiPage.class))).thenReturn(1);

        // 1. 不同 scope_key：即使模型误标 hasConflict=true，也不进 DRAFT_CONFLICT，直接合并为 ACTIVE 对照表
        AiGatewayClient.ChatResult mergeOk = new AiGatewayClient.ChatResult();
        mergeOk.setContent("""
                {"title":"网络安全预案","aliases":[],"summary":"| 等级 | 时限 |\\n| --- | --- |\\n| 一级 | 15分钟 |\\n| 二级 | 30分钟 |","changeLog":"新增二级预案对照","hasConflict":true,"conflicts":[{"field":"时限","oldValue":"15分钟","newValue":"30分钟","reason":"diff"}]}
                """);
        when(aiGatewayClient.chatCompletion(eq(TENANT_ID), eq("kb-wiki-synthesize"), anyString(), anyString(), anyString(), eq(0.2), anyString()))
                .thenReturn(mergeOk);

        KbWikiPage merged = wikiService.synthesizeAndSync(new KbIngestionCompletedEvent(
                TENANT_ID, KB_ID, 502L, "二级网络安全预案", List.of(), USER_ID, Instant.now(), false));
        assertEquals("ACTIVE", merged.getGovernanceStatus());
        assertFalse(Boolean.TRUE.equals(merged.getNeedReview()));
        assertEquals("一级,二级", merged.getScopeKey());
        verify(wikiEsWriter).indexWikiPage(merged);

        // 2. 同 scope_key 数值矛盾：必须进入 needReview=true（DRAFT_CONFLICT）
        KbDocument docConflict = new KbDocument();
        docConflict.setId(503L);
        docConflict.setTenantId(TENANT_ID);
        docConflict.setKbId(KB_ID);
        docConflict.setTitle("一级网络安全预案修订");
        docConflict.setTopicKey("网络安全预案");
        docConflict.setScopeKey("一级");
        docConflict.setDocVersion(1);
        when(chunkMapper.selectByDoc(TENANT_ID, 503L)).thenReturn(List.of(c));
        when(documentMapper.selectById(TENANT_ID, 503L)).thenReturn(docConflict);

        KbWikiPage conflicted = wikiService.synthesizeAndSync(new KbIngestionCompletedEvent(
                TENANT_ID, KB_ID, 503L, "一级网络安全预案修订", List.of(), USER_ID, Instant.now(), false));
        assertTrue(Boolean.TRUE.equals(conflicted.getNeedReview()));
        assertNotNull(conflicted.getConflictDetail());
    }

    @Test
    void b110_searchBm25BoostsModelAndErrorCodesWhilePreservingAcl() {
        RetrievalDtos.PreFilter pf = new RetrievalDtos.PreFilter(Set.of("DEPT_RD"), null, null, false);
        Query q = HybridRetrievalStoreClient.buildBm25Query(
                TENANT_ID, KB_ID, null, null, null, Set.of("ROLE_USER"), pf, "交换机 S5700-28P 报错 ERR_409");
        String dsl = q.toString();
        assertTrue(dsl.contains("title.code"));
        assertTrue(dsl.contains("content.code"));
        assertTrue(dsl.contains("scope_key.keyword"));
        assertTrue(dsl.contains("S5700-28P"));
        assertTrue(dsl.contains("ERR_409"));
        assertTrue(dsl.contains("acl_mode"));
        assertTrue(dsl.contains("SPACE_INHERIT"));
    }

    private static void setGridSpan(XWPFTableCell cell, int span) {
        CTTcPr tcPr = cell.getCTTc().isSetTcPr() ? cell.getCTTc().getTcPr() : cell.getCTTc().addNewTcPr();
        tcPr.addNewGridSpan().setVal(BigInteger.valueOf(span));
    }

    private static void setVMerge(XWPFTableCell cell, boolean restart) {
        CTTcPr tcPr = cell.getCTTc().isSetTcPr() ? cell.getCTTc().getTcPr() : cell.getCTTc().addNewTcPr();
        tcPr.addNewVMerge().setVal(restart ? STMerge.RESTART : STMerge.CONTINUE);
    }
}
