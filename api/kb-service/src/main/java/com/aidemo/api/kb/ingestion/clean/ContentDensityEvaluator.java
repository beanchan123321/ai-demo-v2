package com.aidemo.api.kb.ingestion.clean;

import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.regex.Pattern;

/**
 * 文档类型与信息密度评估器（#23 成本治理）：
 * 对纯设备清单、原始日志、低密度数据表自动判定为 LOW 密度并跳过 Neo4j 图谱抽取与 LLM Wiki 合成，
 * 仅建基础向量/ES 索引，防止 Token 成本失控。
 */
@Component
public class ContentDensityEvaluator {

    private static final Pattern LOG_LINE_PATTERN = Pattern.compile(
            "^\\d{4}[-/]\\d{2}[-/]\\d{2}[T\\s]\\d{2}:\\d{2}:\\d{2}|\\b(?:INFO|WARN|ERROR|DEBUG|TRACE)\\b");
    private static final Pattern TABLE_OR_CSV_PATTERN = Pattern.compile(
            "^\\|.*\\|$|^[^\\s,;]+([,;\\t][^\\s,;]+){2,}$");
    private static final Pattern INVENTORY_CODE_PATTERN = Pattern.compile(
            "^(?:[-*]\\s*)?(?:SN|MAC|IP|DEV|EQ|HOST|ID)[\\s:=#-]+[A-Za-z0-9._:/-]{4,}");

    public enum DocCategory {
        NORMAL_KNOWLEDGE,
        RAW_LOG,
        DEVICE_INVENTORY,
        LOW_DENSITY_TABLE
    }

    public enum DensityLevel {
        HIGH,
        NORMAL,
        LOW
    }

    public record DensityResult(
            DocCategory category,
            DensityLevel level,
            boolean skipGraphAndWiki,
            String reason
    ) {}

    public DensityResult evaluate(String docTitle, String markdownContent) {
        if (!StringUtils.hasText(markdownContent)) {
            return new DensityResult(DocCategory.LOW_DENSITY_TABLE, DensityLevel.LOW, true, "正文为空");
        }
        String[] rawLines = markdownContent.replace("\r\n", "\n").split("\n");
        int nonEmptyLines = 0;
        int logLines = 0;
        int tableOrCsvLines = 0;
        int inventoryLines = 0;
        int proseParagraphs = 0;

        for (String raw : rawLines) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            nonEmptyLines++;
            if (LOG_LINE_PATTERN.matcher(line).find()) {
                logLines++;
            } else if (TABLE_OR_CSV_PATTERN.matcher(line).matches()) {
                tableOrCsvLines++;
            } else if (INVENTORY_CODE_PATTERN.matcher(line).find()) {
                inventoryLines++;
            } else if (line.length() >= 35 && !line.startsWith("```")) {
                proseParagraphs++;
            }
        }

        if (nonEmptyLines == 0) {
            return new DensityResult(DocCategory.LOW_DENSITY_TABLE, DensityLevel.LOW, true, "无有效正文行");
        }
        double logRatio = (double) logLines / nonEmptyLines;
        if (logRatio >= 0.35 && logLines >= 3) {
            return new DensityResult(DocCategory.RAW_LOG, DensityLevel.LOW, true,
                    "检测到原始日志文档，跳过图谱与Wiki合成");
        }
        double inventoryRatio = (double) inventoryLines / nonEmptyLines;
        if (inventoryRatio >= 0.50 && inventoryLines >= 3 && proseParagraphs <= 1) {
            return new DensityResult(DocCategory.DEVICE_INVENTORY, DensityLevel.LOW, true,
                    "检测到纯设备清单，跳过图谱与Wiki合成");
        }
        double tableRatio = (double) tableOrCsvLines / nonEmptyLines;
        if (tableRatio >= 0.70 && tableOrCsvLines >= 5 && proseParagraphs <= 1) {
            return new DensityResult(DocCategory.LOW_DENSITY_TABLE, DensityLevel.LOW, true,
                    "检测到纯结构化低密度数据表，跳过图谱与Wiki合成");
        }
        if (proseParagraphs >= 5 && markdownContent.length() >= 300) {
            return new DensityResult(DocCategory.NORMAL_KNOWLEDGE, DensityLevel.HIGH, false, "高密度知识文档");
        }
        return new DensityResult(DocCategory.NORMAL_KNOWLEDGE, DensityLevel.NORMAL, false, "常规知识文档");
    }
}
