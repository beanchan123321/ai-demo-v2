//@AI-GEN:2026-10-12 [MOD] by [GLM] CHB
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S1068/S3776/S3358/S8688/S1192/S125：删未用字段、Prompt/解析按块提取、嵌套三元提取、.now() 显式时区、fieldMetas 提常量、注释改写
package com.aidemo.api.warehouse.service.impl;

import com.aidemo.api.warehouse.config.DorisConfig;
import com.aidemo.common.util.TimeZones;
import com.aidemo.api.warehouse.entity.DwDatasetDigest;
import com.aidemo.api.warehouse.entity.DwDatasetField;
import com.aidemo.api.warehouse.entity.DwDatasetFieldMeta;
import com.aidemo.api.warehouse.entity.DwDatasetRecommend;
import com.aidemo.api.warehouse.entity.DwDatasetTable;
import com.aidemo.api.warehouse.mapper.DwDatasetFieldMapper;
import com.aidemo.api.warehouse.mapper.DwDatasetTableMapper;
import com.aidemo.api.warehouse.service.DataIntelligenceService;
import com.aidemo.api.warehouse.util.SqlColumnExtractor;
import com.aidemo.common.exception.BusinessException;
import com.alibaba.druid.pool.DruidDataSource;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * AI 配置生成服务 — 基于大模型自动生成数据集的摘要、字段元数据、查询推荐
 *
 * <p>对于 {@code type=sql} 的数据集，会先从 SQL 解析出完整输出列清单，
 * 补全 {@code dw_dataset_field} 中缺失的字段（尤其是 LEFT JOIN 关联表字段），
 * 再让大模型为<b>全部字段</b>生成字段解释。</p>
 *
 * <p><b>事务说明</b>：本方法<b>不</b>使用声明式事务。原因有二：一是字段同步由
 * {@link DatasetFieldSyncService} 以独立事务提交，外层若持有事务快照（MySQL 可重复读），
 * 补全后的字段将不可见；二是字段定义同步属于元数据维护，不应因大模型调用失败而回滚。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiConfigGenerationServiceImpl {

    /** AI 调用最大尝试次数（应对 DNS / 网络瞬时抖动） */
    private static final int AI_MAX_ATTEMPTS = 3;
    /** 重试基础等待毫秒数 */
    private static final long AI_RETRY_BASE_DELAY_MS = 800L;

    @Value("${spring.ai.openai.api-key:disabled}")
    private String openAiApiKey;

    private final ChatClient chatClient;
    private final DwDatasetTableMapper tableMapper;
    private final DwDatasetFieldMapper fieldMapper;
    private final DataIntelligenceService dataIntelligenceService;
    private final DatasetFieldSyncService datasetFieldSyncService;
    private final DorisConfig dorisConfig;
    private final ObjectMapper objectMapper;

    /** AI 响应 JSON 的字段元数据键名（S1192） */
    private static final String FIELD_FIELD_METAS = "fieldMetas";

    private volatile JdbcTemplate dorisJdbcTemplate;

    private JdbcTemplate getDorisJdbcTemplate() {
        if (dorisJdbcTemplate == null) {
            synchronized (this) {
                if (dorisJdbcTemplate == null) {
                    try {
                        DruidDataSource ds = new DruidDataSource();
                        ds.setUrl(dorisConfig.getJdbcUrl());
                        ds.setUsername(dorisConfig.getUsername());
                        ds.setPassword(dorisConfig.getPassword());
                        ds.setDriverClassName("com.mysql.cj.jdbc.Driver");
                        ds.setMaxActive(dorisConfig.getMaxPoolSize());
                        ds.setInitialSize(1);
                        ds.setMinIdle(1);
                        ds.setValidationQuery("SELECT 1");
                        ds.setTestWhileIdle(true);
                        ds.init();
                        dorisJdbcTemplate = new JdbcTemplate(ds);
                    } catch (Exception e) {
                        throw new BusinessException("Doris 连接池初始化失败: " + e.getMessage(), e);
                    }
                }
            }
        }
        return dorisJdbcTemplate;
    }

    /**
     * AI 生成配置结果
     */
    public record AiConfigResult(
        DwDatasetDigest digest,
        List<DwDatasetFieldMeta> fieldMetas,
        DwDatasetRecommend recommend
    ) {}

    /**
     * 生成 AI 配置（摘要 + 字段元数据 + 查询推荐）
     *
     * @param datasetId      数据集 ID
     * @param auxiliaryText  用户输入的辅助分析文本（可为空）
     * @return 生成的配置
     */
    public AiConfigResult generateConfig(Long datasetId, String auxiliaryText) {
        if (openAiApiKey == null || openAiApiKey.isBlank() || "disabled".equalsIgnoreCase(openAiApiKey.trim())) {
            throw new BusinessException("AI 配置生成暂不可用：请配置 SPRING_AI_OPENAI_API_KEY");
        }
        // 1. 获取数据集信息
        DwDatasetTable table = tableMapper.selectById(datasetId);
        if (table == null) {
            throw new BusinessException("数据集不存在: " + datasetId);
        }

        // 2. 以 SQL 实际输出列为准同步字段定义（独立事务提交，含 LEFT JOIN 关联表字段）
        List<SqlColumnExtractor.SqlColumn> sqlColumns = datasetFieldSyncService.syncFromSql(table);

        List<DwDatasetField> fields = fieldMapper.selectByTableId(datasetId);
        if (fields.isEmpty()) {
            throw new BusinessException("数据集没有字段定义: " + datasetId);
        }
        log.info("AI 生成配置字段准备完成, datasetId={}, 字段数={}, SQL 输出列={}, 关联表列={}",
                datasetId, fields.size(), sqlColumns.size(), countJoinColumns(sqlColumns));

        // 3. 获取样本数据；未同步 Doris 的数据集允许为空样本，仍可基于字段元数据生成配置
        List<Map<String, Object>> sampleData = getSampleData(table.getDorisTable(), 20);

        // 4. 构建 Prompt
        String prompt = buildPrompt(table, fields, sqlColumns, sampleData, auxiliaryText);

        // 5. 调用 AI 生成配置
        log.info("调用 AI 生成配置, datasetId={}, auxiliaryText={}", datasetId, auxiliaryText);
        String aiResponse = callAiWithRetry(prompt);
        log.debug("AI 响应: {}", aiResponse);

        // 6. 解析 AI 响应（含字段遗漏兜底）
        return parseAiResponse(datasetId, aiResponse, fields);
    }

    /**
     * 调用 AI，带有限次重试。
     * <p>容器的 DNS 解析在 Docker Desktop 重启后存在瞬时抖动，
     * 会表现为 {@code UnknownHostException}，重试可消除这类偶发失败。</p>
     */
    private String callAiWithRetry(String prompt) {
        RuntimeException last = null;
        for (int attempt = 1; attempt <= AI_MAX_ATTEMPTS; attempt++) {
            try {
                String content = chatClient.prompt().user(prompt).call().content();
                if (content != null && !content.isBlank()) {
                    return content;
                }
                last = new BusinessException("AI 返回内容为空");
                log.warn("AI 调用返回空内容（第 {}/{} 次）", attempt, AI_MAX_ATTEMPTS);
            } catch (RuntimeException e) {
                last = e;
                log.warn("AI 调用失败（第 {}/{} 次）: {}", attempt, AI_MAX_ATTEMPTS, e.getMessage());
            }
            if (attempt < AI_MAX_ATTEMPTS) {
                try {
                    Thread.sleep(AI_RETRY_BASE_DELAY_MS * attempt);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new BusinessException("AI 调用被中断", ie);
                }
            }
        }
        throw new BusinessException("AI 服务调用失败: " + (last != null ? last.getMessage() : "未知原因"), last);
    }

    /**
     * 构建 Prompt
     */
    private String buildPrompt(DwDatasetTable table, List<DwDatasetField> fields,
                               List<SqlColumnExtractor.SqlColumn> sqlColumns,
                               List<Map<String, Object>> sampleData, String auxiliaryText) {
        // 输出列 → 来源信息，用于标注字段归属的表
        Map<String, SqlColumnExtractor.SqlColumn> columnIndex = new HashMap<>();
        for (SqlColumnExtractor.SqlColumn c : sqlColumns) {
            columnIndex.putIfAbsent(c.outputName(), c);
        }

        StringBuilder sb = new StringBuilder();

        sb.append("你是一个数据仓库元数据管理专家。请根据以下数据集信息，生成数据摘要、字段元数据和查询推荐配置。\n\n");

        // 数据集基本信息与 SQL（ //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S3776 提取 appendDatasetOverview）
        appendDatasetOverview(sb, table);

        // 字段定义（ //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S3776/S3358 提取 appendFieldTable）
        appendFieldTable(sb, fields, columnIndex);

        // 样本数据（ //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S3776 提取 appendSampleData）
        appendSampleData(sb, sampleData);

        // 辅助文本
        if (auxiliaryText != null && !auxiliaryText.isBlank()) {
            sb.append("## 用户提供的辅助分析文本\n");
            sb.append(auxiliaryText).append("\n\n");
        }

        // 输出格式要求
        sb.append("## 输出要求\n");
        sb.append("请严格按照以下 JSON 格式输出，不要包含其他内容：\n\n");
        sb.append("\n");

        long joinCount = countJoinColumns(sqlColumns);
        if (joinCount > 0) {
            sb.append("> 注意：其中 ").append(joinCount)
              .append(" 个字段来自 LEFT JOIN 关联表，这些字段同样必须生成字段解释。\n\n");
        }

        // 输出格式要求
        sb.append("## 输出要求\n");
        sb.append("请严格按照以下 JSON 格式输出，不要包含其他内容：\n\n");
        sb.append("""
                {
                  "digest": {
                    "summary": "数据集的自然语言描述（100-300字）",
                    "rowCountEstimate": 估计行数（数字）,
                    "timeRange": "数据时间范围，如 2024-01 ~ 2026-07",
                    "updateFrequency": "更新频率：real-time/daily/manual",
                    "dataDomain": "数据域：knowledge/user/log/analytics"
                  },
                  "fieldMetas": [
                    {
                      "fieldName": "字段名（必须与字段定义表中的字段名完全一致，保持英文原样）",
                      "displayName": "中文显示名",
                      "alias": "别名（可选）",
                      "enumValues": "JSON数组，如 [\\"值1\\",\\"值2\\"]",
                      "isSensitive": 0或1,
                      "isIndexed": 0或1,
                      "description": "字段说明"
                    }
                  ],
                  "recommend": {
                    "recommendedFilters": ["字段1", "字段2"],
                    "recommendedDimensions": ["字段3", "字段4"],
                    "recommendedMetrics": ["字段5", "COUNT(*)"],
                    "recommendedTimeField": "时间字段名（如无则留空字符串）",
                    "sampleQueries": [{"name": "查询简称", "query": "自然语言查询描述"}]
                  }
                }

                注意：
                - fieldMetas 必须覆盖"字段定义"中的全部 %d 个字段，一个都不能遗漏，
                  包括来源为 LEFT JOIN 关联表的字段；顺序与字段定义保持一致
                - fieldName 必须严格等于字段定义表中的"字段名"（英文原始列名），不要翻译成中文；
                  中文含义写在 displayName 中
                - recommendedFilters: 适合做 WHERE 过滤的字段名（如状态、类型、严重程度等枚举值少的字段）
                - recommendedDimensions: 适合做 GROUP BY 的维度字段名（如模块、责任人、分类等）
                - recommendedMetrics: 适合做聚合的度量字段名或 SQL 表达式（如 COUNT(*)、SUM(col) 等）
                - sampleQueries: 基于该数据集可能问的 3-5 个示例查询，每个包含 name（简短名称）和 query（自然语言描述）
                - 所有数组字段必须输出实际的 JSON 数组，不能为空数组或空字符串
                """.formatted(fields.size()));

        return sb.toString();
    }

    /**
     * 字段唯一标识：优先取 SQL 原始列名，历史数据回退到 name
     */
    private String fieldKey(DwDatasetField field) {
        if (field.getOriginName() != null && !field.getOriginName().isBlank()) {
            return field.getOriginName();
        }
        return field.getName();
    }

    /**
     * 从数据集 info(JSON) 中提取 SQL 文本
     */
    private String extractSqlFromInfo(String info) {
        if (info == null || info.isBlank()) {
            return null;
        }
        try {
            JsonNode node = objectMapper.readTree(info);
            if (node.hasNonNull("sql")) {
                return node.get("sql").asText();
            }
        } catch (Exception e) {
            log.warn("解析数据集 info 失败: {}", e.getMessage());
        }
        return null;
    }

    /** 数据集基本信息 + SQL 概览段落（ //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S3776 整块搬移） */
    private void appendDatasetOverview(StringBuilder sb, DwDatasetTable table) {
        sb.append("## 数据集信息\n");
        sb.append("- 名称: ").append(table.getName()).append("\n");
        sb.append("- 类型: ").append(table.getType()).append("\n");
        if (table.getDorisTable() != null) {
            sb.append("- Doris 表: ").append(table.getDorisTable()).append("\n");
        }
        sb.append("\n");

        // 数据集 SQL（含多表关联，用于让模型理解字段所属表）
        String sql = extractSqlFromInfo(table.getInfo());
        if (sql != null && !sql.isBlank()) {
            sb.append("## 数据集 SQL\n");
            sb.append("```sql\n").append(sql).append("\n```\n\n");
        }
    }

    /** 字段定义表段落：来源表/关联方式标注（ //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S3776 整块搬移） */
    private void appendFieldTable(StringBuilder sb, List<DwDatasetField> fields,
                                  Map<String, SqlColumnExtractor.SqlColumn> columnIndex) {
        sb.append("## 字段定义（共 ").append(fields.size()).append(" 个字段）\n");
        sb.append("| 字段名 | 已有中文名 | 来源表 | 关联方式 | 类型 |\n");
        sb.append("|--------|-----------|--------|----------|------|\n");
        for (DwDatasetField f : fields) {
            String fieldName = fieldKey(f);
            SqlColumnExtractor.SqlColumn c = columnIndex.get(fieldName);
            String sourceTable = c != null && c.sourceTable() != null ? c.sourceTable() : "主表";
            String joinType = joinTypeLabel(c);
            boolean hasDisplayName = f.getName() != null && !f.getName().isBlank()
                    && !f.getName().equals(f.getOriginName());
            sb.append("| ").append(fieldName)
              .append(" | ").append(hasDisplayName ? f.getName() : "")
              .append(" | ").append(sourceTable)
              .append(" | ").append(joinType)
              .append(" | ").append(f.getType() != null ? f.getType() : "")
              .append(" |\n");
        }
        sb.append("\n");
    }

    /** 关联方式标注：列信息缺失为 "-"，主表列为主表，关联表列为 LEFT JOIN 标注（ //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S3358 提取嵌套三元） */
    private static String joinTypeLabel(SqlColumnExtractor.SqlColumn c) {
        if (c == null) {
            return "-";
        }
        return c.fromJoin() ? "LEFT JOIN 关联表" : "主表";
    }

    /** 样本数据 Markdown 表段落（前 20 行内的 sampleData 原样输出） */
    private void appendSampleData(StringBuilder sb, List<Map<String, Object>> sampleData) {
        sb.append("## 样本数据（前 20 行）\n");
        if (sampleData.isEmpty()) {
            sb.append("\n");
            return;
        }
        // 表头
        List<String> cols = new ArrayList<>(sampleData.get(0).keySet());
        sb.append("| ").append(String.join(" | ", cols)).append(" |\n");
        sb.append("| ").append(cols.stream().map(c -> "---").collect(Collectors.joining(" | "))).append(" |\n");
        // 数据行
        for (Map<String, Object> row : sampleData) {
            List<String> values = cols.stream()
                    .map(c -> {
                        Object v = row.get(c);
                        return v != null ? v.toString() : "NULL";
                    })
                    .collect(Collectors.toList());
            sb.append("| ").append(String.join(" | ", values)).append(" |\n");
        }
        sb.append("\n");
    }

    private long countJoinColumns(List<SqlColumnExtractor.SqlColumn> columns) {
        return columns.stream().filter(SqlColumnExtractor.SqlColumn::fromJoin).count();
    }

    /**
     * 获取样本数据
     */
    private List<Map<String, Object>> getSampleData(String dorisTable, int limit) {
        if (dorisTable == null || dorisTable.isBlank()) {
            return List.of();
        }
        try {
            JdbcTemplate jdbc = getDorisJdbcTemplate();
            String sql = "SELECT * FROM `" + dorisTable + "` LIMIT " + limit;
            return jdbc.queryForList(sql);
        } catch (Exception e) {
            log.warn("获取样本数据失败: {}", e.getMessage());
            return List.of();
        }
    }

    /**
     * 解析 AI 响应
     */
    private AiConfigResult parseAiResponse(Long datasetId, String aiResponse, List<DwDatasetField> fields) {
        try {
            // 提取 JSON（AI 可能在 JSON 前后加了说明文字）
            String jsonStr = extractJson(aiResponse);
            JsonNode root = objectMapper.readTree(jsonStr);

            // 解析 digest（ //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S3776 提取 parseDigest）
            DwDatasetDigest digest = parseDigest(root, datasetId);

            // 解析 fieldMetas + 兜底补齐（ //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S3776 提取 parseFieldMetas）
            List<DwDatasetFieldMeta> fieldMetas = parseFieldMetas(root, datasetId, fields);

            // 解析 recommend（ //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S3776 提取 parseRecommend）
            DwDatasetRecommend recommend = parseRecommend(root, datasetId);

            // 保存到数据库
            dataIntelligenceService.saveDigest(digest);
            dataIntelligenceService.saveFieldMetas(fieldMetas);
            dataIntelligenceService.saveRecommend(recommend);

            // 将 AI 生成的中文名回写到字段定义（仅填充占位显示名）（ //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S3776 提取 collectDisplayNames）
            datasetFieldSyncService.updateDisplayNames(datasetId, collectDisplayNames(fieldMetas));

            log.info("AI 配置生成并保存成功, datasetId={}, fieldMetas={}", datasetId, fieldMetas.size());

            return new AiConfigResult(digest, fieldMetas, recommend);

        } catch (Exception e) {
            log.error("解析 AI 响应失败: {}", e.getMessage(), e);
            throw new BusinessException("AI 配置生成失败: " + e.getMessage());
        }
    }

    /** digest 段解析（ //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S3776 整块搬移） */
    private DwDatasetDigest parseDigest(JsonNode root, Long datasetId) {
        DwDatasetDigest digest = new DwDatasetDigest();
        digest.setDatasetId(datasetId);
        if (root.has("digest")) {
            JsonNode d = root.get("digest");
            digest.setSummary(d.has("summary") ? d.get("summary").asText() : "");
            digest.setRowCountEstimate(d.has("rowCountEstimate") ? d.get("rowCountEstimate").asLong() : 0);
            digest.setTimeRange(d.has("timeRange") ? d.get("timeRange").asText() : "");
            digest.setUpdateFrequency(d.has("updateFrequency") ? d.get("updateFrequency").asText() : "");
            digest.setDataDomain(d.has("dataDomain") ? d.get("dataDomain").asText() : "");
        }
        digest.setCreateTime(LocalDateTime.now(TimeZones.CN));
        digest.setUpdateTime(LocalDateTime.now(TimeZones.CN));
        return digest;
    }

    /** fieldMetas 段解析 + AI 漏掉字段补占位元数据（保证字段解释与字段定义一一对应） */
    private List<DwDatasetFieldMeta> parseFieldMetas(JsonNode root, Long datasetId, List<DwDatasetField> fields) {
        List<DwDatasetFieldMeta> fieldMetas = new ArrayList<>();
        Map<String, DwDatasetFieldMeta> byFieldName = new LinkedHashMap<>();
        if (root.has(FIELD_FIELD_METAS) && root.get(FIELD_FIELD_METAS).isArray()) {
            for (JsonNode fm : root.get(FIELD_FIELD_METAS)) {
                DwDatasetFieldMeta meta = parseFieldMeta(fm, datasetId);
                fieldMetas.add(meta);
                if (!meta.getFieldName().isBlank()) {
                    byFieldName.putIfAbsent(meta.getFieldName(), meta);
                }
            }
        }

        // 兜底：AI 漏掉的字段补一条占位元数据，保证字段解释与字段定义一一对应
        List<String> missed = fillMissedFieldMetas(fields, datasetId, byFieldName, fieldMetas);
        if (!missed.isEmpty()) {
            log.warn("AI 未返回部分字段的解释，已自动补齐占位: datasetId={}, 缺失={}", datasetId, missed);
        }
        return fieldMetas;
    }

    /** 单条字段元数据解析 */
    private DwDatasetFieldMeta parseFieldMeta(JsonNode fm, Long datasetId) {
        DwDatasetFieldMeta meta = new DwDatasetFieldMeta();
        meta.setDatasetId(datasetId);
        meta.setFieldName(fm.has("fieldName") ? fm.get("fieldName").asText() : "");
        meta.setDisplayName(fm.has("displayName") ? fm.get("displayName").asText() : "");
        meta.setAlias(fm.has("alias") ? fm.get("alias").asText() : "");
        meta.setEnumValues(fm.has("enumValues") ? fm.get("enumValues").asText() : "");
        meta.setIsSensitive(fm.has("isSensitive") ? fm.get("isSensitive").asInt() : 0);
        meta.setIsIndexed(fm.has("isIndexed") ? fm.get("isIndexed").asInt() : 0);
        meta.setDescription(fm.has("description") ? fm.get("description").asText() : "");
        meta.setCreateTime(LocalDateTime.now(TimeZones.CN));
        meta.setUpdateTime(LocalDateTime.now(TimeZones.CN));
        return meta;
    }

    /** AI 漏掉字段补占位元数据；返回缺失字段名清单 */
    private List<String> fillMissedFieldMetas(List<DwDatasetField> fields, Long datasetId,
                                              Map<String, DwDatasetFieldMeta> byFieldName,
                                              List<DwDatasetFieldMeta> fieldMetas) {
        List<String> missed = new ArrayList<>();
        for (DwDatasetField f : fields) {
            String key = fieldKey(f);
            if (key == null || key.isBlank() || byFieldName.containsKey(key)) {
                continue;
            }
            DwDatasetFieldMeta meta = new DwDatasetFieldMeta();
            meta.setDatasetId(datasetId);
            meta.setFieldName(key);
            meta.setDisplayName(f.getName() != null ? f.getName() : key);
            meta.setAlias("");
            meta.setEnumValues("");
            meta.setIsSensitive(0);
            meta.setIsIndexed(0);
            meta.setDescription("");
            meta.setCreateTime(LocalDateTime.now(TimeZones.CN));
            meta.setUpdateTime(LocalDateTime.now(TimeZones.CN));
            fieldMetas.add(meta);
            byFieldName.put(key, meta);
            missed.add(key);
        }
        return missed;
    }

    /** recommend 段解析 */
    private DwDatasetRecommend parseRecommend(JsonNode root, Long datasetId) {
        DwDatasetRecommend recommend = new DwDatasetRecommend();
        recommend.setDatasetId(datasetId);
        if (root.has("recommend")) {
            JsonNode r = root.get("recommend");
            recommend.setRecommendedFilters(extractFieldAsString(r, "recommendedFilters"));
            recommend.setRecommendedDimensions(extractFieldAsString(r, "recommendedDimensions"));
            recommend.setRecommendedMetrics(extractFieldAsString(r, "recommendedMetrics"));
            recommend.setRecommendedTimeField(extractFieldAsString(r, "recommendedTimeField"));
            recommend.setSampleQueries(extractFieldAsString(r, "sampleQueries"));
        }
        recommend.setCreateTime(LocalDateTime.now(TimeZones.CN));
        recommend.setUpdateTime(LocalDateTime.now(TimeZones.CN));
        return recommend;
    }

    /** AI 中文名回写映射（仅非空字段名/显示名） */
    private static Map<String, String> collectDisplayNames(List<DwDatasetFieldMeta> fieldMetas) {
        Map<String, String> displayNames = new HashMap<>();
        for (DwDatasetFieldMeta meta : fieldMetas) {
            if (meta.getFieldName() != null && !meta.getFieldName().isBlank()
                    && meta.getDisplayName() != null && !meta.getDisplayName().isBlank()) {
                displayNames.putIfAbsent(meta.getFieldName(), meta.getDisplayName());
            }
        }
        return displayNames;
    }

    /**
     * 从 AI 响应中提取 JSON
     */
    private String extractJson(String text) {
        // 定位 JSON 起止位置：首个左花括号与最后一个右花括号
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start >= 0 && end > start) {
            return text.substring(start, end + 1);
        }
        return text;
    }

    /**
     * 从 JSON 节点提取字段值为字符串（兼容文本节点和数组节点）
     */
    private String extractFieldAsString(JsonNode parent, String fieldName) {
        if (!parent.has(fieldName)) {
            return "";
        }
        JsonNode node = parent.get(fieldName);
        if (node.isNull()) {
            return "";
        }
        if (node.isArray()) {
            // JSON 数组 → 序列化为 JSON 字符串存储
            return node.toString();
        }
        return node.asText("");
    }
}
