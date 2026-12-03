package com.aidemo.api.kb.ingestion.parser;

import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 纯文本与结构化文本解析器：支持 .txt / .md / .markdown / .csv / .json。
 * 保留原有标题与段落结构，CSV 自动转为标准 Markdown 表格，JSON 包装为代码块。
 */
@Component
public class PlainTextMarkdownParser implements DocumentParser {

    public static final String PARSER_TYPE = "PLAIN_TEXT";
    private static final Set<String> SUPPORTED_EXT = Set.of("txt", "md", "markdown", "csv", "json");

    @Override
    public boolean supports(String ext, ParseContext ctx) {
        String normalized = ext == null ? "" : ext.trim().toLowerCase(Locale.ROOT);
        return SUPPORTED_EXT.contains(normalized);
    }

    @Override
    public ParsedDocument parse(byte[] bytes, ParseContext ctx) {
        String raw = decodeUtf8WithoutBom(bytes);
        String ext = ctx != null && ctx.extension() != null
                ? ctx.extension().toLowerCase(Locale.ROOT)
                : "txt";
        String markdown = switch (ext) {
            case "csv" -> csvToMarkdown(raw);
            case "json" -> jsonToMarkdown(raw);
            default -> raw.replace("\r\n", "\n").replace('\r', '\n').trim();
        };
        return new ParsedDocument(markdown, PARSER_TYPE, 1, MarkdownMetadataExtractor.inspect(markdown, 0));
    }

    @Override
    public int order() {
        return 10;
    }

    private static String decodeUtf8WithoutBom(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return "";
        }
        String text = new String(bytes, StandardCharsets.UTF_8);
        return (!text.isEmpty() && text.charAt(0) == '\uFEFF') ? text.substring(1) : text;
    }

    private static String jsonToMarkdown(String raw) {
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        if (trimmed.startsWith("```")) {
            return trimmed;
        }
        return "```json\n" + trimmed + "\n```";
    }

    private static String csvToMarkdown(String raw) {
        String normalized = raw.replace("\r\n", "\n").replace('\r', '\n').trim();
        if (normalized.isEmpty()) {
            return "";
        }
        List<List<String>> rows = new ArrayList<>();
        for (String line : normalized.split("\n")) {
            if (!line.isBlank()) {
                rows.add(parseCsvLine(line));
            }
        }
        return MarkdownMetadataExtractor.renderMarkdownTable(rows).trim();
    }

    private static List<String> parseCsvLine(String line) {
        List<String> cells = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                if (inQuotes && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    current.append('"');
                    i++;
                } else {
                    inQuotes = !inQuotes;
                }
            } else if (c == ',' && !inQuotes) {
                cells.add(current.toString().trim());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        cells.add(current.toString().trim());
        return cells;
    }
}
