package com.aidemo.api.warehouse.seatunnel;

import com.aidemo.api.warehouse.support.ColumnSensitivityClassifier;
import com.aidemo.api.warehouse.vo.ColumnPolicyDTO;
import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * SeaTunnel 2.3.13 Transform 构建器：
 * <ul>
 *   <li>无 MASK 且 WHITELIST：生成 {@code FieldMapper} 完成白名单列裁剪；</li>
 *   <li>无 MASK 且 BLACKLIST（或存量 excludeColumns）：生成 {@code Filter(exclude_fields)}；</li>
 *   <li>含 MASK：生成 {@code Sql} Transform 一次性完成列裁剪与 NULL 安全脱敏；</li>
 *   <li>含 HASH_SHA256：串联 {@code DynamicCompile}（Java SHA-256 + 运行时环境变量盐值）完成加盐哈希。</li>
 * </ul>
 */
public class SeaTunnelMaskSqlBuilder {

    private static final Pattern SAFE_IDENTIFIER = Pattern.compile("^[A-Za-z0-9_$]+$");
    private static final Pattern SAFE_SALT_REF = Pattern.compile("^[A-Za-z0-9_]+$");
    private static final Set<String> VALID_MASK_RULES = Set.of(
            ColumnSensitivityClassifier.MASK_PHONE,
            ColumnSensitivityClassifier.MASK_EMAIL,
            ColumnSensitivityClassifier.MASK_ID_CARD,
            ColumnSensitivityClassifier.MASK_NAME,
            ColumnSensitivityClassifier.MASK_HASH_SHA256
    );

    private SeaTunnelMaskSqlBuilder() {
    }

    /**
     * 为单表作业追加 Transform 节点，并返回 Sink 应消费的 {@code plugin_input}。
     */
    public static String appendTransforms(ObjectMapper mapper,
                                          ArrayNode transforms,
                                          String sourceOutput,
                                          List<ColumnPolicyDTO> policies,
                                          String schemaChangePolicy,
                                          List<String> legacyExcludeColumns,
                                          Map<String, String> envSalts) {
        if (policies == null || policies.isEmpty()) {
            return appendLegacyFilter(transforms, sourceOutput, legacyExcludeColumns);
        }

        List<ColumnPolicyDTO> kept = new ArrayList<>();
        List<ColumnPolicyDTO> excluded = new ArrayList<>();
        List<ColumnPolicyDTO> masked = new ArrayList<>();
        List<ColumnPolicyDTO> hashColumns = new ArrayList<>();

        for (ColumnPolicyDTO p : policies) {
            if (p == null || p.getColumnName() == null || p.getColumnName().isBlank()) {
                continue;
            }
            requireSafeIdentifier(p.getColumnName(), "字段名");
            String action = normalizeAction(p.getAction());
            if (ColumnSensitivityClassifier.ACTION_EXCLUDE.equals(action)) {
                excluded.add(p);
            } else {
                kept.add(p);
                if (ColumnSensitivityClassifier.ACTION_MASK.equals(action)) {
                    String rule = normalizeMaskRule(p.getMaskRule());
                    if (ColumnSensitivityClassifier.MASK_HASH_SHA256.equals(rule)) {
                        hashColumns.add(p);
                    } else {
                        masked.add(p);
                    }
                }
            }
        }

        if (kept.isEmpty()) {
            throw new BusinessException("至少需要保留一个同步列");
        }

        String currentOutput = sourceOutput;

        // 1) 无 MASK：优先轻量 FieldMapper（WHITELIST）或 Filter（BLACKLIST）
        if (masked.isEmpty() && hashColumns.isEmpty()) {
            if ("BLACKLIST".equalsIgnoreCase(schemaChangePolicy)) {
                List<String> exNames = excluded.stream().map(ColumnPolicyDTO::getColumnName).toList();
                return appendLegacyFilter(transforms, currentOutput, exNames);
            }
            String mappedOutput = currentOutput + "_mapped";
            ObjectNode fieldMapper = transforms.addObject();
            fieldMapper.put("plugin_name", "FieldMapper");
            fieldMapper.put("plugin_input", currentOutput);
            fieldMapper.put("plugin_output", mappedOutput);
            ObjectNode mapperObj = fieldMapper.putObject("field_mapper");
            for (ColumnPolicyDTO p : kept) {
                mapperObj.put(p.getColumnName(), p.getColumnName());
            }
            return mappedOutput;
        }

        // 2) 含 MASK：生成 Sql Transform 一次性完成列裁剪 + NULL 安全脱敏
        String sqlOutput = currentOutput + "_masked";
        ObjectNode sqlNode = transforms.addObject();
        sqlNode.put("plugin_name", "Sql");
        sqlNode.put("plugin_input", currentOutput);
        sqlNode.put("plugin_output", sqlOutput);
        sqlNode.put("query", buildMaskSelectSql(kept));
        currentOutput = sqlOutput;

        // 3) 含 HASH_SHA256：串联 DynamicCompile 完成运行时加盐 SHA-256（避免 2.3.13 Sql 函数兼容性问题且不落明文盐）
        if (!hashColumns.isEmpty()) {
            String hashOutput = currentOutput + "_hashed";
            ObjectNode dcNode = transforms.addObject();
            dcNode.put("plugin_name", "DynamicCompile");
            dcNode.put("plugin_input", currentOutput);
            dcNode.put("plugin_output", hashOutput);
            dcNode.put("compile_language", "JAVA");
            dcNode.put("compile_pattern", "SOURCE_CODE");
            dcNode.put("source_code", buildJavaSha256Source(hashColumns, envSalts));
            currentOutput = hashOutput;
        }

        return currentOutput;
    }

    /**
     * 为多表同步场景构建 {@code table_transform} 配置列表（按 {@code table_path} 隔离）。
     */
    public static ArrayNode buildMultiTableTransforms(ObjectMapper mapper,
                                                      Map<String, List<ColumnPolicyDTO>> policiesByTablePath,
                                                      String schemaChangePolicy) {
        ArrayNode tableTransforms = mapper.createArrayNode();
        if (policiesByTablePath == null || policiesByTablePath.isEmpty()) {
            return tableTransforms;
        }
        for (Map.Entry<String, List<ColumnPolicyDTO>> entry : policiesByTablePath.entrySet()) {
            String tablePath = entry.getKey();
            List<ColumnPolicyDTO> policies = entry.getValue();
            if (tablePath == null || tablePath.isBlank() || policies == null || policies.isEmpty()) {
                continue;
            }
            ObjectNode item = tableTransforms.addObject();
            item.put("table_path", tablePath);
            boolean hasMask = policies.stream()
                    .anyMatch(p -> ColumnSensitivityClassifier.ACTION_MASK.equalsIgnoreCase(p.getAction()));
            if (hasMask) {
                item.put("query", buildMaskSelectSql(policies.stream()
                        .filter(p -> !ColumnSensitivityClassifier.ACTION_EXCLUDE.equalsIgnoreCase(p.getAction()))
                        .toList()));
            } else if (!"BLACKLIST".equalsIgnoreCase(schemaChangePolicy)) {
                ObjectNode fieldMapper = item.putObject("field_mapper");
                for (ColumnPolicyDTO p : policies) {
                    if (!ColumnSensitivityClassifier.ACTION_EXCLUDE.equalsIgnoreCase(p.getAction())) {
                        requireSafeIdentifier(p.getColumnName(), "字段名");
                        fieldMapper.put(p.getColumnName(), p.getColumnName());
                    }
                }
            }
        }
        return tableTransforms;
    }

    /**
     * 构建 NULL 安全、短字符串安全的 SeaTunnel Sql Transform SELECT 语句。
     */
    public static String buildMaskSelectSql(List<ColumnPolicyDTO> keptPolicies) {
        List<String> projections = new ArrayList<>();
        for (ColumnPolicyDTO p : keptPolicies) {
            String col = requireSafeIdentifier(p.getColumnName(), "字段名");
            if (!ColumnSensitivityClassifier.ACTION_MASK.equalsIgnoreCase(p.getAction())) {
                projections.add(col);
                continue;
            }
            String rule = normalizeMaskRule(p.getMaskRule());
            if (ColumnSensitivityClassifier.MASK_HASH_SHA256.equals(rule)) {
                // HASH_SHA256 列在 Sql 阶段先原值透传，交由紧随的 DynamicCompile 执行加盐 SHA-256
                projections.add(col);
            } else {
                projections.add(buildNullSafeMaskExpr(col, rule) + " AS " + col);
            }
        }
        return "SELECT " + String.join(", ", projections) + " FROM dual";
    }

    /**
     * 生成单个字段的 NULL 安全脱敏 SQL 表达式。
     */
    public static String buildNullSafeMaskExpr(String columnName, String maskRule) {
        String col = requireSafeIdentifier(columnName, "字段名");
        String rule = normalizeMaskRule(maskRule);
        return switch (rule) {
            case ColumnSensitivityClassifier.MASK_PHONE ->
                    "CASE WHEN " + col + " IS NULL OR CHAR_LENGTH(TRIM(" + col + ")) = 0 THEN " + col
                            + " WHEN CHAR_LENGTH(" + col + ") <= 4 THEN '****'"
                            + " WHEN CHAR_LENGTH(" + col + ") <= 7 THEN CONCAT(SUBSTRING(" + col + ", 1, 2), '****')"
                            + " ELSE CONCAT(SUBSTRING(" + col + ", 1, 3), '****', SUBSTRING(" + col + ", CHAR_LENGTH(" + col + ") - 3, 4)) END";
            case ColumnSensitivityClassifier.MASK_EMAIL ->
                    "CASE WHEN " + col + " IS NULL OR CHAR_LENGTH(TRIM(" + col + ")) = 0 THEN " + col
                            + " WHEN POSITION('@' IN " + col + ") <= 0 THEN '***'"
                            + " WHEN POSITION('@' IN " + col + ") = 1 THEN CONCAT('***', " + col + ")"
                            + " ELSE CONCAT(SUBSTRING(" + col + ", 1, 1), '***', SUBSTRING(" + col + ", POSITION('@' IN " + col + "), CHAR_LENGTH(" + col + ") - POSITION('@' IN " + col + ") + 1)) END";
            case ColumnSensitivityClassifier.MASK_ID_CARD ->
                    "CASE WHEN " + col + " IS NULL OR CHAR_LENGTH(TRIM(" + col + ")) = 0 THEN " + col
                            + " WHEN CHAR_LENGTH(" + col + ") <= 6 THEN '****'"
                            + " WHEN CHAR_LENGTH(" + col + ") <= 10 THEN CONCAT(SUBSTRING(" + col + ", 1, 2), '****', SUBSTRING(" + col + ", CHAR_LENGTH(" + col + ") - 1, 2))"
                            + " ELSE CONCAT(SUBSTRING(" + col + ", 1, 6), '********', SUBSTRING(" + col + ", CHAR_LENGTH(" + col + ") - 3, 4)) END";
            case ColumnSensitivityClassifier.MASK_NAME ->
                    "CASE WHEN " + col + " IS NULL OR CHAR_LENGTH(TRIM(" + col + ")) = 0 THEN " + col
                            + " WHEN CHAR_LENGTH(" + col + ") = 1 THEN '*'"
                            + " WHEN CHAR_LENGTH(" + col + ") = 2 THEN CONCAT(SUBSTRING(" + col + ", 1, 1), '*')"
                            + " ELSE CONCAT(SUBSTRING(" + col + ", 1, 1), '**') END";
            default -> throw new BusinessException("不支持的 SQL 脱敏规则: " + rule);
        };
    }

    private static String appendLegacyFilter(ArrayNode transforms, String sourceOutput, List<String> excluded) {
        if (excluded == null || excluded.isEmpty()) {
            return sourceOutput;
        }
        String filteredOutput = sourceOutput + "_filtered";
        ObjectNode filterNode = transforms.addObject();
        filterNode.put("plugin_name", "Filter");
        filterNode.put("plugin_input", sourceOutput);
        filterNode.put("plugin_output", filteredOutput);
        ArrayNode excludeArray = filterNode.putArray("exclude_fields");
        for (String col : excluded) {
            excludeArray.add(requireSafeIdentifier(col, "排除字段名"));
        }
        return filteredOutput;
    }

    private static String buildJavaSha256Source(List<ColumnPolicyDTO> hashColumns, Map<String, String> envSalts) {
        Map<String, String> colSalts = new LinkedHashMap<>();
        for (ColumnPolicyDTO p : hashColumns) {
            String col = requireSafeIdentifier(p.getColumnName(), "字段名");
            String saltRef = extractSaltRef(p);
            String salt = envSalts == null ? "" : envSalts.getOrDefault(saltRef, "");
            colSalts.put(col, escapeJavaString(salt));
        }

        StringBuilder sb = new StringBuilder();
        sb.append("import org.apache.seatunnel.api.table.catalog.Column;\n");
        sb.append("import org.apache.seatunnel.api.table.type.BasicType;\n");
        sb.append("import org.apache.seatunnel.api.table.type.SeaTunnelDataType;\n");
        sb.append("import org.apache.seatunnel.api.table.type.SeaTunnelRow;\n");
        sb.append("import org.apache.seatunnel.api.table.type.SeaTunnelRowType;\n");
        sb.append("import org.apache.seatunnel.transform.common.SeaTunnelRowAccessor;\n");
        sb.append("import java.nio.charset.StandardCharsets;\n");
        sb.append("import java.security.MessageDigest;\n");
        sb.append("import java.util.HashMap;\n");
        sb.append("import java.util.Map;\n");
        sb.append("public Column[] getInlineOutputColumns(SeaTunnelRowType inputRowType) { return new Column[0]; }\n");
        sb.append("public Object[] getInlineOutputFieldValues(SeaTunnelRowAccessor inputRow) { return new Object[0]; }\n");
        sb.append("public SeaTunnelRow map(SeaTunnelRow row, SeaTunnelRowType rowType) throws Exception {\n");
        sb.append("  Map<String, String> salts = new HashMap<>();\n");
        for (Map.Entry<String, String> e : colSalts.entrySet()) {
            sb.append("  salts.put(\"").append(e.getKey()).append("\", \"").append(e.getValue()).append("\");\n");
        }
        sb.append("  MessageDigest md = MessageDigest.getInstance(\"SHA-256\");\n");
        sb.append("  String[] names = rowType.getFieldNames();\n");
        sb.append("  for (int i = 0; i < names.length; i++) {\n");
        sb.append("    String salt = salts.get(names[i]);\n");
        sb.append("    if (salt != null) {\n");
        sb.append("      Object val = row.getField(i);\n");
        sb.append("      if (val != null && !val.toString().isEmpty()) {\n");
        sb.append("        byte[] digest = md.digest((val.toString() + salt).getBytes(StandardCharsets.UTF_8));\n");
        sb.append("        StringBuilder hex = new StringBuilder(64);\n");
        sb.append("        for (byte b : digest) { hex.append(String.format(\"%02x\", b)); }\n");
        sb.append("        row.setField(i, hex.toString());\n");
        sb.append("      }\n");
        sb.append("    }\n");
        sb.append("  }\n");
        sb.append("  return row;\n");
        sb.append("}\n");
        return sb.toString();
    }

    public static String extractSaltRef(ColumnPolicyDTO policy) {
        if (policy != null && policy.getMaskParams() != null) {
            Object raw = policy.getMaskParams().get("saltKeyRef");
            if (raw != null && !String.valueOf(raw).isBlank()) {
                String ref = String.valueOf(raw).trim();
                if (!SAFE_SALT_REF.matcher(ref).matches()) {
                    throw new BusinessException("非法的盐值引用名: " + ref);
                }
                return ref;
            }
        }
        return "CDC_MASK_SALT_DEFAULT";
    }

    private static String normalizeAction(String action) {
        if (action == null || action.isBlank()) {
            return ColumnSensitivityClassifier.ACTION_SYNC;
        }
        String upper = action.trim().toUpperCase(Locale.ROOT);
        if (!ColumnSensitivityClassifier.ACTION_SYNC.equals(upper)
                && !ColumnSensitivityClassifier.ACTION_MASK.equals(upper)
                && !ColumnSensitivityClassifier.ACTION_EXCLUDE.equals(upper)) {
            throw new BusinessException("不支持的字段同步策略: " + action);
        }
        return upper;
    }

    public static String normalizeMaskRule(String maskRule) {
        if (maskRule == null || maskRule.isBlank()) {
            throw new BusinessException("脱敏同步必须指定脱敏规则");
        }
        String upper = maskRule.trim().toUpperCase(Locale.ROOT);
        if (!VALID_MASK_RULES.contains(upper)) {
            throw new BusinessException("不支持的脱敏规则: " + maskRule);
        }
        return upper;
    }

    public static String requireSafeIdentifier(String identifier, String label) {
        if (identifier == null || identifier.isBlank() || !SAFE_IDENTIFIER.matcher(identifier.trim()).matches()) {
            throw new BusinessException(label + "非法（仅允许字母、数字、下划线、$）：" + identifier);
        }
        return identifier.trim();
    }

    private static String escapeJavaString(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r");
    }
}
