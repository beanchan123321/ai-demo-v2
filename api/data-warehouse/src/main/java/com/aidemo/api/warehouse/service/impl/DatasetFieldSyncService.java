package com.aidemo.api.warehouse.service.impl;
import com.aidemo.api.warehouse.entity.DwDatasetField;
import com.aidemo.api.warehouse.entity.DwDatasetTable;
import com.aidemo.api.warehouse.mapper.DwDatasetFieldMapper;
import com.aidemo.api.warehouse.util.SqlColumnExtractor;
import com.aidemo.common.util.IdUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
// by [GLM] CHB - Sonar S135：合并循环守卫为单一 continue
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
/**
 * 数据集字段同步服务。
 *
 * <p>职责：以数据集 SQL 的实际输出列为准，补全 {@code dw_dataset_field} 中缺失的字段定义
 * （尤其是 LEFT JOIN 关联表字段），并在 AI 生成中文名后回写显示名。</p>
 *
 * <p><b>事务说明</b>：本服务方法使用独立事务（{@code REQUIRES_NEW}）提交。
 * 字段定义反映的是 SQL 的真实结构，属于元数据同步，不应因为后续 AI 调用失败而回滚——
 * 否则一旦大模型不可用，关联表字段就永远无法出现在字段列表中。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DatasetFieldSyncService {
    private final DwDatasetFieldMapper fieldMapper;
    private final ObjectMapper objectMapper;
    private final SqlColumnExtractor sqlColumnExtractor;
    /**
     * 解析数据集 SQL 并补全缺失的字段定义。
     *
     * @param table 数据集
     * @return SQL 输出列清单；非 SQL 类型 / 解析失败时返回空列表
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public List<SqlColumnExtractor.SqlColumn> syncFromSql(DwDatasetTable table) {
        if (!"sql".equalsIgnoreCase(table.getType())) {
            return List.of();
        }
        String sql = extractSqlFromInfo(table.getInfo());
        if (sql == null || sql.isBlank()) {
            return List.of();
        }
        SqlColumnExtractor.ExtractResult extracted = sqlColumnExtractor.extract(sql);
        List<SqlColumnExtractor.SqlColumn> columns = extracted.columns();
        if (columns.isEmpty()) {
            logWildcardColumns(table, extracted.containsStar());
            return columns;
        }
        List<DwDatasetField> existing = fieldMapper.selectByTableId(table.getId());
        List<DwDatasetField> missing = collectMissingFields(table, existing, columns);
        return persistMissingFields(table, existing, missing, columns);
    }

    /** S1541 拆分辅助：SQL 使用通配列时记录无法静态展开的告警。 */
    private void logWildcardColumns(DwDatasetTable table, boolean containsStar) {
        if (containsStar) {
            log.warn("数据集 SQL 使用通配列（*），无法静态展开完整字段, datasetId={}", table.getId());
        }
    }

    /** S1541 拆分辅助：以 origin_name（SQL 原始列名）为唯一标识判重并构造缺失字段清单。 */
    private List<DwDatasetField> collectMissingFields(DwDatasetTable table,
                                                      List<DwDatasetField> existing,
                                                      List<SqlColumnExtractor.SqlColumn> columns) {
        Set<String> existingKeys = existing.stream()
                .map(this::fieldKey)
                .filter(k -> k != null && !k.isBlank())
                .collect(Collectors.toSet());
        List<DwDatasetField> missing = new ArrayList<>();
        int nextIndex = resolveNextColumnIndex(existing);
        for (SqlColumnExtractor.SqlColumn column : columns) {
            String name = column.outputName();
            if (name == null || name.isBlank() || !existingKeys.add(name)) {
                continue;
            }
            missing.add(buildMissingField(table, column, existing, nextIndex++));
        }
        return missing;
    }

    /** S1541 拆分辅助：从已有字段列号推算下一个可用 columnIndex。 */
    private int resolveNextColumnIndex(List<DwDatasetField> existing) {
        return existing.stream()
                .map(DwDatasetField::getColumnIndex)
                .filter(i -> i != null)
                .max(Integer::compareTo)
                .orElse(-1) + 1;
    }

    /** S1541 拆分辅助：按 SQL 输出列构造待补字段（中文显示名先以列名占位，AI 生成后由 updateDisplayNames 回写）。 */
    private DwDatasetField buildMissingField(DwDatasetTable table,
                                             SqlColumnExtractor.SqlColumn column,
                                             List<DwDatasetField> existing,
                                             int columnIndex) {
        String name = column.outputName();
        DwDatasetField field = new DwDatasetField();
        field.setId(IdUtil.nextId());
        field.setTableId(table.getId());
        field.setOriginName(name);
        field.setName(name);
        field.setType(resolveType(column, existing));
        field.setDeType(mapDeType(field.getType()));
        field.setChecked(1);
        field.setColumnIndex(columnIndex);
        // 数值类型默认为度量，其他为维度
        field.setGroupType((field.getDeType() == 2 || field.getDeType() == 3) ? "q" : "d");
        return field;
    }

    /** S1541 拆分辅助：无缺失记录覆盖日志，有缺失批量落库并记录补全日志。 */
    private List<SqlColumnExtractor.SqlColumn> persistMissingFields(DwDatasetTable table,
                                                                   List<DwDatasetField> existing,
                                                                   List<DwDatasetField> missing,
                                                                   List<SqlColumnExtractor.SqlColumn> columns) {
        if (missing.isEmpty()) {
            log.info("字段定义已覆盖 SQL 全部输出列, datasetId={}, 字段数={}, 输出列={}",
                    table.getId(), existing.size(), columns.size());
            return columns;
        }
        fieldMapper.batchInsert(missing);
        log.info("补全数据集字段完成（含关联表字段）, datasetId={}, 原有={}, 新增={}, 明细={}",
                table.getId(), existing.size(), missing.size(),
                missing.stream().map(DwDatasetField::getOriginName).collect(Collectors.joining(", ")));
        return columns;
    }
    /**
     * 回写字段中文显示名。
     * <p>仅更新当前显示名仍为占位（空或与原始列名相同）的字段，
     * 避免覆盖用户手工维护的中文名。</p>
     *
     * @param datasetId    数据集 ID
     * @param displayNames 原始列名 → 中文显示名
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void updateDisplayNames(Long datasetId, Map<String, String> displayNames) {
        if (displayNames == null || displayNames.isEmpty()) {
            return;
        }
        int updated = 0;
        for (DwDatasetField field : fieldMapper.selectByTableId(datasetId)) {
            String key = fieldKey(field);
            String display = displayNames.get(key);
            boolean placeholder = field.getName() == null
                    || field.getName().isBlank()
                    || field.getName().equals(field.getOriginName());
            // 仅更新「有中文映射且显示名仍为占位」的字段（ // by [GLM] CHB S135 合并守卫）
            if (display == null || display.isBlank() || !placeholder) {
                continue;
            }
            DwDatasetField update = new DwDatasetField();
            update.setId(field.getId());
            update.setName(display);
            fieldMapper.updateById(update);
            updated++;
        }
        if (updated > 0) {
            log.info("回写字段中文显示名完成, datasetId={}, 更新={}", datasetId, updated);
        }
    }
    /**
     * 字段唯一标识：优先取原始列名，历史数据回退到 name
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
    /**
     * 推断新增字段的 SQL 类型：优先复用已有字段的类型，否则按列名约定推断
     */
    private String resolveType(SqlColumnExtractor.SqlColumn column, List<DwDatasetField> existing) {
        String existingType = findExistingType(column, existing);
        if (existingType != null) {
            return existingType;
        }
        return guessTypeByColumnSuffix(column.outputName());
    }

    /** S1541 拆分辅助：按输出列名/来源列名匹配已有字段，命中且类型非空时复用该类型。 */
    private String findExistingType(SqlColumnExtractor.SqlColumn column, List<DwDatasetField> existing) {
        for (DwDatasetField f : existing) {
            boolean sameColumn = column.outputName().equals(f.getOriginName())
                    || column.outputName().equals(f.getName())
                    || (column.sourceColumn() != null && column.sourceColumn().equals(f.getOriginName()));
            if (sameColumn && f.getType() != null && !f.getType().isBlank()) {
                return f.getType();
            }
        }
        return null;
    }

    /** S1541 拆分辅助：按列名后缀约定推断类型，未命中时默认 VARCHAR。 */
    private String guessTypeByColumnSuffix(String outputName) {
        String name = outputName == null ? "" : outputName.toLowerCase();
        if (isTemporalSuffix(name)) {
            return "DATETIME";
        }
        if (isNumericSuffix(name)) {
            return "BIGINT";
        }
        if (isBooleanSuffix(name)) {
            return "BOOLEAN";
        }
        return "VARCHAR";
    }
    /** S1541 拆分辅助：时间类后缀谓词。 // by [GLM] CHB */
    private static boolean isTemporalSuffix(String name) {
        return name.endsWith("_time") || name.endsWith("_at") || name.endsWith("_date");
    }
    /** S1541 拆分辅助：数值类后缀谓词。 // by [GLM] CHB */
    private static boolean isNumericSuffix(String name) {
        return name.endsWith("_id") || name.endsWith("_count") || name.endsWith("_num") || "id".equals(name);
    }
    /** S1541 拆分辅助：布尔类后缀谓词。 // by [GLM] CHB */
    private static boolean isBooleanSuffix(String name) {
        return name.startsWith("is_") || name.endsWith("_flag");
    }
    /**
     * SQL 类型 → DE 类型映射
     */
    private int mapDeType(String sqlType) {
        if (sqlType == null) {
            return 0;
        }
        String upper = sqlType.toUpperCase();
        if (upper.contains("DATE") || upper.contains("TIME")) {
            return 1;
        }
        if (upper.contains("INT") || upper.contains("LONG")) {
            return 2;
        }
        if (upper.contains("DECIMAL") || upper.contains("FLOAT") || upper.contains("DOUBLE") || upper.contains("NUMERIC")) {
            return 3;
        }
        return 0; // 默认文本
    }
}
