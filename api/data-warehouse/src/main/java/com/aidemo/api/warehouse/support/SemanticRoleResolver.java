package com.aidemo.api.warehouse.support;

import com.aidemo.api.warehouse.entity.DwDatasetFieldMeta;
import com.aidemo.api.warehouse.enums.SemanticRole;
import com.aidemo.api.warehouse.vo.DatasetFieldVO;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 字段语义角色的<b>唯一解析入口</b>。
 *
 * <p>catalog（内部本体接口）与数据集管理页共用同一套判定，避免两处实现漂移：
 * <ol>
 *   <li>合法声明（{@code dw_dataset_field_meta.semantic_role}）优先，来源标 {@code DECLARED}；</li>
 *   <li>未声明时按枚举值、物理类型、列名/中文名、分组类型推断，来源标 {@code INFERRED}。</li>
 * </ol>
 *
 * <p>推断只是兜底，不构成权威值；要表达人员列/路径列/模块列这类无法从类型推断的语义，
 * 必须由数据侧声明。
 */
public final class SemanticRoleResolver {

    public static final String ROLE_SOURCE_DECLARED = "DECLARED";
    public static final String ROLE_SOURCE_INFERRED = "INFERRED";

    /** 时间列命名特征：time/date/timestamp/ts 结尾、_at 结尾，或中文「时间/日期」 */
    private static final Pattern TIME_COLUMN_NAME = Pattern.compile(
            "(^|_)(time|date|datetime|timestamp|ts)$|time$|date$|_at$|时间|日期",
            Pattern.CASE_INSENSITIVE);
    /** 耗时/时长类列虽以 time 结尾，但语义是指标而不是时间轴 */
    private static final Pattern DURATION_NAME = Pattern.compile(
            "duration|elapsed|latency|cost|耗时|时长|用时", Pattern.CASE_INSENSITIVE);
    /** 标识类列（主键/外键）即使被标成量化列，也不能当指标 */
    private static final Pattern ID_LIKE_COLUMN = Pattern.compile(
            "(^|_)id$|_id$|^id$", Pattern.CASE_INSENSITIVE);
    /** 只有数值型物理列才可能是指标；text/varchar 等即使被标成量化列也只能是维度 */
    private static final Pattern NUMERIC_TYPE = Pattern.compile(
            "^(?:tinyint|smallint|mediumint|int|integer|bigint|long|short|byte|float|double|real|decimal|numeric|number|money|unsigned.*|signed.*)$",
            Pattern.CASE_INSENSITIVE);

    private SemanticRoleResolver() {
    }

    /**
     * 字段语义角色：声明优先，推断兜底。
     *
     * @param colName 物理列名（{@code originName}）
     * @param field   字段定义
     * @param meta    字段元数据，可为 null
     * @return 角色编码（{@link SemanticRole} 的 name）
     */
    public static String resolveRole(String colName, DatasetFieldVO field, DwDatasetFieldMeta meta) {
        SemanticRole declared = declaredRole(meta);
        if (declared != null) {
            return declared.name();
        }
        if (meta != null && meta.getEnumValues() != null && !meta.getEnumValues().isBlank()) {
            return SemanticRole.ENUM.name();
        }
        return resolveSemanticType(colName, field, meta);
    }

    /** 语义角色来源：有合法声明为 DECLARED，否则 INFERRED。 */
    public static String resolveRoleSource(DwDatasetFieldMeta meta) {
        return declaredRole(meta) != null ? ROLE_SOURCE_DECLARED : ROLE_SOURCE_INFERRED;
    }

    /** 合法声明值；空值或非法历史值一律按未声明处理，避免脏数据打断查询。 */
    public static SemanticRole declaredRole(DwDatasetFieldMeta meta) {
        return SemanticRole.of(meta == null ? null : meta.getSemanticRole());
    }

    /**
     * 字段语义类型：TIME / METRIC / DIMENSION。
     *
     * <p>按「物理类型 → 列名/中文名 → 分组类型」的顺序推断，并显式排除耗时类与标识类误判。
     */
    public static String resolveSemanticType(String colName, DatasetFieldVO field, DwDatasetFieldMeta meta) {
        String type = field == null || field.getType() == null ? "" : field.getType().toUpperCase(Locale.ROOT);
        if (type.contains("DATE") || type.contains("TIME")) {
            return "TIME";
        }
        String displayName = meta == null || meta.getDisplayName() == null ? "" : meta.getDisplayName();
        boolean durationLike = DURATION_NAME.matcher(colName == null ? "" : colName).find()
                || DURATION_NAME.matcher(displayName).find();
        if (!durationLike && colName != null && TIME_COLUMN_NAME.matcher(colName).find()) {
            return "TIME";
        }
        if (field == null || !"q".equalsIgnoreCase(field.getGroupType())) {
            return "DIMENSION";
        }
        if (Integer.valueOf(1).equals(field.getIsPrimary())
                || (colName != null && ID_LIKE_COLUMN.matcher(colName).find())) {
            return "DIMENSION";
        }
        String baseType = type.contains("(") ? type.substring(0, type.indexOf('(')).trim() : type;
        if (!NUMERIC_TYPE.matcher(baseType).matches()) {
            return "DIMENSION";
        }
        return "METRIC";
    }
}
