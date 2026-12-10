package com.aidemo.api.kb.ingestion.parser;

import com.aidemo.api.kb.ingestion.client.AiGatewayClient;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DocumentParserRouterTest {

    @Mock
    private AiGatewayClient aiGatewayClient;

    private IngestionProperties properties;
    private ExternalLayoutParser externalLayoutParser;
    private DocumentParserRouter router;

    @BeforeEach
    void setUp() {
        properties = new IngestionProperties();
        externalLayoutParser = spy(new ExternalLayoutParser(properties, aiGatewayClient, new ObjectMapper()));
        router = new DocumentParserRouter(
                List.of(new PlainTextMarkdownParser(), new OfficeDocumentParser(),
                        new PdfDocumentParser(properties, externalLayoutParser)),
                externalLayoutParser);
    }

    @Test
    void shouldRouteMarkdownAndCsvToPlainTextParser() {
        byte[] mdBytes = "# 总览\n\n这是标准 Markdown 内容。".getBytes(StandardCharsets.UTF_8);
        ParsedDocument mdDoc = router.parse(mdBytes, ParseContext.of(1L, "guide.md", "开发指南"));

        assertEquals(PlainTextMarkdownParser.PARSER_TYPE, mdDoc.parserType());
        assertTrue(mdDoc.markdownContent().contains("# 总览"));
        assertEquals(List.of("总览"), mdDoc.metadata().headings());

        byte[] csvBytes = "name,role\nAlice,Architect\nBob,Engineer".getBytes(StandardCharsets.UTF_8);
        ParsedDocument csvDoc = router.parse(csvBytes, ParseContext.of(1L, "team.csv", "团队名单"));

        assertEquals(PlainTextMarkdownParser.PARSER_TYPE, csvDoc.parserType());
        assertTrue(csvDoc.markdownContent().contains("| name | role |"));
        assertTrue(csvDoc.markdownContent().contains("| --- | --- |"));
        assertEquals(1, csvDoc.metadata().tableCount());
    }

    @Test
    void shouldParseDocxHeadingsAndTablesWithPoi() throws Exception {
        byte[] docxBytes;
        try (XWPFDocument doc = new XWPFDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            XWPFParagraph h1 = doc.createParagraph();
            h1.setStyle("Heading1");
            h1.createRun().setText("系统架构");

            XWPFParagraph p = doc.createParagraph();
            p.createRun().setText("知识库服务采用四库写入架构。");

            XWPFTable table = doc.createTable(2, 2);
            table.getRow(0).getCell(0).setText("组件");
            table.getRow(0).getCell(1).setText("职责");
            table.getRow(1).getCell(0).setText("Milvus");
            table.getRow(1).getCell(1).setText("向量检索");

            doc.write(out);
            docxBytes = out.toByteArray();
        }

        ParsedDocument parsed = router.parse(docxBytes, ParseContext.of(1L, "arch.docx", "架构文档"));

        assertEquals(OfficeDocumentParser.PARSER_TYPE, parsed.parserType());
        assertTrue(parsed.markdownContent().contains("# 系统架构"));
        assertTrue(parsed.markdownContent().contains("| 组件 | 职责 |"));
        assertTrue(parsed.markdownContent().contains("| Milvus | 向量检索 |"));
        assertEquals(1, parsed.metadata().tableCount());
    }

    @Test
    void shouldParseXlsxSheetsAsMarkdownTables() throws Exception {
        byte[] xlsxBytes;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("指标口径");
            Row r0 = sheet.createRow(0);
            r0.createCell(0).setCellValue("指标");
            r0.createCell(1).setCellValue("阈值");
            Row r1 = sheet.createRow(1);
            r1.createCell(0).setCellValue("Recall@5");
            r1.createCell(1).setCellValue("0.85");
            wb.write(out);
            xlsxBytes = out.toByteArray();
        }

        ParsedDocument parsed = router.parse(xlsxBytes, ParseContext.of(1L, "metrics.xlsx", "指标表"));

        assertEquals(OfficeDocumentParser.PARSER_TYPE, parsed.parserType());
        assertTrue(parsed.markdownContent().contains("## 指标口径"));
        assertTrue(parsed.markdownContent().contains("| 指标 | 阈值 |"));
        assertTrue(parsed.markdownContent().contains("| Recall@5 | 0.85 |"));
    }

    @Test
    void shouldParseTextPdfLocallyWithPdfBox() throws Exception {
        byte[] pdfBytes = createPdfWithText("Enterprise Knowledge Base Architecture and Ingestion Pipeline Specification for Multi-Format Routing.");
        properties.getParser().setPdfMinCharsPerPage(20);

        ParsedDocument parsed = router.parse(pdfBytes, ParseContext.of(1L, "spec.pdf", "规范"));

        assertEquals(PdfDocumentParser.PARSER_TYPE, parsed.parserType());
        assertFalse(parsed.metadata().degraded());
        assertTrue(parsed.markdownContent().contains("Enterprise Knowledge Base"));
    }

    @Test
    void shouldRouteScannedPdfToExternalAndFallbackOnFailure() throws Exception {
        byte[] scannedPdf = createPdfWithText("Hi");
        properties.getParser().setPdfMinCharsPerPage(80);
        properties.getParser().setMode(IngestionProperties.ParserMode.VLM_FALLBACK);

        AiGatewayClient.ChatResult vlmResult = new AiGatewayClient.ChatResult();
        vlmResult.setContent("# 扫描件识别标题\n\n由 VLM 通道转写的内容。");
        when(aiGatewayClient.chatCompletionWithImages(
                anyLong(), anyString(), anyString(), anyString(), anyString(), anyDouble(), isNull(), anyList()))
                .thenReturn(vlmResult);

        ParsedDocument vlmDoc = router.parse(scannedPdf, ParseContext.of(1L, "scan.pdf", "扫描件"));
        assertEquals(ExternalLayoutParser.PARSER_TYPE_VLM, vlmDoc.parserType());
        assertTrue(vlmDoc.markdownContent().contains("# 扫描件识别标题"));

        // 外置服务异常时自动降级到本地 PDFBox 并标记 degraded=true
        when(aiGatewayClient.chatCompletionWithImages(
                anyLong(), anyString(), anyString(), anyString(), anyString(), anyDouble(), isNull(), anyList()))
                .thenThrow(new RuntimeException("VLM timeout"));

        ParsedDocument degradedDoc = router.parse(scannedPdf, ParseContext.of(1L, "scan.pdf", "扫描件"));
        assertEquals(PdfDocumentParser.PARSER_TYPE, degradedDoc.parserType());
        assertTrue(degradedDoc.metadata().degraded());
        assertNotNull(degradedDoc.metadata().degradeReason());
    }

    private static byte[] createPdfWithText(String text) throws Exception {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                cs.newLineAtOffset(50, 700);
                cs.showText(text);
                cs.endText();
            }
            doc.save(out);
            return out.toByteArray();
        }
    }
}
