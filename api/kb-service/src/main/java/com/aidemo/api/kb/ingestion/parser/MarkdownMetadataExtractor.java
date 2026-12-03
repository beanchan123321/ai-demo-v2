package com.aidemo.api.kb.ingestion.parser;

import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Markdown 元数据提取与表格渲染公共工具，避免各解析器重复实现。
 */
final class MarkdownMetadataExtractor {

    private static final Pattern HEADING_PATTERN = Pattern.compile("^(#{1,6})\\s+(.+)$");
    private static final Pattern TABLE_SEP_PATTERN = Pattern.compile("^\\|?(\\s*:?-{3,}:?\\s*\\|)+(\\s*:?-{3,}:?\\s*)?\\|?$");

    private MarkdownMetadataExtractor() {}

    static ParsedDocument.ParseMetadata inspect(String markdown, int imageCount) {
        if (!StringUtils.hasText(markdown)) {
            return ParsedDocument.ParseMetadata.of(List.of(), 0, imageCount);
        }
        List<String> headings = new ArrayList<>();
        int tableCount = 0;
        boolean inFence = false;
        String[] lines = markdown.replace("\r\n", "\n").split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String trimmed = lines[i].trim();
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                inFence = !inFence;
                continue;
            }
            if (inFence) {
                continue;
            }
            Matcher m = HEADING_PATTERN.matcher(trimmed);
            if (m.matches()) {
                headings.add(m.group(2).trim());
            } else if (i > 0 && lines[i - 1].trim().contains("|") && TABLE_SEP_PATTERN.matcher(trimmed).matches()) {
                tableCount++;
            }
        }
        return ParsedDocument.ParseMetadata.of(headings, tableCount, imageCount);
    }

    static String renderMarkdownTable(List<List<String>> rows) {
        if (rows == null || rows.isEmpty()) {
            return "";
        }
        int colCount = rows.stream().mapToInt(List::size).max().orElse(0);
        if (colCount == 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        appendTableRow(sb, rows.getFirst(), colCount);
        sb.append('|');
        for (int c = 0; c < colCount; c++) {
            sb.append(" --- |");
        }
        sb.append('\n');
        for (int r = 1; r < rows.size(); r++) {
            appendTableRow(sb, rows.get(r), colCount);
        }
        return sb.toString();
    }

    private static void appendTableRow(StringBuilder sb, List<String> row, int colCount) {
        sb.append('|');
        for (int c = 0; c < colCount; c++) {
            String cell = c < row.size() && row.get(c) != null ? row.get(c) : "";
            String sanitized = cell.replace("\r\n", " ").replace("\n", " ").replace("|", "\\|").trim();
            sb.append(' ').append(sanitized).append(" |");
        }
        sb.append('\n');
    }
}
