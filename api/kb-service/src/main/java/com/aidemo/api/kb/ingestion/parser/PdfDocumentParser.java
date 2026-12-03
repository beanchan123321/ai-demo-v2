package com.aidemo.api.kb.ingestion.parser;

import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.util.Locale;

/**
 * PDF 文档解析器（基于 Apache PDFBox）：
 * 1. 先检测文本层密度（字符数 / 页数 >= pdfMinCharsPerPage）；
 * 2. 文本型 PDF 直接按版面提取为标准 Markdown 段落；
 * 3. 扫描件 / 低文本密度 PDF 在开启外置通道时路由至 ExternalLayoutParser，失败时自动降级到本地提取并告警。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PdfDocumentParser implements DocumentParser {

    public static final String PARSER_TYPE = "PDFBOX";

    private final IngestionProperties properties;
    private final ExternalLayoutParser externalLayoutParser;

    @Override
    public boolean supports(String ext, ParseContext ctx) {
        return "pdf".equalsIgnoreCase(ext == null ? "" : ext.trim());
    }

    @Override
    public ParsedDocument parse(byte[] bytes, ParseContext ctx) {
        if (bytes == null || bytes.length == 0) {
            return new ParsedDocument("", PARSER_TYPE, 0, ParsedDocument.ParseMetadata.of(java.util.List.of(), 0, 0));
        }
        String localText;
        int pageCount;
        try (PDDocument document = Loader.loadPDF(bytes)) {
            pageCount = Math.max(1, document.getNumberOfPages());
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            localText = normalizePdfText(stripper.getText(document));
        } catch (IOException ex) {
            throw new BusinessException(400, "PDF 解析失败: " + ex.getMessage());
        }

        int minCharsPerPage = properties.getParser() != null
                ? Math.max(1, properties.getParser().getPdfMinCharsPerPage())
                : 80;
        int avgChars = localText.length() / pageCount;
        boolean lowDensity = avgChars < minCharsPerPage;

        if ((lowDensity || (ctx != null && ctx.forceExternal())) && externalLayoutParser.isExternalEnabled()) {
            try {
                return externalLayoutParser.parse(bytes, ctx, pageCount);
            } catch (RuntimeException ex) {
                log.warn("PDF 外置布局解析失败，自动降级为本地 PDFBox 提取: filename={}, err={}",
                        ctx != null ? ctx.filename() : "", ex.getMessage());
                return new ParsedDocument(localText, PARSER_TYPE, pageCount,
                        MarkdownMetadataExtractor.inspect(localText, 0))
                        .withDegraded("外置解析不可用，已降级本地 PDFBox: " + ex.getMessage());
            }
        }

        ParsedDocument doc = new ParsedDocument(localText, PARSER_TYPE, pageCount,
                MarkdownMetadataExtractor.inspect(localText, 0));
        if (lowDensity) {
            log.warn("检测到低文本密度 PDF（avgChars={} < {}），当前为 LOCAL_ONLY 模式，保留本地提取结果",
                    avgChars, minCharsPerPage);
            return doc.withDegraded("低文本密度 PDF，当前 LOCAL_ONLY 模式未启用外置 OCR");
        }
        return doc;
    }

    @Override
    public int order() {
        return 30;
    }

    private static String normalizePdfText(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        String normalized = raw.replace("\r\n", "\n").replace('\r', '\n');
        // 连续 3 个以上换行收敛为标准段落分隔 \n\n
        normalized = normalized.replaceAll("\n{3,}", "\n\n");
        return normalized.trim();
    }
}
