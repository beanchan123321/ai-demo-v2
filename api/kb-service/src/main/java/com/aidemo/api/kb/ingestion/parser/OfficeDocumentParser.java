package com.aidemo.api.kb.ingestion.parser;

import com.aidemo.common.exception.BusinessException;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFShape;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.apache.poi.xslf.usermodel.XSLFTable;
import org.apache.poi.xslf.usermodel.XSLFTableCell;
import org.apache.poi.xslf.usermodel.XSLFTableRow;
import org.apache.poi.xslf.usermodel.XSLFTextShape;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFPicture;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTcPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STMerge;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Office 文档解析器（基于 Apache POI）：
 * - .docx：还原 Heading 1~6 为 #~######，还原表格为标准 Markdown 表格；
 * - .xlsx：按 Sheet 还原为带表头的 Markdown 表格；
 * - .pptx：按幻灯片提取标题、正文与表格。
 */
@Component
public class OfficeDocumentParser implements DocumentParser {

    public static final String PARSER_TYPE = "OFFICE_POI";

    @Autowired(required = false)
    private ExternalLayoutParser externalLayoutParser;

    public void setExternalLayoutParser(ExternalLayoutParser externalLayoutParser) {
        this.externalLayoutParser = externalLayoutParser;
    }
    private static final Set<String> SUPPORTED_EXT = Set.of("docx", "xlsx", "pptx");
    private static final Pattern HEADING_STYLE_PATTERN = Pattern.compile("^(?:heading|标题)\\s*([1-6])$", Pattern.CASE_INSENSITIVE);

    @Override
    public boolean supports(String ext, ParseContext ctx) {
        String normalized = ext == null ? "" : ext.trim().toLowerCase(Locale.ROOT);
        return SUPPORTED_EXT.contains(normalized);
    }

    @Override
    public ParsedDocument parse(byte[] bytes, ParseContext ctx) {
        if (bytes == null || bytes.length == 0) {
            return new ParsedDocument("", PARSER_TYPE, 0, ParsedDocument.ParseMetadata.of(List.of(), 0, 0));
        }
        String ext = ctx != null && ctx.extension() != null
                ? ctx.extension().toLowerCase(Locale.ROOT)
                : "";
        try {
            return switch (ext) {
                case "docx" -> parseDocx(bytes);
                case "xlsx" -> parseXlsx(bytes);
                case "pptx" -> parsePptx(bytes);
                default -> throw new BusinessException(400, "OfficeDocumentParser 不支持的格式: " + ext);
            };
        } catch (IOException ex) {
            throw new BusinessException(400, "Office 文档解析失败(" + ext + "): " + ex.getMessage());
        }
    }

    @Override
    public int order() {
        return 20;
    }

    private static final double MIN_INFLATE_RATIO = 0.01d;
    private static final long MAX_ZIP_ENTRY_BYTES = 50L * 1024 * 1024;

    private static void configureZipBombGuard() {
        ZipSecureFile.setMinInflateRatio(MIN_INFLATE_RATIO);
        ZipSecureFile.setMaxEntrySize(MAX_ZIP_ENTRY_BYTES);
    }

    private ParsedDocument parseDocx(byte[] bytes) throws IOException {
        configureZipBombGuard();
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(bytes))) {
            StringBuilder md = new StringBuilder();
            int imageCount = 0;
            for (IBodyElement element : doc.getBodyElements()) {
                if (element instanceof XWPFParagraph paragraph) {
                    imageCount += countEmbeddedPictures(paragraph);
                    appendDocxParagraph(md, paragraph);
                    appendEmbeddedPictureText(md, paragraph);
                } else if (element instanceof XWPFTable table) {
                    appendDocxTable(md, table);
                }
            }
            String markdown = md.toString().trim();
            int estimatedPages = Math.max(1, doc.getProperties().getExtendedProperties().getPages());
            return new ParsedDocument(markdown, PARSER_TYPE, estimatedPages,
                    MarkdownMetadataExtractor.inspect(markdown, imageCount));
        }
    }

    private static int countEmbeddedPictures(XWPFParagraph paragraph) {
        int count = 0;
        for (XWPFRun run : paragraph.getRuns()) {
            count += run.getEmbeddedPictures().size();
        }
        return count;
    }

    private static void appendDocxParagraph(StringBuilder md, XWPFParagraph paragraph) {
        String text = paragraph.getText();
        if (!StringUtils.hasText(text)) {
            return;
        }
        String trimmed = text.trim();
        int headingLevel = resolveHeadingLevel(paragraph.getStyle(), paragraph.getStyleID());
        if (headingLevel > 0) {
            md.append("#".repeat(headingLevel)).append(' ').append(trimmed).append("\n\n");
        } else {
            md.append(trimmed).append("\n\n");
        }
    }

    private static int resolveHeadingLevel(String style, String styleId) {
        int level = matchHeadingToken(style);
        if (level > 0) {
            return level;
        }
        level = matchHeadingToken(styleId);
        if (level > 0) {
            return level;
        }
        if (styleId != null && styleId.length() == 1 && styleId.charAt(0) >= '1' && styleId.charAt(0) <= '6') {
            return styleId.charAt(0) - '0';
        }
        return 0;
    }

    private static int matchHeadingToken(String token) {
        if (!StringUtils.hasText(token)) {
            return 0;
        }
        Matcher m = HEADING_STYLE_PATTERN.matcher(token.trim());
        if (m.matches()) {
            return Integer.parseInt(m.group(1));
        }
        return 0;
    }

    private void appendEmbeddedPictureText(StringBuilder md, XWPFParagraph paragraph) {
        if (externalLayoutParser == null || !externalLayoutParser.isExternalEnabled()) {
            return;
        }
        for (XWPFRun run : paragraph.getRuns()) {
            for (XWPFPicture pic : run.getEmbeddedPictures()) {
                if (pic.getPictureData() == null || pic.getPictureData().getData() == null) {
                    continue;
                }
                String ext = pic.getPictureData().suggestFileExtension();
                String transcribed = externalLayoutParser.transcribeImage(
                        1L, pic.getPictureData().getFileName(), pic.getPictureData().getData(), ext);
                if (StringUtils.hasText(transcribed)) {
                    md.append("[内嵌图示解析]\n").append(transcribed).append("\n\n");
                }
            }
        }
    }

    private static void appendDocxTable(StringBuilder md, XWPFTable table) {
        List<XWPFTableRow> tableRows = table.getRows();
        if (tableRows == null || tableRows.isEmpty()) {
            return;
        }
        List<List<String>> grid = new ArrayList<>();
        List<String> prevRowValues = new ArrayList<>();
        int maxCols = 0;

        for (XWPFTableRow row : tableRows) {
            List<String> expandedRow = new ArrayList<>();
            int colIdx = 0;
            for (XWPFTableCell cell : row.getTableCells()) {
                CTTcPr tcPr = cell.getCTTc() != null ? cell.getCTTc().getTcPr() : null;
                int span = 1;
                if (tcPr != null && tcPr.isSetGridSpan() && tcPr.getGridSpan() != null
                        && tcPr.getGridSpan().getVal() != null) {
                    span = Math.max(1, tcPr.getGridSpan().getVal().intValue());
                }
                boolean isVerticalContinue = tcPr != null && tcPr.isSetVMerge()
                        && tcPr.getVMerge() != null
                        && tcPr.getVMerge().getVal() != STMerge.RESTART;

                String text = cell.getText() != null ? cell.getText().trim() : "";
                for (int s = 0; s < span; s++) {
                    String val = text;
                    if (isVerticalContinue && colIdx < prevRowValues.size() && !StringUtils.hasText(val)) {
                        val = prevRowValues.get(colIdx);
                    }
                    expandedRow.add(val);
                    colIdx++;
                }
            }
            maxCols = Math.max(maxCols, expandedRow.size());
            if (expandedRow.stream().anyMatch(StringUtils::hasText)) {
                grid.add(expandedRow);
                prevRowValues = expandedRow;
            }
        }
        for (List<String> r : grid) {
            while (r.size() < maxCols) {
                r.add("");
            }
        }
        String rendered = MarkdownMetadataExtractor.renderMarkdownTable(grid);
        if (!rendered.isEmpty()) {
            md.append(rendered).append('\n');
        }
    }

    private ParsedDocument parseXlsx(byte[] bytes) throws IOException {
        configureZipBombGuard();
        DataFormatter formatter = new DataFormatter();
        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            StringBuilder md = new StringBuilder();
            int sheetCount = workbook.getNumberOfSheets();
            for (int s = 0; s < sheetCount; s++) {
                Sheet sheet = workbook.getSheetAt(s);
                List<List<String>> rows = extractSheetRows(sheet, formatter);
                if (rows.isEmpty()) {
                    continue;
                }
                md.append("## ").append(sheet.getSheetName()).append("\n\n");
                md.append(MarkdownMetadataExtractor.renderMarkdownTable(rows)).append('\n');
            }
            String markdown = md.toString().trim();
            return new ParsedDocument(markdown, PARSER_TYPE, Math.max(1, sheetCount),
                    MarkdownMetadataExtractor.inspect(markdown, 0));
        }
    }

    private static List<List<String>> extractSheetRows(Sheet sheet, DataFormatter formatter) {
        List<List<String>> rows = new ArrayList<>();
        int maxCol = 0;
        for (Row row : sheet) {
            if (row.getLastCellNum() > maxCol) {
                maxCol = row.getLastCellNum();
            }
        }
        if (maxCol <= 0) {
            return rows;
        }
        for (Row row : sheet) {
            List<String> cells = new ArrayList<>(maxCol);
            boolean nonEmpty = false;
            for (int c = 0; c < maxCol; c++) {
                Cell cell = row.getCell(c);
                String val = cell != null ? formatter.formatCellValue(cell).trim() : "";
                if (!val.isEmpty()) {
                    nonEmpty = true;
                }
                cells.add(val);
            }
            if (nonEmpty) {
                rows.add(cells);
            }
        }
        return rows;
    }

    private ParsedDocument parsePptx(byte[] bytes) throws IOException {
        configureZipBombGuard();
        try (XMLSlideShow ppt = new XMLSlideShow(new ByteArrayInputStream(bytes))) {
            StringBuilder md = new StringBuilder();
            List<XSLFSlide> slides = ppt.getSlides();
            for (int i = 0; i < slides.size(); i++) {
                XSLFSlide slide = slides.get(i);
                String title = StringUtils.hasText(slide.getTitle())
                        ? slide.getTitle().trim()
                        : "Slide " + (i + 1);
                md.append("## ").append(title).append("\n\n");
                appendSlideShapes(md, slide, title);
            }
            String markdown = md.toString().trim();
            return new ParsedDocument(markdown, PARSER_TYPE, Math.max(1, slides.size()),
                    MarkdownMetadataExtractor.inspect(markdown, 0));
        }
    }

    private static void appendSlideShapes(StringBuilder md, XSLFSlide slide, String slideTitle) {
        for (XSLFShape shape : slide.getShapes()) {
            if (shape instanceof XSLFTextShape textShape) {
                String text = textShape.getText();
                if (StringUtils.hasText(text) && !text.trim().equals(slideTitle)) {
                    md.append(text.trim()).append("\n\n");
                }
            } else if (shape instanceof XSLFTable table) {
                List<List<String>> rows = new ArrayList<>();
                for (XSLFTableRow row : table.getRows()) {
                    List<String> cells = new ArrayList<>();
                    for (XSLFTableCell cell : row.getCells()) {
                        cells.add(cell.getText() != null ? cell.getText().trim() : "");
                    }
                    if (cells.stream().anyMatch(StringUtils::hasText)) {
                        rows.add(cells);
                    }
                }
                String rendered = MarkdownMetadataExtractor.renderMarkdownTable(rows);
                if (!rendered.isEmpty()) {
                    md.append(rendered).append('\n');
                }
            }
        }
    }
}
